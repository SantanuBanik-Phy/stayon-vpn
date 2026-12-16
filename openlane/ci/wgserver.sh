#!/usr/bin/env bash
# A real WireGuard server on the CI runner for the emulator test. The emulator reaches the runner at
# 10.0.2.2, and the server sends the phone's traffic on to the internet (NAT). Keys are made fresh for
# this run and thrown away with the runner. Writes the phone's profile to openlane-e2e-wg.conf.
set -eu
sudo apt-get install -y -qq wireguard-tools >/dev/null 2>&1 || { sudo apt-get update -qq && sudo apt-get install -y -qq wireguard-tools; }
# Keys live in /etc/wireguard (root only): wg may not read files elsewhere (AppArmor on the runner).
k=/etc/wireguard
sudo install -d -m 700 $k
sudo sh -c "umask 077; wg genkey > $k/srv.key; wg pubkey < $k/srv.key > $k/srv.pub; wg genkey > $k/cli.key; wg pubkey < $k/cli.key > $k/cli.pub"
sudo ip link add wg0 type wireguard
sudo wg set wg0 listen-port 51820 private-key $k/srv.key peer "$(sudo cat $k/cli.pub)" allowed-ips 10.66.0.2/32
sudo ip addr add 10.66.0.1/24 dev wg0
sudo ip link set wg0 up
sudo sysctl -qw net.ipv4.ip_forward=1
out=$(ip route show default | awk '{print $5; exit}')
sudo iptables -t nat -A POSTROUTING -s 10.66.0.0/24 -o "$out" -j MASQUERADE
sudo iptables -I FORWARD 1 -i wg0 -j ACCEPT
sudo iptables -I FORWARD 1 -o wg0 -m conntrack --ctstate RELATED,ESTABLISHED -j ACCEPT
cat > openlane-e2e-wg.conf <<CONF
[Interface]
PrivateKey = $(sudo cat $k/cli.key)
Address = 10.66.0.2/32
DNS = 1.1.1.1

[Peer]
# Openlane CI
PublicKey = $(sudo cat $k/srv.pub)
AllowedIPs = 0.0.0.0/0
Endpoint = 10.0.2.2:51820
CONF
chmod 600 openlane-e2e-wg.conf
sudo wg show wg0 | sed 's/^/  /'
echo "WireGuard test server up on UDP 51820 (out via $out)"
