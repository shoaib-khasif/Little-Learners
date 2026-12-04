package com.bsg.littlelearners.core.speech

import com.bsg.littlelearners.domain.model.AppLanguage
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import javax.inject.Singleton

/**
 * Chooses the first provider that is verified to work offline for a language.
 *
 * Order: bundled Vosk first (grammar-constrained, identical on every device), then the Android
 * on-device recognizer (only where its model for the language is installed). If none is available
 * the caller must use the listen-and-select (tap) variant of the activity.
 */
class SpeechRecognitionManager(private val providers: List<SpeechRecognitionProvider>) {

    suspend fun providerFor(language: AppLanguage): SpeechRecognitionProvider? =
        providers.firstOrNull { runCatching { it.isAvailable(language) }.getOrDefault(false) }

    suspend fun capability(language: AppLanguage): SpeechCapability {
        val provider = providerFor(language)
        return SpeechCapability(language, provider != null, provider?.engineName)
    }

    fun listen(request: SpeechRequest, finishSignal: StateFlow<Boolean>): Flow<SpeechEvent> = flow {
        val provider = providerFor(request.language)
        if (provider == null) emit(SpeechEvent.Error(SpeechErrorType.UNAVAILABLE))
        else provider.listen(request, finishSignal).collect { emit(it) }
    }

}

@Module
@InstallIn(SingletonComponent::class)
object SpeechModule {
    @Provides
    @Singleton
    fun provideSpeechRecognitionManager(
        vosk: VoskSpeechProvider,
        android: AndroidOnDeviceSpeechProvider,
    ): SpeechRecognitionManager = SpeechRecognitionManager(listOf(vosk, android))
}
