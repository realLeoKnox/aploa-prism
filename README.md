# PrismMail Android (MVP)

Kotlin + Jetpack Compose 原生客户端，单 Activity，minSdk 26 / targetSdk 34。
默认服务器构建时注入（PRISM_SERVER 环境变量 / -PprismServer / local.properties 的 prismServer，登录页可改）。

## 功能
- 登录：`POST /api/auth/login`，保存 `prism_session` cookie（SharedPreferences），启动时 `GET /api/auth/me` 校验会话；请求带 `X-Requested-With: prismmail`（后端据此允许 mark_read/force_sync）。
- 域分类抽屉：`GET /api/recipient-domains` 域→原始收件地址树（计数/未读），点选后以 `recipient_domain` / `recipient_address` 过滤；另含文件夹（收件箱/星标/已发送/草稿箱/已删除）。
- 邮件列表：`GET /api/mails?folder&limit&offset&search&recipient_*`，分页（滚动到底/加载更多）+ 下拉刷新。
- 邮件详情：`GET /api/mails/{id}`，HTML 用 WebView 渲染（禁用 JavaScript、禁文件/内容访问、禁 DOM storage、拦截跳转），无 HTML 时显示纯文本；附件仅列名称（下载未做）。
- 写信：发件邮箱来自 `GET /api/mailboxes/grouped`，发送 `POST /api/mails {mailbox_id, recipient, subject, body_text}`。
- 搜索：列表顶部搜索框，走 `search` 参数（主题/发件人/收件人/预览/正文）。
- 一键已读 / 一键删除：列表顶部 ⋮ 菜单（当前文件夹+域筛选范围）；搜索状态下搜索框下方另有关键词批量入口（`search` 叠加当前文件夹/域筛选）。确认框先同参数 `dry_run:true` 拿 `matched_count` 显示封数（已读为未读数、删除为总数，`permanent` 标明删除语义），确认后去掉 `dry_run` 执行 `POST /api/mails/bulk-read|bulk-delete {folder,search,recipient_domain,recipient_address}`，路径集中在 `Api.kt` 的 `ApiPaths`。
- 左滑操作：邮件行左滑露出已读/星标/删除（`PATCH/DELETE /api/mails/{id}`，乐观更新、失败回滚）；删除带 Snackbar 撤销（PATCH folder 回原文件夹）；已删除文件夹里左滑删除是彻底删除、先弹确认。
- 列表根页面按返回弹退出确认（防误触）；抽屉/详情/写信返回行为不变。
- FCM 推送：`PrismFcmService`（FirebaseMessagingService）接收并弹通知（点击打开 App，带 mail_id 直达详情）；登录后及 token 刷新时向 `POST /api/devices/register {token, platform:"android"}` 上报。
  - 注意：当前后端（prism-mail-audit）**尚无** `/api/devices/register` 接口，上报会 404 并被容错忽略；后端需新增该接口并用 FCM HTTP v1 发送，推送才真正通。

## 启用 FCM（替换占位）
1. Firebase Console 建项目 → 添加 Android 应用，包名 `com.aploa.prismmail`。
2. 下载真实 `google-services.json` 放到 `app/google-services.json`（仓库根有 `google-services.json.example` 说明格式；真实文件已在 .gitignore）。
3. 重新构建：`app/build.gradle.kts` 检测到该文件才 apply `com.google.gms.google-services` 插件；没有它也能正常构建运行，只是 Firebase 不初始化、拿不到 token、推送不工作。

## 构建
需要 JDK 17 + Android SDK（platform 34、build-tools 34.0.0）。
```bash
export JAVA_HOME=/path/to/jdk17
export PRISM_SERVER=https://your-prism-server.example
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```
本机开发环境里 JDK/SDK 放在 `tools/` 与 `sdk/`（均已 gitignore，可删）。

## 未验证 / 已知限制
- 未在真机/模拟器运行验证（构建机无设备）；登录、列表、WebView 渲染、FCM 均未实测。
- 会话 cookie 明文存 SharedPreferences（MVP 取舍，正式版应改 EncryptedSharedPreferences/Keystore）；`allowBackup=false`。
- 附件下载、回复/转发、发件身份（identity_id）选择未做。
- 服务器地址仅支持 https（`usesCleartextTraffic=false`），本地 http 调试需改 Manifest。

## 仓库说明
- `app/google-services.json` 不进仓库（.gitignore 覆盖），克隆后自备：Firebase Console 下载后放到 `app/` 下。
- 图标 PNG（mipmap 各密度）与 `gradle/wrapper/gradle-wrapper.jar` 为二进制文件，未随源码快照推送；本地工程有完整副本，克隆后需自行补齐图标资源并运行 `gradle wrapper` 生成 wrapper jar。
