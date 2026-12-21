# Licences

NetSentry is licensed under the GNU GPL v3 (see `LICENSE`). It is a modified version of
[Warden](https://github.com/sammyZi/warden) by sammyZi (GPL-3.0); changed by Anupam Pradhan in 2026.

# Third-party code, data and assets

Every dependency, dataset and asset is checked before use. "Checked" = date the license and activity were last verified.

## In use

| Component | Use | License | Bundled? | Activity / notes | Checked |
|---|---|---|---|---|---|
| [firestack](https://github.com/celzero/firestack) | Network engine (TUN, TCP/UDP flows, DNS) via `com.celzero:firestack:d3d530ea3e` (Maven Central, published 2026-10-05) | MPL-2.0 | Yes (AAR, unmodified) | Last push 2026-10-25, ~177 stars, 28 open issues. Version is a commit hash; same pin Rethink ships. MPL is file-level copyleft and GPL-3.0 compatible. | 2026-10-29 |
| [rethink-app](https://github.com/celzero/rethink-app) | Integration reference for firestack (`GoVpnAdapter`, `BraveVPNService`, `TunFlowManager`, `TunDnsManager`) | Apache-2.0 (LICENSE file confirmed) | No code copied; `NetSentryVpnService` follows its call patterns and constants (fake LAN ranges) with attribution in the source. `WireGuard.kt` writes firestack's WireGuard key=value format as Rethink's `WgInterface`/`Peer` do | Last push 2026-10-26 | 2026-10-29 |
| [Lucide](https://github.com/lucide-icons/lucide) | Icons (`core-design/res/drawable/ph_*.xml`, vector drawables converted from Lucide SVGs; file names kept for code compatibility) | ISC | Yes (only icons used, + ISC text in `assets/licenses/ISC-Lucide.txt`) | Actively maintained | 2026-12-21 |
| AndroidX / Jetpack Compose / Material 3 | UI | Apache-2.0 | Yes | Google | 2026-10-29 |
| [CameraX](https://developer.android.com/jetpack/androidx/releases/camera) (`camera-camera2`, `camera-lifecycle`, `camera-view` 1.7.0) | Camera preview for scanning a WireGuard QR code | Apache-2.0 | Yes | Google AndroidX, stable release | 2026-11-19 |
| [ZXing](https://github.com/zxing/zxing) (`core` 3.5.4) | Decodes the QR code on the device | Apache-2.0 | Yes | Maintenance mode, release 2025-11; repo pushed 2026-11-19 | 2026-11-19 |
| [tor-android](https://github.com/guardianproject/tor-android) (`info.guardianproject:tor-android` 0.4.9.17, with jtorctl and AndroidX localbroadcastmanager) | Tor, built in, for apps routed through it; runs only while some app uses it | BSD-3-Clause (Tor: BSD-3-Clause; jtorctl: BSD; localbroadcastmanager: Apache-2.0) | Yes (libtor.so, about 7.5 MB per ABI) | Guardian Project, makers of Orbot. Maven Central release 2026-11-16, repo pushed 2026-11-18. Replaces asking users to install Orbot. | 2026-11-19 |
| [Haze](https://github.com/chrisbanes/haze) (`haze`, `haze-blur` 2.0.1) | Frosted tab bar (backdrop blur) | Apache-2.0 | Yes | Last push 2026-10-29, ~2.6k stars. GPU RenderEffect on API 31+, translucent fallback below. | 2026-10-30 |
| kotlinx.coroutines | Flows, concurrency | Apache-2.0 | Yes | JetBrains | 2026-10-29 |
| [Manrope](https://github.com/googlefonts/manrope) | UI font (variable TTF `res/font/manrope.ttf`) | SIL OFL 1.1 | Yes (+ `assets/licenses/OFL-Manrope.txt`) | From google/fonts | 2026-12-21 |
| [Barlow Condensed](https://github.com/jpt/barlow) | Numeral face: every big number (static TTFs `res/font/barlow_condensed_medium.ttf`, `barlow_condensed_semibold.ttf`) | SIL OFL 1.1 | Yes (+ `assets/licenses/OFL-BarlowCondensed.txt`) | From google/fonts | 2026-12-21 |
| DB-IP IP to Country Lite | Offline IP-to-country (`assets/geo`) | CC BY 4.0 | Yes, credited in Settings → About | Monthly releases | 2026-10-29 |
| Natural Earth (land, admin-0) | Globe land dots, country centroids | Public domain | Yes | | 2026-10-29 |
| Cloudflare / Google / CloudFront / Fastly IP ranges | Anycast edge detection (`assets/geo/cdn.tsv`) | Published facts by each network | Yes | Rebuild with tools/geo/build_cdn.py | 2026-10-30 |
| HaGeZi, OISD (GPL-3.0), StevenBlack (MIT) blocklists | Blocking | as listed | **No**, downloaded at runtime when switched on | Updated daily upstream | 2026-10-30 |

## Rejected

| Component | Why |
|---|---|
| DuckDuckGo Tracker Radar (data) | CC BY-NC-SA 4.0: non-commercial and share-alike, not GPL-compatible. Do not bundle or redistribute. |
| NetGuard, TrackerControl, PCAPdroid code | Reference only (GPL) unless NetSentry itself is GPL-3.0 and that is decided explicitly. |

## Still to verify before use

Exodus Privacy tracker data, Disconnect list, StevenBlack / HaGeZi / OISD blocklists, dnsjava, hev-socks5-tunnel (fallback engine only), Vico, PCAPdroid license.

## Fonts

- Manrope and Barlow Condensed come from https://github.com/google/fonts (`ofl/manrope`, `ofl/barlowcondensed`),
  SIL Open Font License 1.1. The OFL allows bundling in an app; the fonts may not be sold on their own.
  Their OFL texts ship in `core-design/src/main/assets/licenses/`.

## Added 2026-12 (engine features)

- kotlinx-serialization-json (Apache-2.0): rules backup JSON.
- Block List Project lists (Unlicense), downloaded at runtime only: tracking, malware, phishing, scam, fortnite.
- HaGeZi TIF medium, NSFW, gambling, social (GPL-3.0), downloaded at runtime only.
