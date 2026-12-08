#!/usr/bin/env bash
# StayOn VPN: turn a free Oracle Cloud (Always Free) Ubuntu server into your own WireGuard VPN.
# Usage on the server:   bash oracle-wireguard-setup.sh
# Options (env vars):    CLIENTS=5 PORT=51820 DNS="1.1.1.1, 1.0.0.1"
# Re-running is safe: it keeps existing keys and only prints the QR codes again.
set -euo pipefail

PORT="${PORT:-51820}"
CLIENTS="${CLIENTS:-5}"
DNS="${DNS:-1.1.1.1, 1.0.0.1}"
NET="10.66.66"

if [ "$(id -u)" -ne 0 ]; then exec sudo -E bash "$0" "$@"; fi

echo "==> Installing WireGuard"
export DEBIAN_FRONTEND=noninteractive
echo iptables-persistent iptables-persistent/autosave_v4 boolean true | debconf-set-selections
echo iptables-persistent iptables-persistent/autosave_v6 boolean true | debconf-set-selections
apt-get update -qq
apt-get install -y -qq wireguard qrencode iptables iptables-persistent curl >/dev/null

WAN="$(ip -4 route show default | awk '{print $5; exit}')"
PUBIP="$(curl -4 -fsS https://api.ipify.org || curl -4 -fsS https://ifconfig.me)"
echo "==> Public IP: $PUBIP   network card: $WAN"

echo "==> Turning on forwarding and faster TCP (BBR)"
cat > /etc/sysctl.d/99-stayon.conf <<SYS
net.ipv4.ip_forward=1
net.core.default_qdisc=fq
net.ipv4.tcp_congestion_control=bbr
SYS
sysctl --system >/dev/null

mkdir -p /etc/wireguard/clients
chmod 700 /etc/wireguard
umask 077

if [ ! -f /etc/wireguard/server.key ]; then
  wg genkey > /etc/wireguard/server.key
  wg pubkey < /etc/wireguard/server.key > /etc/wireguard/server.pub
fi
SPRIV="$(cat /etc/wireguard/server.key)"
SPUB="$(cat /etc/wireguard/server.pub)"

# Oracle's Ubuntu image ends INPUT and FORWARD with REJECT rules, so ours are inserted at the top.
cat > /etc/wireguard/wg0.conf <<CONF
[Interface]
Address = ${NET}.1/24
ListenPort = ${PORT}
PrivateKey = ${SPRIV}
PostUp = iptables -I INPUT 1 -p udp --dport ${PORT} -j ACCEPT; iptables -I FORWARD 1 -i wg0 -j ACCEPT; iptables -I FORWARD 1 -o wg0 -m state --state RELATED,ESTABLISHED -j ACCEPT; iptables -t nat -A POSTROUTING -s ${NET}.0/24 -o ${WAN} -j MASQUERADE; iptables -t mangle -A FORWARD -p tcp --tcp-flags SYN,RST SYN -j TCPMSS --clamp-mss-to-pmtu
PostDown = iptables -D INPUT -p udp --dport ${PORT} -j ACCEPT; iptables -D FORWARD -i wg0 -j ACCEPT; iptables -D FORWARD -o wg0 -m state --state RELATED,ESTABLISHED -j ACCEPT; iptables -t nat -D POSTROUTING -s ${NET}.0/24 -o ${WAN} -j MASQUERADE; iptables -t mangle -D FORWARD -p tcp --tcp-flags SYN,RST SYN -j TCPMSS --clamp-mss-to-pmtu
CONF

for i in $(seq 1 "$CLIENTS"); do
  C="/etc/wireguard/clients/phone${i}"
  if [ ! -f "$C.key" ]; then
    wg genkey > "$C.key"; wg pubkey < "$C.key" > "$C.pub"; wg genpsk > "$C.psk"
  fi
  cat >> /etc/wireguard/wg0.conf <<PEER

[Peer]
# phone${i}
PublicKey = $(cat "$C.pub")
PresharedKey = $(cat "$C.psk")
AllowedIPs = ${NET}.$((i + 1))/32
PEER
  # ::/0 is routed into the tunnel too, so IPv6 can't leak around the VPN.
  cat > "$C.conf" <<CLIENT
[Interface]
PrivateKey = $(cat "$C.key")
Address = ${NET}.$((i + 1))/32
DNS = ${DNS}
MTU = 1420

[Peer]
PublicKey = ${SPUB}
PresharedKey = $(cat "$C.psk")
Endpoint = ${PUBIP}:${PORT}
AllowedIPs = 0.0.0.0/0, ::/0
PersistentKeepalive = 25
CLIENT
done

systemctl enable wg-quick@wg0 >/dev/null 2>&1
systemctl restart wg-quick@wg0
netfilter-persistent save >/dev/null 2>&1 || true

echo
echo "==> WireGuard is running on UDP port ${PORT}."
echo "    Remember: in Oracle Cloud, add an ingress rule for UDP ${PORT} (source 0.0.0.0/0) to the subnet's security list."
for i in $(seq 1 "$CLIENTS"); do
  echo
  echo "================  phone${i}  (scan in StayOn: Servers → My private servers → Add → Scan QR)  ================"
  qrencode -t ansiutf8 < "/etc/wireguard/clients/phone${i}.conf"
done
echo
echo "Config files are in /etc/wireguard/clients/. Show one again with:"
echo "  sudo qrencode -t ansiutf8 < /etc/wireguard/clients/phone1.conf"
