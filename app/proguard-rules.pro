# matrix-rust-sdk is reached through JNA: keep its generated bindings and JNA itself.
-keep class org.matrix.rustcomponents.sdk.** { *; }
-keep class uniffi.** { *; }
-keep class com.sun.jna.** { *; }
-dontwarn com.sun.jna.**
-dontwarn java.awt.**

# The native SDK calls these by name over JNI: Android.init (PeerChatApp) and the HTTPS certificate checker.
-keep class org.matrix.rustsdk.Android { *; }
-keep, includedescriptorclasses class org.rustls.platformverifier.** { *; }
