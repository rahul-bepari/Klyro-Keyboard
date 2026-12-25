package dev.rahul.glasskeyboard

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Only what the user adds by hand is saved, encrypted with an Android Keystore key. */
object Vault {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("shortcuts", null) as SecretKey?)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("shortcuts",
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("glass", Context.MODE_PRIVATE)

    fun seal(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return cipher.iv + cipher.doFinal(plain)
    }

    fun open(sealed: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, 12))
        return cipher.doFinal(sealed, 12, sealed.size - 12)
    }

    fun load(c: Context): List<String> = try {
        val saved = prefs(c).getString("data", null)
        if (saved == null) emptyList()
        else String(open(Base64.decode(saved, Base64.NO_WRAP))).split("\n").filter { it.isNotEmpty() }
    } catch (e: Exception) { emptyList() } // for example, before the first unlock

    fun save(c: Context, items: List<String>): Boolean = try {
        val bytes = seal(items.joinToString("\n").toByteArray())
        prefs(c).edit().putString("data", Base64.encodeToString(bytes, Base64.NO_WRAP)).commit()
    } catch (e: Exception) { false }

    fun get(c: Context, name: String, default: Int) =
        try { prefs(c).getInt(name, default) } catch (e: Exception) { default }
    fun set(c: Context, name: String, value: Int) {
        try { prefs(c).edit().putInt(name, value).apply() } catch (e: Exception) { }
    }
    fun clearAll(c: Context) {
        try { prefs(c).edit().clear().commit() } catch (e: Exception) { }
        Backdrop.remove(c)
        Clips.items.clear()
        Emoji.recent.clear()
    }

    /** 0 follows the phone, 1 dark, 2 light. */
    fun theme(c: Context) = try { prefs(c).getInt("theme", 0) } catch (e: Exception) { 0 }
    fun nextTheme(c: Context) {
        try { prefs(c).edit().putInt("theme", (theme(c) + 1) % 3).apply() } catch (e: Exception) { }
    }
}

/** Clipboard history lives in memory only, encrypted with a key made fresh for each run. */
object Clips {
    private val key by lazy { KeyGenerator.getInstance("AES").apply { init(256) }.generateKey() }

    class Clip(value: String, val kind: String = "", var pinned: Boolean = false,
               val time: Long = System.currentTimeMillis()) {
        private val iv: ByteArray
        private val data: ByteArray
        init {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            iv = cipher.iv
            data = cipher.doFinal(value.toByteArray())
        }
        val text: String get() {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            return String(cipher.doFinal(data))
        }
    }
    val items = ArrayList<Clip>()
    var expire = true

    fun prune() {
        val limit = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        if (expire) items.removeAll { !it.pinned && it.time < limit }
    }

    fun add(text: String) {
        if (text.isBlank() || text.length > 100_000) return
        prune()
        // Details found inside go in first, so the whole text stays on top.
        Extract.from(text).filter { it.second != text.trim() }.asReversed()
            .forEach { insert(it.second, it.first) }
        insert(text, "")
    }

    private fun insert(text: String, kind: String) {
        val old = items.firstOrNull { it.text == text }
        items.remove(old)
        items.add(0, Clip(text, kind.ifEmpty { old?.kind ?: "" }, old?.pinned == true))
        while (items.size > 200) {
            val i = items.indexOfLast { !it.pinned }
            items.removeAt(if (i >= 0) i else items.lastIndex)
        }
    }
}
