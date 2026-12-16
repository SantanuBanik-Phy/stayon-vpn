#!/usr/bin/env bash
# A real WireGuard server on the CI runner for the emulator test. The emulator reaches the runner at
# 10.0.2.2, and the server sends the phone's traffic on to the internet (NAT). Keys are made fresh for
# this run and thrown away with the runner. Writes the phone's profile to openlane-e2e-wg.conf.
set -eu
sudo apt-get install -y -qq wireguard-tools >/dev/null 2>&1 || { sudo apt-get update -qq && sudo apt-get install -y -qq wireguard-tools; }
umask 077
d=$(mktemp -d)
wg genkey > "$d/srv.key"; wg pubkey < "$d/srv.key" > "$d/srv.pub"
wg genkey > "$d/cli.key"; wg pubkey < "$d/cli.key" > "$d/cli.pub"
sudo ip link add wg0 type wireguard
sudo wg set wg0 listen-port 51820 private-key "$d/srv.key" peer "$(cat "$d/cli.pub")" allowed-ips 10.66.0.2/32
sudo ip addr add 10.66.0.1/24 dev wg0
sudo ip link set wg0 up
sudo sysctl -qw net.ipv4.ip_forward=1
out=$(ip route show default | awk '{print $5; exit}')
sudo iptables -t nat -A POSTROUTING -s 10.66.0.0/24 -o "$out" -j MASQUERADE
sudo iptables -I FORWARD 1 -i wg0 -j ACCEPT
sudo iptables -I FORWARD 1 -o wg0 -m conntrack --ctstate RELATED,ESTABLISHED -j ACCEPT
cat > openlane-e2e-wg.conf <<CONF
[Interface]
PrivateKey = $(cat "$d/cli.key")
Address = 10.66.0.2/32
DNS = 1.1.1.1

[Peer]
# Openlane CI
PublicKey = $(cat "$d/srv.pub")
AllowedIPs = 0.0.0.0/0
Endpoint = 10.0.2.2:51820
CONF
rm -rf "$d"
sudo wg show wg0 | sed 's/^/  /'
echo "WireGuard test server up on UDP 51820 (out via $out)"
