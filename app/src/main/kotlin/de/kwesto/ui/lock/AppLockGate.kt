package de.kwesto.ui.lock

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import de.kwesto.R
import de.kwesto.data.LockState
import de.kwesto.data.Settings
import de.kwesto.data.lockAfterOf
import de.kwesto.data.OWN_SCREEN_OPENS_MS
import de.kwesto.data.lockedAgain
import de.kwesto.data.lockedAtStart
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The app lock while the app runs (rules in data/AppLock.kt). GameActivity tells it when the game
 * comes to the front and leaves it; the screen shows [LockScreen] over the game while [locked].
 * The settings are read once per process and kept here, so coming back to the front decides at once,
 * before the game's first frame.
 */
object AppLockGate {
    /** Null: not known yet (the app is starting), shown like locked so the game never flashes up. */
    private val _locked = MutableStateFlow<Boolean?>(null)
    val locked: StateFlow<Boolean?> = _locked

    private val _on = MutableStateFlow(false)
    /** The lock is on: GameActivity hides the game in the recent apps then. */
    val on: StateFlow<Boolean> = _on

    private var after = 0
    private var loaded = false
    private var stoppedAt: Long? = null
    private var stoppedForOwn = false

    /** When the app last opened a screen of its own (elapsedRealtime), see [openingOwnScreen]. */
    @Volatile private var ownScreenAt: Long? = null

    /** Android's unlock dialog is up: the game "leaving" for it is no leaving. */
    @Volatile private var prompting = false

    /** GameActivity's [Unlocker], set while it lives. */
    var unlocker: Unlocker? = null

    /** The phone has a screen lock (PIN, pattern, fingerprint): only then there is something to unlock with. */
    fun canLock(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    /** The first start of this process: read the settings, locked if the lock is on. */
    suspend fun load(context: Context) {
        if (loaded) return
        val settings = Settings(context)
        _on.value = settings.lockOn()
        after = settings.lockAfter()
        loaded = true
        _locked.value = lockedAtStart(_on.value, canLock(context))
    }

    /** The game came to the front again: locked if it was away long enough. */
    fun started(context: Context) {
        if (!loaded) return   // the start itself: load() decides
        val can = canLock(context)
        if (lockedAgain(_on.value && can, after, stoppedAt, SystemClock.elapsedRealtime(), stoppedForOwn)) _locked.value = true
        if (!_on.value || !can) _locked.value = false   // a screen lock removed meanwhile: nothing could unlock
        stoppedAt = null
    }

    /** The game went to the background (not for its own unlock dialog). */
    fun stopped() {
        if (prompting) return
        val now = SystemClock.elapsedRealtime()
        stoppedAt = now
        stoppedForOwn = ownScreenAt?.let { now - it < OWN_SCREEN_OPENS_MS } == true
        ownScreenAt = null
    }

    /**
     * The app is about to open a screen of its own over the game (file picker, folder picker, share
     * sheet): the leaving that follows gets the grace time (data/AppLock.kt lockedAgain).
     */
    fun openingOwnScreen() {
        ownScreenAt = SystemClock.elapsedRealtime()
    }

    /** Asks Android's dialog; unlocked on success. Cancelled: stays locked, the button asks again. */
    suspend fun unlock(): Boolean {
        val ok = ask() ?: return false
        if (ok) _locked.value = false
        return ok
    }

    private suspend fun ask(): Boolean? {
        val unlocker = unlocker ?: return null
        if (prompting) return null   // one dialog at a time
        prompting = true
        return try { unlocker.unlock() } finally { prompting = false }
    }

    /** The page's ⚙ → App row: what it shows now. */
    fun state(context: Context): LockState = LockState(canLock(context), _on.value, after)

    /**
     * The page's switch ({"type": "app-lock", "on": …} or {"after": …}). Turning it on asks to unlock
     * once, so the player knows it works; cancelled, it stays off. Off needs nothing: whoever is in
     * the game got past the lock already.
     */
    suspend fun change(context: Context, on: Boolean?, after: Int?) {
        val settings = Settings(context)
        if (after != null) {
            this.after = lockAfterOf(after)
            settings.saveLockAfter(this.after)
        }
        when (on) {
            true -> if (!_on.value && canLock(context) && ask() == true) {
                settings.saveLockOn(true)
                _on.value = true
            }
            false -> {
                settings.saveLockOn(false)
                _on.value = false
                _locked.value = false
            }
            null -> {}
        }
    }
}

/**
 * Android's own unlock dialog for one activity: fingerprint, face or the phone's PIN (Android 10+,
 * the platform's BiometricPrompt, no extra library), below Android 10 the phone's PIN screen.
 * Created in the activity's onCreate: the PIN screen's result needs registering before it starts.
 */
class Unlocker(private val activity: ComponentActivity) {
    private var waiting: CompletableDeferred<Boolean>? = null
    private val confirm = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        waiting?.complete(it.resultCode == Activity.RESULT_OK)
    }

    suspend fun unlock(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) prompt() else pinScreen()

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun prompt(): Boolean = suspendCancellableCoroutine { done ->
        val builder = BiometricPrompt.Builder(activity).setTitle(activity.getString(R.string.lock_prompt_title))
        // The phone's PIN, pattern or password always works too, so a hurt finger never locks anyone out.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        val cancel = CancellationSignal()
        done.invokeOnCancellation { cancel.cancel() }
        builder.build().authenticate(cancel, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (done.isActive) done.resume(true)
            }

            // Cancelled, too many tries, no screen lock: not unlocked. A single wrong finger is no error.
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (done.isActive) done.resume(false)
            }
        })
    }

    private suspend fun pinScreen(): Boolean {
        val keyguard = activity.getSystemService(KeyguardManager::class.java) ?: return false
        @Suppress("DEPRECATION")   // replaced by BiometricPrompt from Android 10, used only below
        val intent = keyguard.createConfirmDeviceCredentialIntent(activity.getString(R.string.lock_prompt_title), null)
            ?: return false   // no screen lock
        val result = CompletableDeferred<Boolean>().also { waiting = it }
        confirm.launch(intent)
        return result.await()
    }
}
