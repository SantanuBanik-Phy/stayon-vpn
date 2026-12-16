-dontwarn javax.annotation.**
-keep class app.openlane.vpn.vpn.OpenlaneVpnService { *; }
-keep class app.openlane.vpn.system.** { *; }
# hev-socks5-tunnel registers its JNI methods on this class by name.
-keep class app.openlane.vpn.vpn.TProxy { *; }
# WireGuard: the native engine and the backend find these classes and methods by name.
-keep class com.wireguard.android.backend.** { *; }
-keep class com.wireguard.config.** { *; }
-keep class com.wireguard.crypto.** { *; }
