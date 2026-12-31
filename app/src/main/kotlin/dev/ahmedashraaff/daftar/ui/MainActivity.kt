package dev.ahmedashraaff.daftar.ui

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.capture.CatchUpWorker
import dev.ahmedashraaff.daftar.inChosenLanguage
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.widget.QuickAddActivity

class MainActivity : ComponentActivity() {

    private val settings get() = (application as DaftarApp).settings

    private var route by mutableStateOf<String?>(null)
    private var isHidden by mutableStateOf(false)

    /** When the screens were last in front, by a clock the user cannot set. */
    private var leftAt = NEVER

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.inChosenLanguage())

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) route = intent.getStringExtra(ROUTE)
        // Also after a change of language, which starts this activity again.
        QuickAddActivity.offerOnIcon(this)
        leftAt = savedInstanceState?.getLong(LEFT_AT, NEVER) ?: NEVER
        isHidden = settings.isLocked
        hideFromRecents(settings.isLocked)
        setContent {
            val screens = rememberSaveableStateHolder()
            if (isHidden) LockScreen() else screens.SaveableStateProvider("screens") { DaftarRoot(route) { route = null } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        route = intent.getStringExtra(ROUTE)
    }

    override fun onStart() {
        super.onStart()
        val away = SystemClock.elapsedRealtime() - leftAt
        isHidden = settings.isLocked && (leftAt == NEVER || away !in 0..GRACE_MILLIS)
        CatchUpWorker.runIfDue(application as DaftarApp)
    }

    override fun onStop() {
        if (!isHidden) leftAt = SystemClock.elapsedRealtime()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Runs after onStop, so turning the phone or changing the language does not lock the app.
        outState.putLong(LEFT_AT, leftAt)
    }

    fun setLocked(isLocked: Boolean) {
        settings.isLocked = isLocked
        hideFromRecents(isLocked)
    }

    fun unlock() {
        if (getSystemService(KeyguardManager::class.java).isDeviceSecure) return authenticate {
            // Android 10 asks for the PIN on a page of its own, so this page starts again after it and would lock once more.
            leftAt = SystemClock.elapsedRealtime()
            isHidden = false
        }
        // The phone's own lock was removed, which took its PIN. Nothing is left to ask for, and the data must stay reachable.
        setLocked(false)
        isHidden = false
        Toast.makeText(this, R.string.lock_needs_pin, Toast.LENGTH_LONG).show()
    }

    /** Asks for a fingerprint, a face or the phone's own PIN. Does nothing when the user cancels. */
    fun authenticate(onSuccess: () -> Unit) {
        val builder = BiometricPrompt.Builder(this).setTitle(getString(R.string.app_name))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        builder.build().authenticate(
            CancellationSignal(), mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            },
        )
    }

    private fun hideFromRecents(isOn: Boolean) =
        window.setFlags(if (isOn) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE)

    companion object {
        /** Intent extra with the address of the screen to open. */
        const val ROUTE = "route"
        private const val LEFT_AT = "leftAt"
        private const val NEVER = -1L

        /** Long enough to pick a backup file or allow a permission without unlocking again. */
        private const val GRACE_MILLIS = 60_000L
    }
}

@Composable
private fun LockScreen() = DaftarTheme {
    val activity = LocalActivity.current as? MainActivity
    LaunchedEffect(Unit) { activity?.unlock() }
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = 12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) { Logo() }
            Buttons(stringResource(R.string.unlock), isOn = true, { activity?.unlock() }, null) {}
        }
    }
}

/** Bar icons that stay visible when the app's theme is not the phone's. */
@Composable
fun SystemBars(isDark: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity
    LaunchedEffect(isDark) {
        val style = if (isDark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        activity?.enableEdgeToEdge(style, style)
    }
}
