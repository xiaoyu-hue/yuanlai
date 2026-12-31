package yuanlai.app.data.repository

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 二期可插拔配置。OAuth App 的 client_id 不是密钥（设备授权流程本就无
 * client_secret），内置官方 OAuth App 的 client_id 开箱可登录；设置页写入偏好可覆盖为自建值，
 * 清空恢复内置默认。AI 导读后端地址同理，
 * 默认空表示未启用，模型密钥只存在于后端，应用内无密钥。
 */
object OAuthConfig {
    /** 内置官方 OAuth App「源来 Yuanlai」的 client_id（公开标识符，非密钥）。 */
    const val DEFAULT_CLIENT_ID = "Ov23liP2S2ADcLlkS2Im"

    /** 只读层级：read:user 读账号与公开数据；notifications 为通知接口官方要求。 */
    const val READ_SCOPES = "read:user notifications"

    /** 写入层级单独申请（W2-02）：加 Star 与回复议题。范围较宽，申请时须明示。 */
    const val WRITE_SCOPE = "public_repo"

    fun scopes(writeAccess: Boolean): String = if (writeAccess) "$READ_SCOPES $WRITE_SCOPE" else READ_SCOPES
}

data class Phase2Config(
    val githubClientId: String = OAuthConfig.DEFAULT_CLIENT_ID,
    val aiGuideBaseUrl: String = "",
)

/** 二期偏好：client_id 覆盖、AI 导读后端地址、忽略的安装包版本。 */
interface Phase2Preferences {
    suspend fun config(): Phase2Config

    suspend fun setGithubClientId(clientId: String)

    suspend fun setAiGuideBaseUrl(baseUrl: String)

    /** 已忽略版本键集合，键形如 owner/repo@v1.2.3。 */
    suspend fun ignoredVersions(): Set<String>

    suspend fun setVersionIgnored(
        key: String,
        ignored: Boolean,
    )
}

private val Context.phase2DataStore: DataStore<Preferences> by
    preferencesDataStore(name = "phase2")

class DataStorePhase2Preferences(
    private val context: Context,
) : Phase2Preferences {
    override suspend fun config(): Phase2Config {
        val prefs = context.phase2DataStore.data.first()
        return Phase2Config(
            githubClientId =
                prefs[KEY_CLIENT_ID]?.trim()?.takeIf { it.isNotEmpty() }
                    ?: OAuthConfig.DEFAULT_CLIENT_ID,
            aiGuideBaseUrl = prefs[KEY_AI_GUIDE_BASE_URL]?.trim().orEmpty(),
        )
    }

    override suspend fun setGithubClientId(clientId: String) {
        context.phase2DataStore.edit { it[KEY_CLIENT_ID] = clientId.trim() }
    }

    override suspend fun setAiGuideBaseUrl(baseUrl: String) {
        context.phase2DataStore.edit { it[KEY_AI_GUIDE_BASE_URL] = baseUrl.trim() }
    }

    override suspend fun ignoredVersions(): Set<String> = context.phase2DataStore.data.first()[KEY_IGNORED_VERSIONS] ?: emptySet()

    override suspend fun setVersionIgnored(
        key: String,
        ignored: Boolean,
    ) {
        context.phase2DataStore.edit { prefs ->
            val current = prefs[KEY_IGNORED_VERSIONS] ?: emptySet()
            prefs[KEY_IGNORED_VERSIONS] =
                if (ignored) current + key else current - key
        }
    }

    private companion object {
        val KEY_CLIENT_ID = stringPreferencesKey("github_client_id")
        val KEY_AI_GUIDE_BASE_URL = stringPreferencesKey("ai_guide_base_url")
        val KEY_IGNORED_VERSIONS = stringSetPreferencesKey("ignored_versions")
    }
}

/**
 * 已存储令牌。expiresAtEpochMs 为空表示 OAuth App 未开启令牌过期，
 * 令牌长期有效直至用户撤销；开启后靠 refreshToken 续期。
 */
