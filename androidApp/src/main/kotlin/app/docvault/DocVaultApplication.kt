package app.docvault

import android.app.Application
import app.docvault.di.initKoinAndroid

class DocVaultApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoinAndroid(this, BuildConfig.API_BASE_URL, BuildConfig.DEBUG, BuildConfig.VERSION_NAME)
    }
}
