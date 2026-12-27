# 正式版发布

发布从 main 运行。增大 app/build.gradle.kts 的 versionCode 和 versionName 后，Release 工作流自动构建；也可在 Actions 手动运行。

在仓库 Settings → Secrets and variables → Actions 配置：

- PRISM_SERVER、GOOGLE_SERVICES_JSON：沿用现有配置。
- ANDROID_KEYSTORE_BASE64：既有发布 keystore 的 Base64（无换行）。
- ANDROID_KEYSTORE_PASSWORD、ANDROID_KEY_ALIAS、ANDROID_KEY_PASSWORD：对应 keystore 凭据。PKCS12 通常使用同一库密码和密钥密码。
- 可选仓库变量 ANDROID_SIGNING_CERT_SHA256：固定发布证书 SHA-256，不是私钥，建议首次签名后固定，防止误换密钥。

如果从未使用固定发布密钥，请先离线备份新密钥再登记 Secrets。此前的临时 Debug 签名与正式签名不同，可能无法覆盖安装；不要为升级盲目卸载原应用或删除本地数据。严禁将 keystore、密码、真实 Firebase JSON 提交到 Git。

工作流检查版本、配置、单测/Lint、APK 签名、包名、版本号、资源和 SHA-256 后，创建关联精确 commit 的 GitHub Release，附 APK、SHA256SUMS、签名证书指纹。不覆盖已存在的版本。若发布中断留下草稿，先核验草稿及资产，再决定是否手动继续。

## macOS 本地创建和登记（已有签名者跳过生成）

```bash
umask 077
mkdir -p ~/AploaSigning
cd ~/AploaSigning
keytool -genkeypair -v -keystore aploa-release.p12 -storetype PKCS12 \
  -alias aploa-release -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 14610
# 已登录正确 GitHub 账号的 gh CLI；不要把密码写到 shell 历史。
repo=realLeoKnox/aploa-prism
base64 -i aploa-release.p12 | tr -d '\n' | gh secret set ANDROID_KEYSTORE_BASE64 --repo "$repo"
gh secret set ANDROID_KEYSTORE_PASSWORD --repo "$repo"
gh secret set ANDROID_KEY_ALIAS --repo "$repo" --body aploa-release
gh secret set ANDROID_KEY_PASSWORD --repo "$repo"
# 查看证书 SHA256，对应公开证书而非私钥。
keytool -list -v -keystore aploa-release.p12 -alias aploa-release
```

在 GitHub Actions Variables 中将 SHA256 证书指纹设置为 ANDROID_SIGNING_CERT_SHA256（冒号可保留）。
