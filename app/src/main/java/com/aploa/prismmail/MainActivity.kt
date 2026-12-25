package com.aploa.prismmail

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class MainActivity : ComponentActivity() {
    private var notificationTarget by mutableStateOf<PushRoute?>(null)
    private var notificationSequence = 0L
    private fun takeNotification(intent: android.content.Intent?, lifecycle: String) {
        val push = PushIntent.read(intent, Prefs(applicationContext))
        if (push == null) {
            PushTrace.record(this, "activity $lifecycle no_recognizable_push")
            return
        }
        notificationTarget = PushRoute(push.result.id, push.result.status, ++notificationSequence, push.account)
        PushTrace.record(this, "activity $lifecycle source=${push.source} id=${push.result.status} tap=$notificationSequence")
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong("push_sequence", notificationSequence)
        notificationTarget?.let { route ->
            outState.putString("push_status", route.status.name)
            outState.putLong("push_id", route.id ?: 0L)
            outState.putString("push_account", route.account)
        }
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeNotification(intent, "onNewIntent")
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
        if (savedInstanceState != null) {
            notificationSequence = savedInstanceState.getLong("push_sequence")
            savedInstanceState.getString("push_status")?.let { status ->
                val parsed = runCatching { MailIdStatus.valueOf(status) }.getOrNull()
                if (parsed != null) notificationTarget = PushRoute(
                    savedInstanceState.getLong("push_id").takeIf { it > 0L },
                    parsed, notificationSequence, savedInstanceState.getString("push_account"))
                if (parsed != null) PushTrace.record(this, "activity restored id=$parsed")
            }
        } else if ((intent.flags and android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
            takeNotification(intent, "onCreate")
        }
        setContent {
            val prefs = remember { Prefs(applicationContext) }
            var settings by remember { mutableStateOf(AppSettings.load(prefs)) }
            val systemDark = isSystemInDarkTheme()
            val dark = when (settings.appearance) {
                AppearanceMode.LIGHT -> false
                AppearanceMode.DARK -> true
                AppearanceMode.SYSTEM -> systemDark
            }
            // Edge-to-edge: transparent bars, icon brightness follows theme.
            SideEffect {
                val barStyle = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                               else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            DecodeTheme(dark = dark, style = settings.visualStyle, decodeMotion = settings.decodeFx) {
                Surface(Modifier.fillMaxSize(), color = LocalDecodeColors.current.canvas) {
                    App(
                        notificationTarget = notificationTarget,
                        onNotificationConsumed = { sequence ->
                            if (notificationTarget?.sequence == sequence) notificationTarget = null
                        },
                        prefs = prefs,
                        settings = settings,
                        onSettingsChange = { updated ->
                            settings = updated
                            updated.save(prefs)
                        },
                    )
                }
            }
        }
    }
}

private data class Filter(val domain: String? = null, val address: String? = null, val label: String = "全部域名")
private val FOLDERS = listOf(
    "inbox" to "收件箱", "starred" to "星标", "sent" to "已发送",
    "drafts" to "草稿箱", "trash" to "已删除",
)
private const val PAGE = 30
private const val SPLASH_HOLD_MS = 480L
private const val SPLASH_FADE_MS = 180

private enum class BulkAction { READ, DELETE }

/** 一次批量操作的快照：点入口那一刻的范围，确认框与执行都用它，不随列表变化漂移。 */
private data class BulkRequest(
    val action: BulkAction,
    val scope: BulkScope,
    val scopeLabel: String,
)

// ---------- Formatting helpers ----------
/** "Name <addr@x>" -> ("Name", "addr@x"); bare address -> (addr, addr). */
private fun parseSender(raw: String): Pair<String, String> {
    val s = raw.trim()
    val m = Regex("""^(.*?)<([^>]+)>$""").find(s)
    if (m != null) {
        val name = m.groupValues[1].trim().trim('"', '\'')
        val addr = m.groupValues[2].trim()
        return (if (name.isNotEmpty()) name else addr) to addr
    }
    return s to s
}

private fun parseInstant(raw: String): Instant? = try {
    Instant.parse(raw)
} catch (_: Exception) {
    try { java.time.OffsetDateTime.parse(raw).toInstant() } catch (_: Exception) { null }
}

/** List date: today HH:mm, yesterday, MM-dd within year, else yyyy-MM-dd. */
private fun formatListDate(raw: String): String {
    val inst = parseInstant(raw) ?: return raw.take(10)
    val zone = ZoneId.systemDefault()
    val dt = inst.atZone(zone)
    val today = LocalDate.now(zone)
    val day = dt.toLocalDate()
    return when {
        day == today -> dt.format(DateTimeFormatter.ofPattern("HH:mm"))
        day == today.minusDays(1) -> "昨天"
        ChronoUnit.DAYS.between(day, today) in 2..6 ->
            listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[day.dayOfWeek.value - 1]
        day.year == today.year -> dt.format(DateTimeFormatter.ofPattern("M月d日"))
        else -> dt.format(DateTimeFormatter.ofPattern("yyyy/MM/dd"))
    }
}

/** Detail date: yyyy-MM-dd HH:mm in local zone. */
private fun formatFullDate(raw: String): String {
    val inst = parseInstant(raw) ?: return raw
    return inst.atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
}

@Composable
private fun App(
    notificationTarget: PushRoute?,
    onNotificationConsumed: (Long) -> Unit,
    prefs: Prefs,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
) {
    val context = LocalContext.current
    val api = remember { Api(prefs) }
    var onboardingDone by rememberSaveable { mutableStateOf(prefs.onboardingDone) }
    // Show the original short brand transition over the already-loading content.
    var splashVisible by rememberSaveable { mutableStateOf(prefs.onboardingDone) }
    var splashMounted by rememberSaveable { mutableStateOf(prefs.onboardingDone) }
    var loggedIn by remember { mutableStateOf(prefs.sessionCookie.isNotEmpty()) }
    val scope = rememberCoroutineScope()

    fun expireSession() {
        prefs.clearSession()
        loggedIn = false
    }
    // Render cached mail immediately; session check and FCM run independently.
    LaunchedEffect(loggedIn) {
        if (loggedIn) {
            try { api.me(); PrismFcmService.fetchAndRegister(context) }
            catch (e: CancellationException) { throw e }
            catch (e: ApiException) { if (e.code == 401 || e.code == 403) expireSession() }
            catch (_: Exception) { /* offline: retain session and cached content */ }
        }
    }

    LaunchedEffect(splashMounted) {
        if (splashMounted) {
            delay(SPLASH_HOLD_MS)
            splashVisible = false
            delay(SPLASH_FADE_MS + 30L)
            splashMounted = false
        }
    }

    if (!onboardingDone) {
        OnboardingScreen {
            prefs.onboardingDone = true
            onboardingDone = true
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
        if (!loggedIn) {
            LoginScreen(prefs, api) { loggedIn = true }
        } else {
            val route = notificationTarget?.let {
                if (it.account != null && it.account != PushIntent.account(prefs)) {
                    it.copy(id = null, status = MailIdStatus.ACCOUNT_CHANGED)
                } else it
            }
            MailScreen(prefs, api, route, onNotificationConsumed, settings, onSettingsChange,
                onAuthExpired = ::expireSession) {
                notificationTarget?.let { onNotificationConsumed(it.sequence) }
                scope.launch(start = CoroutineStart.UNDISPATCHED) { api.logout() }
                loggedIn = false
            }
        }
        if (splashMounted) {
            AnimatedVisibility(
                visible = splashVisible,
                enter = fadeIn(tween(0)),
                exit = fadeOut(tween(SPLASH_FADE_MS)),
            ) { SplashScreen() }
        }
    }
}

/** 首次启动引导（仅首启一次）：3D 电光蓝字符球 + DecodeText 标题 + 开始使用。 */
@Composable
private fun OnboardingScreen(onStart: () -> Unit) {
    val d = LocalDecodeColors.current
    BoxWithConstraints(Modifier.fillMaxSize().background(d.canvas).systemBarsPadding(),
        contentAlignment = Alignment.Center) {
        val compact = maxHeight < 480.dp
        val sphereSize = minOf(maxWidth * 0.82f, maxHeight * (if (compact) 0.38f else 0.48f), 340.dp)
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth()
                .heightIn(max = maxHeight).verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = if (compact) 12.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            GlyphSphere(
                modifier = Modifier.size(sphereSize),
                color = d.accent,
                animate = LocalDecodeMotion.current,
            )
            Spacer(Modifier.height(if (compact) 8.dp else 20.dp))
            DecodeText(
                text = "Welcome to AploaMail",
                modifier = Modifier.fillMaxWidth(),
                style = (if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium).copy(
                    fontWeight = FontWeight(650), letterSpacing = (-0.8).sp),
                color = d.textPrimary, decodeBg = d.canvas, durationMs = 560,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text("简洁 · 专注的邮件客户端",
                style = MaterialTheme.typography.bodyMedium, color = d.textSecondary,
                textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text("v${BuildConfig.VERSION_NAME}", style = monoTracking(11, FontWeight.Medium, d.textMuted))
            Spacer(Modifier.height(if (compact) 16.dp else 36.dp))
            Button(
                onClick = onStart,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = d.btnPrimaryBg, contentColor = d.btnPrimaryText),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text("开始使用", fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
        }
    }
}

/** 日常冷启动开屏（约 480ms + 180ms 淡出）：Decode 风格解码落定 / 经典风格淡入。 */
@Composable
private fun SplashScreen() {
    val d = LocalDecodeColors.current
    Box(
        Modifier.fillMaxSize().background(d.canvas)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
        Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)).background(d.accent))
            Spacer(Modifier.width(10.dp))
            DecodeText(
                text = "AploaMail",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight(650), letterSpacing = (-1.2).sp),
                color = d.textPrimary,
                decodeBg = d.canvas,
                durationMs = 420,
            )
        }
    }
}

