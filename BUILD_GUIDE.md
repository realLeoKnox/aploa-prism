# AploaMail 构建指南（给 Codex / 构建者）

## 背景

- 私人包仓库：realLeoKnox/aploa-prism（私有），包名 com.aploa.prismmail，显示名 AploaMail
- 当前代码版本 0.3.0（versionCode 6）：Decode 主题（电光蓝 #1783FF / 墨黑、等宽点缀、状态信息条、动效、选中描边）
- 代码已写完但未经编译验证（原构建环境 Gradle daemon loopback 故障）。语法风险点：AnimatedVisibility 包裹抽屉收件人列表的括号配平、StaggerIn 的 itemsIndexed 改动。编译报错请直接修复，不要回退功能。

## 环境要求

- JDK 17
- Android SDK：platform 34、build-tools 34+，ANDROID_HOME 指向 SDK，local.properties 写 sdk.dir
- Gradle 8.7（wrapper 已含；gradle-wrapper.jar 若仓库缺失，用 gradle wrapper --gradle-version 8.7 重新生成）

## 构建前准备

1. google-services.json（FCM 推送）不在仓库里：从 Leo 处获取，放到 app/google-services.json。没有它也能构建运行，只是无推送（build.gradle.kts 已做条件判断）。
2. 图标 PNG（mipmap 各密度）若仓库缺失：从 Leo 处获取 aploa logo 图标包，或按 README 说明重新生成（近白 #FAFAF8 底 + aploa symbol，深色版反白）。
3. 默认服务器构建时注入，禁止硬编码进仓库。三种方式任选（优先级从高到低）：
   - 环境变量：`export PRISM_SERVER=<Leo 的服务器地址>`（向 Leo 索取）
   - 命令行：`./gradlew assembleDebug -PprismServer=<地址>`
   - local.properties 加 `prismServer=<地址>`（该文件已 gitignore）

## 构建命令

```bash
./gradlew assembleDebug
```

APK 输出：app/build/outputs/apk/debug/app-debug.apk

## 验证清单

- [ ] 编译通过，无 error
- [ ] aapt 验证包名 com.aploa.prismmail、versionName 0.3.0、label AploaMail
- [ ] 安装后登录、列表、域抽屉、左滑、批量已读/删除、退出确认正常
- [ ] 深色模式色板正常

## 交付

APK 文件 + 大小 + SHA256 发回 Leo。构建修复若有代码改动，提交回 aploa-prism 仓库（作者 Leo Knox <99609019+realLeoKnox@users.noreply.github.com>）。
