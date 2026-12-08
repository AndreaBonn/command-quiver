package com.github.commandquiver.android.settings

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import com.github.commandquiver.android.sync.RepoTarget
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Configurazione del sync: le stesse coordinate dell'app desktop più il token GitHub. */
data class SyncConfig(val owner: String, val repo: String, val path: String, val token: String) {
    val target: RepoTarget get() = RepoTarget(owner = owner, repo = repo, path = path)

    // Il toString generato stamperebbe il token in qualunque log o crash report
    override fun toString(): String = "SyncConfig(owner=$owner, repo=$repo, path=$path, token=***)"
}

/**
 * Impostazioni del sync in SharedPreferences private. Il token non è mai salvato in chiaro:
 * lo cifra una chiave AES-GCM dell'Android Keystore, che non esce dal dispositivo.
 */
class SyncSettings(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): SyncConfig? {
        val owner = prefs.getString(KEY_OWNER, null) ?: return null
        val repo = prefs.getString(KEY_REPO, null) ?: return null
        val token = readToken() ?: return null
        return SyncConfig(owner = owner, repo = repo, path = prefs.getString(KEY_PATH, null) ?: DEFAULT_PATH, token = token)
    }

    fun save(config: SyncConfig) {
        val (iv, cipherText) = TokenCipher.encrypt(config.token)
        prefs.edit {
            putString(KEY_OWNER, config.owner)
            putString(KEY_REPO, config.repo)
            putString(KEY_PATH, config.path)
            putString(KEY_TOKEN_IV, iv)
            putString(KEY_TOKEN, cipherText)
        }
    }

    fun clear() = prefs.edit { clear() }

    private fun readToken(): String? {
        val iv = prefs.getString(KEY_TOKEN_IV, null) ?: return null
        val cipherText = prefs.getString(KEY_TOKEN, null) ?: return null
        // Chiave persa (backup ripristinato su un altro telefono, reset del Keystore): va reinserito
        return runCatching { TokenCipher.decrypt(iv = iv, cipherText = cipherText) }.getOrNull()
    }

    companion object {
        const val DEFAULT_PATH = "vault.json"
        private const val PREFS = "sync"
        private const val KEY_OWNER = "repo_owner"
        private const val KEY_REPO = "repo_name"
        private const val KEY_PATH = "file_path"
        private const val KEY_TOKEN = "token"
        private const val KEY_TOKEN_IV = "token_iv"
    }
}

/** Cifratura del token con una chiave dell'Android Keystore. */
internal object TokenCipher {

    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "command_quiver_sync_token"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128

    fun encrypt(plain: String): Pair<String, String> {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return encode(cipher.iv) to encode(encrypted)
    }

    fun decrypt(iv: String, cipherText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, decode(iv)))
        return String(cipher.doFinal(decode(cipherText)), Charsets.UTF_8)
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as SecretKey?)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(text: String) = Base64.decode(text, Base64.NO_WRAP)
}
