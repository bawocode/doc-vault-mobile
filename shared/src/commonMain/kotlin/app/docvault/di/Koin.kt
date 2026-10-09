package app.docvault.di

import kotlinx.coroutines.flow.first
import app.docvault.ui.library.ImportViewModel
import app.docvault.ui.viewer.RemindersViewModel
import app.docvault.ui.favourites.FavouritesViewModel
import app.docvault.data.auth.AuthApi
import app.docvault.data.auth.AuthRepository
import app.docvault.data.auth.SessionStore
import app.docvault.data.db.LocalData
import app.docvault.data.documents.DocumentsApi
import app.docvault.data.documents.EventsClient
import app.docvault.data.documents.LibraryController
import app.docvault.data.documents.LibraryStore
import app.docvault.data.documents.ProgressTracker
import app.docvault.data.documents.SqlLibraryStore
import app.docvault.data.documents.SyncEngine
import app.docvault.data.documents.Thumbnails
import app.docvault.data.documents.UploadQueue
import app.docvault.data.remote.createTransferClient
import org.koin.core.qualifier.named
import app.docvault.data.offline.OfflineStore
import app.docvault.data.offline.Outbox
import app.docvault.data.offline.SqlOfflineStore
import app.docvault.data.offline.UploadSettings
import app.docvault.platform.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.SupervisorJob
import kotlin.time.Clock
import app.docvault.data.search.LocalSearch
import app.docvault.data.search.SearchStore
import app.docvault.data.search.SqlSearchStore
import app.docvault.data.viewer.DocumentCache
import app.docvault.ui.search.SearchViewModel
import app.docvault.ui.categories.CategoriesViewModel
import app.docvault.ui.viewer.ViewerTarget
import app.docvault.ui.viewer.ViewerViewModel
import org.koin.core.module.dsl.viewModel
import app.docvault.data.db.SqlLocalData
import app.docvault.data.db.createDatabase
import app.docvault.data.remote.HealthApi
import app.docvault.data.remote.SessionHooks
import app.docvault.data.remote.createHttpClient
import app.docvault.ui.auth.CodeViewModel
import app.docvault.ui.library.AddPickerViewModel
import app.docvault.ui.library.LibraryViewModel
import app.docvault.ui.auth.SignInViewModel
import app.docvault.ui.screens.DiagnosticsViewModel
import io.ktor.client.plugins.auth.providers.BearerTokens
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.module.dsl.viewModel
import app.docvault.data.ask.AskApi
import app.docvault.ui.ask.AskHomeViewModel
import app.docvault.ui.library.OfflineQueueViewModel
import app.docvault.ui.ask.ConversationViewModel
import app.docvault.ui.ask.SavedAnswers
import org.koin.dsl.module
import app.docvault.data.notify.DeviceSync
import app.docvault.data.research.ResearchApi
import app.docvault.ui.research.NotesViewModel
import app.docvault.ui.research.ResearchViewModel
import app.docvault.ui.research.SimilarViewModel
import app.docvault.ui.research.StartResearch
import app.docvault.ui.auth.OnboardingViewModel
import app.docvault.ui.auth.SignInMethodsViewModel
import app.docvault.ui.profile.NotificationsViewModel
import app.docvault.platform.PlatformKind
import app.docvault.platform.currentPlatform
import app.docvault.data.privacy.AppLock
import app.docvault.data.privacy.PrivacyApi
import app.docvault.ui.profile.DeleteAllViewModel
import app.docvault.ui.profile.ExportViewModel
import app.docvault.ui.profile.PrivacyViewModel
import app.docvault.ui.profile.ProfileViewModel
import app.docvault.ui.profile.SharedLinksViewModel

/** googleServerClientId: Google sign-in's web client id; null = Google sign-in hidden (Stage 9). */
data class AppConfig(
    val apiBaseUrl: String,
    val isDebug: Boolean,
    val appVersion: String,
    val googleServerClientId: String? = null,
    /** AdMob banner unit id; null = no ads on this platform. */
    val adBannerUnitId: String? = null,
)

