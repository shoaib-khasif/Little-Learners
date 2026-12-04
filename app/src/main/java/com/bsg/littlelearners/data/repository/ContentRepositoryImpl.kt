package com.bsg.littlelearners.data.repository

import com.bsg.littlelearners.core.database.dao.ContentDao
import com.bsg.littlelearners.data.content.ContentSeeder
import com.bsg.littlelearners.domain.model.Category
import com.bsg.littlelearners.domain.model.ContentItem
import com.bsg.littlelearners.domain.model.NumberRange
import com.bsg.littlelearners.domain.repository.ContentRepository
import com.bsg.littlelearners.domain.repository.LicenseInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ContentRepositoryImpl @Inject constructor(
    private val contentDao: ContentDao,
    private val seeder: ContentSeeder,
) : ContentRepository {

    override suspend fun ensureContentSeeded() = seeder.ensureSeeded()

    override fun observeCategories(): Flow<List<Category>> = contentDao.observeCategories().map { entities ->
        val activities = contentDao.getCategoryActivities().groupBy({ it.categoryId }, { it.activityId })
        entities.map { it.toDomain(activities[it.id].orEmpty()) }
    }

    override suspend fun getCategories(): List<Category> {
        val activities = contentDao.getCategoryActivities().groupBy({ it.categoryId }, { it.activityId })
        return contentDao.getCategories().map { it.toDomain(activities[it.id].orEmpty()) }
    }

    override suspend fun getCategory(id: String): Category? {
        val entity = contentDao.getCategory(id) ?: return null
        val activities = contentDao.getCategoryActivities().filter { it.categoryId == id }.map { it.activityId }
        return entity.toDomain(activities)
    }

    override suspend fun getItems(categoryId: String): List<ContentItem> {
        val accepted = contentDao.getAcceptedAnswers(categoryId).groupBy { it.contentId }
        return contentDao.getContent(categoryId).map { it.toDomain(accepted[it.id].orEmpty()) }
    }

    override suspend fun totalItems(category: Category): Int =
        if (category.isNumberGenerator) NumberRange.MAX_SUPPORTED
        else contentDao.getItemCounts().firstOrNull { it.categoryId == category.id }?.count ?: 0

    override suspend fun getLicenses(): List<LicenseInfo> =
        contentDao.getMediaAssets().map { LicenseInfo(it.path, it.license, it.attribution) }
}
