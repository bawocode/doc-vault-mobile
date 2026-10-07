@file:OptIn(ExperimentalForeignApi::class)

package app.docvault.platform

import app.docvault.data.db.DatabasePath
import app.docvault.data.documents.LocalFiles
import kotlinx.cinterop.ExperimentalForeignApi
import org.koin.dsl.module
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

fun iosPlatformModule() = module {
    single<NetworkMonitor> { IosNetworkMonitor() }
    single<PushTokens> { NoPushTokens }
    // Background URLSession uploads are not built yet: uploads run while the app is open (Stage 7 note).
    single<app.docvault.data.offline.BackgroundUploader> { app.docvault.data.offline.ForegroundOnlyUploader }
    single<SecureStore> { KeychainSecureStore() }
    // Folder watching on iOS (security-scoped bookmarks) isn't built yet.
    single<FolderScanner> { NoFolderScanner }
    single<app.docvault.data.device.DeviceScheduler> { app.docvault.data.device.NoDeviceScheduler }
    single<LocalFiles> { IosLocalFiles() }
    single {
        DatabasePath { name ->
            val fm = NSFileManager.defaultManager
            val dir = fm.URLForDirectory(NSApplicationSupportDirectory, NSUserDomainMask, null, true, null)!!
            dir.URLByAppendingPathComponent(name)!!.path!!
        }
    }
}
