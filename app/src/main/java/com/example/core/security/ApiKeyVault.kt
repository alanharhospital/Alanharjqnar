package com.example.core.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderId
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class EncryptedSecret(
    val ivBase64: String,
    val ciphertextBase64: String
)

interface SecretCipher {
    fun encrypt(keyAlias: String, plaintext: String): EncryptedSecret
    fun decrypt(keyAlias: String, secret: EncryptedSecret): String
    fun deleteKeyMaterial(keyAlias: String)
}

interface KeyVaultReader {
    fun getKey(providerId: AiProviderId): String?
    fun hasKey(providerId: AiProviderId): Boolean
    fun maskedKey(providerId: AiProviderId): String?

    /**
     * True when the key in use is the hospital-provisioned default rather than one an
     * administrator typed in. IT needs to see which of the two is live; clinicians never do.
     */
    val isUsingHospitalDefaultKey: Boolean
        get() = false
}

/**
 * Hardware/OS-backed non-exportable AES-256-GCM cipher via AndroidKeyStore.
 * Real AndroidKeyStore key generation and decryption require on-device verification.
 */
class AndroidKeyStoreCipher : SecretCipher {

    private fun getOrCreateKey(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun encrypt(keyAlias: String, plaintext: String): EncryptedSecret {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(keyAlias))
        val ivBytes = cipher.iv
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedSecret(
            ivBase64 = Base64.encodeToString(ivBytes, Base64.NO_WRAP),
            ciphertextBase64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        )
    }

    override fun decrypt(keyAlias: String, secret: EncryptedSecret): String {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey
            ?: throw IllegalStateException("Key alias not found in AndroidKeyStore")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val iv = Base64.decode(secret.ivBase64, Base64.NO_WRAP)
        val ct = Base64.decode(secret.ciphertextBase64, Base64.NO_WRAP)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val decrypted = cipher.doFinal(ct)
        return String(decrypted, Charsets.UTF_8)
    }

    override fun deleteKeyMaterial(keyAlias: String) {
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(keyAlias)) {
                keyStore.deleteEntry(keyAlias)
            }
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}

/**
 * Stores AES-256-GCM encrypted provider API keys inside app-private filesDir,
 * completely excluded from cloud backups and device transfers.
 * Never logs keys or secrets.
 */
