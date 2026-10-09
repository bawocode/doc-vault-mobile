package app.docvault.di

import android.content.Context
import app.docvault.platform.androidPlatformModule

fun initKoinAndroid(
    context: Context,
    apiBaseUrl: String,
    isDebug: Boolean,
    appVersion: String,
    googleServerClientId: String = "",
    adBannerUnitId: String = "",
) = initKoin(
    AppConfig(apiBaseUrl, isDebug, appVersion, googleServerClientId.ifBlank { null }, adBannerUnitId.ifBlank { null }),
    androidPlatformModule(context),
).also {
    (context.applicationContext as? android.app.Application)?.let(app.docvault.platform.CurrentActivity::track)
    // Applies the "Send crash reports" setting at launch.
    org.koin.core.context.GlobalContext.get().get<app.docvault.data.billing.CrashSettings>()
}
