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
