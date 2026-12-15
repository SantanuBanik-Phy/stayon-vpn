package app.openlane.vpn.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts small secrets (logins) with an AES-256-GCM key that lives in the phone's Android
 * Keystore. The key never leaves the Keystore and can't be copied off the phone, so the stored
 * text is useless anywhere else (and app backups are off).
 */
object SecretBox {
    private const val ALIAS = "openlane_secrets_v1"
    private const val PREFIX = "olx1:"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    /** Returns "olx1:<iv>:<ciphertext>" (base64), or null if the Keystore isn't usable. */
    fun seal(plain: String): String? = runCatching {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        PREFIX + b64(c.iv) + ":" + b64(ct)
    }.getOrNull()

    fun open(sealed: String?): String? {
        if (sealed.isNullOrEmpty() || !sealed.startsWith(PREFIX)) return null
        return runCatching {
            val parts = sealed.removePrefix(PREFIX).split(':')
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, unb64(parts[0])))
            String(c.doFinal(unb64(parts[1])), Charsets.UTF_8)
        }.getOrNull()
    }

    fun isSealed(s: String?): Boolean = s?.startsWith(PREFIX) == true

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)
}
