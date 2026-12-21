/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.dashboard

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.netsentry.app.data.AppTotals
import com.netsentry.app.data.BlockedDomain
import com.netsentry.app.data.History
import com.netsentry.app.data.Range
import com.netsentry.app.data.RangeStats
import com.netsentry.app.design.Grotesk
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.SwitchRow
import com.netsentry.app.design.formatBytes
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.design.tabular
import com.netsentry.app.rules.AVG_BLOCKED_BYTES
import com.netsentry.app.rules.Grade
import com.netsentry.app.rules.PrivacyInputs
import com.netsentry.app.rules.PrivacyScore
import com.netsentry.app.rules.TrackerSummary
import com.netsentry.app.rules.Trackers
import com.netsentry.app.rules.privacyScore
import com.netsentry.app.rules.summarizeTrackers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import com.netsentry.app.design.R as DesignR

/** Set by the app when the weekly digest is opened: Home then offers the shareable card. */
object PrivacyCardRequest {
    private val pending = MutableStateFlow(false)
    val requested: StateFlow<Boolean> = pending.asStateFlow()

    fun open() {
        pending.value = true
    }

    internal fun consume() {
        pending.value = false
    }
}

/** The last 7 days, scored the same way as the Home privacy grade. */
internal class WeekScore(
    val score: PrivacyScore,
    val trackers: TrackerSummary,
    val offShare: Double,
    val countries: Int,
    val stats: RangeStats,
    val blocked: List<BlockedDomain>,
)

@Composable
internal fun rememberWeekScore(vpnCountry: suspend (ip: String) -> String?): WeekScore? {
    val domains by remember { History.domains(Range.Week) }.collectAsState(null as List<String>?)
    val all by remember { History.stats(Range.Week) }.collectAsState(null as RangeStats?)
    val off by remember { History.apps(Range.Week, screenOffOnly = true, limit = WEEK_ROWS) }.collectAsState(emptyList())
    val blocked by remember { History.blockedDomains(Range.Week, limit = WEEK_ROWS) }.collectAsState(emptyList())
    val events by remember { History.connectionsSince(System.currentTimeMillis() - DateUtils.WEEK_IN_MILLIS, IP_LIMIT) }.collectAsState(emptyList())
    val countries by produceState(0, events) {
        value = events.asSequence()
            .map { it.target.substringBeforeLast(':').trim('[', ']') }
            .distinct()
            .toList()
            .mapNotNull { runCatching { vpnCountry(it) }.getOrNull() }
            .toSet().size
    }
    val d = domains ?: return null
    val stats = all ?: return null
    val t = remember(d) { summarizeTrackers(d) }
    val trackerBlocked = remember(blocked) { blocked.count { Trackers.lookup(it.domain) != null } }
    val total = (stats.connections + stats.blocked).coerceAtLeast(1)
    val offShare = off.sumOf { it.connections + it.blocked }.toDouble() / total
    val score = privacyScore(PrivacyInputs(t.trackers, t.companies, offShare, countries, trackerBlocked.toDouble() / t.trackers.coerceAtLeast(1)))
    return WeekScore(score, t, offShare, countries, stats, blocked)
}

/** What goes on the card: counts and company names only, app names when the user ticks the box. */
internal data class CardData(
    val blocked: Int,
    val trackersStopped: Int,
    val companies: List<Pair<String, Int>>,
    val grade: Grade,
    val points: Int,
    val savedBytes: Long,
)

internal fun cardData(w: WeekScore): CardData {
    val byCompany = HashMap<String, Int>()
    var stopped = 0
    w.blocked.forEach { b ->
        val company = Trackers.lookup(b.domain)?.company ?: return@forEach
        stopped += b.count
        byCompany.merge(company, b.count, Int::plus)
    }
    val top = byCompany.entries.sortedByDescending { it.value }.take(TOP_COMPANIES).map { it.key to it.value }
    return CardData(w.stats.blocked, stopped, top, w.score.grade, w.score.points, w.stats.blocked.toLong() * AVG_BLOCKED_BYTES)
}

