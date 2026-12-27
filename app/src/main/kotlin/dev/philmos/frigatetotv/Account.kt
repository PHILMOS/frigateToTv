package dev.philmos.frigatetotv

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dev.philmos.frigatetotv.core.Credentials
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * L'utilisateur de Frigate et le certificat accepté. Le mot de passe est chiffré par une clé qui ne quitte pas la
 * télévision, et ce fichier n'entre pas dans les sauvegardes.
 */
class Account(context: Context) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var credentials: Credentials?
        get() {
            val user = prefs.getString("user", null) ?: return null
            return prefs.getString("password", null)?.let(::decrypt)?.let { Credentials(user, it) }
        }
        set(value) = prefs.edit().putString("user", value?.user).putString("password", value?.password?.let(::encrypt)).apply()

    /** Empreinte du certificat accepté, ou null s'il n'y en a pas eu besoin. */
    var certificate: String?
        get() = prefs.getString("certificate", null)
        set(value) = prefs.edit().putString("certificate", value).apply()

    private fun encrypt(text: String): String = try {
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key()) }
        ENCRYPTED + base64(cipher.iv) + ":" + base64(cipher.doFinal(text.toByteArray()))
    } catch (_: Exception) {
        // Le coffre de certaines télévisions ne marche pas. Le fichier reste réservé à l'application.
        PLAIN + text
    }

    private fun decrypt(saved: String): String? {
        if (saved.startsWith(PLAIN)) return saved.removePrefix(PLAIN)
        return try {
            val (iv, data) = saved.removePrefix(ENCRYPTED).split(':').map { Base64.decode(it, Base64.NO_WRAP) }
            Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }.doFinal(data).decodeToString()
        } catch (_: Exception) {
            null
        }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(KEY, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
            init(
                KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
        }.generateKey()
    }

    private fun base64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private companion object {
        const val FILE = "account"
        const val STORE = "AndroidKeyStore"
        const val KEY = "frigate"
        const val CIPHER = "AES/GCM/NoPadding"
        const val ENCRYPTED = "e:"
        const val PLAIN = "p:"
    }
}
