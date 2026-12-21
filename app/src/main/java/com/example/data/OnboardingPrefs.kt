package com.example.data

import android.content.Context

interface OnboardingPreferences {
    fun hasSeenOnboarding(): Boolean
    fun markOnboardingSeen()
}

class SharedPrefsOnboardingPreferences(
    context: Context,
) : OnboardingPreferences {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun hasSeenOnboarding(): Boolean =
        prefs.getBoolean(KEY_HAS_SEEN_VIEWPORT_ONBOARDING, false)

    override fun markOnboardingSeen() {
        prefs.edit().putBoolean(KEY_HAS_SEEN_VIEWPORT_ONBOARDING, true).apply()
    }

    private companion object {
        const val PREFS_NAME = "formia_studio_prefs"
        const val KEY_HAS_SEEN_VIEWPORT_ONBOARDING = "has_seen_viewport_onboarding"
    }
}

interface StudioThemePreferences {
    fun isDarkStudio(): Boolean
    fun setDarkStudio(enabled: Boolean)
}

/** Remembers the last opened scene for each workspace and user. */
class SharedPrefsLastProjectPreferences(
    context: Context,
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLastProjectId(workspaceKey: String): String? =
        prefs.getString(lastProjectKey(workspaceKey), null)?.takeIf { it.isNotBlank() }

    fun setLastProjectId(workspaceKey: String, projectId: String) {
        prefs.edit().putString(lastProjectKey(workspaceKey), projectId).apply()
    }

    private fun lastProjectKey(workspaceKey: String): String = "last_project_$workspaceKey"

    private companion object {
        const val PREFS_NAME = "formia_studio_prefs"
    }
}

class SharedPrefsStudioThemePreferences(
    context: Context,
) : StudioThemePreferences {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun isDarkStudio(): Boolean =
        prefs.getBoolean(KEY_DARK_STUDIO_ENABLED, false)

    override fun setDarkStudio(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_STUDIO_ENABLED, enabled).apply()
    }

    private companion object {
        const val PREFS_NAME = "formia_studio_prefs"
        const val KEY_DARK_STUDIO_ENABLED = "dark_studio_enabled"
    }
}