@Composable
private fun LoginScreen(prefs: Prefs, api: Api, onDone: () -> Unit) {
    val d = LocalDecodeColors.current
    // 构建期注入了内嵌地址：完全隐藏地址输入框、内部直接使用 BuildConfig.DEFAULT_SERVER；
    // 仅当 DEFAULT_SERVER 为空（未注入的开源空包）时才显示手动地址框兜底。
    val embeddedServer = Prefs.DEFAULT_SERVER
    val hasEmbedded = embeddedServer.isNotBlank()
    var server by remember { mutableStateOf(if (hasEmbedded) embeddedServer else prefs.server) }
    var username by remember { mutableStateOf(prefs.username) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().systemBarsPadding().imePadding(), contentAlignment = Alignment.Center) {
    Column(
        Modifier.widthIn(max = 480.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(d.accent)
            )
            Spacer(Modifier.width(10.dp))
            Text("AploaMail",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight(650), letterSpacing = (-1.2).sp),
                color = d.textPrimary)
        }
        Spacer(Modifier.height(6.dp))
        Text(if (hasEmbedded) "登录你的 AploaMail 账号" else "登录你的 AploaMail 服务器",
            color = d.textSecondary)
        Spacer(Modifier.height(4.dp))
        Text(if (d.mono) "DECODE · v${BuildConfig.VERSION_NAME}" else "v${BuildConfig.VERSION_NAME}",
            style = monoTracking(10, FontWeight.Medium, d.textMuted))
        Spacer(Modifier.height(30.dp))
        if (!hasEmbedded) {
            OutlinedTextField(server, { server = it }, label = { Text("服务器地址") },
                placeholder = { Text("https://mail.example.com", style = monoTracking(13, FontWeight.Normal, d.textFaint)) },
                singleLine = true, shape = RoundedCornerShape(12.dp),
                colors = decodeFieldColors(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
        }
        OutlinedTextField(username, { username = it }, label = { Text("账号") },
            singleLine = true, shape = RoundedCornerShape(12.dp),
            colors = decodeFieldColors(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(password, { password = it }, label = { Text("密码") },
            singleLine = true, shape = RoundedCornerShape(12.dp),
            visualTransformation = PasswordVisualTransformation(),
            colors = decodeFieldColors(), modifier = Modifier.fillMaxWidth())
        if (error.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(error, color = d.rose)
        }
        Spacer(Modifier.height(22.dp))
        Button(
            enabled = !busy && server.isNotBlank() && username.isNotBlank() && password.isNotEmpty(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = d.btnPrimaryBg,
                contentColor = d.btnPrimaryText,
                disabledContainerColor = d.bgActive,
                disabledContentColor = d.textMuted,
            ),
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            onClick = {
                busy = true; error = ""
                val target = if (hasEmbedded) embeddedServer else server
                scope.launch {
                    try { api.login(target, username.trim(), password); onDone() }
                    catch (e: Exception) { error = e.message ?: "登录失败" }
                    busy = false
                }
            },
        ) { Text(if (busy) "登录中…" else "登录", fontWeight = FontWeight.SemiBold) }
    }
    }
}

/** Decode 输入框配色：聚焦态 = 1.5dp 电光蓝描边 + 极轻 soft 底。 */
@Composable
private fun decodeFieldColors(): TextFieldColors {
    val d = LocalDecodeColors.current
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = d.textPrimary,
        unfocusedTextColor = d.textPrimary,
        disabledTextColor = d.textMuted,
        focusedContainerColor = d.accentSoft,
        unfocusedContainerColor = d.card,
        disabledContainerColor = d.bgSubtle,
        cursorColor = d.accent,
        focusedBorderColor = d.accent,
        unfocusedBorderColor = d.hairline,
        disabledBorderColor = d.hairline,
        errorBorderColor = d.rose,
        focusedLabelColor = d.accentInk,
        unfocusedLabelColor = d.textSecondary,
        disabledLabelColor = d.textMuted,
        focusedPlaceholderColor = d.textMuted,
        unfocusedPlaceholderColor = d.textMuted,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MailScreen(
    prefs: Prefs,
    api: Api,
    notificationTarget: PushRoute?,
    onNotificationConsumed: (Long) -> Unit,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    onAuthExpired: () -> Unit,
    onLogout: () -> Unit,
) {
    val d = LocalDecodeColors.current
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    var folder by remember { mutableStateOf("inbox") }
    var filter by remember { mutableStateOf(Filter()) }
    var search by remember { mutableStateOf("") }
    var appliedSearch by remember { mutableStateOf("") }
    var domains by remember { mutableStateOf<List<DomainNode>>(emptyList()) }
    var mails by remember { mutableStateOf<List<MailItem>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var lastSync by remember { mutableStateOf(0L) }
    var loadedScope by remember { mutableStateOf<BulkScope?>(null) }
    var loadGeneration by remember { mutableStateOf(0L) }
    var localRevision by remember { mutableStateOf(0L) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var detailId by rememberSaveable { mutableStateOf<Long?>(null) }
    var activePushSequence by rememberSaveable { mutableStateOf<Long?>(null) }
    var composing by remember { mutableStateOf(false) }
    var composeDraft by remember { mutableStateOf<ComposeDraft?>(null) }
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    var menuOpen by remember { mutableStateOf(false) }
    var bulkRequest by remember { mutableStateOf<BulkRequest?>(null) }
    var bulkPreview by remember { mutableStateOf<BulkPreview?>(null) }
    var bulkBusy by remember { mutableStateOf(false) }
    var bulkError by remember { mutableStateOf("") }
    var showExit by remember { mutableStateOf(false) }
    var openSwipeId by remember { mutableStateOf<Long?>(null) }
    var pendingPermanentDelete by remember { mutableStateOf<MailItem?>(null) }
    var searchFocused by remember { mutableStateOf(false) }
    var searchExpanded by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var lastAnimatedFolder by remember { mutableStateOf<String?>(null) }
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var preSearch by remember { mutableStateOf<SearchAnchor?>(null) }
    var restoreScroll by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val pushContext = LocalContext.current
    fun openPush(route: PushRoute) {
        val id = route.id ?: return
        // Commit the route before any suspension from startup/drawer/list loading.
        showSettings = false
        composing = false
        composeDraft = null
        showExit = false
        menuOpen = false
        bulkRequest = null
        bulkPreview = null
        pendingPermanentDelete = null
        openSwipeId = null
        folder = "inbox"
        filter = Filter()
        search = ""
        appliedSearch = ""
        preSearch = null
        restoreScroll = null
        searchExpanded = false
        keyboard?.hide()
        detailId = id
        activePushSequence = route.sequence
        PushTrace.record(pushContext, "compose route_opened tap=${route.sequence}")
        if (drawer.isOpen) scope.launch { drawer.close() }
    }
    fun leaveDetail() {
        activePushSequence?.let(onNotificationConsumed)
        activePushSequence = null
        detailId = null
    }
    LaunchedEffect(notificationTarget?.sequence, composing) {
        val route = notificationTarget ?: return@LaunchedEffect
        if (route.status == MailIdStatus.VALID && !composing && activePushSequence != route.sequence) {
            openPush(route)
        }
    }
    val pendingPush = notificationTarget?.takeIf { it.sequence != activePushSequence }
    if (pendingPush != null && pendingPush.status != MailIdStatus.VALID) {
        LaunchedEffect(pendingPush.sequence) {
            PushTrace.record(pushContext, "compose route_rejected id=${pendingPush.status}")
        }
        val explanation = when (pendingPush.status) {
            MailIdStatus.ACCOUNT_CHANGED -> "此通知对应其他账号，请切换到原账号后从收件箱查找。"
            MailIdStatus.INVALID -> "通知的邮件 ID 无效，无法定位对应邮件。"
            else -> "通知没有携带邮件 ID，无法定位对应邮件。"
        }
        AlertDialog(onDismissRequest = { onNotificationConsumed(pendingPush.sequence) },
            title = { Text("无法打开通知邮件") }, text = { Text(explanation) },
            confirmButton = { TextButton(onClick = { onNotificationConsumed(pendingPush.sequence) }) { Text("知道了") } })
    } else if (pendingPush != null && composing) {
        AlertDialog(onDismissRequest = { onNotificationConsumed(pendingPush.sequence) },
            title = { Text("打开通知邮件？") },
            text = { Text("当前写信内容尚未保存。打开通知将退出写信。") },
            confirmButton = { TextButton(onClick = { openPush(pendingPush) }) { Text("打开邮件") } },
            dismissButton = { TextButton(onClick = { onNotificationConsumed(pendingPush.sequence) }) { Text("继续写信") } })
    }

    fun openSearch() {
        if (preSearch == null) preSearch = SearchAnchor(folder, filter,
            listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, mails, total, lastSync)
        searchExpanded = true
    }
    fun submitSearch() {
        val query = search.trim()
        if (query != appliedSearch) {
            appliedSearch = query
            scope.launch { listState.scrollToItem(0) }
        }
        keyboard?.hide()
    }
    fun collapseSearch() {
        preSearch?.let {
            folder = it.folder; filter = it.filter
            mails = it.items; total = it.total; lastSync = it.lastSync
            loadedScope = BulkScope(it.folder, "", it.filter.domain, it.filter.address)
            restoreScroll = it.index to it.offset
        }
        preSearch = null
        search = ""
        appliedSearch = ""
        searchExpanded = false
    }
    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            delay(60)
            runCatching { searchFocus.requestFocus() }
            keyboard?.show()
        } else {
            keyboard?.hide()
        }
    }

    suspend fun load(reset: Boolean) {
        val query = BulkScope(folder, appliedSearch, filter.domain, filter.address)
        val changing = loadedScope != query
        if (!reset && (loading || changing)) return
        val generation = ++loadGeneration
        val revision = localRevision
        if (changing) {
            mails = emptyList(); total = 0; lastSync = 0L; error = ""
            loadedScope = query
        }
        loading = true; refreshing = reset && mails.isNotEmpty()
        try {
            if (reset && mails.isEmpty()) {
                val cached = api.cachedMails(query.folder, query.search, query.recipientDomain, query.recipientAddress)
                if (!shouldApplyLoad(generation, loadGeneration, query, BulkScope(folder, appliedSearch, filter.domain, filter.address))) return
                if (cached != null) {
                    mails = cached.items; total = cached.total; lastSync = cached.time
                    // Background sync is shown in the status strip, not a second spinner.
                    refreshing = false
                }
            }
            val offset = if (reset) 0 else mails.size
            val pageSize = if (reset && !changing) maxOf(PAGE, mails.size).coerceAtMost(100) else PAGE
            val (t, items) = api.mails(query.folder, pageSize, offset, query.search,
                query.recipientDomain, query.recipientAddress, null)
            if (!shouldApplyLoad(generation, loadGeneration, query, BulkScope(folder, appliedSearch, filter.domain, filter.address))) return
            if (revision == localRevision) {
                total = t
                mails = if (reset) items else (mails + items).distinctBy { it.id }
            }
            lastSync = System.currentTimeMillis()
            prefs.lastListSyncAt = lastSync
            prefs.lastListSyncStatus = "成功"
            error = ""
        } catch (e: CancellationException) { throw e }
        catch (e: ApiException) {
            if (generation == loadGeneration) {
                if (e.code == 401 || e.code == 403) onAuthExpired()
                else {
                    error = e.message ?: "加载失败"
                    prefs.lastListSyncStatus = "失败 (HTTP ${e.code})"
                }
            }
        } catch (e: Exception) {
            if (generation == loadGeneration) {
                error = "同步失败，保留已有邮件"
                prefs.lastListSyncStatus = "失败（连接）"
            }
        } finally {
            if (generation == loadGeneration) { loading = false; refreshing = false }
        }
    }
    suspend fun refreshDomains() {
        try { domains = api.recipientDomains() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { }
    }
    suspend fun snack(msg: String) {
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
    }
    LaunchedEffect(folder, filter, appliedSearch) { openSwipeId = null; load(true) }
    LaunchedEffect(restoreScroll, loading, mails.size) {
        val anchor = restoreScroll ?: return@LaunchedEffect
        if (!loading) {
            if (mails.isNotEmpty()) listState.scrollToItem(anchor.first.coerceIn(0, mails.lastIndex), anchor.second)
            restoreScroll = null
        }
    }
    LaunchedEffect(Unit) { refreshDomains() }

    // ---------- 批量一键已读 / 一键删除 ----------
    fun requestBulk(action: BulkAction) {
        val bulkScope = BulkScope(folder, appliedSearch, filter.domain, filter.address)
        val parts = mutableListOf(FOLDERS.firstOrNull { it.first == folder }?.second ?: folder)
        if (filter.domain != null) parts += filter.label
        if (appliedSearch.isNotBlank()) parts += "搜索“$appliedSearch”"
        bulkRequest = BulkRequest(action, bulkScope, parts.joinToString(" · "))
    }
    // 确认框打开时同参数 dry_run 预览影响封数（无副作用）。
    LaunchedEffect(bulkRequest) {
        bulkPreview = null; bulkError = ""
        val req = bulkRequest ?: return@LaunchedEffect
        try { bulkPreview = api.bulkPreview(req.action == BulkAction.READ, req.scope) }
        catch (e: Exception) { bulkError = e.message ?: "统计失败" }
    }
    fun executeBulk() {
        val req = bulkRequest ?: return
        if (bulkBusy) return
        bulkBusy = true; bulkError = ""
        scope.launch {
            try {
                val n = if (req.action == BulkAction.READ) api.bulkRead(req.scope)
                        else api.bulkDelete(req.scope)
                bulkRequest = null
                load(true); refreshDomains()
                snack(if (req.action == BulkAction.READ) "已将 $n 封标为已读" else "已删除 $n 封")
            } catch (e: Exception) { bulkError = e.message ?: "操作失败" }
            bulkBusy = false
        }
    }

    // ---------- 左滑单封操作（乐观更新，失败回滚） ----------
    fun updateLocal(id: Long, transform: (MailItem) -> MailItem) {
        localRevision++
        mails = mails.map { if (it.id == id) transform(it) else it }
        preSearch = preSearch?.let { anchor ->
            anchor.copy(items = anchor.items.map { if (it.id == id) transform(it) else it })
        }
    }
    fun removeLocal(id: Long) {
        localRevision++
        if (mails.any { it.id == id }) { mails = mails.filter { it.id != id }; total = maxOf(0, total - 1) }
        preSearch = preSearch?.let { anchor ->
            if (anchor.items.any { it.id == id }) anchor.copy(items = anchor.items.filter { it.id != id },
                total = (anchor.total - 1).coerceAtLeast(0)) else anchor
        }
    }
    fun reinsertLocal(m: MailItem, index: Int) {
        localRevision++
        if (mails.none { it.id == m.id }) {
            mails = mails.toMutableList().apply { add(index.coerceIn(0, size), m) }
            total += 1
        }
        preSearch = preSearch?.let { anchor ->
            val belongs = (anchor.folder == m.folder || anchor.folder == "starred" && m.isStarred) &&
                (anchor.filter.domain == null || anchor.filter.domain == m.recipientDomain) &&
                (anchor.filter.address == null || anchor.filter.address == m.recipientAddress)
            if (belongs && anchor.items.none { it.id == m.id }) anchor.copy(
                items = (anchor.items + m).sortedByDescending { it.createdAt }, total = anchor.total + 1)
            else anchor
        }
    }
    fun onSwipeRead(m: MailItem) {
        val target = !m.isRead
        openSwipeId = null
        updateLocal(m.id) { it.copy(isRead = target) }
        scope.launch {
            try { api.setRead(m.id, target); refreshDomains() }
            catch (e: Exception) {
                updateLocal(m.id) { it.copy(isRead = !target) }
                snack("操作失败：${e.message ?: ""}")
            }
        }
    }
    fun onSwipeStar(m: MailItem) {
        val target = !m.isStarred
        openSwipeId = null
        if (folder == "starred" && !target) {
            // 星标文件夹里取消星标后该封不再属于当前视图，移除并给撤销。
            val idx = mails.indexOfFirst { it.id == m.id }
            removeLocal(m.id)
            scope.launch {
                val job = async { runCatching { api.setStarred(m.id, false) } }
                val result = snackbarHostState.showSnackbar(
                    "已取消星标", actionLabel = "撤销", duration = SnackbarDuration.Long)
                val r = job.await()
                when {
                    r.isFailure -> {
                        reinsertLocal(m, idx)
                        snack("操作失败：${r.exceptionOrNull()?.message ?: ""}")
                    }
                    result == SnackbarResult.ActionPerformed -> try {
                        api.setStarred(m.id, true); load(true)
                    } catch (e: Exception) { snack("撤销失败：${e.message ?: ""}") }
                }
            }
        } else {
            updateLocal(m.id) { it.copy(isStarred = target) }
            scope.launch {
                try { api.setStarred(m.id, target) }
                catch (e: Exception) {
                    updateLocal(m.id) { it.copy(isStarred = !target) }
                    snack("操作失败：${e.message ?: ""}")
                }
            }
        }
    }
    fun onSwipeDelete(m: MailItem) {
        openSwipeId = null
        if (folder == "trash") {
            // 已删除里再删是彻底删除、不可撤销，先确认。
            pendingPermanentDelete = m
            return
        }
        val idx = mails.indexOfFirst { it.id == m.id }
        removeLocal(m.id)
        scope.launch {
            // 删除立即执行；撤销等删除落定后再 PATCH 回原文件夹，避免竞态。
            val job = async { runCatching { api.deleteMail(m.id) } }
            val result = snackbarHostState.showSnackbar(
                "已删除 1 封", actionLabel = "撤销", duration = SnackbarDuration.Long)
            val r = job.await()
            when {
                r.isFailure -> {
                    reinsertLocal(m, idx)
                    snack("删除失败：${r.exceptionOrNull()?.message ?: ""}")
                }
                result == SnackbarResult.ActionPerformed -> try {
                    val back = if (m.folder in listOf("inbox", "sent", "drafts", "trash"))
                        m.folder else "inbox"
                    api.restoreMail(m.id, back)
                    reinsertLocal(m, idx)
                } catch (e: Exception) {
                    snack("撤销失败：${e.message ?: ""}"); load(true)
                }
            }
            refreshDomains()
        }
    }
    fun confirmPermanentDelete() {
        val m = pendingPermanentDelete ?: return
        pendingPermanentDelete = null
        val idx = mails.indexOfFirst { it.id == m.id }
        removeLocal(m.id)
        scope.launch {
            try { api.deleteMail(m.id); snack("已彻底删除 1 封"); refreshDomains() }
            catch (e: Exception) {
                reinsertLocal(m, idx)
                snack("删除失败：${e.message ?: ""}")
            }
        }
    }
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            mails.isNotEmpty() && last >= mails.size - 5 && mails.size < total
        }
    }
    LaunchedEffect(nearEnd) { if (nearEnd) load(false) }

    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(prefs, settings, onSettingsChange) { showSettings = false }
        return
    }
    if (composing) {
        BackHandler { composing = false; composeDraft = null }
        ComposeScreen(api, composeDraft) { sent ->
            composing = false; composeDraft = null
            if (sent) scope.launch { load(true) }
        }
        return
    }
    if (detailId != null) {
        BackHandler { leaveDetail(); scope.launch { load(true); refreshDomains() } }
        val id = detailId!!
        key(id) {
            DetailScreen(api, id, mails.firstOrNull { it.id == id }, onAuthExpired,
                pushSequence = activePushSequence,
                onCompose = { draft -> composeDraft = draft; composing = true },
                onUpdate = { updated -> updateLocal(updated.id) { updated } },
                onDelete = { deleted -> removeLocal(deleted.id); leaveDetail()
                    scope.launch { load(true); refreshDomains() } },
                onBack = { leaveDetail(); scope.launch { load(true); refreshDomains() } })
        }
        return
    }
    // Back closes the drawer first; on the root list it asks before exiting
    // (detail/compose returned above with their own handlers).
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    val activity = LocalContext.current as? Activity
    BackHandler(enabled = !drawer.isOpen) { showExit = true }
    // 搜索展开时，返回先收起搜索（不直接弹退出确认）。
    BackHandler(enabled = searchExpanded && !drawer.isOpen) { collapseSearch() }
    if (showExit) {
        AlertDialog(
            onDismissRequest = { showExit = false },
            title = { Text("退出 AploaMail？") },
            confirmButton = {
                TextButton(onClick = { showExit = false; activity?.finish() }) { Text("退出") }
            },
            dismissButton = {
                TextButton(onClick = { showExit = false }) { Text("取消") }
            },
        )
    }
    // 批量操作确认框：显示范围与影响封数。
    bulkRequest?.let { req ->
        AlertDialog(
            onDismissRequest = { if (!bulkBusy) bulkRequest = null },
            title = {
                Text(if (req.action == BulkAction.READ) "全部标为已读" else "全部删除")
            },
            text = {
                Column {
                    Text("范围：${req.scopeLabel}")
                    Spacer(Modifier.height(8.dp))
                    val preview = bulkPreview
                    when {
                        bulkError.isNotEmpty() ->
                            Text(bulkError, color = d.rose)
                        preview == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = d.accent,
                                trackColor = d.accentSoft, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("正在统计封数…")
                        }
                        preview.matchedCount == 0 -> Text(
                            if (req.action == BulkAction.READ) "范围内没有未读邮件。"
                            else "范围内没有邮件。")
                        req.action == BulkAction.READ ->
                            Text("范围内未读 ${preview.matchedCount} 封，将标为已读。")
                        preview.permanent ->
                            Text("范围内共 ${preview.matchedCount} 封，将永久删除，不可恢复。")
                        else ->
                            Text("范围内共 ${preview.matchedCount} 封，将移入已删除。")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !bulkBusy && (bulkPreview?.matchedCount ?: 0) > 0,
                    onClick = { executeBulk() },
                ) {
                    Text(
                        if (bulkBusy) "处理中…"
                        else if (req.action == BulkAction.READ) "全部已读" else "全部删除",
                        color = if (req.action == BulkAction.DELETE)
                            d.rose else d.accentInk,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(enabled = !bulkBusy, onClick = { bulkRequest = null }) {
                    Text("取消")
                }
            },
        )
    }
    // 已删除文件夹里左滑删除 = 彻底删除，先确认。
    pendingPermanentDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { pendingPermanentDelete = null },
            title = { Text("彻底删除这封邮件？") },
            text = { Text("「${m.subject.ifEmpty { "(无主题)" }}」将彻底删除，不可恢复。") },
            confirmButton = {
                TextButton(onClick = { confirmPermanentDelete() }) {
                    Text("彻底删除", color = d.rose, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPermanentDelete = null }) { Text("取消") }
            },
        )
    }

    val windowWidth = LocalConfiguration.current.screenWidthDp.dp
    val fontScale = LocalDensity.current.fontScale
    val compactToolbar = windowWidth < 440.dp || fontScale > 1.2f
    val narrowToolbar = windowWidth < 320.dp || fontScale > 1.5f
    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(
                Modifier.width(minOf(300.dp, windowWidth * 0.72f))
                    .semantics { contentDescription = "导航侧栏" },
                drawerContainerColor = d.sheet,
            ) {
                LazyColumn(
                    Modifier.fillMaxHeight(),
                    contentPadding = PaddingValues(
                        start = 10.dp, end = 10.dp,
                        top = 12.dp, bottom = 12.dp,
                    ),
                ) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 12.dp),
                        ) {
                            Box(
                                Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(d.accent)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("AploaMail", style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight(650), letterSpacing = (-0.5).sp,
                                color = d.textPrimary)
                        }
                        // 不暴露内嵌服务器地址；仅当未注入且用户手填时才显示当前连接。
                        val manualConn = Prefs.DEFAULT_SERVER.isBlank() && prefs.server.isNotBlank()
                        Text(
                            if (manualConn) prefs.username + " @ " + prefs.server.removePrefix("https://")
                            else prefs.username,
                            style = monoTracking(11, FontWeight.Normal, d.textMuted),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 12.dp, top = 4.dp))
                        Spacer(Modifier.height(22.dp))
                        Text("文件夹 · FOLDERS",
                            style = monoTracking(10, FontWeight.Medium, d.textMuted),
                            modifier = Modifier.padding(start = 12.dp, bottom = 6.dp))
                    }
                    items(FOLDERS) { (id, name) ->
                        val shape = RoundedCornerShape(12.dp)
                        val selected = folder == id
                        NavigationDrawerItem(
                            label = {
                                Text(name, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                            },
                            icon = {
                                ToneGlyph(folderSymbol(id), d.toneOf(folderTone(id)))
                            },
                            selected = selected,
                            shape = shape,
                            modifier = if (selected) Modifier.border(1.5.dp, d.accent, shape) else Modifier,
                            colors = drawerItemColors(d),
                            onClick = { folder = id; scope.launch { drawer.close() } })
                    }
                    item {
                        Spacer(Modifier.height(18.dp))
                        Text("收件域 · DOMAINS（未读 / 总数）",
                            style = monoTracking(10, FontWeight.Medium, d.textMuted),
                            modifier = Modifier.padding(start = 12.dp, bottom = 6.dp))
                        val allShape = RoundedCornerShape(12.dp)
                        val allSelected = filter.domain == null
                        NavigationDrawerItem(
                            label = { Text("全部域名", fontWeight = if (allSelected) FontWeight.SemiBold else FontWeight.Medium) },
                            icon = { ToneGlyph("✳", d.toneOf(ToneKind.LEMON)) },
                            selected = allSelected,
                            shape = allShape,
                            modifier = if (allSelected) Modifier.border(1.5.dp, d.accent, allShape) else Modifier,
                            colors = drawerItemColors(d),
                            onClick = { filter = Filter(); scope.launch { drawer.close() } })
                    }
                    items(domains) { dom ->
                        var expanded by remember(dom.domain) { mutableStateOf(false) }
                        val domainSelected = filter.domain == dom.domain && filter.address == null
                        val domainShape = RoundedCornerShape(12.dp)
                        Column {
                            NavigationDrawerItem(
                                label = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(dom.domain, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = if (domainSelected) FontWeight.SemiBold else FontWeight.Medium,
                                            modifier = Modifier.weight(1f))
                                        if (dom.unread > 0) UnreadBadge(dom.unread)
                                        Text(" ${dom.count}",
                                            style = monoTracking(11, FontWeight.Medium, d.textMuted))
                                    }
                                },
                                icon = {
                                    ToneGlyph(
                                        dom.domain.take(1).uppercase().ifEmpty { "@" },
                                        d.toneOf(domainTone(dom.domain)),
                                    )
                                },
                                selected = domainSelected,
                                shape = domainShape,
                                modifier = if (domainSelected) Modifier.border(1.5.dp, d.accent, domainShape) else Modifier,
                                colors = drawerItemColors(d),
                                onClick = {
                                    filter = Filter(domain = dom.domain, label = dom.domain)
                                    expanded = !expanded
                                },
                            )
                            // 域抽屉收件人列表：展开/收起动画。
                            AnimatedVisibility(
                                visible = expanded,
                                enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(140)),
                                exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(120)),
                            ) {
                                Column {
                                    dom.recipients.forEach { r ->
                                        val addrSelected = filter.address == r.address
                                        val addrShape = RoundedCornerShape(12.dp)
                                        NavigationDrawerItem(
                                            modifier = Modifier.padding(start = 18.dp).then(
                                                if (addrSelected) Modifier.border(1.5.dp, d.accent, addrShape)
                                                else Modifier),
                                            label = {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(r.address, maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = if (addrSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                        modifier = Modifier.weight(1f))
                                                    if (r.unread > 0) UnreadBadge(r.unread)
                                                    Text(" ${r.count}",
                                                        style = monoTracking(11, FontWeight.Normal, d.textMuted))
                                                }
                                            },
                                            selected = addrSelected,
                                            shape = addrShape,
                                            colors = drawerItemColors(d),
                                            onClick = {
                                                filter = Filter(dom.domain, r.address, r.address)
                                                scope.launch { drawer.close() }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Spacer(Modifier.height(24.dp))
                        OutlinedButton(
                            onClick = { scope.launch { drawer.close(); showSettings = true } },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = d.textPrimary),
                            border = BorderStroke(1.dp, d.hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("⚙  设置", fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = onLogout, shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = d.rose),
                            border = BorderStroke(1.dp, d.rose.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()) {
                            Text("退出登录", fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        },
    ) {
        Scaffold(
            containerColor = d.canvas,
            snackbarHost = {
                SnackbarHost(snackbarHostState, Modifier.navigationBarsPadding())
            },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = d.canvas,
                        titleContentColor = d.textPrimary,
                        navigationIconContentColor = d.textPrimary,
                        actionIconContentColor = d.textPrimary,
                    ),
                    title = {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!compactToolbar) {
                                    ToneGlyph(folderSymbol(folder), d.toneOf(folderTone(folder)), size = 20.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                val animateFolder = folder != lastAnimatedFolder && LocalDecodeMotion.current
                                LaunchedEffect(folder) { delay(380); lastAnimatedFolder = folder }
                                DecodeText(
                                    text = FOLDERS.firstOrNull { it.first == folder }?.second ?: folder,
                                    style = (if (compactToolbar) MaterialTheme.typography.titleMedium
                                        else MaterialTheme.typography.titleLarge).copy(fontWeight = FontWeight(650)),
                                    color = d.textPrimary,
                                    decodeBg = d.canvas,
                                    durationMs = 360,
                                    maxLines = 1,
                                    decodeFx = animateFolder,
                                )
                            }
                            Text(filter.label, style = MaterialTheme.typography.bodySmall,
                                color = d.textMuted,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawer.open() } }) {
                            LineGlyph("menu", "打开菜单", d.textPrimary)
                        }
                    },
                    actions = {
                        if (!compactToolbar) TextButton(onClick = { composeDraft = null; composing = true }) {
                            Text("写信", color = d.accentInk, fontWeight = FontWeight.SemiBold)
                        }
                        // 平时只放一个放大镜图标；点击才展开搜索框。
                        if (!narrowToolbar) IconButton(
                            onClick = { if (searchExpanded) collapseSearch() else openSearch() },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(
                                Modifier.size(34.dp).clip(CircleShape)
                                    .background(
                                        if (searchExpanded || appliedSearch.isNotBlank()) d.accentSoft
                                        else Color.Transparent),
                                Alignment.Center,
                            ) {
                                LineGlyph("search", "搜索", d.textPrimary)
                            }
                        }
                        if (!compactToolbar) IconButton(
                            onClick = { showSettings = true },
                            modifier = Modifier.size(48.dp),
                        ) {
                            LineGlyph("settings", "设置", d.textPrimary)
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                                Text("⋮", fontSize = 20.sp,
                                    modifier = Modifier.semantics { contentDescription = "更多操作" })
                            }
                            DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
                                if (compactToolbar) {
                                    DropdownMenuItem(text = { Text("写信") }, onClick = {
                                        menuOpen = false; composeDraft = null; composing = true
                                    })
                                    DropdownMenuItem(text = { Text("设置") }, onClick = {
                                        menuOpen = false; showSettings = true
                                    })
                                }
                                if (narrowToolbar) DropdownMenuItem(
                                    text = { Text(if (searchExpanded) "收起搜索" else "搜索") },
                                    onClick = {
                                        menuOpen = false
                                        if (searchExpanded) collapseSearch() else openSearch()
                                    })
                                if (compactToolbar) HorizontalDivider(color = d.hairline)
                                DropdownMenuItem(
                                    text = {
                                        Text(if (appliedSearch.isNotBlank())
                                            "搜索结果一键已读" else "一键已读（当前范围）")
                                    },
                                    onClick = { menuOpen = false; requestBulk(BulkAction.READ) },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(if (appliedSearch.isNotBlank())
                                            "搜索结果一键删除" else "一键删除（当前范围）")
                                    },
                                    onClick = { menuOpen = false; requestBulk(BulkAction.DELETE) },
                                )
                            }
                        }
                    },
                )
            },
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                // ---------- 顶部等宽状态信息条 + 细刻度线 ----------
                val totalUnread = domains.sumOf { it.unread }
                val syncLabel = when {
                    refreshing || loading -> "同步中"
                    error.isNotEmpty() -> if (lastSync > 0) "上次同步 " + formatListDate(Instant.ofEpochMilli(lastSync).toString()) else "同步失败"
                    else -> "已同步"
                }
                val syncColor = when {
                    refreshing || loading -> d.amber
                    error.isNotEmpty() -> d.rose
                    else -> d.emerald
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(syncColor))
                    Spacer(Modifier.width(6.dp))
                    Text("未读 $totalUnread", style = monoTracking(11, FontWeight.SemiBold, d.textSecondary))
                    if (!compactToolbar) {
                        Text("  ·  ", style = monoTracking(11, FontWeight.Normal, d.textFaint))
                        Text("域 ${domains.size}", style = monoTracking(11, FontWeight.Normal, d.textSecondary))
                    }
                    Text("  ·  ", style = monoTracking(11, FontWeight.Normal, d.textFaint))
                    Text(syncLabel, style = monoTracking(11, FontWeight.Medium, syncColor),
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(6.dp))
                    Text("${mails.size}/$total", style = monoTracking(11, FontWeight.Normal, d.textMuted))
                }
                if (d.mono) TickRule(d.hairline)
                else HorizontalDivider(thickness = 1.dp, color = d.hairline)
                // 搜索框平时收起（顶栏只留 🔍 图标），点击放大镜平滑展开并自动聚焦。
                AnimatedVisibility(
                    visible = searchExpanded,
                    enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(160)),
                    exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(120)),
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextField(
                            search, { search = it },
                            placeholder = { Text("搜索邮件") },
                            singleLine = true,
                            shape = RoundedCornerShape(28.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                            trailingIcon = {
                                IconButton(onClick = { submitSearch() }) { LineGlyph("search", "提交搜索", d.accentInk) }
                            },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = d.accentSoft,
                                unfocusedContainerColor = d.card,
                                disabledContainerColor = d.card,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent,
                                focusedTextColor = d.textPrimary,
                                unfocusedTextColor = d.textPrimary,
                                cursorColor = d.accent,
                                focusedPlaceholderColor = d.textMuted,
                                unfocusedPlaceholderColor = d.textMuted,
                            ),
                            modifier = Modifier.weight(1f)
                                .focusRequester(searchFocus)
                                .onFocusChanged { searchFocused = it.isFocused }
                                .border(
                                    1.dp,
                                    if (searchFocused) d.accent else d.hairline,
                                    RoundedCornerShape(28.dp),
                                ),
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { collapseSearch() }) {
                            Text("✕", fontSize = 16.sp, color = d.textSecondary)
                        }
                    }
                }
                // 搜索状态下的关键词批量入口（范围含当前文件夹与域筛选）。
                if (appliedSearch.isNotBlank()) {
                    Row(
                        Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("搜索“$appliedSearch”",
                            style = MaterialTheme.typography.bodySmall,
                            color = d.textSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f))
                        TextButton(onClick = { requestBulk(BulkAction.READ) }) {
                            Text("一键已读")
                        }
                        TextButton(onClick = { requestBulk(BulkAction.DELETE) }) {
                            Text("一键删除", color = d.rose)
                        }
                    }
                }
                if (error.isNotEmpty()) {
                    Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(error, color = d.rose, modifier = Modifier.weight(1f))
                        TextButton(onClick = { scope.launch { load(true); refreshDomains() } }) { Text("重试") }
                    }
                }
                PullToRefreshBox(
                    isRefreshing = false,
                    onRefresh = { scope.launch { load(true); refreshDomains() } },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        itemsIndexed(mails, key = { _, m -> m.id }) { index, m ->
                            // 入场 stagger 淡入：仅首次出现的前几项错峰，滚回来不重复闪烁。
                            val entranceAlpha = { 1f }
                            SwipeMailRow(
                                m = m,
                                isOpen = openSwipeId == m.id,
                                onOpenChange = { open ->
                                    openSwipeId = when {
                                        open -> m.id
                                        openSwipeId == m.id -> null
                                        else -> openSwipeId
                                    }
                                },
                                onClick = {
                                    if (openSwipeId == m.id) openSwipeId = null
                                    else detailId = m.id
                                },
                                onRead = { onSwipeRead(m) },
                                onStar = { onSwipeStar(m) },
                                onDelete = { onSwipeDelete(m) },
                                rowModifier = Modifier.graphicsLayer { alpha = entranceAlpha() },
                            )
                            HorizontalDivider(
                                Modifier.padding(start = 68.dp),
                                thickness = 1.dp,
                                color = d.hairline,
                            )
                        }
                        item {
                            Box(
                                Modifier.fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(20.dp),
                                Alignment.Center,
                            ) {
                                when {
                                    loading && mails.isEmpty() -> CircularProgressIndicator(
                                        color = d.accent, trackColor = d.accentSoft, strokeWidth = 2.dp)
                                    loading -> Unit
                                    mails.isEmpty() -> Text("没有邮件，下拉刷新试试",
                                        color = d.textMuted)
                                    mails.size >= total -> Text("共 $total 封，已全部加载",
                                        style = monoTracking(11, FontWeight.Normal, d.textMuted))
                                    else -> TextButton(onClick = { scope.launch { load(false) } }) {
                                        Text("加载更多（${mails.size}/$total）",
                                            style = monoTracking(12, FontWeight.SemiBold))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class SearchAnchor(
    val folder: String, val filter: Filter, val index: Int, val offset: Int,
    val items: List<MailItem>, val total: Int, val lastSync: Long,
)

@Composable
private fun LineGlyph(kind: String, description: String, color: Color) {
    Canvas(Modifier.size(24.dp).semantics { contentDescription = description }) {
        val u = size.width / 24f
        val stroke = 1.8f * u
        fun pt(x: Float, y: Float) = Offset(x * u, y * u)
        fun line(x: Float, y: Float, ex: Float, ey: Float) = drawLine(color, pt(x,y), pt(ex,ey), stroke)
        when (kind) {
            "search" -> {
                drawCircle(color, 6f * u, pt(10f,10f), style = Stroke(stroke))
                line(14.5f,14.5f,20f,20f)
            }
            "settings" -> {
                drawCircle(color, 6f * u, pt(12f,12f), style = Stroke(stroke))
                drawCircle(color, 2f * u, pt(12f,12f), style = Stroke(stroke))
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4
                    val x = kotlin.math.cos(a).toFloat(); val y = kotlin.math.sin(a).toFloat()
                    line(12 + x * 6,12 + y * 6,12 + x * 9,12 + y * 9)
                }
            }
            "menu" -> for (y in listOf(6f,12f,18f)) line(4f,y,20f,y)
            "back" -> { line(20f,12f,4f,12f); line(4f,12f,11f,5f); line(4f,12f,11f,19f) }
        }
    }
}

/** 抽屉选中项配色：描边 + 极轻 soft 底，不用大面积填充。 */
@Composable
private fun drawerItemColors(d: DecodeColors): NavigationDrawerItemColors =
    NavigationDrawerItemDefaults.colors(
        selectedContainerColor = d.accentSoft,
        selectedTextColor = d.textPrimary,
        selectedIconColor = d.accentInk,
        unselectedContainerColor = Color.Transparent,
        unselectedTextColor = d.textSecondary,
        unselectedIconColor = d.textMuted,
    )

/** Decode 色块符号：文件夹符号 / 域首字母，7dp 圆角（Decode 头像圆角 7–10px）。 */
@Composable
private fun ToneGlyph(text: String, tone: ToneColors, size: Dp = 24.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(7.dp)).background(tone.bg),
        Alignment.Center,
    ) {
        Text(
            text,
            color = tone.fg,
            fontSize = if (size >= 24.dp) 12.sp else 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
    }
}

/** 1dp 细刻度线（列表顶部，Decode 标尺感）。 */
@Composable
private fun TickRule(color: Color) {
    Canvas(Modifier.fillMaxWidth().height(5.dp)) {
        val stroke = 1.dp.toPx()
        val tick = 3.dp.toPx()
        val gap = 6.dp.toPx()
        var x = 0f
        while (x <= size.width) {
            drawLine(
                color = color,
                start = Offset(x, size.height - tick),
                end = Offset(x, size.height),
                strokeWidth = stroke,
            )
            x += gap
        }
        drawLine(
            color = color,
            start = Offset(0f, size.height - stroke / 2),
            end = Offset(size.width, size.height - stroke / 2),
            strokeWidth = stroke,
        )
    }
}

/** 未读圆点：6dp 电光蓝，轻微呼吸脉冲（alpha 0.4 ↔ 1）。 */
@Composable
private fun BreathingDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "unreadDot")
    val pulse by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900), RepeatMode.Reverse),
        label = "unreadDotAlpha",
    )
    Box(Modifier.size(6.dp).alpha(pulse).clip(CircleShape).background(color))
}

