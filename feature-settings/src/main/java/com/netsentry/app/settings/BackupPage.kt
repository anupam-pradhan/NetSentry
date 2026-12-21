/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.settings

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NavRow
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.ProSwitchRow
import com.netsentry.app.rules.Backup
import com.netsentry.app.rules.Features
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.netsentry.app.design.R as DesignR

/**
 * Backup and restore: rules to a file or a QR code (free), back from a file, a QR scan or one of the
 * last daily copies; daily automatic backup, optionally into a folder you pick (Pro).
 */
@Composable
internal fun BackupPage(onBack: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val f by Features.settings.collectAsState()
    var pendingImport by remember { mutableStateOf<String?>(null) }
    var showQr by rememberSaveable { mutableStateOf(false) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    val say: (Int) -> Unit = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }

    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(Backup.exportJson(context).toByteArray()) } != null }.getOrDefault(false)
            }
            say(if (ok) R.string.backup_saved else R.string.backup_failed)
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { readText(context, uri) }
            if (text == null) say(R.string.backup_unreadable) else pendingImport = text
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        Features.update { it.copy(backupFolderUri = uri.toString()) }
    }
    val copies by produceState(emptyList<File>(), refresh) { value = withContext(Dispatchers.IO) { Backup.localBackups(context) } }

    SubPage(stringResource(R.string.backup_title), onBack, subtitle = stringResource(R.string.backup_body)) {
        Group(stringResource(R.string.backup_save)) {
            NavRow(stringResource(R.string.backup_to_file), { exportFile.launch("netsentry-rules.json") }, icon = DesignR.drawable.ph_export)
            HorizontalDivider(color = c.outline)
            NavRow(stringResource(R.string.backup_to_qr), { showQr = true }, subtitle = stringResource(R.string.backup_to_qr_body), icon = DesignR.drawable.ph_scan)
        }
        Group(stringResource(R.string.backup_restore), note = stringResource(R.string.backup_restore_note)) {
            NavRow(stringResource(R.string.backup_from_file), { importFile.launch(arrayOf("application/json", "text/plain", "*/*")) }, icon = DesignR.drawable.ph_export)
            HorizontalDivider(color = c.outline)
            NavRow(stringResource(R.string.backup_from_qr), { scanning = true }, icon = DesignR.drawable.ph_scan)
            val time = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
            copies.forEach { file ->
                HorizontalDivider(color = c.outline)
                NavRow(stringResource(R.string.backup_copy, time.format(Date(file.lastModified()))), {
                    scope.launch {
                        val text = withContext(Dispatchers.IO) { runCatching { file.readText() }.getOrNull() }
                        if (text == null) say(R.string.backup_unreadable) else pendingImport = text
                    }
                }, icon = DesignR.drawable.ph_calendar_blank)
            }
        }
        Group(stringResource(R.string.backup_auto)) {
            ProSwitchRow(
                Feature.AutoBackup,
                stringResource(R.string.backup_auto),
                f.autoBackup,
                { on -> Features.update { it.copy(autoBackup = on) }; refresh++ },
                subtitle = stringResource(R.string.backup_auto_body),
            )
            if (f.autoBackup) {
                NavRow(
                    stringResource(R.string.backup_folder),
                    { pickFolder.launch(null) },
                    subtitle = f.backupFolderUri?.let { Uri.parse(it).lastPathSegment } ?: stringResource(R.string.backup_folder_none),
                )
            }
        }
    }

    pendingImport?.let { text ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(stringResource(R.string.backup_confirm_title), style = NetSentry.type.title) },
            text = { Text(stringResource(R.string.backup_confirm_body), style = NetSentry.type.body) },
            confirmButton = {
                NetSentryButton(stringResource(R.string.backup_confirm), {
                    pendingImport = null
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { runCatching { Backup.import(context, text) }.isSuccess }
                        if (ok) haptics.confirm() else haptics.reject()
                        say(if (ok) R.string.backup_restored else R.string.backup_bad)
                    }
                }, kind = ButtonKind.Destructive)
            },
            dismissButton = { NetSentryButton(stringResource(R.string.settings_cancel), { pendingImport = null }, kind = ButtonKind.Text) },
            containerColor = c.surface,
        )
    }
    if (showQr) QrDialog { showQr = false }
    if (scanning) {
        QrScanDialog(onResult = {
            scanning = false
            pendingImport = it
        }, onDismiss = { scanning = false })
    }
}

/** The rules as a QR code (no settings, compressed) for another phone to scan. */
@Composable
private fun QrDialog(onDismiss: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val qr by produceState<Result<ImageBitmap>?>(null) {
        value = withContext(Dispatchers.Default) { runCatching { qrBitmap(Backup.exportCompact(context)) } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_to_qr), style = NetSentry.type.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                val r = qr
                when {
                    r == null -> Text(stringResource(R.string.backup_qr_making), style = NetSentry.type.body, color = c.muted)
                    r.isSuccess -> {
                        Image(
                            r.getOrThrow(),
                            stringResource(R.string.backup_qr_desc),
                            Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White).padding(Spacing.s),
                        )
                        Text(stringResource(R.string.backup_qr_hint), style = NetSentry.type.label, color = c.muted)
                    }
                    else -> Text(stringResource(R.string.backup_qr_too_big), style = NetSentry.type.body, color = c.muted)
                }
            }
        },
        confirmButton = { NetSentryButton(stringResource(R.string.backup_done), onDismiss, kind = ButtonKind.Text) },
        containerColor = c.surface,
    )
}

private fun qrBitmap(text: String): ImageBitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, QR_PX, QR_PX, mapOf(EncodeHintType.MARGIN to 1))
    val pixels = IntArray(QR_PX * QR_PX) { i -> if (matrix.get(i % QR_PX, i / QR_PX)) BLACK else WHITE }
    return Bitmap.createBitmap(pixels, QR_PX, QR_PX, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private fun readText(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { it.readBytes().takeIf { b -> b.size <= MAX_BYTES }?.decodeToString() }
}.getOrNull()

private const val QR_PX = 720
private const val BLACK = 0xFF000000.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()
private const val MAX_BYTES = 5_000_000
