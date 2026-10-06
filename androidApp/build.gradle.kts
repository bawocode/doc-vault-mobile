import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

// Push (Stage 9): FCM switches on only when you place your Firebase config at androidApp/google-services.json
// (gitignored; never committed). Without it the app builds and runs with notifications off.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

dependencies {
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.biometric) // FragmentActivity for BiometricPrompt
    implementation(projects.shared)
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.foundation)
    implementation(libs.koin.core)

    // ADR-0011 spike: FTS5 via bundled SQLite (instrumented; runs on an emulator/device).
    androidTestImplementation(libs.androidx.sqlite.bundled)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlin.test)
    // Stage 3 evidence tests drive the shared data layer directly (P1 exit, SRCH-1 timing).
    androidTestImplementation(libs.ktor.client.core)
    androidTestImplementation(libs.ktor.client.auth)
    androidTestImplementation(libs.kotlinx.coroutines.core)
    androidTestImplementation(libs.sqldelight.runtime)
}

android {
    namespace = "app.docvault"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "app.docvault"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { buildConfig = true }
    buildTypes {
        getByName("debug") {
            // Emulator alias for the host machine's localhost (local API, apps/api on :3000).
            // Emulator → host by default. For a phone, point at a public URL (e.g. a Cloudflare tunnel):
            //   ./gradlew :androidApp:assembleDebug -Pdocvault.apiBaseUrl=https://….trycloudflare.com
            val apiBaseUrl = (project.findProperty("docvault.apiBaseUrl") as String?) ?: "http://10.0.2.2:3000"
            buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
            // Google sign-in: the *web* OAuth client id (Credential Manager's serverClientId). Empty = button hidden.
            val googleClient = (project.findProperty("docvault.googleServerClientId") as String?) ?: ""
            buildConfigField("String", "GOOGLE_SERVER_CLIENT_ID", "\"$googleClient\"")
        }
        getByName("release") {
            isMinifyEnabled = false
            buildConfigField("String", "API_BASE_URL", "\"https://api.docvault.invalid\"") // set at Stage 12
            buildConfigField("String", "GOOGLE_SERVER_CLIENT_ID", "\"\"")
        }
    }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}
