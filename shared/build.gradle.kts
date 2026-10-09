import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinxSerialization)
    alias(libs.plugins.sqldelight)
    alias(libs.plugins.roborazzi)
}

kotlin {
    // iOS: arm64 device + arm64 simulator. Compose Multiplatform >= 1.11 no longer publishes
    // x86_64 simulator artifacts, so Intel-Mac simulators can't run this (see BUILD_STATUS).
    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    android {
        namespace = "app.docvault.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_17 }
        androidResources { enable = true }
        // JVM unit tests (commonTest + androidHostTest) incl. Robolectric screenshot tests.
        withHostTest { isIncludeAndroidResources = true }
    }

    sourceSets {
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.activity.compose)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.androidx.work.runtime)
            implementation(libs.androidx.biometric)
            implementation(libs.mlkit.document.scanner)
            implementation(libs.androidx.credentials)
            implementation(libs.androidx.credentials.play)
            implementation(libs.googleid)
            implementation(project.dependencies.platform(libs.firebase.bom))
            implementation(libs.firebase.messaging)
            // Ads (banners on list screens), consent (UMP), Premium (Play Billing), crash reports.
            implementation(libs.firebase.crashlytics)
            implementation(libs.play.services.ads)
            implementation(libs.google.ump)
            implementation(libs.play.billing)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.adaptive)
            implementation(libs.compose.ui)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.navigation.compose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.kermit)
            implementation(libs.ktor.client.auth)
            implementation(libs.sqldelight.runtime)
            implementation(libs.sqldelight.coroutines)
            implementation(libs.sqldelight.async)
            // One SQLite everywhere: androidx bundled SQLite (FTS5, ADR-0011) via the SQLDelight bridge.
            implementation(libs.sqldelight.androidx.driver)
            implementation(libs.androidx.sqlite.bundled)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
            implementation(libs.robolectric)
            implementation(libs.roborazzi)
            implementation(libs.roborazzi.compose)
            implementation(libs.compose.ui.test.junit4)
            implementation(libs.compose.ui.test.manifest)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}

dependencies {
    "androidRuntimeClasspath"(libs.compose.uiTooling)
}

sqldelight {
    databases {
        create("DocVaultDatabase") {
            packageName.set("app.docvault.db")
            generateAsync.set(true) // required by the androidx-driver bridge; queries are suspend
            // The schema targets the bundled SQLite (3.50) on every platform, incl. FTS5.
            dialect(libs.sqldelight.dialect)
        }
    }
}

roborazzi {
    // Golden images live next to the tests; `recordRoborazziAndroidHostTest` updates them,
    // `verifyRoborazziAndroidHostTest` fails on visual changes.
    outputDir.set(file("src/androidHostTest/screenshots"))
}
