/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.SearchField
import com.netsentry.app.design.SegmentedControl
import com.netsentry.app.design.Spacing
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.ProSwitchRow
import com.netsentry.app.rules.DataCaps
import com.netsentry.app.rules.DataPack
import java.time.LocalDate
import java.util.Currency
import java.util.Locale

/**
 * Set up (or change, or remove) a prepaid mobile data pack: per-day and/or total allowance, how
 * many days it lasts, and optionally what it cost (for "money saved"). It starts today.
 */
@Composable
fun PackDialog(onDone: () -> Unit) {
    val c = NetSentry.colors
    val current = remember { DataCaps.pack.value }
    var gb by remember { mutableStateOf(true) }
    var daily by remember { mutableStateOf(current?.dailyBytes?.let { trim(it / GB_BYTES) }.orEmpty()) }
    var total by remember { mutableStateOf(current?.totalBytes?.let { trim(it / GB_BYTES) }.orEmpty()) }
    var days by remember { mutableStateOf((current?.validityDays ?: DEFAULT_DAYS).toString()) }
    var price by remember { mutableStateOf(current?.price?.takeIf { it > 0 }?.let(::trim).orEmpty()) }
    var autoBlock by remember { mutableStateOf(current?.autoBlockHeavy ?: false) }
    val unit = if (gb) GB_BYTES else MB_BYTES
    val dailyBytes = daily.toDoubleOrNull()?.takeIf { it > 0 }?.let { (it * unit).toLong() }
    val totalBytes = total.toDoubleOrNull()?.takeIf { it > 0 }?.let { (it * unit).toLong() }
    val validity = days.toIntOrNull()?.takeIf { it in 1..MAX_DAYS }
    val valid = validity != null && (dailyBytes != null || totalBytes != null)
    val currency = remember { current?.currency?.ifBlank { null } ?: runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrDefault("") }
    fun number(s: String) = s.filter { it.isDigit() || it == '.' }.take(MAX_CHARS)
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.pack_title), style = NetSentry.type.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(stringResource(R.string.pack_body), style = NetSentry.type.label, color = c.muted)
                SegmentedControl(listOf("MB", "GB"), if (gb) 1 else 0, { gb = it == 1 })
                Label(R.string.pack_daily)
                SearchField(daily, { daily = number(it) }, stringResource(R.string.pack_optional))
                Label(R.string.pack_total)
                SearchField(total, { total = number(it) }, stringResource(R.string.pack_optional))
                Label(R.string.pack_days)
                SearchField(days, { days = it.filter(Char::isDigit).take(3) }, "28")
                Label(R.string.pack_price)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    SearchField(price, { price = number(it) }, stringResource(R.string.pack_optional), Modifier.weight(1f))
                    Text(currency, style = NetSentry.type.body, color = c.muted)
                }
                ProSwitchRow(
                    Feature.PackAutoBlock,
                    stringResource(R.string.pack_auto),
                    autoBlock,
                    { autoBlock = it },
                    subtitle = stringResource(R.string.pack_auto_body),
                )
                if (!valid) Text(stringResource(R.string.pack_need), style = NetSentry.type.label, color = c.muted)
            }
        },
        confirmButton = {
            NetSentryButton(stringResource(R.string.rules_save), {
                if (validity != null) {
                    DataCaps.setPack(
                        DataPack(
                            dailyBytes = dailyBytes,
                            totalBytes = totalBytes,
                            validityDays = validity,
                            price = price.toDoubleOrNull() ?: 0.0,
                            currency = currency,
                            startEpochDay = current?.startEpochDay ?: LocalDate.now().toEpochDay(),
                            autoBlockHeavy = autoBlock,
                        ),
                    )
                }
                onDone()
            }, enabled = valid)
        },
        dismissButton = {
            if (current != null) {
                NetSentryButton(stringResource(R.string.pack_remove), {
                    DataCaps.setPack(null)
                    onDone()
                }, kind = ButtonKind.Text)
            } else {
                NetSentryButton(stringResource(R.string.rules_cancel), onDone, kind = ButtonKind.Text)
            }
        },
        containerColor = c.surface,
    )
}

/** Start a new pack period today (after a recharge), keeping its sizes. */
fun restartPack() {
    DataCaps.pack.value?.let { DataCaps.setPack(it.copy(startEpochDay = LocalDate.now().toEpochDay())) }
}

@Composable
private fun Label(res: Int) = Text(stringResource(res), style = NetSentry.type.label, color = NetSentry.colors.muted)

private fun trim(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else "%.2f".format(Locale.ROOT, v).trimEnd('0').trimEnd('.')

private fun trim(v: Long): String = trim(v.toDouble())

private const val GB_BYTES = 1_073_741_824.0
private const val MB_BYTES = 1_048_576.0
private const val DEFAULT_DAYS = 28
private const val MAX_DAYS = 365
private const val MAX_CHARS = 8
