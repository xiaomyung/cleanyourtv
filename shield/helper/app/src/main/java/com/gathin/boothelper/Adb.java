package com.gathin.boothelper;

import android.content.Context;
import android.util.Base64;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Just enough of the ADB protocol to run a shell command on this same device: connect, prove who we are with
 * an RSA key, open "shell:...", collect what it prints. The plain protocol of port 5555 (Network debugging), with
 * its message checksums.
 *
 * The address is this constant and nothing else: the loopback interface, i.e. the Shield talking to itself.
 * The key is made on first use and kept in the app's private files, which no other app can read.
 */
final class Adb {
    private static final byte[] LOOPBACK = {127, 0, 0, 1};
    private static final int PORT = 5555;
    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f,
            CLSE = 0x45534c43, WRTE = 0x45545257;
    private static final int AUTH_TOKEN = 1, AUTH_SIGNATURE = 2, AUTH_PUBLIC_KEY = 3;
    /** What a PKCS#1 signature puts before a SHA-1 digest; ADB signs its 20-byte token as if it were one. */
    private static final byte[] SHA1_PREFIX = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};

    private Adb() {
    }

    /** @param promptWaitMs how long to wait for "Allow debugging?" to be answered when the key is not known yet. */
    static String shell(Context context, String command, int promptWaitMs) throws IOException, GeneralSecurityException {
        try (Socket socket = new Socket()) {
            DataInputStream in = connect(context, socket, promptWaitMs);
            OutputStream out = socket.getOutputStream();
            socket.setSoTimeout(8000);
            send(out, OPEN, 1, 0, ("shell:" + command + "\0").getBytes(StandardCharsets.UTF_8));
            ByteArrayOutputStream said = new ByteArrayOutputStream();
            int remote = 0;
            while (true) {
                Message m = read(in);
                if (m.command == OKAY) {
                    remote = m.arg0;
                } else if (m.command == WRTE) {
                    said.write(m.data);
                    send(out, OKAY, 1, m.arg0, new byte[0]);
                } else if (m.command == CLSE) {
                    send(out, CLSE, 1, remote, new byte[0]);
                    break;
                }
            }
            return said.toString("UTF-8");
        }
    }

    /** Connects to this device's own ADB port and proves who we are; the socket is ready for OPEN afterwards. */
    private static DataInputStream connect(Context context, Socket socket, int promptWaitMs) throws IOException, GeneralSecurityException {
        KeyPair key = key(context);
        socket.connect(new InetSocketAddress(InetAddress.getByAddress(LOOPBACK), PORT), 3000);
        socket.setSoTimeout(6000);
        DataInputStream in = new DataInputStream(socket.getInputStream());
        OutputStream out = socket.getOutputStream();
        send(out, CNXN, 0x01000000, 4096, "host::\0".getBytes(StandardCharsets.US_ASCII));
        boolean signed = false, offered = false;
        while (true) {
            Message m = read(in);
            if (m.command == CNXN) return in;
            if (m.command != AUTH || m.arg0 != AUTH_TOKEN) throw new IOException("unexpected answer " + Integer.toHexString(m.command));
            if (!signed) {
                signed = true;
                Signature s = Signature.getInstance("NONEwithRSA");
                s.initSign(key.getPrivate());
                s.update(SHA1_PREFIX);
                s.update(m.data);
                send(out, AUTH, AUTH_SIGNATURE, 0, s.sign());
            } else if (!offered) {
                // Not a key the TV knows: offer it. The TV asks "Allow debugging?" on screen; the answer may take a while.
                offered = true;
                byte[] shown = publicKey((RSAPublicKey) key.getPublic());
                Log.i("BootHelper", "asking the TV to allow this key, fingerprint " + fingerprint(shown));
                send(out, AUTH, AUTH_PUBLIC_KEY, 0, shown);
                socket.setSoTimeout(promptWaitMs);
            } else {
                throw new IOException("the TV did not accept the key");
            }
        }
    }

    /**
     * A shell command left running, with its input open: lines written here reach it at once (the remote's key
     * injector). It ends when this is closed, or when the connection is lost, so nothing is left behind.
     */
    static final class Pipe implements Closeable {
        private final Socket socket = new Socket();
        private final OutputStream out;
        private final Semaphore mayWrite = new Semaphore(1);
        private volatile int remote;
        private volatile boolean closed;

        /** @param promptWaitMs as for shell(); kept short by callers that hold a lock others wait on. */
        Pipe(Context context, String command, int promptWaitMs, Consumer<String> said)
                throws IOException, GeneralSecurityException {
            try {
                DataInputStream in = connect(context, socket, promptWaitMs);
                out = socket.getOutputStream();
                socket.setSoTimeout(8000);
                send(out, OPEN, 1, 0, ("shell:" + command + "\0").getBytes(StandardCharsets.UTF_8));
                Message first = read(in);
                if (first.command != OKAY) throw new IOException("the shell did not open");
                remote = first.arg0;
                socket.setSoTimeout(0);
                socket.setTcpNoDelay(true);
                Thread reader = new Thread(() -> {
                    try {
                        while (true) {
                            Message m = read(in);
                            if (m.command == OKAY) mayWrite.release();
                            else if (m.command == WRTE) {
                                send(out, OKAY, 1, remote, new byte[0]);
                                said.accept(new String(m.data, StandardCharsets.UTF_8));
                            } else if (m.command == CLSE) break;
                        }
                    } catch (IOException gone) {
                        // falls through: closed
                    }
                    close();
                }, "adb-pipe");
                reader.setDaemon(true);
                reader.start();
            } catch (IOException | GeneralSecurityException failed) {
                close();
                throw failed;
            }
        }

        boolean closed() {
            return closed;
        }

        /** One ADB message at a time: the next waits for the shell to acknowledge the last. */
        void write(String text) throws IOException {
            if (closed) throw new IOException("closed");
            try {
                if (!mayWrite.tryAcquire(2, TimeUnit.SECONDS)) throw new IOException("the shell stopped answering");
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted");
            }
            send(out, WRTE, 1, remote, text.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public void close() {
            closed = true;
            mayWrite.release();
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static final class Message {
        int command, arg0;
        byte[] data;
    }

    private static synchronized void send(OutputStream out, int command, int arg0, int arg1, byte[] data) throws IOException {
        int sum = 0;
        for (byte b : data) sum += b & 0xff;
        ByteBuffer head = ByteBuffer.allocate(24 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        head.putInt(command).putInt(arg0).putInt(arg1).putInt(data.length).putInt(sum).putInt(~command).put(data);
        out.write(head.array());
        out.flush();
    }

    private static Message read(DataInputStream in) throws IOException {
        byte[] raw = new byte[24];
        in.readFully(raw);
        ByteBuffer head = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        Message m = new Message();
        m.command = head.getInt();
        m.arg0 = head.getInt();
        head.getInt();
        int length = head.getInt();
        if (length < 0 || length > 1 << 20) throw new IOException("bad length " + length);
        m.data = new byte[length];
        in.readFully(m.data);
        return m;
    }

    /** Held while the key pair is looked for, made and read (see key). Not the class lock, which send() holds. */
    private static final Object KEY_LOCK = new Object();

    /**
     * The helper's own key pair, made on first use: the private half as PKCS#8, the public as X.509. One thread
     * at a time: at a first start Work and the remote both connect, and two keys made at once could leave the
     * TV allowing one while the files hold the other (or half of each).
     */
    private static KeyPair key(Context context) throws IOException, GeneralSecurityException {
        synchronized (KEY_LOCK) {
            File secret = new File(context.getFilesDir(), "adbkey.pk8"), open = new File(context.getFilesDir(), "adbkey.pub.der");
            if (!secret.exists() || !open.exists()) {
                KeyPairGenerator maker = KeyPairGenerator.getInstance("RSA");
                maker.initialize(2048);
                KeyPair made = maker.generateKeyPair();
                Files.write(secret.toPath(), made.getPrivate().getEncoded());
                Files.write(open.toPath(), made.getPublic().getEncoded());
            }
            KeyFactory rsa = KeyFactory.getInstance("RSA");
            return new KeyPair(rsa.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(open.toPath()))),
                    rsa.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(secret.toPath()))));
        }
    }

    /**
     * The public key as ADB writes it: a little-endian structure (word count, -1/n mod 2^32, the modulus,
     * R^2 mod n with R = 2^2048, the exponent), in base64, a space, a name, a zero byte.
     */
    private static byte[] publicKey(RSAPublicKey key) {
        BigInteger n = key.getModulus(), word = BigInteger.ONE.shiftLeft(32);
        BigInteger n0inv = word.subtract(n.mod(word).modInverse(word));
        BigInteger rr = BigInteger.ONE.shiftLeft(4096).mod(n);
        ByteBuffer raw = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN);
        raw.putInt(64).putInt(n0inv.intValue()).put(little(n)).put(little(rr)).putInt(key.getPublicExponent().intValue());
        String text = Base64.encodeToString(raw.array(), Base64.NO_WRAP) + " boot-helper@shield\0";
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    /** 256 bytes, least significant first. */
    private static byte[] little(BigInteger value) {
        byte[] big = value.toByteArray(), out = new byte[256];
        for (int i = 0; i < 256 && i < big.length; i++) out[i] = big[big.length - 1 - i];
        return out;
    }

    /** As the TV's "Allow debugging?" prompt shows it: MD5 of the key structure, in hex pairs. */
    private static String fingerprint(byte[] shown) throws GeneralSecurityException {
        String text = new String(shown, StandardCharsets.US_ASCII);
        byte[] digest = MessageDigest.getInstance("MD5").digest(Base64.decode(text.substring(0, text.indexOf(' ')), Base64.DEFAULT));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) hex.append(hex.length() == 0 ? "" : ":").append(String.format("%02X", b));
        return hex.toString();
    }
}
