package com.bsg.littlelearners

import com.bsg.littlelearners.data.content.ContentFile
import com.bsg.littlelearners.data.content.ContentSeeder
import com.bsg.littlelearners.domain.model.ActivityType
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Category
import com.bsg.littlelearners.domain.model.CategoryGroup
import com.bsg.littlelearners.domain.model.ContentItem
import com.bsg.littlelearners.domain.model.LocalizedText
import java.io.File

/** Shared fixtures for JVM tests. */
object TestData {

    /** The real bundled content file (unit tests run with the module directory as working dir). */
    val content: ContentFile by lazy {
        val file = listOf("src/main/assets/content/content.json", "app/src/main/assets/content/content.json").map(::File).first { it.exists() }
        ContentSeeder.parse(file.readText(Charsets.UTF_8))
    }

    fun categories(): List<Pair<Category, List<ContentItem>>> = content.categories.map { c ->
        Category(
            id = c.id, group = CategoryGroup.fromName(c.group), title = LocalizedText(c.titleEn, c.titleUr),
            description = LocalizedText(c.descriptionEn, c.descriptionUr), emoji = c.emoji, colorHex = c.colorHex,
            displayOrder = c.displayOrder, fixedLanguage = c.fixedLanguage?.let(AppLanguage::fromCode), generator = c.generator,
            activities = c.activities.mapNotNull(ActivityType::fromName), prompt = LocalizedText(c.promptEn, c.promptUr),
        ) to c.items.mapIndexed { i, it ->
            ContentItem(
                id = it.id, categoryId = c.id, answer = LocalizedText(it.en, it.ur), altEn = it.altEn, altUr = it.altUr,
                emoji = it.emoji, visualHex = it.visualHex, displayEn = it.displayEn, displayUr = it.displayUr,
                questionEn = it.questionEn, questionUr = it.questionUr, count = it.count, displayOrder = i,
            )
        }
    }

    fun animals(): Pair<Category, List<ContentItem>> = categories().first { it.first.id == "animals" }

    fun simpleCategory(id: String = "animals", activities: List<ActivityType> = listOf(ActivityType.IDENTIFY_IMAGE, ActivityType.SPEAK_ANSWER)) = Category(
        id = id, group = CategoryGroup.FOUNDATIONAL, title = LocalizedText("Animals", "جانور"), description = LocalizedText("", ""),
        emoji = "🦁", colorHex = "#00BCD4", displayOrder = 1, fixedLanguage = null, generator = null, activities = activities,
        prompt = LocalizedText("What animal is this?", "یہ کون سا جانور ہے؟"),
    )

    fun simpleItems(): List<ContentItem> = listOf(
        "Lion" to "شیر", "Cat" to "بلی", "Dog" to "کتا", "Cow" to "گائے", "Horse" to "گھوڑا", "Monkey" to "بندر",
    ).mapIndexed { i, (en, ur) ->
        ContentItem(id = 100L + i, categoryId = "animals", answer = LocalizedText(en, ur), emoji = listOf("🦁", "🐱", "🐶", "🐮", "🐴", "🐵")[i])
    }
}
