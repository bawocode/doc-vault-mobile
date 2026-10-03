package app.docvault

import android.app.Application
import app.docvault.di.initKoin

class DocVaultApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoin(apiBaseUrl = BuildConfig.API_BASE_URL, isDebug = BuildConfig.DEBUG)
    }
}
