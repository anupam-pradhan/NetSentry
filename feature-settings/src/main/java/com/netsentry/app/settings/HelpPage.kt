/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.netsentry.app.data.CrashLog
import com.netsentry.app.design.Motion
import com.netsentry.app.design.NavRow
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.SearchField
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.SwitchRow
import com.netsentry.app.design.pressClick
import com.netsentry.app.premium.Growth
import com.netsentry.app.premium.Pro
import com.netsentry.app.rules.Store
import java.util.Locale
import com.netsentry.app.design.R as DesignR

/** One FAQ entry: question and answer string ids. */
private class Faq(val q: Int, val a: Int)

private val FAQ = listOf(
    Faq(R.string.faq_q_vpn, R.string.faq_a_vpn),
    Faq(R.string.faq_q_other_vpn, R.string.faq_a_other_vpn),
    Faq(R.string.faq_q_battery, R.string.faq_a_battery),
    Faq(R.string.faq_q_stops, R.string.faq_a_stops),
    Faq(R.string.faq_q_breaks, R.string.faq_a_breaks),
    Faq(R.string.faq_q_pdns, R.string.faq_a_pdns),
    Faq(R.string.faq_q_nothing_blocked, R.string.faq_a_nothing_blocked),
    Faq(R.string.faq_q_data, R.string.faq_a_data),
    Faq(R.string.faq_q_tls, R.string.faq_a_tls),
    Faq(R.string.faq_q_pro, R.string.faq_a_pro),
    Faq(R.string.faq_q_ads, R.string.faq_a_ads),
    Faq(R.string.faq_q_restore, R.string.faq_a_restore),
    Faq(R.string.faq_q_cancel, R.string.faq_a_cancel),
    Faq(R.string.faq_q_export, R.string.faq_a_export),
    Faq(R.string.faq_q_location, R.string.faq_a_location),
    Faq(R.string.faq_q_usage, R.string.faq_a_usage),
    Faq(R.string.faq_q_notifications, R.string.faq_a_notifications),
    Faq(R.string.faq_q_delete, R.string.faq_a_delete),
)

/**
 * Help and support: a searchable FAQ, then ask / request / report by email (with the app and phone
 * details prefilled, never logs unless the user adds the crash report), rate and share, and links.
 */
@Composable
fun HelpPage(onBack: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var attachCrash by rememberSaveable { mutableStateOf(false) }
    val crash = remember { CrashLog.report(context) }
    val faqs = FAQ.map { stringResource(it.q) to stringResource(it.a) }
    val shown = if (query.isBlank()) faqs else faqs.filter { (q, a) -> q.contains(query.trim(), true) || a.contains(query.trim(), true) }

    SubPage(stringResource(R.string.help_title), onBack, subtitle = stringResource(R.string.help_body)) {
        Group(stringResource(R.string.help_faq)) {
            SearchField(query, { query = it }, stringResource(R.string.help_search))
            if (shown.isEmpty()) Text(stringResource(R.string.help_no_match), style = NetSentry.type.body, color = c.muted)
            shown.forEachIndexed { i, (q, a) ->
                if (i > 0) HorizontalDivider(color = c.outline)
                FaqRow(q, a)
            }
        }
        Group(stringResource(R.string.help_contact), note = stringResource(R.string.help_contact_note)) {
            NavRow(stringResource(R.string.help_ask), { email(context, Topic.Question, attachCrash, crash) }, icon = DesignR.drawable.ph_bell_simple_light)
            HorizontalDivider(color = c.outline)
            NavRow(stringResource(R.string.help_feature), { email(context, Topic.Feature, attachCrash, crash) }, icon = DesignR.drawable.ph_plus)
            HorizontalDivider(color = c.outline)
            NavRow(stringResource(R.string.help_problem), { email(context, Topic.Problem, attachCrash, crash) }, icon = DesignR.drawable.ph_wrench, hue = c.warning)
            if (crash != null) {
                HorizontalDivider(color = c.outline)
                SwitchRow(stringResource(R.string.help_attach_crash), attachCrash, { attachCrash = it }, subtitle = stringResource(R.string.help_attach_crash_body))
            }
        }
        Group(stringResource(R.string.help_like)) {
            NavRow(stringResource(R.string.help_rate), { Growth.rateNow(context) }, icon = DesignR.drawable.ph_check)
            HorizontalDivider(color = c.outline)
            NavRow(stringResource(R.string.help_share), {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, context.getString(R.string.help_share_text, PLAY_URL))
                runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }, icon = DesignR.drawable.ph_export)
        }
        Group(stringResource(R.string.help_links)) {
            NavRow(stringResource(R.string.settings_privacy), { open(context, PRIVACY) }, icon = DesignR.drawable.ph_eye_slash_light)
            HorizontalDivider(color = c.outline)
            NavRow(stringResource(R.string.settings_terms), { open(context, TERMS) }, icon = DesignR.drawable.ph_shield_check_light)
            HorizontalDivider(color = c.outline)
            NavRow(stringResource(R.string.help_delete_data), { open(context, DELETE) }, icon = DesignR.drawable.ph_prohibit)
            HorizontalDivider(color = c.outline)
            NavRow(stringResource(R.string.settings_source), { open(context, SOURCE) }, icon = DesignR.drawable.ph_export)
            HorizontalDivider(color = c.outline)
            NavRow(stringResource(R.string.help_web), { open(context, SUPPORT) }, icon = DesignR.drawable.ph_globe_hemisphere_west)
            HorizontalDivider(color = c.outline)
            // The licences of everything NetSentry is built on, including the project it grew from.
            Credits()
        }
    }
}

