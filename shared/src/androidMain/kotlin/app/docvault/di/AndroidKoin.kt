package app.docvault.di

import android.content.Context
import app.docvault.platform.androidPlatformModule

fun initKoinAndroid(context: Context, apiBaseUrl: String, isDebug: Boolean, appVersion: String) =
    initKoin(AppConfig(apiBaseUrl, isDebug, appVersion), androidPlatformModule(context))
