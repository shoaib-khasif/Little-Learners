package com.bsg.littlelearners.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.bsg.littlelearners.TestData
import com.bsg.littlelearners.core.database.AppDatabase
import com.bsg.littlelearners.core.database.Migrations
import com.bsg.littlelearners.data.content.ContentSeeder
import com.bsg.littlelearners.data.repository.ContentRepositoryImpl
import com.bsg.littlelearners.data.repository.ProgressRepositoryImpl
import com.bsg.littlelearners.domain.engine.EvaluationReason
import com.bsg.littlelearners.domain.engine.EvaluationResult
import com.bsg.littlelearners.domain.engine.EvaluationState
import com.bsg.littlelearners.domain.engine.QuestionGenerator
import com.bsg.littlelearners.domain.engine.RewardsCalculator
import com.bsg.littlelearners.domain.engine.SessionEngine
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Difficulty
import com.bsg.littlelearners.domain.model.InputMode
import com.bsg.littlelearners.domain.model.SessionMode
import com.bsg.littlelearners.domain.model.SessionRequest
import com.bsg.littlelearners.domain.model.SessionSize
import com.bsg.littlelearners.core.database.entity.ChildProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DatabaseTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        runBlocking { db.contentDao().replaceAll(ContentSeeder.toBundle(TestData.content)) }
    }

    @After fun tearDown() = db.close()

    private fun progressRepo(): ProgressRepositoryImpl {
        val seeder = ContentSeeder(context, db.contentDao(), db.settingsDao(), Dispatchers.IO)
        val content = ContentRepositoryImpl(db.contentDao(), seeder)
        return ProgressRepositoryImpl(db, db.sessionDao(), db.progressDao(), db.contentDao(), content)
    }

    @Test fun `bundled content seeds all 21 categories offline`() = runBlocking {
        val categories = db.contentDao().getCategories()
        assertEquals(21, categories.size)
        val content = ContentRepositoryImpl(db.contentDao(), ContentSeeder(context, db.contentDao(), db.settingsDao(), Dispatchers.IO))
        categories.filter { it.generator == null }.forEach { c ->
            assertTrue("${c.id} has no items", content.getItems(c.id).size >= 4)
            assertTrue("${c.id} has no activities", content.getCategory(c.id)!!.activities.isNotEmpty())
        }
        assertTrue(db.contentDao().getAchievements().size >= 42)
    }

    @Test fun `reseeding replaces content but keeps user data`() = runBlocking {
        val id = db.profileDao().insert(ChildProfileEntity(name = "Ayesha", avatarRes = "🐼", age = 4))
        db.contentDao().replaceAll(ContentSeeder.toBundle(TestData.content))
        assertEquals("Ayesha", db.profileDao().getProfile(id)?.name)
        assertEquals(21, db.contentDao().countCategories())
    }

    @Test fun `deleting a profile cascades to all of its data`() = runBlocking {
        val id = db.profileDao().insert(ChildProfileEntity(name = "Ali", avatarRes = "🦁", age = 5))
        playSession(id, allCorrect = true)
        assertTrue(db.sessionDao().getAllAttempts(id).isNotEmpty())
        db.profileDao().deleteProfileCompletely(id)
        assertNull(db.profileDao().getProfile(id))
        assertTrue(db.sessionDao().getAllAttempts(id).isEmpty())
        assertTrue(db.sessionDao().getAllSessions(id).isEmpty())
        assertTrue(db.progressDao().getProgress(id).isEmpty())
        assertTrue(db.progressDao().getUnlocked(id).isEmpty())
    }

    @Test fun `progress is aggregated into one row per category across sessions`() = runBlocking {
        val id = db.profileDao().insert(ChildProfileEntity(name = "Sara", avatarRes = "🐰", age = 4))
        val first = playSession(id, allCorrect = true)
        val second = playSession(id, allCorrect = false)
        val rows = db.progressDao().getProgress(id)
        assertEquals(1, rows.size)
        val row = rows.single()
        assertEquals(2, row.sessionsCompleted)
        assertEquals(10, row.questionsAttempted)
        assertEquals(5, row.correctAnswers)
        assertEquals(first.stars + second.stars, row.starsEarned)
        assertEquals(3, row.bestStars)
        assertEquals(first.stars + second.stars, db.sessionDao().getTotalStars(id))
        // the first (perfect) session unlocked badges
        val unlocked = db.progressDao().getUnlocked(id).map { it.achievementId }
        assertTrue("first_session" in unlocked && "perfect_session" in unlocked && "sticker_animals" in unlocked)
    }

    @Test fun `revealed items feed revision mode until answered correctly`() = runBlocking {
        val id = db.profileDao().insert(ChildProfileEntity(name = "Omar", avatarRes = "🐯", age = 6))
        playSession(id, allCorrect = false)
        val repo = progressRepo()
        val keys = repo.revisionKeys(id, "animals")
        assertEquals(5, keys.size)
        // Answer those items correctly in a revision session -> they leave the revision list.
        playSession(id, allCorrect = true, revision = keys)
        assertTrue(repo.revisionKeys(id, "animals").isEmpty())
    }

    @Test fun `dashboard stats separate unclear audio from wrong answers`() = runBlocking {
        val id = db.profileDao().insert(ChildProfileEntity(name = "Zara", avatarRes = "🐨", age = 3))
        playSession(id, allCorrect = false, withUnclear = true)
        val stats = progressRepo().observeDashboard(id).first()
        val animals = stats.categoryStats.single()
        assertEquals(15, animals.incorrect)
        assertEquals(5, animals.unclear)
        assertEquals(0f, animals.accuracy)
        assertTrue(stats.frequentlyMissed.isNotEmpty())
        assertEquals(AppLanguage.EN, stats.languageStats.single().language)
    }

    /** Plays a 5-question animals session through the real engine and repository. */
    private suspend fun playSession(profileId: Long, allCorrect: Boolean, withUnclear: Boolean = false, revision: Set<String> = emptySet()) =
        run {
            val repo = progressRepo()
            val content = ContentRepositoryImpl(db.contentDao(), ContentSeeder(context, db.contentDao(), db.settingsDao(), Dispatchers.IO))
            val category = content.getCategory("animals")!!
            val mode = if (revision.isEmpty()) SessionMode.PRACTICE else SessionMode.REVISION
            val questions = QuestionGenerator(Random(7)).generate(
                SessionRequest("animals", AppLanguage.EN, Difficulty.EASY, SessionSize.FIVE, mode = mode, revisionKeys = revision),
                category, content.getItems("animals"),
            )
            val handle = repo.startSession(profileId, "animals", AppLanguage.EN, mode, Difficulty.EASY, questions)
            val engine = SessionEngine(questions)
            questions.forEachIndexed { index, q ->
                if (withUnclear) {
                    val unclear = EvaluationResult(EvaluationState.UNCLEAR, EvaluationReason.NO_SPEECH)
                    engine.submit(unclear)
                    repo.recordAttempt(handle, profileId, index, q, "", unclear, InputMode.VOICE, 1)
                }
                val attempts = if (allCorrect) 1 else 3
                repeat(attempts) { n ->
                    val r = if (allCorrect) EvaluationResult(EvaluationState.CORRECT, EvaluationReason.EXACT_MATCH)
                    else EvaluationResult(EvaluationState.RETRY, EvaluationReason.MISMATCH)
                    engine.submit(r)
                    repo.recordAttempt(handle, profileId, index, q, if (allCorrect) q.correctAnswer else "xyz", r, InputMode.TAP, n + 1)
                }
                repo.resolveQuestion(handle, index, engine.summary().records.last().outcome)
                engine.next()
            }
            val summary = engine.summary()
            repo.completeSession(handle, profileId, summary, RewardsCalculator.starsFor(summary))
        }
}

