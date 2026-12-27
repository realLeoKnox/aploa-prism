# AploaMail Android（0.4.0 · Decode 主题）

Kotlin + Jetpack Compose 原生客户端（包名 `com.aploa.prismmail`，应用显示名 **AploaMail**），单 Activity，minSdk 26 / targetSdk 34。0.2.0 起包名即 `com.aploa.prismmail`；0.3.0 将显示名改为 `AploaMail` 并换上 Decode 主题（浅色 Day / 深色 Night）；0.3.1（versionCode 7）加入首次启动引导、冷启动开屏、可折叠搜索、Decode 标题动效与主题设置页。

> 0.4.0（versionCode 8）：P0：保留原有短开屏和标题 Decode 动效，后台加载并行，使用账户/会话隔离的 AES-GCM Android Keystore 邮件缓存（最多 20 条记录，每条最多 512 KiB），离线保留已缓存内容，详情标题先显示。P1：统一线性导航图标、搜索提交和退出恢复、收件域标签、详情快捷操作与回复/转发草稿。P2 候选：关于页显示版本、构建日期、短提交号及许可状态，标志可手动回看球体；推送诊断显示权限、注册状态和最近接收/同步时间，不显示凭据。

**服务器地址不写进源码与仓库**：默认值在构建期注入——优先级 `PRISM_SERVER` 环境变量 > `-PprismServer=...` 属性 > `local.properties` 里的 `prismServer` > 空字符串。注入值经引号/反斜杠转义后写入 `BuildConfig.DEFAULT_SERVER`。
- 注入了内嵌地址时，登录页**完全不显示服务器地址输入框**（仅账号、密码与登录按钮，内部直接使用 `BuildConfig.DEFAULT_SERVER`）；抽屉与设置页也不展示内嵌地址。
- 未注入（空包）时，登录页才显示手动服务器地址输入框作为兜底，设置页底部显示手填的当前连接。

## 功能
- 首次启动引导（仅一次）：SharedPreferences `onboarding_done`（默认 false）。极简全屏引导页：顶部原生 Compose `Canvas` 绘制的缓慢旋转 3D 电光蓝字符球（移植自 `DecodeField.vue` `mode="sphere"`，golden spiral 340 点、`@#*{}<>/+=●▲` 与圆点、深度 alpha 与缩放），标题 `Welcome to AploaMail` 用 `DecodeText` 逐字解码落定，底部「开始使用」按钮持久化 `onboarding_done = true` 进入日常流程。
- 日常冷启动：恢复已完成首次引导后的品牌开屏（480ms + 180ms 淡出）；缓存列表、会话校验和网络同步在开屏下并行，不等待网络。系统启动底色跟随系统日/夜主题。
- 登录：`POST /api/auth/login`，保存 `prism_session` cookie（SharedPreferences），启动时 `GET /api/auth/me` 校验会话；请求带 `X-Requested-With: prismmail`（后端据此允许 mark_read/force_sync）。
- 域分类抽屉：`GET /api/recipient-domains` 域→原始收件地址树（计数/未读），点选后以 `recipient_domain` / `recipient_address` 过滤；另含文件夹（收件箱/星标/已发送/草稿箱/已删除）、底部「⚙ 设置」入口与退出登录。展开域的收件人列表带 `AnimatedVisibility` 展开/收起动画。
- 邮件列表：`GET /api/mails?folder&limit&offset&search&recipient_*`，分页（滚动到底/加载更多）+ 下拉刷新。顶部有等宽状态信息条（未读 · 域数 · 同步状态）；Decode 风格显示 1dp 细刻度线，简约经典风格改为普通细分割线。
- 搜索：顶栏平时只放一个 🔍 放大镜图标（与 ⚙ 设置图标）；点击 🔍 用 `AnimatedVisibility` 平滑展开搜索输入框并自动聚焦（`FocusRequester`），输入后点文本框尾部放大镜或键盘搜索键应用（`search` 参数：主题/发件人/收件人/预览/正文）；点 ✕ 或返回键清空并收起。退出搜索时还原原文件夹、收件域和滚动位置；旧查询响应不会覆盖新查询。
- 邮件详情：`GET /api/mails/{id}`，详情立即复用列表摘要填充主题、发件人及时间，正文独立加载；实际邮件主题恢复原有 Decode 动效，顶部「邮件详情」保持静态；主题、发件人、收件人和附件随正文一起滚动。HTML 用 WebView 渲染（禁用 JavaScript、禁文件/内容访问、禁 DOM storage、拦截跳转），无 HTML 时显示纯文本；附件支持经会话认证的下载、系统文档选择器保存与打开，详见 [附件下载](docs/attachment-download.md)。
- 写信：发件邮箱来自 `GET /api/mailboxes/grouped`，发送 `POST /api/mails {mailbox_id, recipient, subject, body_text}`。
- 一键已读 / 一键删除：列表顶部 ⋮ 菜单（当前文件夹+域筛选范围）；搜索状态下搜索框下方另有关键词批量入口（`search` 叠加当前文件夹/域筛选）。确认框先同参数 `dry_run:true` 拿 `matched_count` 显示封数（已读为未读数、删除为总数，`permanent` 标明删除语义），确认后去掉 `dry_run` 执行 `POST /api/mails/bulk-read|bulk-delete {folder,search,recipient_domain,recipient_address}`，路径集中在 `Api.kt` 的 `ApiPaths`。
- 左滑操作：邮件行左滑露出已读/星标/删除（`PATCH/DELETE /api/mails/{id}`，乐观更新、失败回滚；开合带 spring 弹性回弹，打开态 1.5dp 强调色描边）；删除带 Snackbar 撤销（PATCH folder 回原文件夹）；已删除文件夹里左滑删除是彻底删除、先弹确认。
- 列表根页面按返回弹退出确认（防误触）；搜索展开时返回先收起搜索；抽屉/详情/写信/设置返回行为不变。
- FCM 推送：`PrismFcmService`（FirebaseMessagingService）接收并弹通知（点击打开 App，带 mail_id 直达详情）；登录后及 token 刷新时向 `POST /api/devices/register {token, platform:"android"}` 上报。
  - 推送需部署端支持设备注册及 FCM 发送；线上发送载荷待核验。通知直达必须携带有效的 `data.mail_id`。详见 [P0 通知路由与真实 FCM 验收](docs/notification-routing.md)。