@OptIn(kotlin.uuid.ExperimentalUuidApi::class)
fun appModule(config: AppConfig) = module {
    single { config }
    single { createDatabase(get()) }
    single<LocalData> {
        SqlLocalData(get()) {
            get<LibraryController>().wipe()
            get<app.docvault.data.device.DeviceImporter>().wipe(get<app.docvault.data.device.Reminders>())
        }
    }
    single<LibraryStore> { SqlLibraryStore(get()) }
    // App-lifetime scope for settings flows (not tied to a screen).
    single(named("app")) { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single<OfflineStore> { SqlOfflineStore(get()) }
    single<app.docvault.data.device.DeviceStore> { app.docvault.data.device.SqlDeviceStore(get()) }
    single {
        app.docvault.data.device.DeviceImporter(
            get(), get(), get(), get(), now = { Clock.System.now().toEpochMilliseconds() },
            inLibrary = {
                val store = get<LibraryStore>()
                (store.feed().first().map { app.docvault.data.device.DeviceImporter.libraryKey(it.originalFilename, it.sizeBytes) } +
                    store.allUploads().map { app.docvault.data.device.DeviceImporter.libraryKey(it.filename, it.sizeBytes) }).toSet()
            },
        )
    }
    single {
        app.docvault.data.device.Reminders(
            get(), get(), now = { Clock.System.now().toEpochMilliseconds() }, newId = { kotlin.uuid.Uuid.random().toString() },
            api = get(),
        )
    }
    single { UploadSettings(get(), get(named("app"))) }
    single { app.docvault.data.billing.BillingApi(get()) }
    single {
        val db: app.docvault.db.DocVaultDatabase = get()
        app.docvault.data.billing.Premium(
            api = get(),
            store = getOrNull<app.docvault.platform.StoreBilling>(),
            plan = db.accountQueries.current().asFlow().mapToOneOrNull(Dispatchers.IO).map { it?.plan },
            refreshAccount = { runCatching { get<AuthRepository>().refreshAccount() } },
            canSimulate = config.isDebug,
        )
    }
    single {
        app.docvault.data.billing.CrashSettings(
            get(), getOrNull<app.docvault.platform.CrashReporting>() ?: app.docvault.platform.NoCrashReporting, get(named("app")),
        )
    }
    single { Outbox(get(), get(), get(), now = { Clock.System.now().toEpochMilliseconds() }) }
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
    // Presigned S3 transfers: no base URL and, crucially, no bearer token (S3 rejects double auth).
    single(named("transfer")) { createTransferClient() }
    single { AuthApi(get()) }
    single { DocumentsApi(get(), get(named("transfer"))) }
    single { AskApi(get()) }
    single { PrivacyApi(get()) }
    single { app.docvault.data.highlights.HighlightsApi(get()) }
    single { app.docvault.data.device.RemindersApi(get()) }
    single { app.docvault.data.intelligence.IntelligenceApi(get()) }
    single<app.docvault.data.highlights.HighlightStore> { app.docvault.data.highlights.SqlHighlightStore(get()) }
    single {
        app.docvault.data.highlights.HighlightRepository(
            get(), get(),
            now = { Clock.System.now().toEpochMilliseconds() },
            newId = { kotlin.uuid.Uuid.random().toString() },
        )
    }
    single { ResearchApi(get()) }
    single { StartResearch(get()) }
    single { DeviceSync(get(), get(), get(), get(), if (currentPlatform == PlatformKind.Ios) "ios" else "android", config.appVersion) }
    single { AppLock(get(), get(named("app")), now = { Clock.System.now().toEpochMilliseconds() }) }
    single {
        SyncEngine(
            get(), get(),
            afterPage = { page -> get<Outbox>().reapply(page.documents) },
            afterSync = {
                runCatching { get<app.docvault.data.device.Reminders>().sync() }
                // A purchase whose check failed earlier, or a pending payment that has cleared.
                get<app.docvault.data.billing.Premium>().restore(silent = true)
            },
        )
    }
    single {
        UploadQueue(
            get(), get(), get(), network = get<NetworkMonitor>().status, wifiOnly = get<UploadSettings>().wifiOnly,
            keepAsOfflineCopy = { u -> get<DocumentCache>().adoptUpload(u.documentId, u.stagedPath, u.fileType, u.sizeBytes) },
        )
    }
    single { ProgressTracker() }
    single { EventsClient(get(), get()) }
    single { Thumbnails(get(), get()) }
    single<SearchStore> { SqlSearchStore(get()) }
    single { LocalSearch(get(), get()) }
    single { DocumentCache(get(), get(), get()) }
    single {
        LibraryController(
            get(), get(), get(), get(), get(), get(), get(), get(), get(),
            outbox = get(), offline = get(), network = get(), settings = get(), background = get(), highlights = get(),
        )
    }
    single { HealthApi(get()) }
    single { AuthRepository(api = { get() }, sessions = get(), local = get(), appVersion = config.appVersion) }
    viewModelOf(::DiagnosticsViewModel)
    viewModelOf(::AskHomeViewModel)
    single { SavedAnswers(get()) }
    viewModel { (conversationId: String, question: String?) -> ConversationViewModel(conversationId, question, get(), get()) }
    viewModelOf(::SignInViewModel)
    viewModelOf(::CodeViewModel)
    viewModelOf(::LibraryViewModel)
    viewModelOf(::OfflineQueueViewModel)
    viewModelOf(::AddPickerViewModel)
    viewModel { SearchViewModel(get(), get(), get(), get(), get()) }
    viewModel { (target: ViewerTarget) -> ViewerViewModel(target, get(), get(), get(), get(), get(), get()) }
    viewModelOf(::CategoriesViewModel)
    viewModelOf(::FavouritesViewModel)
    viewModelOf(::ImportViewModel)
    viewModelOf(::RemindersViewModel)
    viewModelOf(::ProfileViewModel)
    viewModelOf(::PrivacyViewModel)
    viewModelOf(::ExportViewModel)
    viewModelOf(::SharedLinksViewModel)
    viewModelOf(::DeleteAllViewModel)
    viewModelOf(::NotificationsViewModel)
    viewModel { (id: String) -> ResearchViewModel(id, get()) }
    viewModel { (id: String) -> SimilarViewModel(id, get()) }
    viewModelOf(::NotesViewModel)
    viewModelOf(::OnboardingViewModel)
    viewModelOf(::SignInMethodsViewModel)
}

/** Called once from Application.onCreate (Android) and the iOS App initialiser. */
fun initKoin(config: AppConfig, platform: Module) {
    startKoin { modules(platform, appModule(config)) }
}