/** The card, a "include app names" box and Share. The PNG is exactly what's on screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivacyCardSheet(week: WeekScore?, appLabel: (Int) -> String, onDismiss: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var withApps by rememberSaveable { mutableStateOf(false) }
    val apps by remember { History.apps(Range.Week, limit = WEEK_ROWS) }.collectAsState(emptyList())
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.background) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.xl).padding(bottom = Spacing.xl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            Text(stringResource(R.string.card_title), style = NetSentry.type.headline)
            if (week == null) {
                Text(stringResource(R.string.card_loading), style = NetSentry.type.body, color = c.muted)
                return@Column
            }
            val data = remember(week) { cardData(week) }
            val topApps = if (withApps) topBlockedApps(apps, appLabel) else emptyList()
            Box(
                Modifier.drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                },
            ) {
                WeekCard(data, topApps)
            }
            SwitchRow(
                stringResource(R.string.card_include_apps),
                withApps,
                { withApps = it },
                subtitle = stringResource(R.string.card_include_apps_body),
            )
            NetSentryButton(
                stringResource(R.string.card_share),
                {
                    haptics.confirm()
                    scope.launch {
                        runCatching { shareCard(context, layer.toImageBitmap().asAndroidBitmap()) }.onFailure {
                            Toast.makeText(context, R.string.card_share_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                Modifier.fillMaxWidth(),
                icon = DesignR.drawable.ph_export,
            )
        }
    }
}

private fun topBlockedApps(apps: List<AppTotals>, appLabel: (Int) -> String): List<Pair<String, Int>> =
    apps.filter { it.blocked > 0 }.sortedByDescending { it.blocked }.take(TOP_APPS).map { appLabel(it.uid) to it.blocked }

/** Always dark (navy + teal), so it looks the same wherever it's posted. */
@Composable
private fun WeekCard(d: CardData, apps: List<Pair<String, Int>>) {
    val nf = remember { NumberFormat.getIntegerInstance() }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(NAVY).padding(Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            HexMark(Modifier.size(32.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.card_brand), style = NetSentry.type.title.copy(fontFamily = Grotesk), color = PAPER)
                Text(stringResource(R.string.card_kicker).uppercase(), style = NetSentry.type.caption, color = MUTED)
            }
            GradeDisc(d.grade, d.points)
        }
        Column {
            Text(
                nf.format(d.blocked),
                style = NetSentry.type.display.copy(fontFamily = Grotesk, fontSize = 50.sp).tabular(),
                color = TEAL,
                maxLines = 1,
            )
            Text(pluralStringResource(R.plurals.card_blocked, d.blocked).uppercase(), style = NetSentry.type.caption, color = MUTED)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            CardStat(nf.format(d.trackersStopped), stringResource(R.string.card_trackers), Modifier.weight(1f))
            CardStat("≈ " + formatBytes(d.savedBytes), stringResource(R.string.card_saved), Modifier.weight(1f))
        }
        if (d.companies.isNotEmpty()) RankList(stringResource(R.string.card_companies), d.companies, TEAL)
        if (apps.isNotEmpty()) RankList(stringResource(R.string.card_apps), apps, CORAL)
        Box(Modifier.fillMaxWidth().height(1.dp).background(HAIRLINE))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.card_footer), style = NetSentry.type.label.copy(fontWeight = FontWeight.SemiBold), color = PAPER)
            Text(stringResource(R.string.card_play), style = NetSentry.type.caption, color = MUTED)
        }
    }
}

@Composable
private fun CardStat(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = NetSentry.type.headline.copy(fontFamily = Grotesk).tabular(), color = PAPER, maxLines = 1)
        Text(label.uppercase(), style = NetSentry.type.caption, color = MUTED, maxLines = 2)
    }
}

/** Name, count and a thin bar scaled to the first row. */
@Composable
private fun RankList(title: String, rows: List<Pair<String, Int>>, hue: Color) {
    val most = rows.maxOf { it.second }.coerceAtLeast(1)
    val nf = remember { NumberFormat.getIntegerInstance() }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(title.uppercase(), style = NetSentry.type.caption, color = MUTED)
        rows.forEach { (name, count) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), style = NetSentry.type.body, color = PAPER, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(nf.format(count), style = NetSentry.type.label.tabular(), color = MUTED)
                }
                Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(HAIRLINE)) {
                    Box(Modifier.fillMaxWidth(count.toFloat() / most).height(3.dp).clip(CircleShape).background(hue))
                }
            }
        }
    }
}

@Composable
private fun GradeDisc(grade: Grade, points: Int) {
    val fill = when (grade) {
        Grade.A, Grade.B -> TEAL
        Grade.C -> AMBER
        else -> CORAL
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
            Text(grade.name, style = NetSentry.type.headline.copy(fontFamily = Grotesk, fontWeight = FontWeight.SemiBold), color = NAVY)
        }
        Text(stringResource(R.string.card_points, points), style = NetSentry.type.caption.tabular(), color = MUTED)
    }
}

/** NetSentry's mark, drawn: teal hexagon with a navy beacon (same geometry as the launcher icon). */
@Composable
private fun HexMark(modifier: Modifier) {
    Canvas(modifier) {
        val s = size.minDimension / HEX_BOX
        fun p(x: Float, y: Float) = Offset((x - HEX_ORIGIN) * s, (y - HEX_ORIGIN) * s)
        val hex = Path().apply {
            val pts = listOf(54f to 29f, 75.65f to 41.5f, 75.65f to 66.5f, 54f to 79f, 32.35f to 66.5f, 32.35f to 41.5f)
            pts.forEachIndexed { i, (x, y) -> p(x, y).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
            close()
        }
        drawPath(hex, TEAL)
        drawCircle(NAVY, 4f * s, p(54f, 57f))
        val stroke = Stroke(4f * s, cap = StrokeCap.Round)
        val center = p(54f, 57f)
        // Two signal arcs centred on the beacon, 90 degrees wide, opening upwards.
        listOf(11f, 18f).forEach { r ->
            drawArc(NAVY, 225f, 90f, false, Offset(center.x - r * s, center.y - r * s), androidx.compose.ui.geometry.Size(2 * r * s, 2 * r * s), style = stroke)
        }
    }
}

private suspend fun shareCard(context: Context, bitmap: Bitmap) {
    val file = withContext(Dispatchers.IO) {
        File(context.cacheDir, "reports").apply { mkdirs() }.let { dir ->
            File(dir, "netsentry-week.png").also { f -> f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
    }
    // The reports FileProvider (declared by :feature-apps) shares only this cache folder.
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.reports", file)
    val text = context.getString(R.string.card_share_text, "https://play.google.com/store/apps/details?id=${context.packageName}")
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TEXT, text)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
}

private val NAVY = Color(0xFF0B0F14)
private val PAPER = Color(0xFFEEF2F5)
private val MUTED = Color(0xFF95A0AA)
private val HAIRLINE = Color(0xFF2A323B)
private val TEAL = Color(0xFF3FE0C5)
private val AMBER = Color(0xFFF2BC45)
private val CORAL = Color(0xFFFF6B4A)
private const val TOP_COMPANIES = 3
private const val TOP_APPS = 3
private const val WEEK_ROWS = 500
private const val IP_LIMIT = 300
private const val HEX_BOX = 52f
private const val HEX_ORIGIN = 28f
