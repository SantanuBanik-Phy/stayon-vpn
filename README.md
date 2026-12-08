# StayOn VPN

A free, personal Android VPN that just stays on. No account, no login, no ads, no payments.

- **Private servers (WireGuard):** your own server, for example on Oracle Cloud's Always Free plan. Fast and private.
- **Free worldwide servers:** dozens of countries from the [VPN Gate](https://www.vpngate.net/en/) academic project, run through the free open-source *OpenVPN for Android* app. Volunteer-run, so they keep logs and speed varies.
- Loud alert the moment protection drops, automatic reconnect, live "what websites see" check that verifies your exit country, pause for 5/15/60 minutes, speed test, split tunnelling, Quick Settings tile, Always-on VPN support.

## Install the app

Every push to `main` builds a signed APK. Open **Releases** in this repo on your phone, download `StayOnVPN.apk`, and open it (allow "install unknown apps" for your browser once).

## Free private server (Oracle Cloud Always Free)

1. Sign up at <https://www.oracle.com/cloud/free/>. Your **home region** is where your server will be, and it can't be changed later. Oracle asks for a card to verify you; Always Free resources are not charged.
2. **Compute → Instances → Create instance.** Image: Ubuntu 24.04. Shape: `VM.Standard.A1.Flex` (Ampere), 1 OCPU / 6 GB. Make sure it says *Always Free-eligible*. Save the SSH key it offers.
3. **Networking → Virtual cloud networks → your VCN → Subnet → Security list → Add ingress rule:** source `0.0.0.0/0`, protocol **UDP**, destination port **51820**.
4. SSH into the server (or use Cloud Shell), then create the script: `nano setup.sh`, paste the contents of [`server/oracle-wireguard-setup.sh`](server/oracle-wireguard-setup.sh), save, and run `bash setup.sh`.
5. It prints 5 QR codes. In the app: **Servers → My private servers → Add server → Scan QR code.**

Show a QR again later: `sudo qrencode -t ansiutf8 < /etc/wireguard/clients/phone1.conf`

Oracle Always Free gives 10 TB of outbound traffic a month. Oracle may reclaim Always Free instances that sit idle for a long time; using the VPN regularly keeps it active.

## Build it yourself

Android Studio → Open this folder → Run. Or `./gradlew assembleRelease`.
