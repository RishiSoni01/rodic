import java.util.Properties
import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val firebaseProperties = Properties().apply {
    val config = rootProject.file("../.runtime/firebase.properties")
    if (config.isFile) config.inputStream().use { load(it) }
}

val releaseRequested = gradle.startParameter.taskNames.any { it.contains("release", ignoreCase = true) }
val apiOrigin = project.findProperty("apiUrl")?.toString() ?: "http://10.0.2.2:8080"
val signingFile = System.getenv("RODIC_SIGNING_PROPERTIES")?.let { file(it).canonicalFile }
val releaseSigning = Properties().apply {
    if (signingFile?.isFile == true) signingFile.inputStream().use { load(it) }
}
if (releaseRequested) {
    val origin = URI(apiOrigin)
    require(origin.scheme == "https" && origin.host != null && origin.host.contains('.') &&
        !origin.host.matches(Regex("[0-9.]+")) &&
        !listOf(".local", ".localhost", ".test", ".invalid", ".example").any { origin.host.endsWith(it) } &&
        origin.userInfo == null && origin.query == null && origin.fragment == null &&
        (origin.path.isNullOrEmpty() || origin.path == "/")) {
        "Release requires -PapiUrl=https://YOUR_REAL_PUBLIC_HOST with no path or credentials."
    }
    val repository = rootProject.projectDir.parentFile.canonicalFile.toPath()
    require(signingFile != null && signingFile.isFile && !signingFile.toPath().startsWith(repository)) {
        "Set RODIC_SIGNING_PROPERTIES to a private signing properties file outside this repository."
    }
    require(listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all { !releaseSigning.getProperty(it).isNullOrBlank() }) {
        "Signing configuration is incomplete."
    }
    val keyFile = file(releaseSigning.getProperty("storeFile")).canonicalFile
    require(keyFile.isFile && !keyFile.toPath().startsWith(repository)) { "Release keystore must exist outside this repository." }
    require((project.findProperty("fcmAppId") ?: firebaseProperties.getProperty("fcmAppId", "")).toString().isNotBlank()) {
        "Configure the intended Firebase Android project before building the submission APK."
    }
}

android {
    namespace = "com.rodic.site"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.rodic.site"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.0.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField(
            "String",
            "API_URL",
            "\"" + apiOrigin + "\"",
        )
    }
    defaultConfig {
        for (name in
            listOf("fcmAppId", "fcmProjectId", "fcmApiKey", "fcmSenderId")) buildConfigField(
            "String",
            name,
            "\"" + (project.findProperty(name) ?: firebaseProperties.getProperty(name, "")) + "\"",
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    if (releaseRequested) {
        signingConfigs.create("evaluation") {
            storeFile = file(releaseSigning.getProperty("storeFile"))
            storePassword = releaseSigning.getProperty("storePassword")
            keyAlias = releaseSigning.getProperty("keyAlias")
            keyPassword = releaseSigning.getProperty("keyPassword")
        }
        buildTypes.getByName("release") {
            signingConfig = signingConfigs.getByName("evaluation")
            isDebuggable = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    implementation("com.google.firebase:firebase-messaging:26.0.2")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