@Composable
private fun FaqRow(q: String, a: String) {
    val c = NetSentry.colors
    var open by rememberSaveable(q) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 90f else 0f, Motion.emphasized(Motion.MEDIUM), label = "faq")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val state = stringResource(if (open) R.string.help_expanded else R.string.help_collapsed)
    Column(Modifier.fillMaxWidth().animateContentSize(Motion.emphasized(Motion.LONG)), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).pressClick(haptic = null) { open = !open }.semantics { stateDescription = state },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(q, Modifier.weight(1f), style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold))
            Icon(
                painterResource(DesignR.drawable.ph_caret_right),
                null,
                Modifier.size(16.dp).graphicsLayer { rotationZ = if (rtl) -turn else turn },
                tint = c.muted,
            )
        }
        if (open) Text(a, style = NetSentry.type.body, color = c.muted)
    }
}

private enum class Topic(val subject: Int) { Question(R.string.help_subject_question), Feature(R.string.help_subject_feature), Problem(R.string.help_subject_problem) }

/** Opens the mail app with subject and a template; without one, copies the address and opens the web page. */
private fun email(context: Context, topic: Topic, attachCrash: Boolean, crash: String?) {
    val state = if (Pro.ready) Pro.store.value else null
    val plan = when {
        state == null -> "-"
        state.pro -> "Pro"
        state.adRegion -> "Free (ads)"
        else -> "Free"
    }
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    val details = context.getString(
        R.string.help_mail_details,
        version,
        if (Store.isPlay) "play" else "github",
        Build.VERSION.RELEASE,
        Build.VERSION.SDK_INT,
        "${Build.MANUFACTURER} ${Build.MODEL}",
        plan,
        Locale.getDefault().toLanguageTag(),
    )
    val body = buildString {
        append(context.getString(R.string.help_mail_body))
        append("\n\n")
        append(details)
        if (attachCrash && crash != null) append("\n\n").append(crash.take(MAX_CRASH))
    }
    val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
        .putExtra(Intent.EXTRA_SUBJECT, context.getString(topic.subject))
        .putExtra(Intent.EXTRA_TEXT, body)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    Growth.hush() // no review ask right after a question or a problem report
    val sent = runCatching { context.startActivity(mail) }.isSuccess
    if (!sent) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(SUPPORT_EMAIL, SUPPORT_EMAIL))
        Toast.makeText(context, context.getString(R.string.help_no_mail, SUPPORT_EMAIL), Toast.LENGTH_LONG).show()
        open(context, SUPPORT)
    }
}

private fun open(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private const val SUPPORT_EMAIL = "quickmediasolution.app@gmail.com"
private const val SUPPORT = "https://quickmediasolution.pages.dev/support"
private const val PRIVACY = "https://quickmediasolution.pages.dev/products/netsentry/privacy"
private const val TERMS = "https://quickmediasolution.pages.dev/products/netsentry/terms"
private const val DELETE = "https://quickmediasolution.pages.dev/products/netsentry/delete-data"
private const val SOURCE = "https://github.com/anupam-pradhan/NetSentry"
private const val PLAY_URL = "https://play.google.com/store/apps/details?id=com.netsentryfirewall.app"
private const val MAX_CRASH = 6000
