package com.bsg.littlelearners

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bsg.littlelearners.core.database.AppDatabase
import com.bsg.littlelearners.core.database.Migrations
import com.bsg.littlelearners.core.speech.MicrophoneRecorder
import com.bsg.littlelearners.core.speech.VoskModelManager
import com.bsg.littlelearners.core.speech.VoskSpeechProvider
import com.bsg.littlelearners.data.content.ContentSeeder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vosk.Recognizer

/** Checks that must hold on a real device for the app to work in airplane mode. */
@RunWith(AndroidJUnit4::class)
class OfflineComplianceTest {

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun appDoesNotRequestInternetOrNetworkStatePermission() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions.orEmpty().toSet()
        assertFalse(Manifest.permission.INTERNET in requested)
        assertFalse(Manifest.permission.ACCESS_NETWORK_STATE in requested)
        assertTrue(Manifest.permission.RECORD_AUDIO in requested)
    }

    @Test fun allLearningContentIsBundled() {
        val text = context.assets.open(ContentSeeder.CONTENT_ASSET).bufferedReader().use { it.readText() }
        val file = ContentSeeder.parse(text)
        assertEquals(21, file.categories.size)
    }

    @Test fun speechModelAndFontsAreBundled() {
        assertTrue(context.assets.list(VoskModelManager.ASSET_DIR).orEmpty().contains("am"))
        assertNotNull(context.resources.getFont(R.font.noto_nastaliq_urdu))
    }
}

/**
 * Proves the bundled Vosk model loads and runs with the native library on this device, fully
 * offline. Silence must produce no transcript (so it is evaluated as UNCLEAR, never wrong).
 */
@RunWith(AndroidJUnit4::class)
class VoskOnDeviceTest {
    @Test fun bundledEnglishModelLoadsAndRecognisesSilenceAsNothing() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = VoskModelManager(context, Dispatchers.IO).model()
        val grammar = VoskSpeechProvider.grammarJson(listOf("lion", "cat", "7"))
        Recognizer(model, MicrophoneRecorder.SAMPLE_RATE.toFloat(), grammar).use { recognizer ->
            val silence = ShortArray(MicrophoneRecorder.SAMPLE_RATE) // one second
            recognizer.acceptWaveForm(silence, silence.size)
            val result = VoskSpeechProvider.parseResult(recognizer.finalResult)
            assertTrue("silence produced '${result?.text}'", result == null || result.text == "[unk]")
        }
    }

    private inline fun <R> Recognizer.use(block: (Recognizer) -> R): R = try { block(this) } finally { close() }
}

/** Room's own migration test helper, using the exported schemas packaged as test assets. */
@RunWith(AndroidJUnit4::class)
class MigrationInstrumentedTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migrate2To3() {
        helper.createDatabase(TEST_DB, 2).apply {
            execSQL("INSERT INTO local_settings (id, selectedLanguageCode, isParentVerified, parentPin, soundEnabled, speechEnabled, dailyTimeLimitMinutes, activeProfileId) VALUES (1, 'en', 0, NULL, 1, 1, 30, 1)")
            execSQL("INSERT INTO child_profiles (id, name, avatarRes, age, createdAt) VALUES (1, 'Ali', 'boy', 5, 1)")
            execSQL("INSERT INTO progress (profileId, categoryId, completedItems, totalItems, starsEarned, lastStudied) VALUES (1, 'colors', 1, 9, 2, 1), (1, 'colors', 3, 9, 3, 2)")
            close()
        }
        helper.runMigrationsAndValidate(TEST_DB, 3, true, *Migrations.ALL).apply {
            query("SELECT COUNT(*) FROM progress").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
            query("SELECT preferredLanguage FROM child_profiles").use { c -> c.moveToFirst(); assertEquals("en", c.getString(0)) }
            close()
        }
    }

    private companion object { const val TEST_DB = "migration-test" }
}