/**
 * 列表项入场 alpha：每个邮件 id 只播一次（rememberSaveable 记住已出现），
 * 前 8 项按 35ms 错峰，之后不限延迟；滚回来直接用 1f，不重复闪烁。
 */
@Composable
private fun rememberEntranceAlpha(key: Any, index: Int): () -> Float {
    var appeared by rememberSaveable(key) { mutableStateOf(false) }
    val anim = remember(key) { Animatable(if (appeared) 1f else 0f) }
    LaunchedEffect(key) {
        if (!appeared) {
            val stagger = index.coerceIn(0, 7) * 35L
            if (stagger > 0) delay(stagger)
            anim.animateTo(1f, tween(durationMillis = 220))
            appeared = true
        } else {
            anim.snapTo(1f)
        }
    }
    return { anim.value }
}

@Composable
private fun UnreadBadge(count: Int) {
    val d = LocalDecodeColors.current
    Box(
        Modifier.clip(RoundedCornerShape(6.dp))
            .background(d.accentSoft)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(if (count > 99) "99+" else "$count",
            style = monoTracking(10, FontWeight.SemiBold, d.accentInk))
    }
}

/**
 * 左滑露出 已读/星标/删除 三个按钮。开合状态由父级持有（同时只开一行）；
 * 拖动过 1/3 吸附打开，否则弹回（spring 弹性回弹）。
 * 点已打开的行只关闭，不进详情；打开态用 1.5dp 电光蓝描边标出。
 */