## 主题与设置（立即生效并持久化）
从顶栏 ⚙ 图标或抽屉底部「⚙ 设置」打开设置页：
- **外观模式**：`跟随系统`（默认）/ `浅色` / `深色`（对应 `system` / `light` / `dark`）。
- **视觉风格**：`Decode 极客`（默认：电光蓝、等宽点缀、刻度条、字符解码动效）/ `简约经典`（中性柔和色板、常规无衬线排版、关闭字符解码动效）。
- **动效开关**：`Decode 解码动效`（开启 / 关闭，默认开启；关闭后字符解码改为淡入，便于省电或嫌花哨时关闭）。
- 底部展示当前版本 `AploaMail v0.4.0`；不暴露内嵌服务器地址，仅在 `DEFAULT_SERVER` 为空且用户手填时展示当前连接。

### 色板与排版
- 令牌集中在 `app/src/main/java/com/aploa/prismmail/DecodeTheme.kt`（`DecodeColors`、`LocalDecodeColors`、`LocalDecodeMotion`、`DecodeTheme`、`AppearanceMode`、`VisualStyle`）。
- **Decode 极客 · Day**：画布 `#EAECEF`、面板/阅读区 `#FFFFFF`、卡片 `#F2F3F5`、细描边 `#14121212`、正文 `#121212`、次要 `#55595F`、弱化 `#8D9390`、电光蓝强调 `#1783FF`（ink `#0A63C9`、soft `rgba(23,131,255,0.09)`）、主按钮 `#121212` 底白字。
- **Decode 极客 · Night**：画布 `#101113`、面板/阅读区 `#18191B`、卡片 `#222326`、细描边 `#12FFFFFF`、正文 `#EEEFF1`、次要 `#A9ADB3`、弱化 `#7B8086`、电光蓝强调 `#1A8BFF`（ink `#6FB4FF`、soft `rgba(26,139,255,0.14)`）、主按钮 `#EEEFF1` 底墨黑字。
- **简约经典**：低饱和石板灰蓝强调色（Day `#5B6B82` / Night `#9AAFCC`）、中性米白/炭黑底、柔和粉彩；`monoTracking(...)` 改为常规无衬线（仍保留 tnum）；不显示刻度条与字符解码动效。
- 文件夹符号沿用 Decode FOLDER_LOOK（收件箱 `@`、星标 `★`、已发送 `↗`、草稿箱 `✎`、已删除 `×`）。
- 克制动效：列表项入场 stagger 淡入（每封只播一次）、未读圆点电光蓝呼吸脉冲、左滑 spring 回弹、域抽屉收件人列表 `AnimatedVisibility` 展开/收起。

