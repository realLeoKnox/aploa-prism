package com.aploa.prismmail

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Persistent settings: server base URL, username, session cookie, FCM token. */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.getSharedPreferences("prism", Context.MODE_PRIVATE)
    var server: String
        // 构建期注入了内嵌地址时始终使用内嵌地址（用户不可见、不可改）；
        // 仅在未注入（开源空包）时才读取/保存用户手填的地址。
        get() = if (DEFAULT_SERVER.isNotBlank()) DEFAULT_SERVER
                else sp.getString("server", "")?.trim()?.trimEnd('/') ?: ""
        set(v) = sp.edit().putString("server", v.trim().trimEnd('/')).apply()
    var username: String
        get() = sp.getString("username", "") ?: ""
        set(v) = sp.edit().putString("username", v).apply()
    /** Raw value of the `prism_session` cookie (HttpOnly on the web; we store it ourselves). */
    var sessionCookie: String
        get() = sp.getString("prism_session", "") ?: ""
        set(v) = sp.edit().putString("prism_session", v).apply()
    var fcmToken: String
        get() = sp.getString("fcm_token", "") ?: ""
        set(v) = sp.edit().putString("fcm_token", v).apply()
    private val cache = context.getSharedPreferences("mail_cache_v1", Context.MODE_PRIVATE)
    internal var pushRegistrationStatus: String
        get() = sp.getString("push_registration_status", "未知") ?: "未知"
        set(value) { sp.edit().putString("push_registration_status", value).apply() }
    internal var lastPushReceivedAt: Long
        get() = sp.getLong("last_push_received_at", 0L)
        set(value) { sp.edit().putLong("last_push_received_at", value).apply() }
    internal var lastListSyncAt: Long
        get() = sp.getLong("last_list_sync_at", 0L)
        set(value) { sp.edit().putLong("last_list_sync_at", value).apply() }
    internal var lastListSyncStatus: String
        get() = sp.getString("last_list_sync_status", "未知") ?: "未知"
        set(value) { sp.edit().putString("last_list_sync_status", value).apply() }
    internal fun acceptCookie(generation: String, value: String) = synchronized(cacheLock) {
        if (generation == sessionGeneration && value.isNotEmpty()) sessionCookie = value
    }
    internal val sessionGeneration: String
        get() = sp.getString("session_generation", "legacy") ?: "legacy"
    fun clearSession() = synchronized(cacheLock) {
        sp.edit().remove("prism_session")
            .putString("session_generation", UUID.randomUUID().toString())
            .remove("push_registration_status").remove("last_push_received_at")
            .remove("last_list_sync_at").remove("last_list_sync_status").apply()
        cache.edit().clear().apply()
    }

    // Scoped encrypted cache. A failed/oversized entry is a cache miss, never a login failure.
    private fun cacheKey(key: String): String = MessageDigest.getInstance("SHA-256")
        .digest(listOf(server, username, sessionGeneration, key).joinToString("\u0000").toByteArray())
        .joinToString("") { "%02x".format(it) }
    private fun cacheSecret(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("aploa_mail_cache_v1", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("aploa_mail_cache_v1",
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    internal fun readCache(key: String): JSONObject? = synchronized(cacheLock) {
        if (sessionCookie.isEmpty()) return@synchronized null
        runCatching {
            val k = cacheKey(key)
            val encrypted = cache.getString(k, null) ?: return@runCatching null
            val raw = Base64.decode(encrypted, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, cacheSecret(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
            cipher.updateAAD(k.toByteArray())
            JSONObject(String(cipher.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8))
        }.getOrNull()
    }
    internal fun writeCache(key: String, generation: String, data: JSONObject) = synchronized(cacheLock) {
        if (sessionCookie.isEmpty() || generation != sessionGeneration) return@synchronized
        runCatching {
            val k = cacheKey(key)
            val bytes = JSONObject().put("time", System.currentTimeMillis()).put("data", data)
                .toString().toByteArray(Charsets.UTF_8)
            if (bytes.size > 512 * 1024) return@runCatching
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, cacheSecret())
            cipher.updateAAD(k.toByteArray())
            val encrypted = Base64.encodeToString(cipher.iv + cipher.doFinal(bytes), Base64.NO_WRAP)
            val editor = cache.edit()
            // Bound disk use; prefer most recently written summaries/details.
            val entries = cache.all.filterKeys { it.startsWith("time:") && it != "time:$k" }
            entries.entries.sortedBy { it.value as? Long ?: 0L }
                .take((entries.size - 19).coerceAtLeast(0)).forEach {
                    editor.remove(it.key).remove(it.key.removePrefix("time:"))
                }
            editor.putString(k, encrypted).putLong("time:$k", System.currentTimeMillis()).apply()
        }
    }
    internal fun invalidateCache(key: String, generation: String) = synchronized(cacheLock) {
        if (generation != sessionGeneration) return@synchronized
        val k = cacheKey(key)
        cache.edit().remove(k).remove("time:$k").apply()
    }
    /** Missing flag on installs upgraded from older versions must not replay onboarding. */
    private val upgradedInstall: Boolean = runCatching {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.lastUpdateTime > info.firstInstallTime
    }.getOrDefault(false)
    var onboardingDone: Boolean
        get() = sp.getBoolean("onboarding_done",
            upgradedInstall || sp.contains("username") || sp.contains("prism_session"))
        set(v) = sp.edit().putBoolean("onboarding_done", v).apply()
    /** 外观模式：system / light / dark。 */
    var appearanceKey: String
        get() = sp.getString("appearance_mode", "system") ?: "system"
        set(v) = sp.edit().putString("appearance_mode", v).apply()
    /** 视觉风格：decode / classic。 */
    var visualStyleKey: String
        get() = sp.getString("visual_style", "decode") ?: "decode"
        set(v) = sp.edit().putString("visual_style", v).apply()
    /** Decode 解码动效开关（默认开启）。 */
    var decodeFx: Boolean
        get() = sp.getBoolean("decode_fx", true)
        set(v) = sp.edit().putBoolean("decode_fx", v).apply()
    companion object {
        private val cacheLock = Any()
        /** 构建期注入（PRISM_SERVER / -PprismServer / local.properties 的 prismServer），默认空串由用户手填。 */
        val DEFAULT_SERVER: String = BuildConfig.DEFAULT_SERVER
    }
}

/** 0.3.1 起可持久化的主题设置（即时生效）：外观模式 / 视觉风格 / 解码动效开关。 */
data class AppSettings(
    val appearance: AppearanceMode = AppearanceMode.SYSTEM,
    val visualStyle: VisualStyle = VisualStyle.DECODE,
    val decodeFx: Boolean = true,
) {
    fun save(prefs: Prefs) {
        prefs.appearanceKey = appearance.key
        prefs.visualStyleKey = visualStyle.key
        prefs.decodeFx = decodeFx
    }

    companion object {
        fun load(prefs: Prefs) = AppSettings(
            appearance = AppearanceMode.fromKey(prefs.appearanceKey),
            visualStyle = VisualStyle.fromKey(prefs.visualStyleKey),
            decodeFx = prefs.decodeFx,
        )
    }
}

data class MailItem(
    val id: Long, val mailboxId: Long, val mailboxAddress: String, val folder: String,
    val sender: String, val recipient: String, val recipientAddress: String,
    val recipientDomain: String, val subject: String, val preview: String,
    val isRead: Boolean, val isStarred: Boolean, val hasAttachments: Boolean,
    val createdAt: String,
)

data class CachedPage(val total: Int, val items: List<MailItem>, val time: Long)

internal data class MailDetail(
    val item: MailItem, val bodyHtml: String, val bodyText: String,
    val attachments: List<MailAttachment>,
)

data class RecipientNode(val address: String, val count: Int, val unread: Int)
data class DomainNode(
    val domain: String, val count: Int, val unread: Int,
    val recipients: List<RecipientNode>,
)

data class Mailbox(val id: Long, val address: String)

/** 接口路径集中处，改路径只改这里，不要在 UI 层写死。 */
object ApiPaths {
    const val BULK_READ = "/api/mails/bulk-read"
    const val BULK_DELETE = "/api/mails/bulk-delete"
    /** 单封操作：PATCH /api/mails/{id}（is_read/is_starred/folder）、DELETE /api/mails/{id}。 */
    const val MAILS = "/api/mails"
}

/**
 * 批量操作范围，与列表当前视图一致：文件夹 + 搜索词 + 收件域/收件地址筛选。
 * 后端定版 payload：folder/search/recipient_domain/recipient_address/
 * unread_only/mailbox_id/dry_run（本客户端只发前四项 + dry_run）。
 */
data class BulkScope(
    val folder: String,
    val search: String = "",
    val recipientDomain: String? = null,
    val recipientAddress: String? = null,
)

/** dry_run 预览结果：matchedCount 为影响封数，permanent 标明删除语义。 */
internal fun shouldApplyLoad(
    resultGeneration: Long, currentGeneration: Long, resultScope: BulkScope, currentScope: BulkScope,
): Boolean = resultGeneration == currentGeneration && resultScope == currentScope

data class BulkPreview(val matchedCount: Int, val permanent: Boolean)

class ApiException(val code: Int, message: String) : Exception(message)

/**
 * REST client for prism-mail, matching backend/main.py + auth_portal.py:
 *  - POST /api/auth/login {username,password,remember} -> Set-Cookie: prism_session
 *  - GET  /api/mails?folder&limit&offset&search&recipient_domain&recipient_address&mailbox_id
 *  - GET  /api/recipient-domains -> {total, domains:[{domain,count,unread_count,recipients:[...]}]}
 *  - GET  /api/mails/{id} (mark_read honoured only with X-Requested-With: prismmail)
 *  - POST /api/mails {mailbox_id, recipient, subject, body_text, body_html}
 *  - PATCH /api/mails/{id} {is_read|is_starred|folder}（左滑已读/星标/撤销删除）
 *  - DELETE /api/mails/{id}（移入已删除，已在已删除则彻底删除）
 *  - POST /api/mails/bulk-read|bulk-delete {folder,search,recipient_domain,
 *    recipient_address,dry_run} -> {matched_count,permanent,...}（路径见 ApiPaths）
 *  - GET  /api/mailboxes/grouped -> {groups:[{mailboxes:[{id,address}]}]}
 *  - POST /api/devices/register {token, platform}  (not yet in backend; 404 tolerated)
 */
class Api(
    private val prefs: Prefs,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun base(): String {
        val s = prefs.server.trim().trimEnd('/')
        require(s.toHttpUrlOrNull() != null) { "服务器地址无效：$s" }
        return s
    }

    private fun request(path: String): Request.Builder {
        val b = Request.Builder().url(base() + path).tag(String::class.java, prefs.sessionGeneration)
            .header("X-Requested-With", "prismmail") // CSRF-safe header backend checks
            .header("Accept", "application/json")
        if (prefs.sessionCookie.isNotEmpty()) {
            b.header("Cookie", "prism_session=${prefs.sessionCookie}")
        }
        return b
    }

    private suspend fun exec(req: Request, acceptCookie: Boolean = true): Pair<Int, String> = withContext(Dispatchers.IO) {
        val generation = req.tag(String::class.java) ?: ""
        client.newCall(req).execute().use { resp ->
            // Capture/refresh session cookie on any response.
            for (h in resp.headers("Set-Cookie")) {
                val first = h.substringBefore(';').trim()
                if (first.startsWith("prism_session=")) {
                    val v = first.removePrefix("prism_session=")
                    if (acceptCookie) prefs.acceptCookie(generation, v)
                }
            }
            resp.code to (resp.body?.string() ?: "")
        }
    }

    private fun ensureOk(code: Int, body: String): JSONObject {
        if (code !in 200..299) {
            val detail = try {
                JSONObject(body).optString("detail").ifEmpty { body.take(200) }
            } catch (_: Exception) { body.take(200) }
            throw ApiException(code, "HTTP $code：$detail")
        }
        return if (body.isBlank()) JSONObject() else JSONObject(body)
    }

    suspend fun login(server: String, username: String, password: String) {
        prefs.clearSession()
        prefs.server = server
        prefs.username = username
        val payload = JSONObject()
            .put("username", username).put("password", password).put("remember", true)
        val (code, body) = exec(
            request("/api/auth/login").post(payload.toString().toRequestBody(jsonType)).build()
        )
        ensureOk(code, body)
        check(prefs.sessionCookie.isNotEmpty()) { "登录成功但未收到 prism_session cookie" }
    }

    suspend fun me(): JSONObject {
        val (code, body) = exec(request("/api/auth/me").get().build())
        return ensureOk(code, body)
    }

    suspend fun logout() {
        val req = runCatching { request("/api/auth/logout").post("{}".toRequestBody(jsonType)).build() }.getOrNull()
        prefs.clearSession()
        try { if (req != null) exec(req, acceptCookie = false) } catch (_: Exception) { /* local logout regardless */ }
    }

    /** Best-effort FCM token registration. Backend endpoint may not exist yet (404 ignored). */
    suspend fun registerDevice(token: String): Boolean {
        if (token.isEmpty() || prefs.sessionCookie.isEmpty()) return false
        val generation = prefs.sessionGeneration
        val status = try {
            val payload = JSONObject().put("token", token).put("platform", "android")
            val (code, _) = exec(
                request("/api/devices/register").post(payload.toString().toRequestBody(jsonType)).build()
            )
            if (code in 200..299) "已注册" else "注册未成功 (HTTP $code)"
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { "注册失败（连接或配置）" }
        if (generation == prefs.sessionGeneration && prefs.sessionCookie.isNotEmpty()) {
            prefs.pushRegistrationStatus = status
        }
        return status == "已注册"
    }

    suspend fun recipientDomains(): List<DomainNode> {
        val (code, body) = exec(request("/api/recipient-domains").get().build())
        val arr = ensureOk(code, body).optJSONArray("domains") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val d = arr.getJSONObject(i)
            val recips = d.optJSONArray("recipients") ?: JSONArray()
            DomainNode(
                domain = d.optString("domain"), count = d.optInt("count"),
                unread = d.optInt("unread_count"),
                recipients = (0 until recips.length()).map { j ->
                    val r = recips.getJSONObject(j)
                    RecipientNode(r.optString("address"), r.optInt("count"), r.optInt("unread_count"))
                },
            )
        }
    }

    private fun pageKey(folder: String, search: String, domain: String?, address: String?) =
        JSONArray(listOf("page", folder, search.trim(), domain.orEmpty(), address.orEmpty())).toString()

    private fun parsePage(obj: JSONObject): Pair<Int, List<MailItem>> {
        val items = obj.optJSONArray("items") ?: JSONArray()
        return obj.optInt("total") to (0 until items.length()).map { parseItem(items.getJSONObject(it)) }
    }
    suspend fun cachedMails(folder: String, search: String, domain: String?, address: String?): CachedPage? =
        withContext(Dispatchers.IO) {
            runCatching {
                prefs.readCache(pageKey(folder, search, domain, address))?.let { cached ->
                    val (total, items) = parsePage(cached.getJSONObject("data"))
                    CachedPage(total, items, cached.optLong("time"))
                }
            }.getOrNull()
        }
    internal suspend fun cachedDetail(id: Long): MailDetail? = withContext(Dispatchers.IO) {
        runCatching {
            prefs.readCache("detail:$id")?.optJSONObject("data")?.let { parseDetail(it) }
                ?.takeIf { it.item.id == id }
        }.getOrNull()
    }

    suspend fun mails(
        folder: String, limit: Int, offset: Int, search: String,
        recipientDomain: String?, recipientAddress: String?, mailboxId: Long?,
    ): Pair<Int, List<MailItem>> {
        val url = (base() + "/api/mails").toHttpUrlOrNull()!!.newBuilder()
            .addQueryParameter("folder", folder)
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("offset", offset.toString())
        if (search.isNotBlank()) url.addQueryParameter("search", search.trim())
        if (!recipientDomain.isNullOrBlank()) url.addQueryParameter("recipient_domain", recipientDomain)
        if (!recipientAddress.isNullOrBlank()) url.addQueryParameter("recipient_address", recipientAddress)
        if (mailboxId != null) url.addQueryParameter("mailbox_id", mailboxId.toString())
        val generation = prefs.sessionGeneration
        val req = request("/api/mails").url(url.build()).get().build()
        val (code, body) = exec(req)
        val obj = ensureOk(code, body)
        if (offset == 0 && mailboxId == null) withContext(Dispatchers.IO) {
            val rows = obj.optJSONArray("items") ?: JSONArray()
            val summaries = JSONArray()
            for (i in 0 until minOf(30, rows.length())) {
                val row = rows.getJSONObject(i)
                // Store only summary fields, even if the server starts returning bodies.
                val summary = JSONObject()
                listOf("id","mailbox_id","mailbox_address","folder","sender","recipient",
                    "recipient_address","recipient_domain","subject","preview","is_read",
                    "is_starred","has_attachments","created_at").forEach { key ->
                    if (row.has(key)) summary.put(key, row.opt(key))
                }
                summaries.put(summary)
            }
            prefs.writeCache(pageKey(folder, search, recipientDomain, recipientAddress),
                generation, JSONObject().put("total", obj.optInt("total")).put("items", summaries))
        }
        return parsePage(obj)
    }

    internal suspend fun mailDetail(id: Long): MailDetail {
        val generation = prefs.sessionGeneration
        val (code, body) = exec(request("/api/mails/$id").get().build())
        if (code == 404 || code == 410) withContext(Dispatchers.IO) { prefs.invalidateCache("detail:$id", generation) }
        val o = ensureOk(code, body)
        val parsed = parseDetail(o)
        check(parsed.item.id == id) { "邮件标识不匹配" }
        withContext(Dispatchers.IO) { prefs.writeCache("detail:$id", generation, o) }
        return parsed
    }
    private fun parseDetail(o: JSONObject): MailDetail {
        val attachments = parseAttachments(o.optJSONArray("attachments"))
        return MailDetail(
            item = parseItem(o), bodyHtml = o.optString("body_html"),
            bodyText = o.optString("body_text"), attachments = attachments,
        )
    }

    /** Stream authenticated binary bytes into a temporary private file; never follow redirects. */
    internal suspend fun downloadAttachment(id: Long, index: Int, file: File): Unit = withContext(Dispatchers.IO) {
        require(id > 0 && index >= 0)
        val generation = prefs.sessionGeneration
        check(prefs.sessionCookie.isNotEmpty()) { "No active session" }
        val req = request("${ApiPaths.MAILS}/$id/attachments/$index")
            .header("Accept", "*/*").get().build()
        val downloadClient = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
        try {
            downloadClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) throw ApiException(response.code, "Attachment HTTP ${response.code}")
                // A login or error page returned as HTTP 200 must not become a misleading file.
                check(response.header("Content-Disposition") != null) { "Unexpected attachment response" }
                val body = response.body ?: error("Missing attachment body")
                val limit = (file.parentFile?.usableSpace ?: 0L) - 16L * 1024 * 1024
                check(limit > 0 && (body.contentLength() < 0 || body.contentLength() <= limit)) { "Insufficient storage" }
                check(generation == prefs.sessionGeneration) { "Session changed" }
                body.byteStream().use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var count = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            check(generation == prefs.sessionGeneration) { "Session changed" }
                            val n = input.read(buffer)
                            if (n < 0) break
                            count += n
                            check(count <= limit) { "Insufficient storage" }
                            output.write(buffer, 0, n)
                        }
                        check(body.contentLength() < 0 || count == body.contentLength()) { "Incomplete attachment" }
                    }
                }
                check(generation == prefs.sessionGeneration) { "Session changed" }
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    suspend fun mailboxes(): List<Mailbox> {
        val (code, body) = exec(request("/api/mailboxes/grouped").get().build())
        val root = ensureOk(code, body)
        val found = LinkedHashMap<Long, Mailbox>()
        fun walk(v: Any?) {
            when (v) {
                is JSONObject -> {
                    val id = v.optLong("id", -1)
                    val addr = v.optString("address")
                    // Mailbox objects carry prefix/domain_name; recipient nodes don't.
                    if (id > 0 && addr.contains("@") &&
                        (v.has("prefix") || v.has("domain_name") || v.has("domain_id"))
                    ) found[id] = Mailbox(id, addr)
                    val keys = v.keys(); while (keys.hasNext()) walk(v.opt(keys.next()))
                }
                is JSONArray -> for (i in 0 until v.length()) walk(v.opt(i))
            }
        }
        walk(root)
        return found.values.sortedBy { it.address }
    }

    suspend fun send(mailboxId: Long, recipient: String, subject: String, text: String) {
        val payload = JSONObject()
            .put("mailbox_id", mailboxId).put("recipient", recipient.trim())
            .put("subject", subject).put("body_text", text).put("body_html", "")
        val (code, body) = exec(
            request("/api/mails").post(payload.toString().toRequestBody(jsonType)).build()
        )
        ensureOk(code, body)
    }

    // ---------- 单封操作（左滑：已读 / 星标 / 删除 / 撤销删除） ----------

    private suspend fun patchMail(id: Long, payload: JSONObject) {
        val (code, body) = exec(
            request("${ApiPaths.MAILS}/$id")
                .patch(payload.toString().toRequestBody(jsonType)).build()
        )
        ensureOk(code, body)
    }

    suspend fun setRead(id: Long, read: Boolean) =
        patchMail(id, JSONObject().put("is_read", read))

    suspend fun setStarred(id: Long, starred: Boolean) =
        patchMail(id, JSONObject().put("is_starred", starred))

    /** 撤销删除：把已移入已删除的邮件移回原文件夹。 */
    suspend fun restoreMail(id: Long, folder: String) =
        patchMail(id, JSONObject().put("folder", folder))

    /** 删除：移入已删除；已在已删除中则后端彻底删除（不可撤销）。 */
    suspend fun deleteMail(id: Long) {
        val (code, body) = exec(request("${ApiPaths.MAILS}/$id").delete().build())
        ensureOk(code, body)
    }

    // ---------- 批量操作（一键已读 / 一键删除） ----------

    private fun bulkPayload(scope: BulkScope, dryRun: Boolean): JSONObject {
        val p = JSONObject().put("folder", scope.folder)
        if (scope.search.isNotBlank()) p.put("search", scope.search.trim())
        if (!scope.recipientDomain.isNullOrBlank()) {
            p.put("recipient_domain", scope.recipientDomain)
        }
        if (!scope.recipientAddress.isNullOrBlank()) {
            p.put("recipient_address", scope.recipientAddress)
        }
        if (dryRun) p.put("dry_run", true)
        return p
    }

    private suspend fun bulk(path: String, scope: BulkScope, dryRun: Boolean): JSONObject {
        val (code, body) = exec(
            request(path)
                .post(bulkPayload(scope, dryRun).toString().toRequestBody(jsonType)).build()
        )
        return ensureOk(code, body)
    }

    /**
     * 预览计数：同参数加 dry_run:true，响应 matched_count 即影响封数
     * （bulk-read 为范围内未读数，bulk-delete 为范围内总封数），
     * permanent 标明删除是移入已删除还是永久删除。无副作用。
     */
    suspend fun bulkPreview(read: Boolean, scope: BulkScope): BulkPreview {
        val o = bulk(if (read) ApiPaths.BULK_READ else ApiPaths.BULK_DELETE, scope, true)
        return BulkPreview(
            matchedCount = bulkCount(o, "matched_count"),
            permanent = o.optBoolean("permanent", scope.folder == "trash"),
        )
    }

    /** 一键已读（去掉 dry_run 执行），返回实际标为已读的封数。 */
    suspend fun bulkRead(scope: BulkScope): Int =
        bulkCount(bulk(ApiPaths.BULK_READ, scope, false), "updated_count")

    /** 一键删除（去掉 dry_run 执行），返回删除封数。 */
    suspend fun bulkDelete(scope: BulkScope): Int =
        bulkCount(bulk(ApiPaths.BULK_DELETE, scope, false), "deleted_count")

    private fun bulkCount(o: JSONObject, primary: String): Int =
        when {
            o.has(primary) -> o.optInt(primary)
            o.has("matched_count") -> o.optInt("matched_count")
            o.has("count") -> o.optInt("count")
            o.has("affected") -> o.optInt("affected")
            else -> o.optInt("total")
        }

    private fun parseItem(o: JSONObject) = MailItem(
        id = o.optLong("id"), mailboxId = o.optLong("mailbox_id"),
        mailboxAddress = o.optString("mailbox_address"), folder = o.optString("folder"),
        sender = o.optString("sender"), recipient = o.optString("recipient"),
        recipientAddress = o.optString("recipient_address"),
        recipientDomain = o.optString("recipient_domain"),
        subject = o.optString("subject"), preview = o.optString("preview"),
        isRead = o.optBoolean("is_read"), isStarred = o.optBoolean("is_starred"),
        hasAttachments = o.optBoolean("has_attachments"),
        createdAt = o.optString("created_at"),
    )
}

