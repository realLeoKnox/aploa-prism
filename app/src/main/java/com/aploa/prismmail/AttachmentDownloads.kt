package com.aploa.prismmail

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The user chooses the destination. The server bytes go via a private temporary file, not a WebView or exposed URL. */
@Composable
internal fun AttachmentDownloads(api: Api, mailId: Long, attachments: List<MailAttachment>, onAuthExpired: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val prefs = remember(app) { Prefs(app) }
    val scope = rememberCoroutineScope()
    val d = LocalDecodeColors.current
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var selectedGeneration by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf<Uri?>(null) }
    var savedMime by remember { mutableStateOf("application/octet-stream") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val index = selected
        val generation = selectedGeneration
        val target = result.data?.data
        selected = null
        selectedGeneration = null
        if (result.resultCode == Activity.RESULT_OK && target != null && index != null && generation != null) {
            busy = true
            saved = null
            status = "正在下载附件…"
            scope.launch {
                var temp: File? = null
                var completed = false
                try {
                    check(generation == prefs.sessionGeneration && prefs.sessionCookie.isNotEmpty())
                    val file = File.createTempFile("aploa-attachment-", ".tmp", app.cacheDir)
                    temp = file
                    api.downloadAttachment(mailId, index, file)
                    withContext(Dispatchers.IO) {
                        check(generation == prefs.sessionGeneration)
                        val stream = app.contentResolver.openOutputStream(target, "w") ?: error("无法打开保存位置")
                        stream.use { output ->
                            file.inputStream().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    check(generation == prefs.sessionGeneration)
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    output.write(buffer, 0, count)
                                }
                            }
                        }
                    }
                    completed = true
                    saved = target
                    savedMime = attachments.firstOrNull { it.index == index }?.mimeType ?: "application/octet-stream"
                    status = "附件已保存"
                } catch (e: CancellationException) { throw e }
                catch (e: ApiException) {
                    status = when (e.code) {
                        404, 410 -> "附件不存在或后端无法提取原始邮件"
                        401 -> "会话已失效，请重新登录"
                        403 -> "当前账号没有权限下载该附件"
                        else -> "附件下载失败（HTTP ${e.code}）"
                    }
                    if (e.code == 401) onAuthExpired()
                } catch (_: Exception) {
                    status = "附件保存失败：网络、会话、响应或存储异常"
                } finally {
                    withContext(NonCancellable + Dispatchers.IO) {
                        temp?.delete()
                        // ACTION_CREATE_DOCUMENT creates a new document (does not overwrite).
                        // Remove the incomplete new document when supported by its provider.
                        if (!completed) runCatching { DocumentsContract.deleteDocument(app.contentResolver, target) }
                    }
                    busy = false
                }
            }
        }
    }
    if (attachments.isEmpty()) return
    Spacer(Modifier.height(8.dp))
    Text("附件", style = MaterialTheme.typography.bodySmall, color = d.textSecondary)
    for (attachment in attachments) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(attachment.name, color = d.textPrimary, style = MaterialTheme.typography.bodyMedium)
                if (attachment.size.isNotBlank()) Text(attachment.size, color = d.textMuted,
                    style = MaterialTheme.typography.bodySmall)
            }
            TextButton(enabled = !busy && selected == null, onClick = {
                selected = attachment.index
                selectedGeneration = prefs.sessionGeneration
                status = ""
                try {
                    picker.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = attachment.mimeType
                        putExtra(Intent.EXTRA_TITLE, saveAttachmentName(attachment.name))
                    })
                } catch (_: Exception) {
                    selected = null
                    selectedGeneration = null
                    status = "无法打开系统文件保存界面"
                }
            }) { Text("下载") }
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = d.accent)
    if (status.isNotBlank()) Text(status, color = d.textSecondary, style = MaterialTheme.typography.bodySmall)
    saved?.let { uri ->
        TextButton(onClick = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, savedMime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
            } catch (_: Exception) {
                status = "附件已保存，但没有可打开此格式的应用"
            }
        }) { Text("打开已保存附件") }
    }
}
