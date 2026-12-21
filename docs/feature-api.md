# Feature API (engine/data side)

For the UI. Package `com.netsentry.app.rules` = core-rules (re-exported by core-engine), `…engine` = core-engine,
`…data` = core-data. All state is a `StateFlow`; all actions are plain calls, safe from the main thread
(prefs writes are async). `Rules.init(context)` (already called by the app/VPN/History) loads every feature.
**Pro** = gate in the UI with feature-premium; the engine never checks the plan.
Notification channels (core-engine `Notifier`): `new_apps`, `alerts`, `digest`, `caps`, `focus`; all quiet
(LOW/DEFAULT), rate-limited per key, and skipped without POST_NOTIFICATIONS or with notifications off
(`Notifier.canPost(ctx)`). The UI should ask for POST_NOTIFICATIONS when the user turns on a feature that notifies.

Settings for everything below: `Features.settings: StateFlow<FeatureSettings>`, change with `Features.update { it.copy(...) }`.

## 1 Boot shield + watchdog (Free)
- Entry: automatic. `BootReceiver` (BOOT_COMPLETED, MY_PACKAGE_REPLACED) and `WatchdogJob` (every 15 min) call `Guard.restore`.
- State: `Guard.wanted(ctx)`, `Guard.alwaysOn: StateFlow<AlwaysOnState>` (`shouldWarn` = Always-on VPN off, Android 10+), `Shield.holding`.
- Actions: `Guard.alwaysOnSettingsIntent()` opens system VPN settings. Settings `bootShield`, `watchdog`.
- Shield blocks every app (not Android core UIDs) until `Blocklists.ready` or 20 s.
- Notification: `alerts` id 2001 "Protection is off" with "Turn on" when Android refuses a background start or consent is gone.

## 2 Battery guard (Free)
- State: `BatteryGuard.impacts(): List<AppImpact>` (attempts/hour, `Impact` Low/Medium/High, `quiet`).
- Behaviour: apps over 30 blocked attempts/min go quiet with growing back-off; their attempts are only sampled into the log (counts stay right). Setting `batteryGuard`.

## 3 New-app prompt (Free)
- Entry: `PackageWatcher`, registered while the VPN runs (Android forbids manifest PACKAGE_ADDED; installs while off are missed).
- Settings: `newAppPrompt`, `newAppDefault: NewAppAction` (Ask/Allow/Block/WifiOnly), `updateInternetAlert`.
- Notifications: `new_apps` id 10000+uid%10000 with Block / Allow / Wi-Fi only; update that adds INTERNET: id 20000+…

## 4 Temporary allow (Free)
- State: `TempAllow.state: StateFlow<TempAllowList>` (key -> expiry ms). Durations `TEMP_ALLOW_MINUTES` = 5/30/60.
- Actions: `TempAllow.allowApp(uid, min)`, `allowDomain(domain, min, uid?)`, `revoke(key)`. Beats every block rule.
- Notification action "Allow 30 min" on cap-reached alerts; `ActionReceiver.tempAllowDomain/tempAllowApp` give PendingIntents for any other notification.

## 5 Conditions
- `Policy.appConditions`, `Policy.setConditions(uid, AppConditions(blockScreenOff, foregroundOnly, blockRoaming))`.
  Screen-off and roaming per app: Free. Foreground-only: **Pro**, needs usage access: `ForegroundApps.hasAccess(ctx)`, `ForegroundApps.accessSettingsIntent(ctx)` (without access it never blocks).
- Global: settings `blockRoaming` (mobile data while roaming), `meteredAsMobile` (hotspot/metered Wi-Fi uses mobile-data rules). Free.
- Live context: `Policy.context` (screenOn, roaming, foreground, dataSubId, ssid).

## 6 Schedules (Pro)
- `Schedules.rules`, `Schedules.put(ScheduleRule(id, uid or ALL_APPS, windows, enabled, label))`, `remove(id)`.
- `TimeWindow(days, startMinute, endMinute)`: end <= start = overnight. Blocks while a window is active.

