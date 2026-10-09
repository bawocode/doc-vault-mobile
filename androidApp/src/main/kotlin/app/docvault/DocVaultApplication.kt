package app.docvault

import android.app.Application
import app.docvault.di.initKoinAndroid

class DocVaultApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoinAndroid(
            this, BuildConfig.API_BASE_URL, BuildConfig.DEBUG, BuildConfig.VERSION_NAME, BuildConfig.GOOGLE_SERVER_CLIENT_ID,
            adBannerUnitId = BuildConfig.ADMOB_BANNER_ID,
        )
        app.docvault.platform.createNotificationChannels(this)
    }
}