@Composable
private fun SwipeMailRow(
    m: MailItem,
    isOpen: Boolean,
    onOpenChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onRead: () -> Unit,
    onStar: () -> Unit,
    onDelete: () -> Unit,
    rowModifier: Modifier = Modifier,
) {
    val d = LocalDecodeColors.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val actionsWidthPx = with(density) { 216.dp.toPx() } // 3 × 72dp
    val offsetX = remember(m.id) { Animatable(0f) }
    val settleSpec = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
    LaunchedEffect(isOpen) {
        offsetX.animateTo(if (isOpen) -actionsWidthPx else 0f, settleSpec)
    }
    fun settle() {
        val open = offsetX.value < -actionsWidthPx / 3
        onOpenChange(open)
        scope.launch { offsetX.animateTo(if (open) -actionsWidthPx else 0f, settleSpec) }
    }
    val rowShape = RoundedCornerShape(14.dp)
    Box(Modifier.fillMaxWidth().then(rowModifier)) {
        Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.End) {
            SwipeActionButton(
                if (m.isRead) "未读" else "已读",
                d.accent, Color.White, onRead)
            SwipeActionButton(
                if (m.isStarred) "取消星标" else "星标",
                d.amber, if (d.dark) d.onToneInk else Color.White, onStar)
            SwipeActionButton(
                "删除",
                d.rose, Color.White, onDelete)
        }
        Box(
            Modifier
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .then(if (isOpen) Modifier.border(1.5.dp, d.accent, rowShape) else Modifier)
                .pointerInput(m.id) {
                    detectHorizontalDragGestures(
                        onDragEnd = { settle() },
                        onDragCancel = { settle() },
                    ) { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            offsetX.snapTo(
                                (offsetX.value + dragAmount).coerceIn(-actionsWidthPx, 0f))
                        }
                    }
                }
        ) { MailRow(m, onClick) }
    }
}