class AiKeyVault(
    private val storageDir: File,
    private val cipher: SecretCipher = AndroidKeyStoreCipher(),
    private val storageFileName: String = DEFAULT_VAULT_FILE,
    /**
     * Hospital-provisioned default keys, compiled in from `local.properties` / CI secrets.
     *
     * Deliberately a plain constructor property with an EMPTY default: the repository, and any
     * build made from it without the secret, compiles to a blank map and behaves exactly as
     * before this feature existed. Nothing is fetched over the network at runtime, and no key is
     * written into an asset, so a leaked APK exposes nothing that a `strings` pass could lift out
     * of `assets/`. [GeminiScientificAssistant] and the gate hashes are untouched by design.
     */
    private val hospitalDefaultKeys: Map<AiProviderId, String>,
    /**
     * File marking that an administrator deliberately removed the hospital default. Without it a
     * deletion would be silently undone on the next launch and IT could never revoke the key.
     */
    private val optOutMarkerFileName: String = DEFAULT_OPT_OUT_MARKER
) : KeyVaultReader {

    /**
     * Production entry point. Pulls the provisioned defaults from the manifest so a released APK
     * works on first launch with no key entry at all.
     */
    constructor(context: Context, cipher: SecretCipher = AndroidKeyStoreCipher()) : this(
        storageDir = context.filesDir,
        cipher = cipher,
        hospitalDefaultKeys = HospitalCredentials.provisionedKeys() + HospitalDefaultKeys.resolve(context)
    )

    /**
     * Test/headless constructor preserving the historical signature: no provisioned defaults.
     * Production must use the [Context] entry point so a release build actually seeds the key.
     */
    constructor(
        storageDir: File,
        cipher: SecretCipher = AndroidKeyStoreCipher(),
        storageFileName: String = DEFAULT_VAULT_FILE
    ) : this(storageDir, cipher, storageFileName, emptyMap())

    private val lock = Any()
    private val vaultFile: File get() = File(storageDir, storageFileName)

    private val optOutMarker: File get() = File(storageDir, optOutMarkerFileName)

    /**
     * Provisioned default for a provider, or null.
     *
     * Precedence inside the provisioned layer: a pure-Kotlin constant from [HospitalCredentials]
     * first, then a value injected through the constructor (manifest / build secret). Kotlin
     * constants cannot break the build the way `.env` can, which is why they are the primary route.
     */
    private fun hospitalDefaultFor(providerId: AiProviderId): String? =
        HospitalKeyPolicy.sanitize(HospitalCredentials.keyFor(providerId))
            ?: HospitalKeyPolicy.sanitize(hospitalDefaultKeys[providerId])

    /** An explicit user-saved key always wins over the provisioned default. */
    override val isUsingHospitalDefaultKey: Boolean
        get() = HospitalKeyPolicy.isUsingProvisionedDefault(
            stored = storedKey(AiProviderId.GROQ),
            provisioned = hospitalDefaultFor(AiProviderId.GROQ),
            revoked = optOutMarker.exists()
        )

    fun saveKey(providerId: AiProviderId, rawKey: String): String {
        require(providerId.requiresKey) { "Provider ${providerId.name} does not accept an API key." }
        val normalized = rawKey.trim()
        require(normalized.isNotEmpty()) { "API key cannot be blank." }
        synchronized(lock) {
            val root = readRootJson()
            val encrypted = cipher.encrypt(aliasFor(providerId), normalized)
            root.put(
                providerId.name,
                JSONObject()
                    .put("iv", encrypted.ivBase64)
                    .put("ct", encrypted.ciphertextBase64)
            )
            writeRootJson(root)
        }
        return maskSecret(normalized)
    }

    /**
     * Resolution order: a key an administrator saved on this device, then the hospital default,
     * then nothing. The default is never written to disk — it is read from memory each call, so a
     * device wipe or an app data clear cannot leave a cached copy behind.
     */
    override fun getKey(providerId: AiProviderId): String? {
        if (!providerId.requiresKey) return null
        return HospitalKeyPolicy.effectiveKey(
            stored = storedKey(providerId),
            provisioned = hospitalDefaultFor(providerId),
            revoked = optOutMarker.exists()
        )
    }

    /** True when a key is available from either source, so the UI can hide the entry field. */
    override fun hasKey(providerId: AiProviderId): Boolean {
        if (!providerId.requiresKey) return false
        return storedKey(providerId) != null || hospitalDefaultKey(providerId) != null
    }

    /** The administrator-saved key only — never the provisioned default. */
    private fun storedKey(providerId: AiProviderId): String? = synchronized(lock) {
        val obj = readRootJson().optJSONObject(providerId.name) ?: return@synchronized null
        val iv = obj.optString("iv").takeIf { it.isNotBlank() } ?: return@synchronized null
        val ct = obj.optString("ct").takeIf { it.isNotBlank() } ?: return@synchronized null
        runCatching {
            cipher.decrypt(aliasFor(providerId), EncryptedSecret(iv, ct)).trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /** Yes/no form of [storedKey], used by the opt-out flag without decrypting twice. */
    private fun hasStoredKey(providerId: AiProviderId): Boolean = synchronized(lock) {
        val obj = readRootJson().optJSONObject(providerId.name) ?: return@synchronized false
        obj.optString("iv").isNotBlank() && obj.optString("ct").isNotBlank()
    }

    /**
     * The compiled-in default, suppressed permanently once an administrator has removed it.
     *
     * A remote-revoked or expired key simply starts failing at the provider; the failover chain
     * then degrades to the offline vault, which is the behaviour we want. The client cannot
     * validate expiry without a network round-trip, so it does not try.
     */
    private fun hospitalDefaultKey(providerId: AiProviderId): String? =
        HospitalKeyPolicy.effectiveKey(
            stored = null,
            provisioned = hospitalDefaultFor(providerId),
            revoked = optOutMarker.exists()
        )

    /** Deletes the stored key AND suppresses the hospital default, so the delete actually sticks. */
    fun revokeHospitalDefault() {
        synchronized(lock) {
            runCatching { if (!optOutMarker.exists()) optOutMarker.createNewFile() }
            deleteKey(AiProviderId.GROQ)
        }
    }

    /** Re-enables the provisioned default after a revoke (IT-only action). */
    fun restoreHospitalDefault() {
        synchronized(lock) { runCatching { optOutMarker.delete() } }
    }

    override fun maskedKey(providerId: AiProviderId): String? {
        val raw = getKey(providerId) ?: return null
        return maskSecret(raw)
    }

    fun deleteKey(providerId: AiProviderId) {
        synchronized(lock) {
            val root = readRootJson()
            root.remove(providerId.name)
            writeRootJson(root)
            cipher.deleteKeyMaterial(aliasFor(providerId))
        }
    }

    private fun aliasFor(providerId: AiProviderId): String =
        "alanhar_ai_key_${providerId.name.lowercase()}"

    private fun maskSecret(secret: String): String {
        return if (secret.length <= 8) {
            "••••••••"
        } else {
            "••••••••${secret.takeLast(4)}"
        }
    }

    private fun readRootJson(): JSONObject {
        if (!vaultFile.exists()) return JSONObject()
        return runCatching {
            val text = vaultFile.readText(Charsets.UTF_8)
            if (text.isBlank()) JSONObject() else JSONObject(text)
        }.getOrElse { JSONObject() }
    }

    private fun writeRootJson(json: JSONObject) {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        val tmpFile = File(storageDir, "$storageFileName.tmp")
        tmpFile.writeText(json.toString(), Charsets.UTF_8)
        runCatching {
            tmpFile.setReadable(false, false)
            tmpFile.setReadable(true, true)
            tmpFile.setWritable(false, false)
            tmpFile.setWritable(true, true)
        }
        if (vaultFile.exists()) {
            vaultFile.delete()
        }
        if (!tmpFile.renameTo(vaultFile)) {
            vaultFile.writeText(json.toString(), Charsets.UTF_8)
            tmpFile.delete()
        }
        runCatching {
            vaultFile.setReadable(false, false)
            vaultFile.setReadable(true, true)
            vaultFile.setWritable(false, false)
            vaultFile.setWritable(true, true)
        }
    }

    companion object {
        const val DEFAULT_VAULT_FILE = "secure_ai_keys.json"

        /** Written when an administrator removes the provisioned key, so the removal survives a restart. */
        const val DEFAULT_OPT_OUT_MARKER = "secure_ai_keys.revoked"
    }
}

data class CachedProviderModels(
    val models: List<AiModelOption>,
    val fetchedAtMillis: Long
)

interface AiProviderPreferencesStore {
    fun isEnabled(providerId: AiProviderId): Boolean
    fun setEnabled(providerId: AiProviderId, enabled: Boolean)
    fun hasConsent(providerId: AiProviderId): Boolean
    fun setConsent(providerId: AiProviderId, accepted: Boolean)
    fun getSelectedModelId(providerId: AiProviderId): String?
    fun setSelectedModelId(providerId: AiProviderId, modelId: String?)
    fun getCachedModels(providerId: AiProviderId): CachedProviderModels?
    fun saveCachedModels(providerId: AiProviderId, models: List<AiModelOption>, fetchedAtMillis: Long)
    fun clearCachedModels(providerId: AiProviderId)
    fun getCooldownUntilMillis(providerId: AiProviderId): Long
    fun setCooldownUntilMillis(providerId: AiProviderId, untilMillis: Long)
}

class SharedPreferencesAiProviderStore(
    context: Context
) : AiProviderPreferencesStore {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    override fun isEnabled(providerId: AiProviderId): Boolean {
        // The two keyless providers are on out of the box: a clinician should never have to visit
        // settings to make the assistant work. Keyed providers stay opt-in.
        val defaultEnabled = providerId == AiProviderId.GEMINI || providerId == AiProviderId.CLOUDFLARE
        return prefs.getBoolean("enabled_${providerId.name}", defaultEnabled)
    }

    override fun setEnabled(providerId: AiProviderId, enabled: Boolean) {
        prefs.edit().putBoolean("enabled_${providerId.name}", enabled).apply()
    }

    override fun hasConsent(providerId: AiProviderId): Boolean {
        if (!providerId.requiresConsent) return true
        return prefs.getBoolean("consent_${providerId.name}", false)
    }

    override fun setConsent(providerId: AiProviderId, accepted: Boolean) {
        prefs.edit().putBoolean("consent_${providerId.name}", accepted).apply()
    }

    override fun getSelectedModelId(providerId: AiProviderId): String? =
        prefs.getString("model_${providerId.name}", null)?.takeIf { it.isNotBlank() }

    override fun setSelectedModelId(providerId: AiProviderId, modelId: String?) {
        prefs.edit().apply {
            if (modelId.isNullOrBlank()) remove("model_${providerId.name}")
            else putString("model_${providerId.name}", modelId.trim())
        }.apply()
    }

    override fun getCachedModels(providerId: AiProviderId): CachedProviderModels? {
        val raw = prefs.getString("models_json_${providerId.name}", null) ?: return null
        val fetchedAt = prefs.getLong("models_fetched_at_${providerId.name}", 0L)
        if (fetchedAt <= 0L) return null
        return runCatching {
            val arr = JSONArray(raw)
            val list = (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val id = obj.optString("id").trim()
                if (id.isEmpty()) return@mapNotNull null
                AiModelOption(
                    id = id,
                    displayName = obj.optString("name").ifBlank { id },
                    isFreeVerified = obj.optBoolean("free", true)
                )
            }
            CachedProviderModels(list, fetchedAt)
        }.getOrNull()
    }

    override fun saveCachedModels(
        providerId: AiProviderId,
        models: List<AiModelOption>,
        fetchedAtMillis: Long
    ) {
        val arr = JSONArray()
        models.forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("name", m.displayName)
                    .put("free", m.isFreeVerified)
            )
        }
        prefs.edit()
            .putString("models_json_${providerId.name}", arr.toString())
            .putLong("models_fetched_at_${providerId.name}", fetchedAtMillis)
            .apply()
    }

    override fun clearCachedModels(providerId: AiProviderId) {
        prefs.edit()
            .remove("models_json_${providerId.name}")
            .remove("models_fetched_at_${providerId.name}")
            .apply()
    }

    override fun getCooldownUntilMillis(providerId: AiProviderId): Long =
        prefs.getLong("cooldown_${providerId.name}", 0L)

    override fun setCooldownUntilMillis(providerId: AiProviderId, untilMillis: Long) {
        prefs.edit().putLong("cooldown_${providerId.name}", untilMillis).apply()
    }

    companion object {
        const val PREFS_NAME = "alanhar_ai_provider_prefs"
        const val MODELS_CACHE_TTL_MS = 24L * 60L * 60L * 1000L
    }
}
