package com.personal.awareness

import android.app.Application
import com.personal.awareness.data.local.AppDatabase
import com.personal.awareness.data.preferences.SettingsRepository
import com.personal.awareness.data.remote.GeminiApiService

class AwarenessApp : Application() {

    lateinit var database: AppDatabase
        private set

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var geminiApiService: GeminiApiService
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        geminiApiService = GeminiApiService()
    }
}
