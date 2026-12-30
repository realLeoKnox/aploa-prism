# AploaMail 构建指南

## 背景

- 仓库：realLeoKnox/aploa-prism（公开），包名 com.aploa.prismmail，显示名 AploaMail
- 当前代码版本 0.4.0（versionCode 8）：Decode 主题（电光蓝 #1783FF / 墨黑、等宽点缀、状态信息条、动效、选中描边）
- 编译报错请直接修复，不要回退已有功能。

## 环境要求

- JDK 17
- Android SDK：platform 34、build-tools 34+，ANDROID_HOME 指向 SDK，local.properties 写 sdk.dir
- Gradle 8.7（wrapper 已含；gradle-wrapper.jar 若仓库缺失，用 gradle wrapper --gradle-version 8.7 重新生成）

## 构建前准备

1. google-services.json（FCM 推送）不在仓库里：按自己的 Firebase 项目生成后放到 app/google-services.json（步骤见 README「启用 FCM」）。没有它也能构建运行，只是无推送（build.gradle.kts 已做条件判断）。
2. 图标 PNG（mipmap 各密度）已随仓库提供，位于 app/src/main/res/mipmap-*；如需重新生成，按 README 说明（近白 #FAFAF8 底 + aploa symbol，深色版反白）。
3. 默认服务器地址在构建时注入，不写进源码与仓库。三种方式任选（优先级从高到低）：
   - 环境变量：`export PRISM_SERVER=https://your-prism-server.example`
   - 命令行：`./gradlew assembleDebug -PprismServer=https://your-prism-server.example`
   - local.properties 加 `prismServer=https://your-prism-server.example`（该文件已 gitignore）

## 构建命令

```bash
./gradlew assembleDebug
```

APK 输出：app/build/outputs/apk/debug/app-debug.apk

## 验证清单

- [ ] 编译通过，无 error
- [ ] aapt 验证包名 com.aploa.prismmail、versionName 0.4.0、label AploaMail
- [ ] 安装后登录、列表、域抽屉、左滑、批量已读/删除、退出确认正常
- [ ] 深色模式色板正常

## 交付

构建产物 APK 连同文件大小与 SHA256 一并记录到发布说明。构建修复若有代码改动，欢迎提交回 aploa-prism 仓库。
