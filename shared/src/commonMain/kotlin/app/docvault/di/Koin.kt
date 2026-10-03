package app.docvault.di

import app.docvault.data.auth.AuthApi
import app.docvault.data.auth.AuthRepository
import app.docvault.data.auth.SessionStore
import app.docvault.data.db.LocalData
import app.docvault.data.db.SqlLocalData
import app.docvault.data.db.createDatabase
import app.docvault.data.remote.HealthApi
import app.docvault.data.remote.SessionHooks
import app.docvault.data.remote.createHttpClient
import app.docvault.ui.auth.CodeViewModel
import app.docvault.ui.auth.SignInViewModel
import app.docvault.ui.screens.DiagnosticsViewModel
import io.ktor.client.plugins.auth.providers.BearerTokens
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

data class AppConfig(val apiBaseUrl: String, val isDebug: Boolean, val appVersion: String)

fun appModule(config: AppConfig) = module {
    single { config }
    single { createDatabase(get()) }
    single<LocalData> { SqlLocalData(get()) }
    single { SessionStore(get()) }
    single {
        val sessions: SessionStore = get()
        createHttpClient(
            config.apiBaseUrl,
            session = object : SessionHooks {
                override fun currentTokens() = sessions.load()?.let { BearerTokens(it.accessToken, it.refreshToken) }
                override fun tokensRefreshed(access: String, refresh: String) = sessions.updateTokens(access, refresh)
                override suspend fun sessionEnded() = get<AuthRepository>().sessionEnded()
            },
        )
    }
    single { AuthApi(get()) }
    single { HealthApi(get()) }
    single { AuthRepository(api = { get() }, sessions = get(), local = get(), appVersion = config.appVersion) }
    viewModelOf(::DiagnosticsViewModel)
    viewModelOf(::SignInViewModel)
    viewModelOf(::CodeViewModel)
}

/** Called once from Application.onCreate (Android) and the iOS App initialiser. */
fun initKoin(config: AppConfig, platform: Module) {
    startKoin { modules(platform, appModule(config)) }
}
