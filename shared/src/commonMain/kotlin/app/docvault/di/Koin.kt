package app.docvault.di

import app.docvault.data.remote.HealthApi
import app.docvault.data.remote.createHttpClient
import app.docvault.ui.screens.DiagnosticsViewModel
import org.koin.core.context.startKoin
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

data class AppConfig(val apiBaseUrl: String, val isDebug: Boolean)

fun appModule(config: AppConfig) = module {
    single { config }
    single { createHttpClient(config.apiBaseUrl) }
    single { HealthApi(get()) }
    viewModelOf(::DiagnosticsViewModel)
}

/** Called once from Application.onCreate (Android) and the iOS App initialiser. */
fun initKoin(apiBaseUrl: String, isDebug: Boolean) {
    startKoin { modules(appModule(AppConfig(apiBaseUrl, isDebug))) }
}
