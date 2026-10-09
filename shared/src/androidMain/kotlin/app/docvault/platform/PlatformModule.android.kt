package app.docvault.platform

import android.content.Context
import app.docvault.data.db.DatabasePath
import app.docvault.data.documents.LocalFiles
import org.koin.dsl.module

fun androidPlatformModule(context: Context) = module {
    single<SecureStore> { KeystoreSecureStore(context.applicationContext) }
    single<LocalFiles> { AndroidLocalFiles(context.applicationContext) }
    single { DatabasePath { name -> context.applicationContext.getDatabasePath(name).absolutePath } }
    single<NetworkMonitor> { AndroidNetworkMonitor(context.applicationContext) }
    single<PushTokens> { FirebasePushTokens(context.applicationContext) }
    single<app.docvault.data.offline.BackgroundUploader> { WorkManagerUploader(context.applicationContext) }
    single<FolderScanner> { AndroidFolderScanner(context.applicationContext) }
    single<app.docvault.data.device.DeviceScheduler> { AndroidDeviceScheduler(context.applicationContext) }
    single<StoreBilling> { PlayStoreBilling(context.applicationContext) }
    single<CrashReporting> { AndroidCrashReporting(context.applicationContext, get<app.docvault.di.AppConfig>().isDebug) }
}