data class StoredToken(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtEpochMs: Long?,
    val refreshExpiresAtEpochMs: Long?,
    val scopes: Set<String>,
    val login: String?,
) {
    fun isExpired(
        nowEpochMs: Long,
        skewMs: Long = EXPIRY_SKEW_MS,
    ): Boolean = expiresAtEpochMs != null && nowEpochMs + skewMs >= expiresAtEpochMs

    companion object {
        /** 提前 5 分钟视为过期，给续期留出余量。 */
        const val EXPIRY_SKEW_MS = 5 * 60 * 1000L
    }
}

interface TokenStore {
    suspend fun load(): StoredToken?

    suspend fun save(token: StoredToken)

    suspend fun clear()
}

/**
 * AES-GCM 加解密纯逻辑（密钥由外部注入）：随机 IV 前置拼接后 Base64。
 * 与 Android Keystore 解耦，宿主机测试可直接验证往返与篡改拒绝。
 */
class AesGcmTokenCipher(
    private val key: SecretKey,
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    fun encrypt(plainText: String): String {
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val cipherText = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(iv + cipherText)
    }

    /** 解密失败（篡改、密钥更换）返回 null，调用方按未连接处理。 */
    fun decrypt(encoded: String): String? =
        runCatching {
            val bytes = Base64.getDecoder().decode(encoded)
            require(bytes.size > IV_BYTES)
            val iv = bytes.copyOfRange(0, IV_BYTES)
            val cipherText = bytes.copyOfRange(IV_BYTES, bytes.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        }.getOrNull()

    companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/** Android Keystore 中的 AES 密钥：不离开系统密钥库，应用只拿到加密能力。 */
object KeystoreTokenKey {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "yuanlai_github_token_key"

    fun getOrCreate(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val generator =
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec
                .Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }
}

@Serializable
private data class StoredTokenRecord(
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAtEpochMs: Long? = null,
    val refreshExpiresAtEpochMs: Long? = null,
    val scopes: List<String> = emptyList(),
    val login: String? = null,
)

private val tokenJson =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

/**
 * 令牌加密后存 DataStore：落盘的只有密文。令牌不进日志、导出与备份
 * （导出逻辑只读个人资产表，不读本存储）。
 */
class DataStoreTokenStore(
    private val context: Context,
    private val cipherProvider: () -> AesGcmTokenCipher = {
        AesGcmTokenCipher(KeystoreTokenKey.getOrCreate())
    },
) : TokenStore {
    override suspend fun load(): StoredToken? {
        val encoded =
            context.phase2DataStore.data.first()[KEY_TOKEN] ?: return null
        val plain =
            runCatching { cipherProvider().decrypt(encoded) }.getOrNull()
                ?: return null
        val record =
            runCatching {
                tokenJson.decodeFromString<StoredTokenRecord>(plain)
            }.getOrNull() ?: return null
        if (record.accessToken.isBlank()) return null
        return StoredToken(
            accessToken = record.accessToken,
            refreshToken = record.refreshToken,
            expiresAtEpochMs = record.expiresAtEpochMs,
            refreshExpiresAtEpochMs = record.refreshExpiresAtEpochMs,
            scopes = record.scopes.toSet(),
            login = record.login,
        )
    }

    override suspend fun save(token: StoredToken) {
        val record =
            StoredTokenRecord(
                accessToken = token.accessToken,
                refreshToken = token.refreshToken,
                expiresAtEpochMs = token.expiresAtEpochMs,
                refreshExpiresAtEpochMs = token.refreshExpiresAtEpochMs,
                scopes = token.scopes.toList(),
                login = token.login,
            )
        val encoded = cipherProvider().encrypt(tokenJson.encodeToString(record))
        context.phase2DataStore.edit { it[KEY_TOKEN] = encoded }
    }

    override suspend fun clear() {
        context.phase2DataStore.edit { it.remove(KEY_TOKEN) }
    }

    private companion object {
        val KEY_TOKEN = stringPreferencesKey("github_token_ciphertext")
    }
}
