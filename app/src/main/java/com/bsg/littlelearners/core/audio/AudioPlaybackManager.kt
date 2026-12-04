package com.bsg.littlelearners.core.audio

import android.content.Context
import android.media.MediaPlayer
import android.util.Log
import com.bsg.littlelearners.domain.model.AppLanguage
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single entry point for everything the app plays:
 *  1. bundled audio assets (`assets/audio/...`) – preferred when a content item has one,
 *  2. offline text-to-speech,
 *  3. otherwise nothing (callers show the prompt visually instead).
 * Sound effects are synthesised locally by [SoundEffectPlayer].
 */
interface AudioPlayer {
    /** True if prompts in [language] can be spoken offline on this device. */
    suspend fun canSpeak(language: AppLanguage): Boolean
    /** @return true if something audible was played. */
    suspend fun playPrompt(text: String, language: AppLanguage, assetPath: String? = null): Boolean
    fun effect(effect: SoundEffect)
    fun stopPrompt()
}

@Singleton
class AudioPlaybackManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val synthesizer: SpeechSynthesizer,
    private val effects: SoundEffectPlayer,
) : AudioPlayer {
    private var player: MediaPlayer? = null

    override suspend fun canSpeak(language: AppLanguage): Boolean = synthesizer.isAvailable(language)

    override suspend fun playPrompt(text: String, language: AppLanguage, assetPath: String?): Boolean {
        stopPrompt()
        if (assetPath != null && playAsset(assetPath)) return true
        return synthesizer.speak(text, language)
    }

    override fun effect(effect: SoundEffect) = effects.play(effect)

    override fun stopPrompt() {
        synthesizer.stop()
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
    }

    private suspend fun playAsset(path: String): Boolean = withContext(Dispatchers.Main) {
        runCatching {
            context.assets.openFd("audio/$path").use { fd ->
                MediaPlayer().apply {
                    setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                    setOnCompletionListener { it.release(); if (player === it) player = null }
                    prepare()
                    start()
                }.also { player = it }
            }
            true
        }.onFailure { Log.w(TAG, "Bundled audio '$path' unavailable", it) }.getOrDefault(false)
    }

    companion object {
        private const val TAG = "AudioPlaybackManager"
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AudioModule {
    @Binds abstract fun bindAudioPlayer(impl: AudioPlaybackManager): AudioPlayer
}