## 7 Data caps (Pro)
- `DataCaps.caps`, `putCap(DataCap(uid, CapNetwork, CapPeriod Day/Month, limitBytes, autoBlock))`, `removeCap(id)`.
- Usage: `DataCaps.usage: StateFlow<UsageCounters>` → `.used(uid, network, period, date)` (uid `ALL_APPS` = phone).
- Alerts: `DataCaps.alerts` (80% / 100%) → notification `caps` id 30000+uid%10000; auto-block until the period ends.
- Bytes are counted when a connection closes (firestack reports totals then).

## 8 Profiles (Pro)
- `Profiles.profiles`, `Profiles.active` (id or ""), `saveCurrent(ctx, name, ProfileKind)`, `activate(ctx, id)` (saves outgoing profile first), `setTriggers(id, ssids, windows, onRoaming)`, `remove(id)`.
- Auto-switch: setting `autoProfiles`; runs on network change and each minute. Priority roaming > Wi-Fi name > time.
- Wi-Fi name needs ACCESS_FINE_LOCATION (declared in core-engine) and location on: `Ssid.access(ctx)`; ask at use. While the app is in the background Android may hide the name (background location is NOT declared, on purpose).

## 9 "App not working?" helper (Free)
- `Helper.recentBlocked(uid, minutes = 10)`, `Helper.knownBreaks(pkg)`, `Helper.allow(uid, domain)`, `Helper.allowFor(uid, domain, min)`, `Helper.exclude(pkg)`.

