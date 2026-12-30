# AploaMail

**AploaMail** 是一款 Kotlin + Jetpack Compose 原生 Android 邮件客户端（包名 `com.aploa.prismmail`，minSdk 26 / targetSdk 34），采用标志性的 **Decode 主题**（电光蓝、等宽点缀、字符解码动效），支持 FCM 推送、加密离线缓存与附件下载。

[![Release](https://img.shields.io/badge/release-v0.4.0-1783FF)](https://github.com/realLeoKnox/aploa-prism/releases/tag/v0.4.0)
[![License](https://img.shields.io/badge/license-MITNC--1.0%20(source--available)-55595F)](./LICENSE)
[![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84)](https://developer.android.com/)

> 当前版本 **v0.4.0**（versionCode 8）。许可：[MIT + NO CLAUDE License (MITNC-1.0)](./LICENSE)（`LicenseRef-MITNC-1.0`，source-available，非 OSI 开源协议），允许宽松使用，但明确排除 Anthropic, PBC 及其关联公司与 Claude 产品/服务使用。

## 界面预览

> 截图来自 v0.3.1；敏感内容已脱敏。

| 欢迎引导 | 登录 | 收件箱 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/01-welcome.jpg" width="240" alt="首次启动引导：3D 字符球"><br>首次启动引导：3D 字符球与解码标题 | <img src="docs/screenshots/02-login.jpg" width="240" alt="登录页"><br>登录页（已注入默认服务器时） | <img src="docs/screenshots/03-inbox.jpg" width="240" alt="收件箱列表"><br>收件箱：状态信息条与邮件列表 |
| **域分类抽屉** | **邮件详情** | **外观与动效设置** |
| <img src="docs/screenshots/04-drawer.jpg" width="240" alt="域分类抽屉"><br>文件夹与收件域分类（未读 / 总数） | <img src="docs/screenshots/05-detail.jpg" width="240" alt="邮件详情"><br>邮件详情：HTML 正文、回复与转发 | <img src="docs/screenshots/06-settings.jpg" width="240" alt="设置页"><br>外观模式、视觉风格与解码动效 |

## 核心特性

### 界面与体验
- **首次启动引导**：全屏 Compose `Canvas` 绘制的 3D 电光蓝字符球（golden spiral 340 点缓慢旋转），标题 `Welcome to AploaMail` 以 `DecodeText` 逐字解码落定；点「开始使用」后写入 `onboarding_done`，之后不再重复。
- **冷启动开屏**：品牌开屏 480ms + 180ms 淡出，缓存列表、会话校验与网络同步在开屏下并行，不阻塞启动。
- **双视觉风格与深浅色**：外观可选 `跟随系统 / 浅色 / 深色`；视觉风格可选 `Decode 极客`（电光蓝、等宽点缀、刻度条、字符解码动效）或 `简约经典`（中性柔和色板、常规无衬线排版、关闭解码动效）；可单独关闭解码动效（改为淡入）。设置即时生效并持久化。
- **关于页**：显示版本、构建日期、短提交号与许可状态；应用标志可手动回看字符球。

### 邮件与缓存
- **缓存优先与离线缓存**：后台加载并行；使用按账户/会话隔离的 AES-GCM + Android Keystore 邮件缓存（最多 20 条记录，每条最多 512 KiB），离线时可阅读已缓存内容，详情标题先以列表摘要显示。
- **域分类抽屉**：文件夹（收件箱 / 星标 / 已发送 / 草稿箱 / 已删除）与 域 → 收件地址 树（计数 / 未读），点选后按 `recipient_domain` / `recipient_address` 过滤，展开收件地址带展开动画。
- **邮件列表与分页**：滚动到底加载更多、下拉刷新；顶部等宽状态信息条显示未读 · 域数 · 同步状态。
- **可折叠搜索**：顶栏放大镜平滑展开搜索框并自动聚焦，输入后回车或点放大镜应用（覆盖主题 / 发件人 / 收件人 / 预览 / 正文）；点 ✕ 或返回键清空收起，并还原原文件夹、域筛选与滚动位置，旧查询响应不会覆盖新查询。
- **批量操作**：顶部 ⋮ 菜单一键已读 / 一键删除（先 `dry_run` 预览封数再确认执行）；搜索状态下另有关键词批量入口。
- **左滑快捷操作**：已读 / 星标 / 删除，乐观更新、失败回滚；删除带 Snackbar 撤销；已删除文件夹中的彻底删除先弹确认。
- **邮件详情**：立即用列表摘要填充主题、发件人与时间，正文独立加载；HTML 在加固 WebView 中渲染（禁用 JavaScript、文件/内容访问、DOM storage，拦截跳转），无 HTML 时回退纯文本；主题、发件人、收件人与附件随正文一起滚动。
- **写信与回复**：从分组邮箱列表选择发件邮箱；支持回复 / 转发预填可编辑草稿。
- **附件**：同源会话鉴权下载，流式写入私有临时文件，经系统文档选择器（SAF）保存并可交给外部应用打开；拒绝重定向与非附件响应，绝不在 WebView 中加载或执行附件。
- **返回行为**：列表根页面按返回弹退出确认（防误触）；搜索展开时返回先收起搜索。

### 推送
- **FCM 推送**：`PrismFcmService` 接收消息并弹出独立通知，点击携带有效 `data.mail_id` 的通知可直达对应邮件详情；登录后及 token 刷新时向 `POST /api/devices/register {token, platform: "android"}` 上报。
- **推送诊断**：设置 → 推送诊断显示通知权限、注册状态及最近接收 / 同步时间，不显示 token 等凭据。

### 网络与接口
- 登录调用 `POST /api/auth/login`，会话 cookie 保存于 `prism_session`，启动时以 `GET /api/auth/me` 校验；请求携带 `X-Requested-With: prismmail`。
- 其余接口：`GET /api/recipient-domains`、`GET /api/mails`、`GET /api/mails/{id}`、`PATCH/DELETE /api/mails/{id}`、`POST /api/mails`、`POST /api/mails/bulk-read|bulk-delete`、`GET /api/mailboxes/grouped`。

## 快速下载与安装

- **最新 Release**：[AploaMail v0.4.0](https://github.com/realLeoKnox/aploa-prism/releases/tag/v0.4.0)
  - APK：[AploaMail-v0.4.0.apk](https://github.com/realLeoKnox/aploa-prism/releases/download/v0.4.0/AploaMail-v0.4.0.apk)（约 7.8 MB）
  - 校验：[SHA256SUMS](https://github.com/realLeoKnox/aploa-prism/releases/download/v0.4.0/SHA256SUMS) · [signing-cert-sha256.txt](https://github.com/realLeoKnox/aploa-prism/releases/download/v0.4.0/signing-cert-sha256.txt)
- **系统要求**：Android 8.0（API 26）及以上。
- **安装注意**：v0.4.0 使用固定发布签名，与更早版本使用的临时 Debug 签名不同，**可能无法直接覆盖安装**。请保留旧应用数据，不要为升级盲目卸载或清除本地数据；此后版本沿用同一发布签名，可正常覆盖升级。

## 本地构建与配置

需要 **JDK 17** + **Android SDK**（platform 34、build-tools 34.0.0），以及 **Gradle 8.7**。

```bash
export JAVA_HOME=/path/to/jdk17
echo "sdk.dir=/path/to/android-sdk" > local.properties

# 可选：把默认服务器地址注入 APK（不要提交 local.properties）
./gradlew assembleDebug -PprismServer=https://mail.example.com
# 或者：PRISM_SERVER=https://mail.example.com ./gradlew assembleDebug

./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

> 仓库未提交 `gradle/wrapper/gradle-wrapper.jar`。本地首次构建请先运行 `gradle wrapper --gradle-version 8.7` 生成 wrapper，或直接使用系统 Gradle 8.7（`gradle assembleDebug`）。

### 默认服务器地址（构建期注入）

服务器地址不写进源码与仓库，构建时按以下优先级读取并写入 `BuildConfig.DEFAULT_SERVER`：

1. `PRISM_SERVER` 环境变量
2. `-PprismServer=...` Gradle 属性
3. `local.properties` 中的 `prismServer`
4. 空字符串

- 注入了默认地址时，登录页只显示账号、密码与登录按钮，不显示服务器地址输入框；抽屉与设置页也不展示该地址。
- 未注入（空包）时，登录页显示服务器地址输入框作为兜底，设置页底部显示手填的当前连接。

### 启用 FCM 推送

1. 在 [Firebase Console](https://console.firebase.google.com/) 新建项目 → 添加 Android 应用，包名 `com.aploa.prismmail`。
2. 下载真实 `google-services.json` 放到 `app/google-services.json`（格式示例见 [`google-services.json.example`](google-services.json.example)；真实文件已在 `.gitignore` 中）。
3. 重新构建：检测到该文件才会应用 `com.google.gms.google-services` 插件；没有它也能正常构建运行，只是 Firebase 不初始化、拿不到 token、推送不工作。

### GitHub Actions

- **Build AploaMail APK**（`.github/workflows/build-apk.yml`）：push 到 `main` 或手动触发，构建 Debug APK 并上传 `AploaMail-debug-apk` artifact（保留 14 天）。仓库 Secrets 中 `GOOGLE_SERVICES_JSON`（可选）存在时写入 `app/google-services.json` 启用 FCM，`PRISM_SERVER` 通过环境变量注入。
- **Release AploaMail Android**（`.github/workflows/release-android.yml`）：push 到 `main` 且改动 `app/build.gradle.kts` 或工作流本身时（或手动触发），运行单元测试与 Lint、以固定 keystore 签名 Release APK、校验签名 / 包名 / 版本 / 资源后创建 GitHub Release。所需 Secrets 与配置见 [发布指南](docs/releasing.md)。

### 文档

- [正式版发布](docs/releasing.md)
- [附件下载与排查](docs/attachment-download.md)
- [通知路由与 FCM 验收](docs/notification-routing.md)
- [v0.4.0 发布说明](docs/releases/v0.4.0.md)

## 已知限制

- 会话 cookie 明文存于 SharedPreferences（MVP 取舍，正式版应改为 EncryptedSharedPreferences / Keystore）；`allowBackup=false`。
- 服务器地址仅支持 HTTPS（`usesCleartextTraffic=false`），本地 `http` 调试需修改 Manifest。
- 回复全部与发件身份（`identity_id`）选择尚未实现；普通回复 / 转发仅生成可编辑的预填草稿，不自动发送或附带附件（转发时 HTML 会转为纯文本）。
- 真实 FCM 送达依赖部署端支持设备注册与发送，通知直达需携带有效的 `data.mail_id`。
- 附件下载依赖服务端返回附件元数据与同源下载接口；若服务端只返回 `has_attachments` 而不返回附件详情，客户端会显示明确提示。

## License

本项目采用 **[MIT + NO CLAUDE License (MITNC-1.0)](./LICENSE)**（SPDX：`LicenseRef-MITNC-1.0`）。

- 基于 MIT 式宽松条款：任何人都可以免费使用、复制、修改、合并、发布、分发、再许可和/或销售本软件及其衍生作品，只需保留版权与许可声明并向下游传递同样的排除条款。
- **明确排除 Anthropic, PBC 及其关联公司、Claude 产品/服务（包括 Claude Code、ClaudeBot、Claude-Web 等）以及为其行事的代理、承包商**：不授予其任何使用、复制、抓取、训练、评估或分发本作品的权利。
- 因包含上述排除条款，本协议属于 **source-available** 协议，**不是 OSI 认可的开源协议**。完整条款以根目录 [`LICENSE`](./LICENSE) 为准。