/**
 * Real migration test without a device: builds a version-2 database from the exported v2 schema,
 * fills it with representative v2 data (including the duplicate progress rows the v2 bug created),
 * then opens it with Room v3 + MIGRATION_2_3. Room validates the resulting schema against v3 and
 * throws if anything differs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MigrationTest {

    private val dbName = "migration-test.db"

    @Test fun `migrate 2 to 3 preserves user data and passes Room schema validation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(dbName)
        createVersion2(context)

        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*Migrations.ALL)
            .allowMainThreadQueries()
            .build()
        runBlocking {
            val profiles = db.profileDao().getProfiles()
            assertEquals(listOf("Ali", "Fatima"), profiles.map { it.name })
            assertTrue(profiles.all { it.preferredLanguage == "en" })

            val settings = db.settingsDao().get()!!
            assertEquals(45, settings.dailyLimitMinutes)
            assertEquals(false, settings.soundEffectsEnabled)
            assertEquals(0, settings.contentVersion) // forces re-seeding

            val progress = db.progressDao().getProgress(1)
            assertEquals(1, progress.size) // duplicates collapsed
            assertEquals(3, progress.single().starsEarned)

            val attempts = db.sessionDao().getAllAttempts(1)
            assertEquals(listOf("CORRECT", "RETRY"), attempts.map { it.result })
            assertEquals(0, db.contentDao().countCategories())
        }
        db.close()
    }

    private fun createVersion2(context: Context) {
        val schema = File("schemas/com.bsg.littlelearners.core.database.AppDatabase/2.json")
            .takeIf { it.exists() } ?: File("app/schemas/com.bsg.littlelearners.core.database.AppDatabase/2.json")
        val root = Json.parseToJsonElement(schema.readText()).jsonObject["database"]!!.jsonObject
        val statements = root["entities"]!!.jsonArray.map { e ->
            val o = e.jsonObject
            o["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", o["tableName"]!!.jsonPrimitive.content)
        } + root["setupQueries"]!!.jsonArray.map { it.jsonPrimitive.content } +
            "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '${root["identityHash"]!!.jsonPrimitive.content}')"

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(dbName).callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) = statements.forEach(db::execSQL)
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        )
        helper.writableDatabase.apply {
            execSQL("INSERT INTO local_settings (id, selectedLanguageCode, isParentVerified, parentPin, soundEnabled, speechEnabled, dailyTimeLimitMinutes, activeProfileId) VALUES (1, 'ur', 0, NULL, 0, 1, 45, 1)")
            execSQL("INSERT INTO child_profiles (id, name, avatarRes, age, createdAt) VALUES (1, 'Ali', 'boy', 5, 1), (2, 'Fatima', 'girl', 4, 2)")
            execSQL("INSERT INTO sessions (id, profileId, startTime, endTime, totalScore) VALUES (1, 1, 1000, 2000, 10)")
            execSQL("INSERT INTO attempts (id, sessionId, questionId, profileId, userAnswer, isCorrect, timestamp) VALUES (1, 1, 1, 1, '5', 1, 1500), (2, 1, 2, 1, '6', 0, 1600)")
            execSQL("INSERT INTO progress (id, profileId, categoryId, completedItems, totalItems, starsEarned, lastStudied) VALUES (1, 1, 'numbers', 1, 10, 1, 1), (2, 1, 'numbers', 2, 10, 3, 2)")
            execSQL("INSERT INTO categories (id, titleEn, titleUr, descriptionEn, descriptionUr, iconName, colorHex, displayOrder) VALUES ('numbers','N','N','d','d','i','#fff',1)")
        }
        helper.close()
    }
}