## 10 Tracker companies + weekly digest (Free)
- `Trackers.lookup(domain)` (NetSentry's own GPL list, assets/trackers.tsv; DDG Tracker Radar and Disconnect are CC BY-NC-SA and Exodus has no data licence, so none are used). `summarizeTrackers(domains)`.
- Digest: `DigestJob` (core-data) weekly, setting `weeklyDigest`, notification `digest` id 4001. `History.weekSummary()` gives (blocked, trackers, companies).

## 11 Malware/phishing lists + alert (Free)
- Lists (category `ListCategory.Malware`): HaGeZi TIF medium (GPL-3.0), Block List Project malware/phishing/scam (Unlicense). URLhaus hostfile is gone (HTTP 410), so not used.
- `Blocklists.isMalware(domain)`; alert `alerts` id 2003, max one per app+domain per hour. Setting `malwareAlerts`.

## 12 IP/CIDR/port rules (Pro)
- `IpRules.rules`, `IpRules.add(uid or ALL_APPS, "10.0.0.0/8" | "2001:db8::/32" | single IP, "443" | "8000-8100" | null, Verdict)` (throws IllegalArgumentException on bad input), `remove(id)`.
- Precedence: boot shield > temporary allow > IP rule (per-app before global, longest prefix) > domain rules…

## 13 Bandwidth (Free live / Pro history)
- `Bandwidth.live: StateFlow<List<AppRate>>` (bytes/s over 10 s of closed connections, off in Lite mode), `Bandwidth.top(n)` since start.
- History: existing `History.apps(range)` / `History.traffic(range)` (kept by retention).

## 14 Log retention + system apps (Free)
- Setting `logRetentionDays` (`RETENTION_CHOICES` 1/7/30; default 30 = old behaviour); call `History.applyRetention()` after a change. Clear: `History.clear()`.
- Setting `includeSystemApps` is a flag for app lists (UI decides what to show; the engine already treats Android core UIDs specially).

## 15 Backup (Free export / Pro auto)
- `Backup.exportJson(ctx)`, `Backup.exportCompact(ctx)` (`NS1:` gzip+base64url, for QR; no settings), `Backup.import(ctx, text)` (JSON or code, replaces rules; IllegalArgumentException on bad input).
- Auto: settings `autoBackup`, `backupFolderUri` (SAF tree; UI takes the persistable permission). Daily from `WatchdogJob`; app copies in `Backup.localBackups(ctx)` (last 7). UIDs move between phones by package name.

## 16 Leak & DNS check (Free)
- `LeakProbe.run(ctx): List<LeakFinding>` (kind, severity, `FixHint`, uids). Kinds: ProtectionOff, PrivateDnsStrict, Ipv6NotRouted, AppsUsingDoh, BypassGuardOff, AlwaysOnOff, LockdownModeOff.
- Fix intents: `LeakProbe.privateDnsSettingsIntent()`, `Guard.alwaysOnSettingsIntent()`; bypass guard = existing `Dns` stopBypass setting.

## 17 PIN lock + category lists (Pro)
- `PinLock.state` (enabled, tampered, reason), `setPin(pin)` (4-12 digits), `verify(pin): PinResult` (lock-out after 5 wrong, 30 s doubling), `clear(pin)`, `acknowledgeTamper()`.
- With a PIN, the status-notification Stop and the QS tile open the app instead of stopping. Revoke while locked → tampered + `alerts` id 2002.
- Categories (`BlocklistSource.category`): Adult (HaGeZi NSFW), Gambling (HaGeZi), Social (HaGeZi), Gaming (Block List Project Fortnite only; no broad open gaming list with a usable licence found).

## 18 PCAP + hostnames (Pro)
- `Capture.start(ctx)` / `stop()` / `export(ctx, outputStream)` (headers only: IP+TCP/UDP/ICMP, no payload) / `discard(ctx)`, `Capture.active`.
- Uses firestack `setPcap` via reflection: if this firestack build lacks it, `start` returns false. Hostname per connection = `NetEvent.domain` (DNS/SNI as firestack sees it).

## 19 Simple/Expert mode (Free)
- Setting `expertMode`.

## 20 Store flavors
- `play` / `github` (dimension `store`), same applicationId `com.netsentryfirewall.app`. `BuildConfig.STORE`; library side `Store.isPlay`.
- Play: `Blocklists.catalog` drops every `ListCategory.Ads` list. Build: `bundlePlayRelease`, `assembleGithubRelease`.

## 21 Prepaid pack (Free; auto-block Pro)
- `DataCaps.pack`, `DataCaps.setPack(DataPack(dailyBytes, totalBytes, validityDays, price, currency, startEpochDay, autoBlockHeavy))`, `DataCaps.packStatus(): PackStatus?` (left today/total, days left, level).
- 80%/100% notification `caps` id 3999. At 95% with `autoBlockHeavy` the 3 heaviest mobile apps today are blocked on mobile (`DataCaps.heavyBlocked`).

## 22 Money saved (Free)
- `moneySaved(blockedRequests, pricePerGb(pack))`: estimate at 40 KB per blocked request (blocked calls transfer nothing, so this is an estimate; say so). Currency: `pack.currency` or the locale's.

## 23 Dual SIM (Pro)
- `Policy.simRules`, `Policy.setSimBlocked(subId, uid, blocked)`; current data SIM `Sims.activeDataSubId()` (no permission). SIM names need READ_PHONE_STATE (not declared): show "SIM 1/2" by subId.

## 24 Per-app speed limit (Pro, beta)
- `SpeedLimits.limits: StateFlow<Map<Int, SpeedLimit>>`, `SpeedLimits.set(uid, SpeedLimit(downKbps, upKbps))` (0 = that direction unlimited; null or both 0 removes; clamped 32..50 000 kbps). Presets `SpeedLimits.PRESETS_KBPS` (64 kbps .. 10 Mbps). Saved with the other feature state and in backup/export (`speedLimits`).
- Live: `SpeedMeter.live: StateFlow<Map<Int, LiveSpeed>>` (bytes/s down/up, once a second while the app has relayed connections; empty when the VPN is off).
- How (firestack has no per-flow rate control, and is not patched): the same per-app proxy path as Tor. `SpeedRelay` (core-engine) is a SOCKS5 relay (TCP CONNECT only) on 127.0.0.1, one random port per limited app, one NIO selector thread, token buckets shared by all of an app's connections, 16 KB buffers each way, max 256 connections. `SpeedLimiter` adds one firestack SOCKS5 proxy per app (id `S5Speed<uid>`, URL with a per-run secret login so no other app can use the port to leave through NetSentry, which is outside the VPN). `flow()` sends the app's TCP to it; its UDP (QUIC) is refused so it falls back to TCP, except port 53. Domain/IP/country rules, DNS and data counting stay as for any Direct app.
- Tor / Your VPN win: an app routed through Tor or Your VPN (also via "VPN for all apps") is not limited (`SpeedLimits.active()`); the UI says so. If the relay or its proxy can't start, the app goes out unlimited (fail open: it's not a privacy setting).
- Off on `ActivityManager.isLowRamDevice()` (engine ignores limits; UI hides the section).