@Composable
private fun RowScope.SwipeActionButton(
    label: String, bg: Color, fg: Color, onClick: () -> Unit,
) {
    Box(
        Modifier.width(72.dp).fillMaxHeight().background(bg).clickable(onClick = onClick),
        Alignment.Center,
    ) {
        Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MailRow(m: MailItem, onClick: () -> Unit) {
    val d = LocalDecodeColors.current
    val (name, _) = parseSender(m.sender)
    val displayName = name.ifEmpty { "(未知发件人)" }
    val tone = d.toneOf(domainTone(m.recipientDomain.ifEmpty { m.sender }))
    Row(
        // 不透明背景：左滑时盖住底下的操作按钮。
        Modifier.fillMaxWidth().background(d.canvas)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // Avatar initial（域色调色块）
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(tone.bg),
            Alignment.Center,
        ) {
            Text(displayName.take(1).uppercase(),
                color = tone.fg,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(displayName,
                    fontWeight = if (m.isRead) FontWeight.Medium else FontWeight.SemiBold,
                    color = if (m.isRead) d.textSecondary else d.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                if (!m.isRead) {
                    BreathingDot(d.accent)
                    Spacer(Modifier.width(6.dp))
                }
                if (m.isStarred) {
                    Text("★ ", color = d.amber, fontSize = 12.sp)
                }
                Text(formatListDate(m.createdAt),
                    style = monoTracking(
                        11,
                        if (m.isRead) FontWeight.Normal else FontWeight.SemiBold,
                        if (m.isRead) d.textSecondary else d.accentInk,
                    ))
            }
            Spacer(Modifier.height(2.dp))
            Text(m.subject.ifEmpty { "(无主题)" },
                fontWeight = if (m.isRead) FontWeight.Normal else FontWeight.SemiBold,
                color = if (m.isRead) d.textSecondary else d.textPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOf(m.preview, m.recipientAddress)
                .filter { it.isNotEmpty() }.joinToString("  ·  ")
            if (sub.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(sub, style = MaterialTheme.typography.bodySmall,
                    color = d.textSecondary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailScreen(
    api: Api, id: Long, summary: MailItem?, onAuthExpired: () -> Unit,
    pushSequence: Long?,
    onCompose: (ComposeDraft) -> Unit, onUpdate: (MailItem) -> Unit,
    onDelete: (MailItem) -> Unit, onBack: () -> Unit,
) {
    val d = LocalDecodeColors.current
    var detail by remember(id) { mutableStateOf<MailDetail?>(null) }
    var error by remember(id) { mutableStateOf("") }
    var retry by remember(id) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    var actionBusy by remember(id) { mutableStateOf(false) }
    var actionError by remember(id) { mutableStateOf("") }
    var confirmDelete by remember(id) { mutableStateOf(false) }
    var detailMenu by remember(id) { mutableStateOf(false) }
    var unavailable by remember(id) { mutableStateOf(false) }
    val traceContext = LocalContext.current
    fun trace(stage: String) { pushSequence?.let { PushTrace.record(traceContext, "detail $stage tap=$it") } }
    LaunchedEffect(id, retry, pushSequence) {
        error = ""
        unavailable = false
        if (detail == null) detail = api.cachedDetail(id)
        trace(if (detail == null) "cache_miss" else "cache_hit")
        try {
            trace("request_by_id")
            val fresh = api.mailDetail(id)
            detail = fresh
            onUpdate(fresh.item)
            trace("response_ok")
            if (pushSequence != null && fresh.item.folder == "trash") error = "此邮件已移入已删除文件夹"
        }
        catch (e: CancellationException) { throw e }
        catch (e: ApiException) {
            trace("http_status_${e.code}")
            if (e.code == 401 || e.code == 403) onAuthExpired()
            else if (e.code == 404 || e.code == 410) {
                unavailable = true
                detail = null
                error = "邮件不存在、已删除或当前账号无权查看"
            } else error = "正文加载失败（HTTP ${e.code}）"
        }
        catch (_: Exception) { trace("network_or_parse_error"); error = "离线或同步失败" }
    }
    val actionItem = if (unavailable) null else detail?.item ?: summary
    if (confirmDelete && actionItem != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(if (actionItem.folder == "trash") "彻底删除邮件？" else "删除邮件？") },
            text = { Text(if (actionItem.folder == "trash") "此操作无法撤销。" else "邮件将移至已删除。") },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
            confirmButton = { TextButton(onClick = {
                confirmDelete = false; actionBusy = true; actionError = ""
                scope.launch {
                    try { api.deleteMail(id); onDelete(actionItem) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { actionError = "删除失败，请重试" }
                    finally { actionBusy = false }
                }
            }) { Text("删除", color = d.rose) } }
        )
    }
    Scaffold(
        containerColor = d.reader,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = d.reader,
                    titleContentColor = d.textPrimary,
                    navigationIconContentColor = d.textPrimary,
                    actionIconContentColor = d.textPrimary,
                ),
                title = { Text("邮件详情", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight(650), color = d.textPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack) { LineGlyph("back", "返回", d.textPrimary) }
                },
                actions = {
                    Box {
                        IconButton(onClick = { detailMenu = true }) {
                            Text("⋮", fontSize = 20.sp, modifier = Modifier.semantics {
                                contentDescription = "邮件操作"
                            })
                        }
                        DropdownMenu(detailMenu, onDismissRequest = { detailMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (actionItem?.isStarred == true) "取消星标" else "星标") },
                                enabled = !actionBusy && detail != null,
                                onClick = {
                                    detailMenu = false
                                    val current = actionItem
                                    if (current != null) {
                                        actionBusy = true; actionError = ""
                                        scope.launch {
                                            try {
                                                api.setStarred(id, !current.isStarred)
                                                val updated = current.copy(isStarred = !current.isStarred)
                                                detail = detail?.copy(item = updated)
                                                onUpdate(updated)
                                            } catch (e: CancellationException) { throw e }
                                            catch (_: Exception) { actionError = "星标操作失败，请重试" }
                                            finally { actionBusy = false }
                                        }
                                    }
                                })
                            DropdownMenuItem(text = { Text("删除", color = d.rose) },
                                enabled = !actionBusy && actionItem != null, onClick = {
                                    detailMenu = false; confirmDelete = true
                                })
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = d.reader, tonalElevation = 2.dp) {
                Column(Modifier.navigationBarsPadding()) {
                    if (actionError.isNotEmpty()) Text(actionError, color = d.rose,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    HorizontalDivider(color = d.hairline)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        val mail = detail
                        TextButton(enabled = !actionBusy && mail != null && parseSender(mail.item.sender).second.contains("@"),
                            onClick = { mail?.let { onCompose(draftFor(it, false)) } }) { Text("回复") }
                        TextButton(enabled = !actionBusy && mail != null,
                            onClick = { mail?.let { onCompose(draftFor(it, true)) } }) { Text("转发") }

                    }
                }
            }
        },
    ) { pad ->
        val readerScroll = rememberScrollState()
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            // The header and both body formats share the same vertical scroll surface.
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().fillMaxHeight()
                .verticalScroll(readerScroll)) {
                val item = if (unavailable) null else detail?.item ?: summary
                if (item != null) {
                    val (name, addr) = parseSender(item.sender)
                    val tone = d.toneOf(domainTone(item.recipientDomain.ifEmpty { item.sender }))
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        DecodeText(
                            text = item.subject.ifEmpty { "(无主题)" },
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight(650)),
                            color = d.textPrimary, decodeBg = d.reader, durationMs = 460,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.Top) {
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tone.bg),
                                Alignment.Center) {
                                Text(name.ifEmpty { "?" }.take(1).uppercase(), color = tone.fg,
                                    fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name.ifEmpty { "(未知发件人)" }, fontWeight = FontWeight.SemiBold,
                                    color = d.textPrimary)
                                if (addr.isNotEmpty() && addr != name) Text(addr,
                                    style = MaterialTheme.typography.bodySmall, color = d.textMuted)
                                Text(formatFullDate(item.createdAt),
                                    style = monoTracking(10, FontWeight.Normal, d.textMuted))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("收件人：${item.recipientAddress.ifEmpty { item.recipient }}",
                            style = MaterialTheme.typography.bodySmall, color = d.textSecondary)
                        val attachments = detail?.attachments.orEmpty()
                        if (attachments.isNotEmpty()) AttachmentDownloads(api, id, attachments, onAuthExpired)
                        else if (item.hasAttachments) Text(
                            if (detail == null) "附件信息加载中…" else "服务器未返回附件详情",
                            style = MaterialTheme.typography.bodySmall, color = d.textSecondary)
                    }
                    HorizontalDivider(thickness = 1.dp, color = d.hairline)
                }
                if (error.isNotEmpty()) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(error, color = d.rose, modifier = Modifier.weight(1f))
                        TextButton(onClick = { retry++ }) { Text("重试") }
                    }
                }
                val mail = detail
                if (mail == null) {
                    if (error.isEmpty()) {
                        if (item == null) DetailSkeleton(d)
                        else LinearProgressIndicator(Modifier.fillMaxWidth(), color = d.accent)
                    }
                } else if (mail.bodyHtml.isNotBlank()) {
                    val bgCss = d.reader.toHexRgb()
                    val fgCss = d.textPrimary.toHexRgb()
                    val linkCss = d.accentInk.toHexRgb()
                    val textZoom = (LocalDensity.current.fontScale * 100).roundToInt()
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp),
                        factory = { ctx ->
                            // Wrap-content WebView: the Compose reader owns vertical scrolling.
                            object : WebView(ctx) {
                                override fun onTouchEvent(event: MotionEvent): Boolean {
                                    val handled = super.onTouchEvent(event)
                                    if (event.pointerCount == 1) parent?.requestDisallowInterceptTouchEvent(false)
                                    return handled
                                }
                            }.apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                                isVerticalScrollBarEnabled = false
                                setBackgroundColor(AndroidColor.TRANSPARENT)
                                settings.javaScriptEnabled = false
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.domStorageEnabled = false
                                settings.loadWithOverviewMode = false
                                settings.useWideViewPort = true
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                                    override fun onPageFinished(view: WebView, url: String?) {
                                        view.requestLayout()
                                    }
                                }
                            }
                        },
                        update = { wv ->
                            wv.settings.textZoom = textZoom
                            val html = "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                                "<style>html{background:$bgCss}img,video{max-width:100%!important;height:auto!important}" +
                                "body{font-family:sans-serif;overflow-wrap:anywhere;margin:16px;" +
                                "background:$bgCss;color:$fgCss;line-height:1.55}" +
                                "table{max-width:100%}a{color:$linkCss}</style>" + mail.bodyHtml
                            if (wv.tag != html) {
                                wv.tag = html
                                wv.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                            }
                        },
                        onRelease = { it.destroy() },
                    )
                } else {
                    Text(mail.bodyText.ifEmpty { "(无正文)" }, color = d.textPrimary,
                        modifier = Modifier.fillMaxWidth().padding(16.dp))
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** 颜色转 #RRGGBB（供 WebView 内嵌 HTML 主题背景/文字）。 */
private fun Color.toHexRgb(): String =
    String.format(java.util.Locale.US, "#%06X", 0xFFFFFF and toArgb())

/**
 * 邮件详情加载骨架：克制的 Decode 风格渐变细条（卡片底色 + 电光蓝 soft 扫光），
 * 替代原先的圆形转圈，避免正文区域白闪。
 */
@Composable
private fun DetailSkeleton(d: DecodeColors) {
    val transition = rememberInfiniteTransition(label = "detailShimmer")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "detailShimmerShift",
    )
    val progress = { shift }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp)) {
        ShimmerBlock(d, progress, Modifier.fillMaxWidth(0.72f).height(26.dp), 8.dp)
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShimmerBlock(d, progress, Modifier.size(40.dp), 10.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                ShimmerBlock(d, progress, Modifier.fillMaxWidth(0.42f).height(14.dp), 6.dp)
                Spacer(Modifier.height(8.dp))
                ShimmerBlock(d, progress, Modifier.fillMaxWidth(0.62f).height(11.dp), 5.dp)
            }
        }
        Spacer(Modifier.height(18.dp))
        ShimmerBlock(d, progress, Modifier.fillMaxWidth().height(1.dp), 0.dp)
        Spacer(Modifier.height(18.dp))
        val widths = listOf(1f, 0.96f, 1f, 0.9f, 0.98f, 0.62f)
        widths.forEachIndexed { i, w ->
            ShimmerBlock(d, progress, Modifier.fillMaxWidth(w).height(13.dp), 5.dp)
            if (i != widths.lastIndex) Spacer(Modifier.height(11.dp))
        }
    }
}

