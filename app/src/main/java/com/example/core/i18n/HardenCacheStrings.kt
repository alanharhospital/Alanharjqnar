package com.example.core.i18n

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object HardenCacheStrings {
    const val CACHED_BADGE_AR = "محتوى مخزَّن — غير محدَّث الآن"
    const val CACHED_BADGE_EN = "Cached content — not live"

    const val LAST_UPDATED_PREFIX_AR = "آخر تحديث: "
    const val LAST_UPDATED_PREFIX_EN = "Last updated: "

    const val RETRY_BUTTON_AR = "إعادة المحاولة"
    const val RETRY_BUTTON_EN = "Retry"

    fun cachedBadgeLabel(isArabic: Boolean, lastUpdated: String = ""): String {
        val base = if (isArabic) CACHED_BADGE_AR else CACHED_BADGE_EN
        val dateText = lastUpdated.trim().ifBlank { defaultTimestampLabel() }
        val prefix = if (isArabic) LAST_UPDATED_PREFIX_AR else LAST_UPDATED_PREFIX_EN
        return "$base • $prefix$dateText"
    }

    fun retryButtonLabel(isArabic: Boolean): String =
        if (isArabic) RETRY_BUTTON_AR else RETRY_BUTTON_EN

    fun defaultTimestampLabel(epochMillis: Long = System.currentTimeMillis()): String {
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(epochMillis))
        }.getOrDefault("2026-03-01")
    }

    fun toCachedResearchArticle(entity: com.example.data.local.CachedArticleEntity): com.example.domain.model.ResearchArticle {
        val label = entity.retrievedAt.ifBlank {
            if (entity.cachedAtMillis > 0L) defaultTimestampLabel(entity.cachedAtMillis) else entity.publicationDate
        }
        return entity.toResearchArticle().copy(
            isCached = true,
            cachedAtLabel = label
        )
    }

    fun toCachedResearchArticle(entity: com.example.data.local.MedicalUpdateEntity): com.example.domain.model.ResearchArticle {
        val label = if (entity.fetchedAtMillis > 0L) defaultTimestampLabel(entity.fetchedAtMillis) else entity.publishedDate
        return com.example.domain.model.ResearchArticle(
            articleKey = entity.id,
            title = entity.title,
            authors = entity.authors,
            journal = entity.journalOrSource,
            publicationDate = entity.publishedDate,
            abstractText = "",
            doi = entity.doi,
            pmid = entity.pmid,
            publisherUrl = entity.url,
            sourceDatabase = entity.sourceId,
            isCached = true,
            cachedAtLabel = label
        )
    }
}

/**
 * Converts a Room `CachedArticleEntity` into a `ResearchArticle` with `isCached = true`
 * and `cachedAtLabel` populated, without modifying the protected `JournalDatabase.kt` file.
 */
fun com.example.data.local.CachedArticleEntity.toCachedResearchArticle(): com.example.domain.model.ResearchArticle =
    HardenCacheStrings.toCachedResearchArticle(this)

fun com.example.data.local.MedicalUpdateEntity.toCachedResearchArticle(): com.example.domain.model.ResearchArticle =
    HardenCacheStrings.toCachedResearchArticle(this)

@Composable
fun CachedContentBanner(
    isArabic: Boolean,
    lastUpdated: String = "",
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    testTag: String = "cached_content_banner"
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = RoundedCornerShape(10.dp),
        color = PreprintAmberBg.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, PreprintAmber.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudOff,
                    contentDescription = null,
                    tint = PreprintAmber,
                    modifier = Modifier.size(16.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isArabic) HardenCacheStrings.CACHED_BADGE_AR else HardenCacheStrings.CACHED_BADGE_EN,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = PreprintAmber
                    )
                    Text(
                        text = "${if (isArabic) HardenCacheStrings.LAST_UPDATED_PREFIX_AR else HardenCacheStrings.LAST_UPDATED_PREFIX_EN}${lastUpdated.trim().ifBlank { HardenCacheStrings.defaultTimestampLabel() }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = PreprintAmber.copy(alpha = 0.9f)
                    )
                }
            }
            if (onRetry != null) {
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier.testTag("${testTag}_retry_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = PreprintAmber,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = HardenCacheStrings.retryButtonLabel(isArabic),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = PreprintAmber
                    )
                }
            }
        }
    }
}