## 25 Focus mode (one preset Free, custom Pro)
- `Policy.focus`, `Policy.startFocus(uids, minutes 25..120)` (`FOCUS_FREE_PRESET` = 25), `Policy.endFocus()`.
- Countdown notification `focus` id 5001 with "End now".

## 26 Panic tile (Free)
- `PanicTileService` ("Block all" Quick Settings tile), `Panic.toggle(ctx, extraAllowPackages)`, `Policy.panic`. Allowed: default dialer, SMS app, installed common messengers.

## 27 Privacy score (Free grade; details Pro)
- `privacyScore(PrivacyInputs(trackerDomains, trackerCompanies, backgroundShare, countries, trackersBlockedShare))` → `Grade` A-F, points, reason keys. Inputs from History (domains, screen-off bytes) + Geo for countries.

## 28 Purpose dictionary (Free)
- `Purposes.explain(domain): DomainPurpose(company, Purpose)`; own data only.

## 29 Block by country (Pro)
- `CountryRules.rules`, `CountryRules.set(uid or ALL_APPS, setOf("CN", …))`. App must wire once: `CountryRules.resolver = { ip -> Geo.lookup(ip)?.code }` (GeoIP lives in :feature-map).

## 30 First-minute report (Free)
- `FirstMinute.reports` (pkg, domains, blocked count); quiet notification `new_apps` id 40000+…; setting `firstMinuteReport`.

## 31 Data saver (Free)
- `DataSaver.enable(ctx, on, extraAllowPackages)`, `Policy.dataSaver`. Background = screen off, or not in front when usage access is granted. Allowed: calls, SMS, messengers, map apps + user picks (banking apps: user picks; Android has no category).

## 32 Lite mode (Free)
- Setting `liteMode`; `Features.liteSuggested(ctx)` (low-RAM device). Logging to history off, no live bandwidth; counters still work.

## Not possible without root
None of the above needs root.

## 33 Home-screen widget (Free)
- `:app` `ProtectionWidget` (classic AppWidgetProvider + RemoteViews; Glance is not a dependency). 2x1 and 2x2 (size map on Android 12+, min height below). State, `History.blockedToday()`, toggle.
- Toggle goes through the non-exported `WidgetToggleReceiver`; with VPN consent missing or a PIN set (when on) it opens the app instead. No polling: `ProtectionWidget.refresh(ctx)` on `Engine.running` changes and when the app leaves the screen, plus the system's 30-min update.

## 34 New-app "Allow 1 hour" (Free)
- New-app notification: two rule actions (the one already applied is left out) + "Allow 1 hour" = block rule + `TempAllow.allowApp(uid, 60)`, so the app is tried for an hour, then blocked.

## 35 Weekly privacy card (Free)
- feature-dashboard `PrivacyCardSheet`: blocked count, tracker calls stopped, top blocked companies, grade, data not spent (blocked × `AVG_BLOCKED_BYTES`); app names only with "Include app names"; never domains. PNG via graphics layer, shared through the `${applicationId}.reports` FileProvider + ACTION_SEND.
- Entry: Home quick controls "Weekly card"; opening the weekly digest calls `PrivacyCardRequest.open()`.

## 36 Theme schedule (Free)
- `ThemeMode.Scheduled` + `ThemeSchedule.hours(ctx)` / `set(ctx, DarkHours(start, end))` (core-design), `rememberScheduledDark()`. Settings > Appearance. "Dark at sunset" not built: sunset needs location.

## 37 Game mode (one game Free; several games + auto-end Pro `Feature.GameMulti`)
- `GameMode.state` (core-rules, checked in `Policy.blocks` after focus): only games + voice picks + dialer/SMS + Google Play services. `GameSession.start(ctx, games, voice, minutes?, mute, autoEnd)` / `end(ctx)` / `resume(ctx)` (core-engine).
- Ongoing notification channel `game` id 5002 with "End". `mute` holds back `new_apps` and `digest` posts. Auto-end: usage access, 2 min after the game leaves the screen (checked every 15 s); otherwise the timer.
