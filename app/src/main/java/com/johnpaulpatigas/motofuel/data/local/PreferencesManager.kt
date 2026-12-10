package com.johnpaulpatigas.motofuel.data.local

import android.content.Context
import androidx.core.content.edit
import com.johnpaulpatigas.motofuel.data.model.AppTheme

interface MotoFuelPreferences {
    var appTheme: AppTheme
    var tankCapacityLiters: Double
    var targetKmLiters: Double
}

/**
 * Persists application settings (e.g. AppTheme preference) in local SharedPreferences.
 */
class PreferencesManager(context: Context) : MotoFuelPreferences {

    private val prefs = context.getSharedPreferences("motofuel_preferences", Context.MODE_PRIVATE)

    override var appTheme: AppTheme
        get() {
            val savedName = prefs.getString(KEY_APP_THEME, AppTheme.DARK.name)
            return try {
                AppTheme.valueOf(savedName ?: AppTheme.DARK.name)
            } catch (e: Exception) {
                AppTheme.DARK
            }
        }
        set(value) {
            prefs.edit { putString(KEY_APP_THEME, value.name) }
        }

    override var tankCapacityLiters: Double
        get() = readDoublePref(KEY_TANK_CAPACITY)
        set(value) {
            prefs.edit { putString(KEY_TANK_CAPACITY, value.toString()) }
        }

    override var targetKmLiters: Double
        get() = readDoublePref(KEY_TARGET_KM_LITERS)
        set(value) {
            prefs.edit { putString(KEY_TARGET_KM_LITERS, value.toString()) }
        }

    private fun readDoublePref(key: String): Double {
        prefs.getString(key, null)?.toDoubleOrNull()?.let { return it }
        if (prefs.contains(key)) {
            return prefs.getFloat(key, 0.0f).toDouble()
        }
        return 0.0
    }

    companion object {
        private const val KEY_APP_THEME = "key_app_theme"
        private const val KEY_TANK_CAPACITY = "key_tank_capacity"
        private const val KEY_TARGET_KM_LITERS = "key_target_km_liters"
    }
}
