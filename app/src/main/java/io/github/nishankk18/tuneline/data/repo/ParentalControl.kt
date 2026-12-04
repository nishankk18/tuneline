package io.github.nishankk18.tuneline.data.repo

import io.github.nishankk18.tuneline.data.prefs.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Parental PIN. Stored as a salted PBKDF2 hash. Once entered, locked content stays unlocked
 * until the app goes to the background.
 */
class ParentalControl(private val settings: SettingsStore) {
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked

    suspend fun hasPin() = settings.current().hasPin

    suspend fun setPin(pin: String?) {
        if (pin.isNullOrEmpty()) {
            settings.setPin(null, null)
            return
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()
        settings.setPin(hash(pin, salt), salt)
        _unlocked.value = true
    }

    suspend fun verify(pin: String): Boolean {
        val s = settings.current()
        val ok = s.pinHash != null && s.pinSalt != null && hash(pin, s.pinSalt) == s.pinHash
        if (ok) _unlocked.value = true
        return ok
    }

    fun lock() {
        _unlocked.value = false
    }

    companion object {
        fun hash(pin: String, saltHex: String): String {
            val spec = PBEKeySpec(pin.toCharArray(), saltHex.fromHex(), 10_000, 256)
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded.toHex()
        }

        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
        private fun String.fromHex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}
