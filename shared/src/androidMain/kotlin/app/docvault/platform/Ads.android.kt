package app.docvault.platform

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import co.touchlab.kermit.Logger
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * AdMob, started only when a banner is about to show (free accounts on list screens). Google's consent
 * form (UMP) runs first where the law requires consent (EEA, UK, Switzerland); ads are requested only
 * once it allows. Personalisation follows the user's choice (decision 2026-10-09).
 */
internal object AdsSdk {
    val ready = MutableStateFlow(false)
    private var started = false

    fun consent(context: Context): ConsentInformation = UserMessagingPlatform.getConsentInformation(context)

    fun start(activity: Activity) {
        if (started) return
        started = true
        val info = consent(activity)
        info.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    if (error != null) Logger.w { "consent form: ${error.message}" }
                    if (info.canRequestAds()) initialise(activity)
                }
            },
            { error ->
                Logger.w { "consent info: ${error.message}" }
                if (info.canRequestAds()) initialise(activity) // consent given earlier still stands
            },
        )
        if (info.canRequestAds()) initialise(activity)
    }

    private var initialised = false
    private fun initialise(context: Context) {
        if (initialised) return
        initialised = true
        MobileAds.initialize(context.applicationContext) { ready.value = true }
    }
}

@Composable
actual fun AdBanner(unitId: String, modifier: Modifier) {
    val context = LocalContext.current
    val ready by AdsSdk.ready.collectAsState()
    LaunchedEffect(Unit) { (CurrentActivity.activity ?: context as? Activity)?.let(AdsSdk::start) }
    if (!ready) return
    BoxWithConstraints(modifier) {
        val width = maxWidth.value.toInt().coerceAtLeast(320)
        val view = remember(unitId, width) {
            AdView(context).apply {
                adUnitId = unitId
                setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, width))
                loadAd(AdRequest.Builder().build())
            }
        }
        DisposableEffect(view) { onDispose { view.destroy() } }
        AndroidView(factory = { view })
    }
}

@Composable
actual fun rememberAdPrivacyOptions(): (() -> Unit)? {
    val context = LocalContext.current
    val required = remember {
        AdsSdk.consent(context).privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }
    if (!required) return null
    return {
        (CurrentActivity.activity ?: context as? Activity)?.let { a ->
            UserMessagingPlatform.showPrivacyOptionsForm(a) { e -> if (e != null) Logger.w { "privacy options: ${e.message}" } }
        }
    }
}

