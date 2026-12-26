package com.example.tvremote

import android.content.Context
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** The rules of the PIN, kept free of Android so they can be unit tested. */
internal object PinRules {
    const val LENGTH = 4
    private const val FREE_TRIES = 5
    private const val FIRST_WAIT_MS = 30_000L
    private const val LONGEST_WAIT_MS = 15 * 60_000L

    fun isValid(pin: String): Boolean = pin.length == LENGTH && pin.all { it in '0'..'9' }

    /** How long to refuse new tries after this many wrong ones. A 4-digit PIN needs this. */
    fun waitAfter(failures: Int): Long {
        if (failures < FREE_TRIES) return 0L
        return (FIRST_WAIT_MS shl (failures - FREE_TRIES).coerceAtMost(10)).coerceAtMost(LONGEST_WAIT_MS)
    }

    fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 20_000, 256)).encoded

    fun matches(pin: String, salt: ByteArray, expected: ByteArray): Boolean =
        MessageDigest.isEqual(hash(pin, salt), expected)

    fun digitFor(keyCode: Int): Char? = when (keyCode) {
        in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 ->
            '0' + (keyCode - android.view.KeyEvent.KEYCODE_0)
        in android.view.KeyEvent.KEYCODE_NUMPAD_0..android.view.KeyEvent.KEYCODE_NUMPAD_9 ->
            '0' + (keyCode - android.view.KeyEvent.KEYCODE_NUMPAD_0)
        else -> null
    }
}

/** Whether the app is locked, and the stored PIN. Only a salted hash is kept, in app-private storage. */
internal object AppLock {
    var unlocked by mutableStateOf(false)

    private fun prefs(context: Context) = context.getSharedPreferences("app_lock", Context.MODE_PRIVATE)

    fun hasPin(context: Context): Boolean = prefs(context).contains("hash")

    fun setPin(context: Context, pin: String) {
        require(PinRules.isValid(pin))
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(context).edit()
            .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("hash", Base64.encodeToString(PinRules.hash(pin, salt), Base64.NO_WRAP))
            .remove("failures").remove("wait_until")
            .commit()
    }

    fun waitRemaining(context: Context): Long =
        (prefs(context).getLong("wait_until", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)

    /** True when the PIN is right. Wrong tries are counted even if the app is closed in between. */
    fun check(context: Context, pin: String): Boolean {
        if (waitRemaining(context) > 0) return false
        val p = prefs(context)
        val right = runCatching {
            PinRules.matches(
                pin,
                Base64.decode(p.getString("salt", "")!!, Base64.NO_WRAP),
                Base64.decode(p.getString("hash", "")!!, Base64.NO_WRAP),
            )
        }.getOrDefault(false)
        if (right) {
            p.edit().remove("failures").remove("wait_until").commit()
        } else {
            val failures = p.getInt("failures", 0) + 1
            p.edit().putInt("failures", failures)
                .putLong("wait_until", System.currentTimeMillis() + PinRules.waitAfter(failures))
                .commit()
        }
        return right
    }

    /** Forgotten PIN: every saved password is erased first, so resetting never gives access to one. */
    fun reset(context: Context) {
        val store = ProfileStore(context)
        store.read().forEach {
            CredentialVault.remove(it.id)
            store.save(it.copy(saved = false))
        }
        prefs(context).edit().clear().commit()
    }
}

/** Create the PIN on first start, ask for it afterwards. Works with the remote, a mouse or a keyboard. */
@Composable
internal fun PinScreen() {
    val context = LocalContext.current
    var creating by remember { mutableStateOf(!AppLock.hasPin(context)) }
    var entry by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    val startFocus = remember { FocusRequester() }
    LaunchedEffect(confirmReset) { startFocus.requestFocusAfterFrame() }

    fun finished(pin: String) {
        entry = ""
        if (creating) {
            val chosen = first
            when {
                chosen == null -> {
                    first = pin
                    message = null
                }
                chosen == pin -> {
                    AppLock.setPin(context, pin)
                    AppLock.unlocked = true
                }
                else -> {
                    first = null
                    message = "The two PINs did not match. Start again."
                }
            }
        } else if (AppLock.check(context, pin)) {
            AppLock.unlocked = true
        } else {
            val wait = AppLock.waitRemaining(context)
            message = if (wait > 0) {
                "Too many wrong tries. Wait ${(wait + 999) / 1000} seconds."
            } else {
                "Wrong PIN. Try again."
            }
        }
    }

    fun type(digit: Char) {
        if (entry.length >= PinRules.LENGTH) return
        entry += digit
        if (entry.length == PinRules.LENGTH) finished(entry)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(TvInk)
            .onPreviewKeyEvent { event ->
                val code = event.key.nativeKeyCode
                val digit = PinRules.digitFor(code)
                val erase = code == android.view.KeyEvent.KEYCODE_DEL
                if (confirmReset || (digit == null && !erase)) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) {
                    if (digit != null) type(digit) else entry = entry.dropLast(1)
                }
                true
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            if (FormFactor.isTv) Modifier else Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                when {
                    confirmReset -> "Forgot your PIN?"
                    !creating -> "Enter your PIN"
                    first == null -> "Create a 4-digit PIN"
                    else -> "Enter the same PIN again"
                },
                color = TvWhite,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            if (confirmReset) {
                Text(
                    "All saved passwords will be erased. Your computers stay in the list and you type each password again.",
                    color = TvMuted,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 420.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton("Cancel", { confirmReset = false }, modifier = Modifier.focusRequester(startFocus))
                    TvButton("Erase passwords", {
                        AppLock.reset(context)
                        confirmReset = false
                        creating = true
                        first = null
                        entry = ""
                        message = null
                    })
                }
            } else {
                Text(
                    "\u25CF ".repeat(entry.length) + "\u25CB ".repeat(PinRules.LENGTH - entry.length),
                    color = UxVolt,
                    fontSize = 30.sp,
                )
                Text(message ?: " ", color = UxCoral, fontSize = 15.sp)
                listOf("123", "456", "789").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { digit ->
                            TvButton(
                                digit.toString(),
                                { type(digit) },
                                modifier = if (digit == '1') {
                                    Modifier.width(92.dp).focusRequester(startFocus)
                                } else {
                                    Modifier.width(92.dp)
                                },
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton("Clear", { entry = "" }, modifier = Modifier.width(92.dp))
                    TvButton("0", { type('0') }, modifier = Modifier.width(92.dp))
                    TvButton("Del", { entry = entry.dropLast(1) }, modifier = Modifier.width(92.dp))
                }
                if (!creating) TvButton("Forgot PIN", { confirmReset = true })
            }
        }
    }
}