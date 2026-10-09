package app.docvault.platform

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.lang.ref.WeakReference

/** The activity on screen, for SDKs that need one (Play Billing's purchase sheet, the consent form). */
object CurrentActivity {
    private var ref: WeakReference<Activity>? = null
    val activity: Activity? get() = ref?.get()

    fun track(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) { ref = WeakReference(a) }
            override fun onActivityPaused(a: Activity) { if (ref?.get() === a) ref = null }
            override fun onActivityCreated(a: Activity, b: Bundle?) = Unit
            override fun onActivityStarted(a: Activity) = Unit
            override fun onActivityStopped(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = Unit
        })
    }
}
