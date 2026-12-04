package com.bsg.littlelearners

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bsg.littlelearners.core.designsystem.LocalizedApp
import com.bsg.littlelearners.core.designsystem.components.PlayfulBackground
import com.bsg.littlelearners.core.navigation.AppNavHost
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val language by settingsRepository.observeAppLanguage().collectAsStateWithLifecycle(AppLanguage.EN)
            LocalizedApp(language) {
                PlayfulBackground { AppNavHost() }
            }
        }
    }
}
