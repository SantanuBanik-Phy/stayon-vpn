// Public external API of the free "OpenVPN for Android" app (de.blinkt.openvpn).
// Method order must match the original so the transaction codes line up.
package de.blinkt.openvpn.api;

import de.blinkt.openvpn.api.APIVpnProfile;
import de.blinkt.openvpn.api.IOpenVPNStatusCallback;
import android.content.Intent;
import android.os.ParcelFileDescriptor;

interface IOpenVPNAPIService {
    List<APIVpnProfile> getProfiles();
    void startProfile (String profileUUID);
    boolean addVPNProfile (String name, String config);
    void startVPN (in String inlineconfig);
    Intent prepare (in String packagename);
    Intent prepareVPNService ();
    void disconnect();
    void pause();
    void resume();
    void registerStatusCallback(in IOpenVPNStatusCallback cb);
    void unregisterStatusCallback(in IOpenVPNStatusCallback cb);
}
