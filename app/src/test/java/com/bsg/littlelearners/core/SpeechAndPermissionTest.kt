package com.bsg.littlelearners.core

import com.bsg.littlelearners.core.permissions.MicPermissionAction
import com.bsg.littlelearners.core.permissions.MicPermissionPolicy
import com.bsg.littlelearners.core.speech.SpeechErrorType
import com.bsg.littlelearners.core.speech.SpeechEvent
import com.bsg.littlelearners.core.speech.SpeechRecognitionManager
import com.bsg.littlelearners.core.speech.SpeechRecognitionProvider
import com.bsg.littlelearners.core.speech.SpeechRequest
import com.bsg.littlelearners.core.speech.VoskSpeechProvider
import com.bsg.littlelearners.domain.model.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MicPermissionPolicyTest {
    @Test fun `granted permission starts listening`() =
        assertEquals(MicPermissionAction.START, MicPermissionPolicy.onMicTapped(granted = true, shouldShowRationale = false))

    @Test fun `first tap requests the permission`() =
        assertEquals(MicPermissionAction.REQUEST, MicPermissionPolicy.onMicTapped(granted = false, shouldShowRationale = false))

    @Test fun `after one refusal a rationale is shown first`() =
        assertEquals(MicPermissionAction.SHOW_RATIONALE, MicPermissionPolicy.onMicTapped(granted = false, shouldShowRationale = true))

    @Test fun `refusal falls back to tapping`() {
        assertEquals(MicPermissionAction.USE_TAP, MicPermissionPolicy.onRequestResult(false))
        assertEquals(MicPermissionAction.START, MicPermissionPolicy.onRequestResult(true))
    }
}

class SpeechRecognitionManagerTest {

    private class FakeProvider(override val engineName: String, private val languages: Set<AppLanguage>) : SpeechRecognitionProvider {
        var listened = false
        override suspend fun isAvailable(language: AppLanguage) = language in languages
        override fun listen(request: SpeechRequest, finishSignal: StateFlow<Boolean>): Flow<SpeechEvent> {
            listened = true
            return flowOf(SpeechEvent.Ready)
        }
    }

    @Test fun `first available provider is used per language`() = runTest {
        val vosk = FakeProvider("vosk", setOf(AppLanguage.EN))
        val device = FakeProvider("device", setOf(AppLanguage.EN, AppLanguage.UR))
        val manager = SpeechRecognitionManager(listOf(vosk, device))
        assertEquals("vosk", manager.providerFor(AppLanguage.EN)?.engineName)
        assertEquals("device", manager.providerFor(AppLanguage.UR)?.engineName)
    }

    @Test fun `no provider means unavailable and listen reports UNAVAILABLE without recording`() = runTest {
        val vosk = FakeProvider("vosk", setOf(AppLanguage.EN))
        val manager = SpeechRecognitionManager(listOf(vosk))
        assertNull(manager.providerFor(AppLanguage.UR))
        assertFalse(manager.capability(AppLanguage.UR).available)
        val events = manager.listen(SpeechRequest(AppLanguage.UR, listOf("شیر")), MutableStateFlow(false)).toList()
        assertEquals(listOf(SpeechEvent.Error(SpeechErrorType.UNAVAILABLE)), events)
        assertFalse(vosk.listened)
    }
}

class VoskParsingTest {
    @Test fun `grammar spells digits as words, keeps latin phrases and adds unk`() {
        val grammar = VoskSpeechProvider.grammarJson(listOf("7", "Lion", "a lion", "شیر", "Thank You!"))
        assertEquals("""["seven","lion","a lion","thank you","[unk]"]""", grammar)
    }

    @Test fun `result json is parsed with average word confidence`() {
        val h = VoskSpeechProvider.parseResult("""{"result":[{"conf":1.0,"word":"a"},{"conf":0.5,"word":"lion"}],"text":"a lion"}""")!!
        assertEquals("a lion", h.text)
        assertEquals(0.75f, h.confidence!!, 0.001f)
        assertTrue(h.constrained)
    }

    @Test fun `empty result is ignored`() {
        assertNull(VoskSpeechProvider.parseResult("""{"text":""}"""))
        assertEquals("", VoskSpeechProvider.parsePartial("""{"partial":""}"""))
        assertEquals("li", VoskSpeechProvider.parsePartial("""{"partial":"li"}"""))
    }
}
