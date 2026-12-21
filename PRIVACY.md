# Privacy policy

Last updated: 21 December 2026 · Applies to NetSentry 0.3.0 and later

NetSentry is a firewall that runs on your phone. It has no account, no analytics and no servers of its own.
The developer never receives anything about you or your traffic. The firewall never sends your traffic
anywhere, and nothing it sees (connections, domains, history) is ever used for ads.

The Google Play version is paid for with optional plans and, in some countries only, ads. See
"Plans and ads" below.

## What stays on your phone

NetSentry stores these in its private app storage. Other apps can't read them, and they're excluded from
Android backups:

- **Connection history:** which app looked up or connected to which domain or IP, when, and whether it was
  blocked. Kept for 30 days, then deleted. You can clear it any time in Settings → Clear history.
- **Your rules and settings:** blocked apps, domain rules, lockdown, routes (Direct, Tor, Your VPN) and DNS
  choice.
- **WireGuard servers you add**, including their private keys.
- **A crash report**, only if NetSentry crashes. It stays on the phone until you choose to copy it.

NetSentry never decrypts HTTPS. It sees *where* apps connect (domain, IP address, port), never *what* they
send. Countries on the map come from a database bundled in the app; nothing is looked up online.

## When NetSentry itself goes online

NetSentry's own traffic goes straight to these services, each with its own privacy policy:

| What | When | Who sees it |
|---|---|---|
| Update check | Once a day. **On by default**; switch off in Settings → Update alerts | GitHub (api.github.com) sees your IP address and that you run NetSentry |
| Blocklist downloads | Only for lists you switch on, about weekly | The list's host: jsDelivr (HaGeZi), GitHub (StevenBlack), oisd.nl (OISD), or the address of a list you added |
| DNS lookups for your apps | While protection is on | The DNS service you pick: your network's, Cloudflare, Quad9, or your own |
| Tor | Only while an app is set to Tor | The Tor network. Relays see encrypted traffic; exits see where it goes, not who you are |
| Your VPN | Only while an app uses it | The WireGuard server you added, run by you or your provider |

| Google Play Billing | When the Pro screen opens and when you buy or restore a plan | Google sees your Play account, country and purchases, under Google's privacy policy |
| Google AdMob and its consent form | Only in some countries and only without a plan | Google sees your IP address, device and advertising ID to show and measure ads |

Nothing else is sent anywhere. There is no telemetry and no automatic crash reporting.

## Plans and ads

- **Plans** (lifetime, yearly, monthly) are sold through Google Play Billing. NetSentry only learns from
  Google Play whether a plan is active and which country your Play account is in; it never sees your
  payment details.
- **Ads** are shown only when your Google Play country is one where the app is ad-supported, and never
  when you have a plan. They are small banners on the main tabs and optional rewarded ads you can choose to
  watch for an ad-free day. In those countries every feature is free; a plan only removes the ads. Ads are served by Google AdMob, which may use your advertising
  ID and IP address. Where the law requires it (for example in the EEA and UK) Google's consent form asks
  first, and you can change your choice later on the Pro screen → Ad privacy choices. You can also reset
  or delete your advertising ID in Android settings.
- Ads and billing use NetSentry's own connection, which skips its VPN. The ad SDK never sees your other
  apps' traffic, NetSentry's history or your rules.
- What NetSentry keeps on the phone for this: whether a plan is active, your Play country type, and today's ad-free-day count.

## Permissions

- **VPN:** Android's local VPN interface, so NetSentry can see and filter connections. Traffic isn't sent to
  the developer.
- **See all installed apps:** to name the app behind each connection.
- **Notifications:** the status notification and update alerts.
- **Usage access** (optional, you grant it in system settings): per-app data use on the Data screen.
- **Camera** (optional, asked only when you tap Scan): reads a WireGuard QR code. Frames are decoded on the
  phone and never saved or sent.

## Children

NetSentry collects no personal data from anyone, children included. NetSentry is not directed at children.

## Changes and contact

Changes to this policy are published here with a new date, and the full history is in this repository.
Questions: open an issue at https://github.com/anupam-pradhan/NetSentry/issues.
