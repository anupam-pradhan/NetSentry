package com.netsentry.app.engine

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.PowerManager
import android.os.Process
import android.util.Log
import com.celzero.firestack.backend.Backend
import com.celzero.firestack.backend.DNSOpts
import com.celzero.firestack.backend.DNSSummary
import com.celzero.firestack.backend.DomainOpts
import com.celzero.firestack.backend.ServerSummary
import com.celzero.firestack.backend.Tab
import com.celzero.firestack.intra.Bridge
import com.celzero.firestack.intra.FlowSummary
import com.celzero.firestack.intra.Intra
import com.celzero.firestack.intra.Mark
import com.celzero.firestack.intra.PreMark
import com.celzero.firestack.intra.Tunnel
import com.celzero.firestack.settings.Settings
import android.content.BroadcastReceiver
import android.content.IntentFilter
import com.netsentry.app.rules.AppRules
import com.netsentry.app.rules.BatteryGuard
import com.netsentry.app.rules.Blocklists
import com.netsentry.app.rules.DataCaps
import com.netsentry.app.rules.Features
import com.netsentry.app.rules.FirstMinute
import com.netsentry.app.rules.Helper
import com.netsentry.app.rules.PinLock
import com.netsentry.app.rules.Policy
import com.netsentry.app.rules.Profiles
import com.netsentry.app.rules.Shield
import com.netsentry.app.rules.SpeedLimits
import com.netsentry.app.rules.Dns
import com.netsentry.app.rules.Route
import com.netsentry.app.rules.Routing
import com.netsentry.app.rules.Rules
import com.netsentry.app.rules.WireGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicLong

/**
 * Local VpnService driving firestack. firestack owns the TUN fd, the TCP/IP stack and DNS;
 * this class answers its per-flow and per-query callbacks (the [Bridge]).
 * Integration modelled on Rethink's BraveVPNService/GoVpnAdapter (Apache-2.0), not copied.
 */
class NetSentryVpnService : VpnService(), Bridge {

    @Volatile private var tunnel: Tunnel? = null
    private var counter: Job? = null
    private var resets: Job? = null
    private var restarts: Job? = null
    private var tor: Job? = null
    private var detours: Job? = null
    private var speedJob: Job? = null
    private var features: Job? = null
    private var shieldJob: Job? = null
    private var packages: PackageWatcher? = null

    @Volatile private var roaming = false

    @Volatile private var metered = false

