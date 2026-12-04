package com.gathin.btconnect;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;

import java.util.List;

/**
 * Connecting, disconnecting and forgetting a paired device. Android's public API has none of the three, so this
 * calls each profile's own connect and disconnect and the device's removeBond, which a plain app may use with the
 * Nearby devices permission (BLUETOOTH_ADMIN up to Android 11). Firmware that refuses answers false.
 */
final class Link {
    /** BluetoothProfile.HID_HOST: keyboards, remotes and game controllers. Hidden before Android 13. */
    static final int HID_HOST = 4;

    private Link() { }

    /** True while the device has any link to the TV, whichever profile carries it. */
    static boolean isConnected(BluetoothDevice device) {
        try {
            return (Boolean) BluetoothDevice.class.getMethod("isConnected").invoke(device);
        } catch (ReflectiveOperationException | SecurityException unknown) {
            return false;
        }
    }

    /** Asks every profile to connect, or every profile that holds the device to let go. True when one accepted. */
    static boolean set(List<BluetoothProfile> profiles, BluetoothDevice device, boolean connect) {
        boolean accepted = false;
        for (BluetoothProfile profile : profiles) {
            try {
                if (!connect && profile.getConnectionState(device) == BluetoothProfile.STATE_DISCONNECTED) continue;
                Object answer = profile.getClass().getMethod(connect ? "connect" : "disconnect", BluetoothDevice.class)
                        .invoke(profile, device);
                accepted |= Boolean.TRUE.equals(answer);
            } catch (ReflectiveOperationException | RuntimeException refused) {
                // This profile is not for this device, or the firmware keeps the call to itself.
            }
        }
        return accepted;
    }

    /** Unpairs the device. True when Android accepted the request. */
    static boolean forget(BluetoothDevice device) {
        try {
            return (Boolean) BluetoothDevice.class.getMethod("removeBond").invoke(device);
        } catch (ReflectiveOperationException | SecurityException refused) {
            return false;
        }
    }
}