## 启用 FCM（替换占位）
1. Firebase Console 建项目 → 添加 Android 应用，包名 `com.aploa.prismmail`。
2. 下载真实 `google-services.json` 放到 `app/google-services.json`（仓库根有 `google-services.json.example` 说明格式；真实文件已在 .gitignore）。
3. 重新构建：`app/build.gradle.kts` 检测到该文件才 apply `com.google.gms.google-services` 插件；没有它也能正常构建运行，只是 Firebase 不初始化、拿不到 token、推送不工作。

## 构建
需要 JDK 17 + Android SDK（platform 34、build-tools 34.0.0）。
```bash
export JAVA_HOME=/path/to/jdk17
echo "sdk.dir=/path/to/android-sdk" > local.properties
# 可选：把服务器默认值注入 APK（不要提交 local.properties）
echo "prismServer=https://your-mail-host.example" >> local.properties
# 或者：PRISM_SERVER=https://your-mail-host.example ./gradlew assembleDebug
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```
本机开发环境里 JDK/SDK 放在 `tools/` 与 `sdk/`（均已 gitignore，可删）。

GitHub Actions：`.github/workflows/build-apk.yml` 在 push 到 `main`、`dot/android-ux-feedback` 或手动触发时构建 Debug APK，`PRISM_SERVER` secret 通过环境变量注入，`GOOGLE_SERVICES_JSON` secret 存在时写入 `app/google-services.json` 启用 FCM；产物作为 `AploaMail-debug-apk` artifact 上传（保留 14 天）。反馈分支要求两个 Secrets 均存在且验证已生成默认服务器和 Firebase 资源；单独的 `dot-ux-regression.yml` 使用无配置 APK 与合成邮件验证缓存及布局，不作为日常使用包。

正式发布使用 [Release 工作流](.github/workflows/release-android.yml)：注入服务器与 FCM 配置，运行单元测试和 Lint，使用固定 keystore 签名 Release APK，校验签名与版本，再创建 GitHub Release。配置方法见 [发布指南](docs/releasing.md)。

## 未验证 / 已知限制
- 反馈分支布局回归覆盖 320×640、412×915、800×480（160 dpi；宽屏 1.3 倍字号）模拟器；具体通过情况以对应 Actions 报告为准。真实后端登录与 FCM 到达需另行验证。
- 会话 cookie 明文存 SharedPreferences（MVP 取舍，正式版应改 EncryptedSharedPreferences/Keystore）；`allowBackup=false`。
- 回复全部及发件身份（identity_id）选择未做；普通回复/转发预填可编辑草稿（转发 HTML 转纯文本，不自动发送或附带附件）。
- 服务器地址仅支持 https（`usesCleartextTraffic=false`），本地 http 调试需改 Manifest。

## 仓库说明
- `app/google-services.json` 不进仓库（.gitignore 覆盖），克隆后自备：Firebase Console 下载后放到 `app/` 下。
- 图标为 40 张 Aploa 官方日/夜 PNG（`res/mipmap-{mdpi..xxxhdpi}/` 与 `res/mipmap-night-*/`，各含 `ic_launcher` / `ic_launcher_round` / `ic_launcher_foreground` / `ic_launcher_monochrome`），自适应图标在 `res/mipmap-anydpi-v26/` 引用；无矢量占位图。
- `gradle/wrapper/gradle-wrapper.jar` 未随仓库提交；GitHub Actions 用 `gradle/actions/setup-gradle@v4` 兜底，本地首次构建请先运行 `gradle wrapper`（或直接用系统 Gradle 8.7）。

