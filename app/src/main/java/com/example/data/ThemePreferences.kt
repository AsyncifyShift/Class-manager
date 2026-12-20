package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.security.SecureRandom

private val Context.settingsDataStore by preferencesDataStore(name = "class_management_prefs")

class ThemePreferences(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_mode")
    private val ownerPinHashKey = stringPreferencesKey("owner_pin_hash")
    private val ownerPinSaltKey = stringPreferencesKey("owner_pin_salt")
    private val activeRoleKey = stringPreferencesKey("active_role")
    private val parentStudentIdKey = stringPreferencesKey("parent_student_id")

    val themeMode: Flow<ThemeMode> = context.settingsDataStore.data.map { prefs ->
        ThemeMode.fromRaw(prefs[themeKey])
    }

    val hasOwnerPin: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        !prefs[ownerPinHashKey].isNullOrBlank()
    }

    val savedRole: Flow<UserRole> = context.settingsDataStore.data.map { prefs ->
        UserRole.fromRaw(prefs[activeRoleKey])
    }

    val savedParentStudentId: Flow<String?> = context.settingsDataStore.data.map { prefs ->
        prefs[parentStudentIdKey]?.takeIf { it.isNotBlank() }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[themeKey] = mode.name
        }
    }

    suspend fun setOwnerPin(pin: String?) {
        val clean = pin?.trim().orEmpty()
        context.settingsDataStore.edit { prefs ->
            if (clean.isEmpty()) {
                prefs.remove(ownerPinHashKey)
                prefs.remove(ownerPinSaltKey)
            } else {
                val saltBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
                val saltHex = saltBytes.joinToString("") { "%02x".format(it) }
                prefs[ownerPinSaltKey] = saltHex
                prefs[ownerPinHashKey] = hashPin(clean, saltHex)
            }
        }
    }

    suspend fun verifyOwnerPin(pin: String): Boolean {
        val prefs = context.settingsDataStore.data.first()
        val storedHash = prefs[ownerPinHashKey].orEmpty()
        val salt = prefs[ownerPinSaltKey].orEmpty()
        return if (storedHash.isBlank()) true else hashPin(pin.trim(), salt) == storedHash
    }

    suspend fun setSession(role: UserRole, parentStudentId: String? = null) {
        context.settingsDataStore.edit { prefs ->
            prefs[activeRoleKey] = role.name
            if (role == UserRole.PARENT && !parentStudentId.isNullOrBlank()) {
                prefs[parentStudentIdKey] = parentStudentId
            } else {
                prefs.remove(parentStudentIdKey)
            }
        }
    }

    private fun hashPin(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
