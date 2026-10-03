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
    single<SecureStore> { KeychainSecureStore() }
    single<LocalFiles> { IosLocalFiles() }
    single {
        DatabasePath { name ->
            val fm = NSFileManager.defaultManager
            val dir = fm.URLForDirectory(NSApplicationSupportDirectory, NSUserDomainMask, null, true, null)!!
            dir.URLByAppendingPathComponent(name)!!.path!!
        }
    }
}