@Composable
private fun ShimmerBlock(d: DecodeColors, progress: () -> Float, modifier: Modifier, radius: Dp) {
    Box(
        modifier.clip(RoundedCornerShape(radius)).drawBehind {
            val w = size.width
            if (w <= 0f) return@drawBehind
            drawRect(d.card)
            val cx = -w + progress() * (w * 3f)
            val band = w * 0.9f
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, d.accentSoft, Color.Transparent),
                    startX = cx - band,
                    endX = cx + band,
                ),
                topLeft = Offset.Zero,
                size = size,
            )
        }
    )
}

private data class ComposeDraft(val mailboxId: Long, val recipient: String, val subject: String, val body: String)

private fun draftFor(mail: MailDetail, forward: Boolean): ComposeDraft {
    val item = mail.item
    val prefix = if (forward) "Fwd: " else "Re: "
    val subject = if (item.subject.startsWith(prefix.trim(), ignoreCase = true)) item.subject else prefix + item.subject
    val original = mail.bodyText.ifBlank {
        android.text.Html.fromHtml(mail.bodyHtml, android.text.Html.FROM_HTML_MODE_LEGACY).toString()
    }
    val quote = "\n\n----- 原邮件 -----\n发件人：${item.sender}\n主题：${item.subject}\n\n$original"
    return ComposeDraft(item.mailboxId, if (forward) "" else parseSender(item.sender).second, subject, quote)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComposeScreen(api: Api, draft: ComposeDraft? = null, onDone: (sent: Boolean) -> Unit) {
    val d = LocalDecodeColors.current
    val scope = rememberCoroutineScope()
    var mailboxes by remember { mutableStateOf<List<Mailbox>>(emptyList()) }
    var from by remember { mutableStateOf<Mailbox?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var to by remember { mutableStateOf(draft?.recipient.orEmpty()) }
    var subject by remember { mutableStateOf(draft?.subject.orEmpty()) }
    var body by remember { mutableStateOf(draft?.body.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        try {
            mailboxes = api.mailboxes()
            from = if (draft == null) mailboxes.firstOrNull() else mailboxes.firstOrNull { it.id == draft.mailboxId }
        }
        catch (e: Exception) { error = e.message ?: "加载发件邮箱失败" }
    }
    Scaffold(
        containerColor = d.canvas,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = d.canvas,
                    titleContentColor = d.textPrimary,
                    navigationIconContentColor = d.textPrimary,
                    actionIconContentColor = d.textPrimary,
                ),
                title = { Text("写信", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight(650)) },
                navigationIcon = {
                    IconButton(onClick = { onDone(false) }) { LineGlyph("back", "返回", d.textPrimary) }
                },
                actions = {
                    TextButton(
                        enabled = !busy && from != null && to.isNotBlank() && subject.isNotBlank(),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = d.accentInk,
                            disabledContentColor = d.textFaint,
                        ),
                        onClick = {
                            busy = true; error = ""
                            scope.launch {
                                try { api.send(from!!.id, to, subject, body); onDone(true) }
                                catch (e: Exception) { error = e.message ?: "发送失败"; busy = false }
                            }
                        },
                    ) { Text(if (busy) "发送中…" else "发送", fontWeight = FontWeight.SemiBold) }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = 760.dp).fillMaxWidth().imePadding()
            .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState())) {
            Box {
                OutlinedButton(onClick = { menuOpen = true }, shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = d.textPrimary),
                    border = BorderStroke(1.dp, d.hairline),
                    modifier = Modifier.fillMaxWidth()) {
                    Text("发件人：${from?.address ?: if (mailboxes.isEmpty()) "加载中…" else "请选择"}",
                        style = monoTracking(12, FontWeight.Medium, d.textPrimary))
                }
                DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
                    mailboxes.forEach { mb ->
                        DropdownMenuItem(text = { Text(mb.address) },
                            onClick = { from = mb; menuOpen = false })
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(to, { to = it }, label = { Text("收件人") }, singleLine = true,
                shape = RoundedCornerShape(12.dp), colors = decodeFieldColors(),
                modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(subject, { subject = it }, label = { Text("主题") },
                singleLine = true, shape = RoundedCornerShape(12.dp), colors = decodeFieldColors(),
                modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(body, { body = it }, label = { Text("正文") },
                shape = RoundedCornerShape(12.dp), colors = decodeFieldColors(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp))
            if (error.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(error, color = d.rose)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 设置页（0.3.1）：外观模式 / 视觉风格 / 解码动效开关，切换即时生效并持久化。
// 底部展示当前版本（不暴露内嵌服务器地址；仅未注入且用户手填时展示当前连接）。
// ---------------------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(
    prefs: Prefs,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val d = LocalDecodeColors.current
    var about by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    var diagnostics by remember { mutableStateOf(false) }
    if (about || diagnostics) {
        BackHandler {
            if (preview) preview = false
            else { about = false; diagnostics = false }
        }
        Scaffold(containerColor = d.canvas, topBar = {
            TopAppBar(title = { Text(if (diagnostics) "推送诊断" else "关于 AploaMail") },
                navigationIcon = { IconButton(onClick = {
                    if (preview) preview = false else { about = false; diagnostics = false }
                }) { LineGlyph("back", "返回", d.textPrimary) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = d.canvas))
        }) { insets ->
            Column(Modifier.padding(insets).fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (diagnostics) {
                    val ctx = LocalContext.current
                    var refresh by remember { mutableStateOf(0) }
                    // Read again after explicit refresh; no token, message, address or identifier is rendered.
                    val values = remember(refresh) {
                        listOf(
                            "通知权限" to if (NotificationManagerCompat.from(ctx).areNotificationsEnabled()) "已允许" else "未允许",
                            "FCM 注册" to prefs.pushRegistrationStatus,
                            "最近应用接收" to if (prefs.lastPushReceivedAt > 0L) formatFullDate(Instant.ofEpochMilli(prefs.lastPushReceivedAt).toString()) else "未知",
                            "最近同步成功" to if (prefs.lastListSyncAt > 0L) formatFullDate(Instant.ofEpochMilli(prefs.lastListSyncAt).toString()) else "未知",
                            "最近同步结果" to prefs.lastListSyncStatus,
                            "通知点击链路（脱敏，最近 20 项）" to PushTrace.recent(ctx).ifBlank { "暂无记录" },
                        )
                    }
                    values.forEach { (label, value) ->
                        Text(label, color = d.textSecondary)
                        Text(value, color = d.textPrimary, modifier = Modifier.padding(bottom = 16.dp))
                    }
                    Text("后台系统通知可能不经过应用回调。若系统仅显示通知而未携带 mail_id，无法定位邮件；不记录邮件 ID、内容或 token。", color = d.textMuted)
                    TextButton(onClick = { refresh++ }) { Text("刷新诊断") }
                } else {
                    Box(Modifier.fillMaxWidth().height(110.dp).clickable { preview = !preview },
                        contentAlignment = Alignment.Center) {
                        // Existing packaged Aploa double-ring mark, not a replacement icon.
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(com.aploa.prismmail.R.mipmap.ic_launcher_foreground),
                            contentDescription = "Aploa 标志；点击回看粒子球",
                            modifier = Modifier.size(92.dp))
                    }
                    Text("AploaMail v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleLarge, color = d.textPrimary)
                    Text("构建日期 (UTC)：${BuildConfig.BUILD_DATE_UTC}", color = d.textSecondary)
                    Text("提交：${BuildConfig.BUILD_COMMIT}", color = d.textSecondary)
                    Text("许可：私有仓库未声明公开许可", color = d.textSecondary)
                    Text("点击标志回看首次引导", color = d.textMuted)
                    if (preview) {
                        val previewSize = minOf(LocalConfiguration.current.screenWidthDp.dp * 0.72f, 280.dp)
                        GlyphSphere(Modifier.align(Alignment.CenterHorizontally).size(previewSize),
                            d.accent, LocalDecodeMotion.current)
                    }
                }
            }
        }
        return
    }

    Scaffold(
        containerColor = d.canvas,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = d.canvas,
                    titleContentColor = d.textPrimary,
                    navigationIconContentColor = d.textPrimary,
                ),
                title = { Text("设置", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight(650)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { LineGlyph("back", "返回", d.textPrimary) }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(6.dp))
            SettingsSection("外观模式 · APPEARANCE")
            SettingsOption(
                title = "跟随系统",
                subtitle = "深浅色随系统设置自动切换",
                selected = settings.appearance == AppearanceMode.SYSTEM,
            ) { onSettingsChange(settings.copy(appearance = AppearanceMode.SYSTEM)) }
            Spacer(Modifier.height(8.dp))
            SettingsOption(
                title = "浅色",
                subtitle = "始终使用浅色界面",
                selected = settings.appearance == AppearanceMode.LIGHT,
            ) { onSettingsChange(settings.copy(appearance = AppearanceMode.LIGHT)) }
            Spacer(Modifier.height(8.dp))
            SettingsOption(
                title = "深色",
                subtitle = "始终使用深色界面",
                selected = settings.appearance == AppearanceMode.DARK,
            ) { onSettingsChange(settings.copy(appearance = AppearanceMode.DARK)) }

            Spacer(Modifier.height(22.dp))
            SettingsSection("视觉风格 · STYLE")
            SettingsOption(
                title = "Decode 极客",
                subtitle = "电光蓝、等宽点缀、刻度条与字符解码动效",
                selected = settings.visualStyle == VisualStyle.DECODE,
            ) { onSettingsChange(settings.copy(visualStyle = VisualStyle.DECODE)) }
            Spacer(Modifier.height(8.dp))
            SettingsOption(
                title = "简约经典",
                subtitle = "中性柔和色板、常规无衬线排版，关闭字符解码动效",
                selected = settings.visualStyle == VisualStyle.CLASSIC,
            ) { onSettingsChange(settings.copy(visualStyle = VisualStyle.CLASSIC)) }

            Spacer(Modifier.height(22.dp))
            SettingsSection("动效 · MOTION")
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(d.card)
                    .border(1.dp, d.hairline, RoundedCornerShape(12.dp))
                    .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Decode 解码动效", color = d.textPrimary,
                        fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (settings.visualStyle == VisualStyle.DECODE)
                            "字符解码、开屏动效与球体旋转；可关闭省电"
                        else "简约经典风格下自动关闭",
                        style = MaterialTheme.typography.bodySmall,
                        color = d.textMuted,
                    )
                }
                Switch(
                    checked = settings.decodeFx,
                    onCheckedChange = { onSettingsChange(settings.copy(decodeFx = it)) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = d.btnPrimaryText,
                        checkedTrackColor = d.accent,
                        uncheckedThumbColor = d.textMuted,
                        uncheckedTrackColor = d.bgActive,
                        uncheckedBorderColor = d.hairline,
                    ),
                )
            }

            Spacer(Modifier.height(30.dp))
            TextButton(onClick = { about = true }) { Text("关于 AploaMail") }
            TextButton(onClick = { diagnostics = true }) { Text("推送诊断") }
            HorizontalDivider(color = d.hairline)
            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("AploaMail v${BuildConfig.VERSION_NAME}",
                    style = monoTracking(12, FontWeight.Medium, d.textMuted))
                if (Prefs.DEFAULT_SERVER.isBlank() && prefs.server.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("当前连接：${prefs.server}",
                        style = monoTracking(11, FontWeight.Normal, d.textFaint))
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun SettingsSection(label: String) {
    val d = LocalDecodeColors.current
    Text(label, style = monoTracking(10, FontWeight.Medium, d.textMuted),
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
}

@Composable
private fun SettingsOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val d = LocalDecodeColors.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (selected) d.accentSoft else d.card)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) d.accent else d.hairline, shape)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = d.textPrimary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = d.textMuted)
        }
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = d.accent,
                unselectedColor = d.textMuted,
            ),
        )
    }
}