    @Volatile private var realCellular = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val on = intent.action == Intent.ACTION_SCREEN_ON
            Policy.setContext(Policy.context.copy(screenOn = on, foreground = if (on) Policy.context.foreground else null))
        }
    }

    @Volatile private var dnsTransport = Backend.Default

    @Volatile private var systemTransport = Backend.Default

    @Volatile private var dohActive = false

    // Detours for apps routed through Tor or the user's WireGuard: set up only while some app uses them.
    // A null proxy means it isn't up, and those apps fail closed. The DNS id is null if lookups can't go
    // through it: Tor apps' lookups are then refused, WireGuard apps' go to the normal resolver.
    @Volatile private var torProxy: String? = null

    @Volatile private var torDns: String? = null

    @Volatile private var wgProxy: String? = null

    @Volatile private var wgDns: String? = null

    @Volatile private var wgApplied: String? = null // the WireGuard config now in the tunnel

    // Per-app speed limit (beta): limited apps' TCP goes through a local throttling relay.
    private val speed = SpeedLimiter({ s -> protect(s) }, { cm })

    // IPv6 on the real network, as the tunnel was built and as last seen. A change rebuilds the tunnel.
    @Volatile private var tunnelHas6 = false

    @Volatile private var underlying6: Boolean? = null

    @Volatile private var cellular = false // per-app rules differ for Wi-Fi and mobile data
    private val ids = AtomicLong()
    private val mainHandler by lazy { Handler(mainLooper) }
    private val cm by lazy { getSystemService(ConnectivityManager::class.java) }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
            // Some devices report our own tunnel here; its DNS is us, so taking it would loop.
            if (cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return
            useSystemDns(lp)
            LeakProbe.underlyingIpv6 = hasIpv6(lp)
            // Moving between an IPv4-only and a dual-stack network: rebuild so v6 is routed (or dropped) to match.
            val has6 = hasIpv6(lp)
            underlying6 = has6
            if (tunnel != null && has6 != tunnelHas6) {
                Log.i(TAG, "ipv6 ${if (has6) "appeared" else "went away"}, restarting tunnel")
                mainHandler.post { reconnect() }
            }
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
            realCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            roaming = Build.VERSION.SDK_INT >= 28 && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
            updateNetContext()
            // Hotspot / metered Wi-Fi can count as mobile data (setting), so mobile-data rules apply there too.
            val nowCellular = realCellular || (metered && Features.value.meteredAsMobile)
            if (nowCellular != cellular) {
                cellular = nowCellular
                // Wi-Fi vs mobile rules flip with the network: re-check apps that have one.
                val ruled = AppRules.rules.value.keys.joinToString(",")
                if (ruled.isNotEmpty()) runCatching { tunnel?.closeConns(ruled) }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Rules.init(this) // always-on VPN can start us before any activity
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Guard.setWanted(this, false)
            shutdown()
            return START_NOT_STICKY
        }
        Guard.setWanted(this, true)
        if (tunnel == null) {
            // Boot shield: nothing goes out until the blocklists are loaded (or a timeout passes).
            if (Features.value.bootShield && (intent?.getBooleanExtra(EXTRA_SHIELD, false) == true || !Blocklists.ready.value)) holdShield()
            // Foreground first: if connect() fails we can still stop cleanly instead of
            // tripping ForegroundServiceDidNotStartInTimeException.
            goForeground()
            Engine.blocked.set(0) // a fresh start; rebuilds (DNS change, skipped apps) keep the count
            try {
                connect()
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) { // firestack throws plain Exception
                Log.e(TAG, "tunnel start failed", e)
                shutdown()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun holdShield() {
        Shield.hold()
        shieldJob?.cancel()
        shieldJob = CoroutineScope(Dispatchers.Default).launch {
            kotlinx.coroutines.withTimeoutOrNull(SHIELD_TIMEOUT_MS) { Blocklists.ready.first { it } }
            Shield.release()
        }
    }

    private fun updateNetContext() {
        val ctx = Policy.context
        Policy.setContext(ctx.copy(roaming = roaming, dataSubId = runCatching { Sims.activeDataSubId() }.getOrDefault(-1), ssid = if (realCellular) null else Ssid.current(this)))
    }

    private fun connect() {
        val lp = cm.getLinkProperties(cm.activeNetwork)
        // Only claim IPv6 when the real network has it; then route all global unicast v6 so none leaks.
        // On a rebuild the active network can briefly be our own VPN, so prefer what the callback last saw.
        cellular = cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        realCellular = cellular
        val has6 = underlying6 ?: hasIpv6(lp)
        tunnelHas6 = has6
        LeakProbe.tunnelIpv6 = has6
        LeakProbe.underlyingIpv6 = has6

        val builder = Builder()
            .setSession(getString(R.string.engine_session))
            .setMtu(MTU)
            .addAddress(GATEWAY4, 24)
            .addRoute("0.0.0.0", 0)
            .addDnsServer(DNS4)
            .addDisallowedApplication(packageName)
        // Apps the user chose to skip; one that has since been uninstalled is simply ignored.
        AppRules.excluded.value.forEach { runCatching { builder.addDisallowedApplication(it) } }
        if (has6) {
            builder.addAddress(GATEWAY6, 120)
                .addRoute("2000::", 3)
                .addRoute("64:ff9b::", 96)
                .addDnsServer(DNS6)
        }
        val pfd = builder.establish() ?: error("VPN consent missing")

        // firestack dups the fd and closes its copy on disconnect; we close ours right away (as Rethink
        // does). Handing over the original instead leaked it, so the VPN (key icon) outlived Stop.
        Settings.dupTunFd(true)
        tunnel = pfd.use {
            Intra.connect(
                it.fd.toLong(), MTU.toLong(), MTU.toLong(),
                if (has6) "$GATEWAY4/24,$GATEWAY6/120" else "$GATEWAY4/24",
                "$DNS4:53,[$DNS6]:53",
                Intra.newBuiltinDefaultDNS(),
                this,
            )
        }
        useSystemDns(lp)
        useEncryptedDns()
        cm.registerDefaultNetworkCallback(networkCallback)
        Engine.setRunning(true)
        resets = CoroutineScope(Dispatchers.Default).launch {
            Rules.resets.collect { uids ->
                runCatching { tunnel?.closeConns(uids) }.onFailure { Log.w(TAG, "closeConns($uids)", it) }
            }
        }
        restarts = CoroutineScope(Dispatchers.Default).launch {
            Rules.restarts.collect { mainHandler.post { reconnect() } }
        }
        detours = watchDetours()
        speedJob = watchSpeedLimits()
        // Tor takes a while to connect: add its proxy once it's up, drop it if it goes down.
        tor = CoroutineScope(Dispatchers.Default).launch {
            BuiltInTor.state.collect { useTor(it) }
        }
        counter = watchNotification()
        startFeatures()
    }

    /** Receivers, capture hook and the slow loop behind the new features (all stopped in [teardown]). */
    private fun startFeatures() {
        val t = tunnel ?: return
        Capture.attach(Capture.firestackSetter(t))
        Engine.logging = !Features.value.liteMode
        if (Build.VERSION.SDK_INT >= 29) Guard.setAlwaysOn(AlwaysOnState(true, isAlwaysOn, isLockdownEnabled))
        registerSystemReceiver(this, screenReceiver, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
        packages = PackageWatcher(this).also { it.register() }
        Policy.setContext(Policy.context.copy(screenOn = getSystemService(PowerManager::class.java).isInteractive))
        updateNetContext()
        features = CoroutineScope(Dispatchers.Default).launch {
            launch { DataCaps.alerts.collect { Notifier.cap(this@NetSentryVpnService, it) } }
            launch { Policy.focus.collect { if (it.active(System.currentTimeMillis())) Notifier.focus(this@NetSentryVpnService, it) else Notifier.cancelFocus(this@NetSentryVpnService) } }
            launch { Features.settings.collect { Engine.logging = !it.liteMode } }
            var ticks = 0L
            while (true) {
                delay(TICK_MS)
                ticks++
                featureTick(ticks)
            }
        }
    }

    private fun featureTick(ticks: Long) {
        val now = System.currentTimeMillis()
        val lite = Features.value.liteMode
        if (!lite) Bandwidth.tick(now)
        FirstMinute.finishDue(now).forEach { Notifier.firstMinute(this, it) }
        val ctx = Policy.context
        val needForeground = Policy.dataSaver.value.on || Policy.appConditions.value.values.any { it.foregroundOnly }
        if (needForeground && ctx.screenOn) Policy.setContext(ctx.copy(foreground = ForegroundApps.current(this, now)))
        if (ticks % FLUSH_TICKS == 0L) DataCaps.flush()
        if (ticks % MINUTE_TICKS == 0L) {
            updateNetContext()
            Profiles.autoSwitch(this, Policy.context, now)
            DataCaps.packStatus()?.let { Notifier.pack(this, it) }
        }
    }

    /**
     * The notification's blocked count: redrawn at most every 10s, and not at all while the screen is
     * off (nobody sees it then; each redraw costs System UI work). Lockdown on/off redraws at once.
     */
    private fun watchNotification() = CoroutineScope(Dispatchers.Default).launch {
        launch { AppRules.lockdown.drop(1).collect { redraw(Engine.blocked.get()) } }
        val power = getSystemService(PowerManager::class.java)
        var shown = 0
        while (true) {
            delay(NOTIFY_EVERY_MS)
            val now = Engine.blocked.get()
            if (now != shown && power.isInteractive) {
                shown = now
                redraw(now)
            }
        }
    }

    private fun goForeground() {
        val n = notification(0)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    /** Forward allowed queries to the underlying network's resolvers, like the phone would without us. */
    private fun useSystemDns(lp: LinkProperties?) {
        val t = tunnel ?: return
        val csv = lp?.dnsServers.orEmpty().mapNotNull { it.hostAddress }.joinToString(",")
        Log.i(TAG, "upstream dns: ${csv.ifEmpty { "none, using builtin default" }}")
        systemTransport = if (csv.isNotEmpty() && runCatching { Intra.setSystemDNS(t, csv) }.isSuccess) {
            Backend.System
        } else {
            Backend.Default
        }
        dnsTransport = if (dohActive) Backend.Preferred else systemTransport
    }

    /** If Settings picked an encrypted upstream, send allowed lookups there over DNS-over-HTTPS instead. */
    private fun useEncryptedDns() {
        val t = tunnel ?: return
        val config = Dns.config.value
        val url = config.dohUrl
        dohActive = url != null && runCatching {
            Intra.addDoHTransport(t, Backend.Preferred, url, config.upstream.bootstrap)
        }.onFailure { Log.w(TAG, "doh upstream $url", it) }.isSuccess
        dnsTransport = if (dohActive) Backend.Preferred else systemTransport
        Engine.setDnsEncrypted(dohActive)
        Log.i(TAG, "dns via ${if (dohActive) url else "phone"}")
    }

    /**
     * Route changes are applied to the running tunnel (no rebuild): set Tor/WireGuard up or down, then
     * close the changed apps' open connections so their next one takes the new route.
     */
    private fun watchDetours() = CoroutineScope(Dispatchers.Default).launch {
        var before: Triple<Map<Int, Route>, WireGuard?, Boolean>? = null
        combine(Routing.routes, Routing.wireGuard, Routing.vpnForAll) { r, w, all -> Triple(r, w, all) }.collect { now ->
            useDetours()
            val (routes, wg, all) = now
            val old = before
            before = now
            if (old == null) return@collect
            // "All apps" or a new server touches every app on the VPN; "" closes everyone's connections.
            if (old.third != all || (all && old.second != wg)) {
                runCatching { tunnel?.closeConns("") }
                return@collect
            }
            val changed = (old.first.keys + routes.keys).filter { old.first[it] != routes[it] }.toMutableSet()
            if (old.second != wg) changed += routes.filterValues { it == Route.Vpn }.keys
            if (changed.isNotEmpty()) runCatching { tunnel?.closeConns(changed.joinToString(",")) }
        }
    }

    /**
     * Speed limits follow the saved limits and routes (Tor / Your VPN apps aren't limited). Apps that
     * become or stop being limited have their connections closed so the next one takes the new path.
     * Off on low-RAM phones (the UI hides it there too).
     */
    private fun watchSpeedLimits() = CoroutineScope(Dispatchers.Default).launch {
        val lowRam = getSystemService(ActivityManager::class.java).isLowRamDevice
        var before: Set<Int>? = null
        combine(SpeedLimits.limits, Routing.routes, Routing.vpnForAll, Routing.wireGuard) { _, _, _, _ ->
            if (lowRam) emptyMap() else SpeedLimits.active()
        }.distinctUntilChanged().collect { active ->
            val t = tunnel ?: return@collect
            speed.apply(t, active)
            val old = before
            before = active.keys
            if (old == null) return@collect
            val changed = (old - active.keys) + (active.keys - old)
            if (changed.isNotEmpty()) runCatching { t.closeConns(changed.joinToString(",")) }
        }
    }

    /** Tor runs while some app uses it (its proxy follows [BuiltInTor.state]); WireGuard likewise. */
    private fun useDetours() {
        val t = tunnel ?: return
        if (Routing.uses(Route.Tor)) BuiltInTor.start(this) else BuiltInTor.stop()
        val wg = Routing.wireGuard.value?.takeIf { Routing.uses(Route.Vpn) }?.userspace
        if (wg == wgApplied) return
        wgProxy = null
        wgDns = null
        wgApplied = null
        runCatching { t.proxies.removeProxy(WG_ID) }
        if (wg == null) return
        addDetour(WG_ID, wg)?.let { (p, d) ->
            wgDns = d
            wgProxy = p
            wgApplied = wg
        }
    }

    private fun useTor(state: TorState) {
        if (state != TorState.On || tunnel == null) {
            torProxy = null
            torDns = null
            runCatching { tunnel?.proxies?.removeProxy(Backend.OrbotS5) }
            return
        }
        val t = tunnel ?: return
        // Any id works for a SOCKS5 proxy; firestack's Orbot one is reused, now pointing at our own Tor.
        val proxy = runCatching { t.proxies.addProxy(Backend.OrbotS5, "socks5://127.0.0.1:${BuiltInTor.SOCKS_PORT}") }
            .onFailure { Log.w(TAG, "tor proxy", it) }.getOrNull() ?: return
        // Names resolve at Tor's DNS port, through Tor. Without it, Tor apps' lookups are refused (never leaked).
        torDns = runCatching { Intra.addDNSProxy(t, TOR_DNS, "127.0.0.1:${BuiltInTor.DNS_PORT}") }.map { TOR_DNS }
            .onFailure { Log.w(TAG, "tor dns", it) }.getOrNull()
        torProxy = proxy.id()
        Log.i(TAG, "tor up, dns through tor: ${torDns != null}")
    }

    /** Adds a proxy and DNS through it; firestack registers that DNS under the proxy's id. */
    private fun addDetour(id: String, config: String): Pair<String, String?>? {
        val t = tunnel ?: return null
        val proxy = runCatching { t.proxies.addProxy(id, config) }.onFailure { Log.w(TAG, "proxy $id", it) }.getOrNull()
            ?: return null
        val dns = runCatching { Intra.addProxyDNS(t, proxy) }.map { proxy.id() }
            .onFailure { Log.w(TAG, "dns via $id", it) }.getOrNull()
        Log.i(TAG, "proxy $id up, dns through it: ${dns != null}")
        return proxy.id() to dns
    }

    /** Rebuild the tunnel in place, e.g. after the excluded-apps list changed. */
    private fun reconnect() {
        if (tunnel == null) return
        teardown()
        try {
            connect()
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) { // firestack throws plain Exception
            Log.e(TAG, "tunnel restart failed", e)
            shutdown()
        }
    }

    private fun teardown() {
        listOfNotNull(counter, resets, restarts, tor, detours, speedJob, features, shieldJob).forEach { it.cancel() }
        speedJob = null
        speed.stop(tunnel)
        features = null
        shieldJob = null
        Shield.release()
        runCatching { unregisterReceiver(screenReceiver) }
        packages?.unregister()
        packages = null
        Capture.detach()
        DataCaps.flush()
        counter = null
        resets = null
        restarts = null
        tor = null
        detours = null
        torProxy = null
        torDns = null
        wgProxy = null
        wgDns = null
        wgApplied = null
        runCatching { cm.unregisterNetworkCallback(networkCallback) }
        tunnel?.disconnect()
        tunnel = null
    }

    private fun shutdown() {
        teardown()
        BuiltInTor.stop()
        Engine.setRunning(false)
        Engine.setDnsEncrypted(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() { // another VPN took over, or the user revoked consent
        PinLock.markTampered("revoked")
        if (PinLock.state.value.tampered) Notifier.tampered(this) else Notifier.stopped(this)
        Guard.setWanted(this, false)
        shutdown()
    }

    override fun onDestroy() {
        if (tunnel != null) shutdown()
        super.onDestroy()
    }

    private fun redraw(blocked: Int) = getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(blocked))

    private fun notification(blocked: Int): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.engine_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        // With a PIN set, Stop opens the app (which asks for the PIN) instead of stopping straight away.
        val stop = if (PinLock.state.value.enabled && open != null) {
            open
        } else {
            PendingIntent.getService(this, 0, Intent(this, javaClass).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        }
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_shield_check)
            .setContentTitle(getString(if (AppRules.lockdown.value) R.string.engine_notif_lockdown else R.string.engine_notif_title))
            .setContentText(
                if (blocked == 0) getString(R.string.engine_notif_text)
                else resources.getQuantityString(R.plurals.engine_notif_blocked, blocked, blocked),
            )
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, getString(R.string.engine_notif_stop), stop).build())
            .build()
    }

    // ---- firestack callbacks: run on Go threads, keep them short and never block ----

    override fun protect(who: String, fd: Long) {
        protect(fd.toInt())
    }

    // ponytail: protect only; Rethink also binds to a specific underlying network (multi-network routing).
    override fun bind4(who: String, addrport: String, fd: Long) {
        protect(fd.toInt())
    }

    override fun bind6(who: String, addrport: String, fd: Long) {
        protect(fd.toInt())
    }

    /** Called when firestack doesn't know the owner UID. Below Q it reads /proc/net itself. */
    override fun preflow(protocol: Int, uid: Int, src: String, dst: String): PreMark {
        val owner = if (uid >= 0 || Build.VERSION.SDK_INT < 29) {
            uid
        } else {
            runCatching { cm.getConnectionOwnerUid(protocol, socketAddress(src), socketAddress(dst)) }
                .getOrDefault(UNKNOWN_UID)
        }
        return PreMark().apply {
            this.uid = owner.toString()
            isUidSelf = owner == Process.myUid()
        }
    }

    override fun flow(
        protocol: Int,
        uid: Int,
        src: String,
        dst: String,
        origdsts: String,
        domains: String,
        probableDomains: String,
        blocklists: String,
        dstIsAlg: Boolean,
    ): Mark {
        val cid = ids.incrementAndGet().toString()
        val toOurDns = host(dst) == DNS4 || host(dst) == DNS6
        val names = (domains.split(',') + probableDomains.split(',')).map(::normalize).filter { it.isNotEmpty() }
        // An app talking to its own encrypted resolver would skip every rule below, so that's refused too.
        val bypass = !toOurDns && uid != Process.myUid() && Dns.config.value.stopBypass &&
            Dns.isBypass(names, host(dst), port(dst))
        if (bypass) LeakProbe.dohAttempt(uid)
        val route = if (toOurDns) Route.Direct else Routing.route(uid)
        // Domain rules plus IP/CIDR/port and country rules (Pro) for this connection.
        val ruled = !toOurDns && Rules.blocksConnection(uid, names, cellular, host(dst), port(dst))
        // Tor carries TCP only, so a Tor app's UDP (QUIC, mostly) is refused; it retries over TCP.
        // Speed-limited app (beta): TCP goes through the throttling relay; UDP (QUIC, mostly) is refused so
        // the app falls back to TCP, except plain DNS. Its domain/IP rules above still apply as usual.
        val limiter = if (!toOurDns && route == Route.Direct) speed.proxies[uid] else null
        val slowed = limiter != null && protocol == UDP && port(dst) != DNS_PORT
        val blocked = !toOurDns && (bypass || ruled || slowed || (route == Route.Tor && protocol == UDP))
        if (!toOurDns) {
            val now = System.currentTimeMillis()
            val domain = names.firstOrNull()
            FirstMinute.onEvent(uid, domain ?: host(dst), blocked, now)
            if (blocked) {
                Helper.onBlocked(uid, domain, now)
                // Battery guard: a noisy app's refused attempts are only sampled into the log.
                val quiet = BatteryGuard.onBlocked(uid, now)
                if (!quiet || ids.get() % QUIET_SAMPLE == 0L) {
                    Engine.record(NetEvent(cid, now, uid, protocolName(protocol), domain, dst, true))
                } else {
                    Engine.blocked.incrementAndGet()
                }
            } else {
                Bandwidth.opened(cid, uid)
                Engine.record(NetEvent(cid, now, uid, protocolName(protocol), domain, dst, false))
            }
        }
        return Mark().apply {
            pidcsv = route(toOurDns, blocked, route, limiter.takeIf { protocol == TCP })
            this.cid = cid
            this.uid = uid.toString()
        }
    }

    /**
     * Base = handled inside the tunnel (our fake DNS), Exit = dial out directly, Block = refuse, or a
     * proxy id. Fail closed: with Tor or WireGuard chosen but not up, the app gets nothing. [limiter] is a
     * speed-limited app's relay proxy (TCP only); without one the app goes out directly.
     */
    private fun route(toOurDns: Boolean, blocked: Boolean, route: Route, limiter: String?): String = when {
        toOurDns -> Backend.Base
        blocked -> Backend.Block
        route == Route.Tor -> torProxy ?: Backend.Block
        route == Route.Vpn -> wgProxy ?: Backend.Block
        limiter != null -> limiter
        else -> Backend.Exit
    }

    override fun inflow(protocol: Int, uid: Int, src: String, dst: String): Mark = Mark().apply {
        pidcsv = Backend.Exit
        cid = ids.incrementAndGet().toString()
        this.uid = uid.toString()
    }

    override fun flowing(m: Mark?) = Unit

    override fun postflow(s: FlowSummary?) {
        if (s == null) return
        Bandwidth.closed(s.id, s.tx + s.rx)?.let { owner -> DataCaps.record(owner, cellular, s.tx + s.rx) }
        // rtt is in ms; a non-empty msg means the connection ended with an error.
        Engine.closed(Closed(s.id, up = s.tx, down = s.rx, rttMs = s.rtt.toInt().takeIf { it > 0 }, failed = s.msg.isNotBlank()))
    }

    override fun onQuery(who: String, uid: String, domain: String, qtyp: Long): DNSOpts = DNSOpts().apply {
        this.uid = uid
        ipcsv = ""
        // BlockAll answers 0.0.0.0 / ::, which apps give up on at once (checked on device), unlike NXDOMAIN.
        tidcsv = if (queryBlocked(uid, normalize(domain))) Backend.BlockAll else resolverFor(uid)
    }

    /**
     * Detour down: refuse. WireGuard up but DNS through it failed: the normal resolver, so the app still works.
     * Tor never falls back: a Tor app's lookups leaking to the normal resolver would defeat the point.
     */
    private fun resolverFor(uid: String): String = when (Routing.route(uid.toIntOrNull() ?: UNKNOWN_UID)) {
        Route.Direct -> dnsTransport
        Route.Tor -> torDns ?: Backend.BlockAll
        Route.Vpn -> wgDns ?: if (wgProxy != null) dnsTransport else Backend.BlockAll
    }

    /** Rules, plus looking up a public encrypted-DNS host (the first step of going around NetSentry). */
    private fun queryBlocked(uid: String, name: String): Boolean {
        val id = uid.toIntOrNull() ?: UNKNOWN_UID
        if (Rules.blocks(id, listOf(name), cellular)) return true
        return id != Process.myUid() && Dns.config.value.stopBypass && Dns.isResolverHost(name)
    }

    override fun onResponse(s: DNSSummary?) {
        val name = normalize(s?.qName ?: return)
        if (name.isEmpty()) return
        val uid = s.uid.toIntOrNull() ?: UNKNOWN_UID
        val now = System.currentTimeMillis()
        val blocked = queryBlocked(s.uid, name)
        FirstMinute.onEvent(uid, name, blocked, now)
        if (blocked) {
            Helper.onBlocked(uid, name, now)
            if (Features.value.malwareAlerts && Blocklists.isMalware(name)) Notifier.malware(this, uid, name)
            if (BatteryGuard.onBlocked(uid, now) && ids.get() % QUIET_SAMPLE != 0L) {
                Engine.blocked.incrementAndGet()
                return
            }
        }
        Engine.record(
            NetEvent(
                id = "d" + ids.incrementAndGet(),
                time = now,
                uid = uid,
                kind = "dns",
                domain = name,
                target = s.rData.ifEmpty { "no answer" },
                blocked = blocked,
                latencyMs = (s.latency * MS_PER_S).toInt().takeIf { it > 0 },
                failed = s.rData.isEmpty(),
            ),
        )
    }

    override fun onPrequery(who: String, uid: String, domain: String, qtyp: Long): DomainOpts? = null

    override fun onUpstreamAnswer(who: String, smm: DNSSummary?, forPref: DNSOpts?, unmodifiedipcsv: String) = forPref

    override fun svcRoute(sid: String, pid: String, network: String, sipport: String, dipport: String) = Tab()

    override fun onSvcComplete(p0: ServerSummary?) = Unit
    override fun onDNSAdded(id: String) = Unit
    override fun onDNSRemoved(id: String) = Unit
    override fun onDNSStopped() = Unit
    override fun onProxiesStopped() = Unit
    override fun onProxyAdded(id: String, handle: String) = Unit
    override fun onProxyRemoved(id: String, handle: String) = Unit
    override fun onProxyStopped(id: String, handle: String) = Unit
    override fun onProxyUpdated(id: String, handle: String) = Unit

    companion object {
        /** [shield] = block everything until the rules are loaded (boot start). */
        fun start(context: Context, shield: Boolean = false) {
            context.startForegroundService(Intent(context, NetSentryVpnService::class.java).putExtra(EXTRA_SHIELD, shield))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, NetSentryVpnService::class.java).setAction(ACTION_STOP))
        }

        private const val TAG = "NetSentryVpn"
        private const val ACTION_STOP = "com.netsentry.app.engine.STOP"
        private const val EXTRA_SHIELD = "shield"
        private const val SHIELD_TIMEOUT_MS = 20_000L
        private const val TICK_MS = 2_000L
        private const val FLUSH_TICKS = 15L // 30 s
        private const val MINUTE_TICKS = 30L
        private const val QUIET_SAMPLE = 20L
        private const val CHANNEL = "status"
        private const val NOTIFICATION_ID = 1
        private const val MTU = 1500
        private const val MS_PER_S = 1000
        private const val NOTIFY_EVERY_MS = 10_000L
        private const val UNKNOWN_UID = -1
        private const val UDP = 17
        private const val TCP = 6
        private const val DNS_PORT = 53
        private const val TOR_DNS = "TorDns"
        private val WG_ID = Backend.WG + "0" // firestack treats ids starting "wg" as WireGuard

        // Private ranges, same shape as Rethink's defaults: .1 is us, .3 is the fake DNS server.
        private const val GATEWAY4 = "10.111.222.1"
        private const val DNS4 = "10.111.222.3"
        private const val GATEWAY6 = "fd66:f83a:c650::1"
        private const val DNS6 = "fd66:f83a:c650::3"

        private fun normalize(name: String) = name.trim().trimEnd('.').lowercase()

        private fun host(ipPort: String) = ipPort.substringBeforeLast(':').trim('[', ']')

        private fun port(ipPort: String) = ipPort.substringAfterLast(':').toIntOrNull() ?: 0

        private fun hasIpv6(lp: LinkProperties?) =
            lp?.routes.orEmpty().any { it.isDefaultRoute && it.destination.address is Inet6Address }

        private fun socketAddress(ipPort: String) =
            InetSocketAddress(InetAddress.getByName(host(ipPort)), ipPort.substringAfterLast(':').toInt())

        private fun protocolName(p: Int) = when (p) {
            6 -> "tcp"
            17 -> "udp"
            else -> "ip$p"
        }
    }
}
