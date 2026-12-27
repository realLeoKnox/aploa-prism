import java.util.Properties
import java.time.Instant

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// FCM: only apply google-services when a real google-services.json is present.
// Without it the app still builds/runs; Firebase init is a no-op and token
// fetch fails gracefully (see README). Drop the real file into app/ to enable.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// Server default injected at build time — never hard-code a server address in source.
// Priority: PRISM_SERVER env > -PprismServer property > local.properties prismServer > "".
// Empty default: the login screen leaves the server field blank for the user to fill in.
fun localProperty(name: String): String {
    val f = rootProject.file("local.properties")
    if (!f.exists()) return ""
    val props = Properties()
    f.inputStream().use { props.load(it) }
    return props.getProperty(name) ?: ""
}

fun escapeForBuildConfig(value: String): String =
    value.replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")

val prismServerRaw: String =
    (System.getenv("PRISM_SERVER")?.takeIf { it.isNotBlank() }
        ?: (project.findProperty("prismServer") as? String)?.takeIf { it.isNotBlank() }
        ?: localProperty("prismServer").takeIf { it.isNotBlank() }
        ?: "").trim().trimEnd('/')
val prismServerEscaped: String = escapeForBuildConfig(prismServerRaw)

android {
    namespace = "com.aploa.prismmail"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.aploa.prismmail"
        minSdk = 26
        targetSdk = 34
        versionCode = 8
        versionName = "0.4.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "DEFAULT_SERVER", "\"$prismServerEscaped\"")
        val commit = System.getenv("GITHUB_SHA")?.takeIf { it.matches(Regex("[0-9a-fA-F]{7,40}")) }?.take(8) ?: "unknown"
        buildConfigField("String", "BUILD_COMMIT", "\"$commit\"")
        val buildDate = System.getenv("SOURCE_DATE_EPOCH")?.toLongOrNull()
            ?.let { Instant.ofEpochSecond(it) } ?: Instant.now()
        buildConfigField("String", "BUILD_DATE_UTC", "\"${buildDate.toString().take(10)}\"")
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    val bom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(bom)
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.firebase:firebase-messaging:24.0.0")
}

