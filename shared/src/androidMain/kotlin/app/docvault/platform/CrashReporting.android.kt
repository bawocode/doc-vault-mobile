package app.docvault.platform

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Crashlytics, when the app was built with a Firebase config (google-services.json). Never in debug
 * builds; no user id, email or document content is attached.
 */
class AndroidCrashReporting(private val context: Context, private val isDebug: Boolean) : CrashReporting {
    override fun setEnabled(enabled: Boolean) {
        if (FirebaseApp.getApps(context).isEmpty()) return // built without Firebase: nothing to switch
        FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = enabled && !isDebug
    }
}
