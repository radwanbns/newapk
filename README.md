# ON Tunnel VPN  (`com.ontunnel.vpn`)

Android VPN client built on the Xray core (AndroidLibXrayLite `libv2ray.aar`).

## Protocols
VLESS (Reality, XTLS Vision) · VMess · Trojan · Shadowsocks (incl. 2022 ciphers) · SOCKS · HTTP · WireGuard · Hysteria2  
Transports: TCP (+HTTP header), WebSocket, gRPC, HTTPUpgrade, XHTTP, HTTP/2 · Security: none / TLS / Reality

## Features
- Import from clipboard, typed links (several at once), raw Xray JSON, or a subscription URL (Base64 or plain lists)
- Manual editor for every protocol (fields change with network / security)
- Latency test, fastest-first sort, search, auto / random selection
- Live download / upload speed and connection timer
- Light / dark / system theme, custom DNS
- Share links: vmess://, vless://, trojan://, ss://, socks://, http://, hysteria2://, wireguard://

## Build
Push to GitHub: the workflow in `.github/workflows/android.yml` downloads the core (`app/libs/libv2ray.aar`),
builds the APK and uploads it as the artifact **ON-Tunnel-VPN**.  
Locally: put `libv2ray.aar` into `app/libs/` and run `gradle assembleDebug` (JDK 17, Android SDK 35).

## Notes
- Which protocols actually connect depends on the Xray version inside the `.aar`. Hysteria2 and WireGuard need a recent core.
- Not supported: Shadowsocks plugins, Hysteria2 obfuscation (salamander), QR scanning.
