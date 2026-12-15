-dontwarn javax.annotation.**
-keep class app.openlane.vpn.vpn.OpenlaneVpnService { *; }
-keep class app.openlane.vpn.system.** { *; }
# hev-socks5-tunnel registers its JNI methods on this class by name.
-keep class app.openlane.vpn.vpn.TProxy { *; }
