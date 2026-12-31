package yuanlai.app.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import yuanlai.app.core.designsystem.ThemeMode

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** 图片质量：高清加载封面图；省流量不加载封面，只显示占位。 */
enum class ImageQuality {
    HIGH,
    DATA_SAVER,
}

/** 全部用户偏好的快照，界面单一数据源。 */
data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val onboardingDone: Boolean = false,
    val selectedChannelIds: Set<String> = emptySet(),
    val fontScale: Float = 1.0f,
    val imageQuality: ImageQuality = ImageQuality.HIGH,
    val historyEnabled: Boolean = true,
    val clipboardHintEnabled: Boolean = true,
    val snapshotBatch: String? = null,
)

/**
 * 偏好持久化（DataStore Preferences 官方方案）。
 * 冷启动只读本地，不发任何网络请求。
 */
class AppPreferences(
    private val context: Context,
) {
    val preferences: Flow<UserPreferences> =
        context.dataStore.data.map { prefs ->
            UserPreferences(
                themeMode = ThemeMode.fromStored(prefs[KEY_THEME_MODE]),
                onboardingDone = prefs[KEY_ONBOARDING_DONE] ?: false,
                selectedChannelIds = prefs[KEY_CHANNELS] ?: emptySet(),
                fontScale = prefs[KEY_FONT_SCALE] ?: 1.0f,
                imageQuality =
                    runCatching {
                        ImageQuality.valueOf(prefs[KEY_IMAGE_QUALITY].orEmpty())
                    }.getOrDefault(ImageQuality.HIGH),
                historyEnabled = prefs[KEY_HISTORY_ENABLED] ?: true,
                clipboardHintEnabled = prefs[KEY_CLIPBOARD_HINT] ?: true,
                snapshotBatch = prefs[KEY_SNAPSHOT_BATCH],
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setOnboarding(
        done: Boolean,
        channelIds: Set<String>,
    ) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_DONE] = done
            prefs[KEY_CHANNELS] = channelIds
        }
    }

    suspend fun setSelectedChannels(channelIds: Set<String>) {
        context.dataStore.edit { it[KEY_CHANNELS] = channelIds }
    }

    suspend fun setFontScale(scale: Float) {
        context.dataStore.edit { it[KEY_FONT_SCALE] = scale.coerceIn(0.85f, 1.3f) }
    }

    suspend fun setImageQuality(quality: ImageQuality) {
        context.dataStore.edit { it[KEY_IMAGE_QUALITY] = quality.name }
    }

    suspend fun setHistoryEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HISTORY_ENABLED] = enabled }
    }

    suspend fun setClipboardHintEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_CLIPBOARD_HINT] = enabled }
    }

    suspend fun setSnapshotBatch(batch: String) {
        context.dataStore.edit { it[KEY_SNAPSHOT_BATCH] = batch }
    }

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val KEY_CHANNELS = stringSetPreferencesKey("selected_channels")
        val KEY_FONT_SCALE = floatPreferencesKey("font_scale")
        val KEY_IMAGE_QUALITY = stringPreferencesKey("image_quality")
        val KEY_HISTORY_ENABLED = booleanPreferencesKey("history_enabled")
        val KEY_CLIPBOARD_HINT = booleanPreferencesKey("clipboard_hint_enabled")
        val KEY_SNAPSHOT_BATCH = stringPreferencesKey("snapshot_batch")
    }
}
