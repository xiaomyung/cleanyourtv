# Keep class and method names: readable stack traces matter more than the last few KB in a sideloaded app.
-dontobfuscate

# Started by name from the shell (app_process), not from the app: see Injector.
-keep class com.gathin.boothelper.Injector { public static void main(java.lang.String[]); }
