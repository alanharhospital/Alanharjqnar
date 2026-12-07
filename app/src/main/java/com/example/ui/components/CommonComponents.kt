package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alanhar.journal.data.repository.GlobalMedicalAuthority
import com.alanhar.journal.data.repository.GlobalMedicalRegistryLoader
import com.example.core.i18n.LocalAppStrings
import com.example.domain.model.EditorialPost
import com.example.domain.model.HospitalConfig
import com.example.domain.model.ResearchArticle
import com.example.ui.theme.ClinicalMonoFamily
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.HospitalIndigoBg
import com.example.ui.theme.OpenAccessEmerald
import com.example.ui.theme.OpenAccessEmeraldBg
import com.example.ui.theme.PreprintAmber
import com.example.ui.theme.PreprintAmberBg
import com.example.ui.theme.UrgentCrimson
import com.example.ui.theme.UrgentCrimsonBg

fun openExternalUrl(context: Context, url: String) {
    if (url.isBlank()) return
    try {
        val uri = Uri.parse(url)
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri)
    } catch (_: Exception) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}

/**
 * Pinned inline clinical search bar built with [OutlinedTextField] (never expanding full-screen),
 * disabling IME extract UI, preserving [TextDirection.Content] / RTL layout, and attaching a
 * [BringIntoViewRequester] on focus.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClinicalPinnedSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    label: String,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    inputTestTag: String = "clinical_search_input",
    submitTestTag: String = "clinical_search_submit",
    clearContentDescription: String = "Clear"
) {
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val bringIntoViewRequester = remember { BringIntoViewRequester() }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            label = {
                Text(
                    text = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = onClear,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Clear, contentDescription = clearContentDescription)
                        }
                    }
                    IconButton(
                        onClick = {
                            focusManager.clearFocus()
                            onSearch()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag(submitTestTag)
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                }
            },
            keyboardOptions = noExtractKeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Search
            ),
            keyboardActions = KeyboardActions(
                onSearch = {
                    focusManager.clearFocus()
                    onSearch()
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .bringIntoViewOnFocus(bringIntoViewRequester, scope)
                .testTag(inputTestTag)
        )
    }
}

fun shareArticleText(context: Context, article: ResearchArticle) {
    val doiLine = if (article.doi.isNotBlank()) "\nDOI: https://doi.org/${article.doi}" else ""
    val linkLine = if (article.publisherUrl.isNotBlank()) "\nSource: ${article.publisherUrl}" else ""
    val text = "${article.title}\n${article.authors}\n${article.journal} (${article.publicationDate})$doiLine$linkLine\n\nShared via Al-Anhar Scientific Journal"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, article.title)
        putExtra(Intent.EXTRA_TEXT, text)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(Intent.createChooser(intent, "Share Scientific Publication"))
}

@Composable
fun HospitalLogoBadge(
    config: HospitalConfig,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val decodedBitmap = remember(config.logoDataUri) {
        if (config.logoDataUri.startsWith("data:image")) {
            try {
                val b64 = config.logoDataUri.substringAfter("base64,", "")
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        } else null
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (decodedBitmap != null) {
            Image(
                bitmap = decodedBitmap,
                contentDescription = config.hospitalNameEn,
                modifier = Modifier.fillMaxSize().padding(3.dp),
                contentScale = ContentScale.Fit
            )
        } else {
            Icon(
                imageVector = Icons.Filled.LocalHospital,
                contentDescription = config.hospitalNameEn,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(size * 0.58f)
            )
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(50),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun Modifier.shimmerEffect(): Modifier {
    val transition = rememberInfiniteTransition(label = "clinical_shimmer")
    val translateAnim = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 1200,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "clinical_shimmer_translate"
    )
    val baseColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val highlightColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
    val brush = androidx.compose.ui.graphics.Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = androidx.compose.ui.geometry.Offset.Zero,
        end = androidx.compose.ui.geometry.Offset(x = translateAnim.value, y = translateAnim.value)
    )
    return this.background(brush)
}

@Composable
fun ShimmerClinicalCardSkeleton(
    modifier: Modifier = Modifier,
    testTag: String = "shimmer_clinical_card_skeleton"
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.38f)
                    .height(18.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .shimmerEffect()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .height(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .shimmerEffect()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(16.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .shimmerEffect()
            )
        }
    }
}

@Composable
fun AuthorityVerificationBadge(
    authority: GlobalMedicalAuthority,
    isArabic: Boolean,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "authority_verification_badge"
) {
    Surface(
        onClick = { if (authority.url.isNotBlank()) onOpenUrl(authority.url) },
        enabled = authority.url.isNotBlank(),
        shape = RoundedCornerShape(10.dp),
        color = OpenAccessEmeraldBg.copy(alpha = 0.72f),
        border = androidx.compose.foundation.BorderStroke(1.dp, OpenAccessEmerald.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Verified,
                contentDescription = if (isArabic) "مصدر طبي عالمي موثق" else "Verified Global Medical Authority",
                tint = OpenAccessEmerald,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = authority.displayName(isArabic),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = OpenAccessEmerald,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${authority.tierLabel(isArabic)}${if (authority.normalizedHost.isNotBlank()) " • ${authority.normalizedHost}" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (authority.url.isNotBlank()) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = if (isArabic) "فتح رابط التحقق الرسمي" else "Open official verification URL",
                    tint = OpenAccessEmerald,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResearchArticleCard(
    article: ResearchArticle,
    isBookmarked: Boolean,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
    onExplainWithAi: (() -> Unit)? = null,
    onGenerateArabicNursingPlan: (() -> Unit)? = null,
    hasBrunnerCoverage: Boolean = false
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var registryLoaded by remember { mutableStateOf(GlobalMedicalRegistryLoader.getCachedOrNull() != null) }
    LaunchedEffect(Unit) {
        if (!registryLoaded) {
            GlobalMedicalRegistryLoader.loadFromAssetsOnIo(context.applicationContext)
            registryLoaded = true
        }
    }
    val matchedAuthority = remember(
        registryLoaded,
        article.publisherUrl,
        article.pdfUrl,
        article.journal,
        article.keywords,
        article.contributingSources
    ) {
        if (!registryLoaded) {
            null
        } else {
            GlobalMedicalRegistryLoader.matchAuthorityForArticle(
                articleUrl = article.publisherUrl.ifBlank { article.pdfUrl },
                journalTitle = article.journal,
                meshKeywords = article.keywords + article.contributingSources,
                context = context
            )
        }
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("article_card_${article.articleKey.take(24)}")
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (article.isCached) {
                com.example.core.i18n.CachedContentBanner(
                    isArabic = strings.isArabic,
                    lastUpdated = article.cachedAtLabel.ifBlank { article.retrievedAt.ifBlank { article.publicationDate } },
                    modifier = Modifier.padding(bottom = 8.dp),
                    testTag = "article_cached_banner_${article.articleKey.take(20)}"
                )
            }
            if (article.retracted || article.preprint) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    if (article.retracted) {
                        StatusPill(strings.retractedWarning, UrgentCrimsonBg, UrgentCrimson, Icons.Filled.Warning)
                    }
                    if (article.preprint) {
                        StatusPill(strings.preprintWarning, PreprintAmberBg, PreprintAmber, Icons.Filled.Warning)
                    }
                }
            }

            Text(
                text = article.title,
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                textAlign = TextAlign.Start,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = article.authors,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                textAlign = TextAlign.Start,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = article.journal,
                    style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                    textAlign = TextAlign.Start,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = "• ${article.publicationDate}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = ClinicalMonoFamily,
                        textDirection = TextDirection.Content
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (article.abstractText.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = article.abstractText,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    textAlign = TextAlign.Start,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                article.contributingSources.take(3).forEach { src ->
                    StatusPill(
                        text = src,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (article.openAccess) {
                    StatusPill(
                        text = strings.openAccess,
                        containerColor = OpenAccessEmeraldBg,
                        contentColor = OpenAccessEmerald,
                        icon = Icons.Filled.CheckCircle
                    )
                }
                if (article.pdfUrl.isNotBlank()) {
                    StatusPill(
                        text = strings.legalPdfAvailable,
                        containerColor = HospitalIndigoBg,
                        contentColor = HospitalIndigo,
                        icon = Icons.Filled.PictureAsPdf
                    )
                }
                if (article.citationCount > 0) {
                    StatusPill(
                        text = "${article.citationCount} citations",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (matchedAuthority != null) {
                Spacer(Modifier.height(8.dp))
                AuthorityVerificationBadge(
                    authority = matchedAuthority,
                    isArabic = strings.isArabic,
                    onOpenUrl = { url -> openExternalUrl(context, url) },
                    testTag = "authority_badge_${article.articleKey.take(20)}"
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val idBadge = when {
                    article.doi.isNotBlank() -> "DOI: ${article.doi}"
                    article.pmid.isNotBlank() -> "PMID: ${article.pmid}"
                    else -> article.publicationType
                }
                Text(
                    text = idBadge,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = ClinicalMonoFamily,
                        textDirection = TextDirection.Content
                    ),
                    textAlign = TextAlign.Start,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row {
                    IconButton(
                        onClick = onToggleBookmark,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("bookmark_button_${article.articleKey.take(20)}")
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = if (isBookmarked) "Remove bookmark" else "Bookmark article",
                            tint = if (isBookmarked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("share_button_${article.articleKey.take(20)}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share article",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (onExplainWithAi != null || onGenerateArabicNursingPlan != null || hasBrunnerCoverage) {
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (hasBrunnerCoverage) {
                        val refStrings = remember(strings.isArabic) {
                            com.example.core.i18n.ReferenceClinicalStringsProvider.get(strings.isArabic)
                        }
                        StatusPill(
                            text = refStrings.aiCoveredByBrunnerBadge,
                            containerColor = OpenAccessEmeraldBg,
                            contentColor = OpenAccessEmerald,
                            icon = Icons.Filled.Verified
                        )
                    }
                    if (onExplainWithAi != null) {
                        InlineAiExplainButton(
                            onClick = onExplainWithAi,
                            isArabic = strings.isArabic,
                            testTag = "inline_ai_explain_btn_${article.articleKey.take(20)}",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (onGenerateArabicNursingPlan != null) {
                        GenerateArabicNursingPlanButton(
                            onClick = onGenerateArabicNursingPlan,
                            isArabic = strings.isArabic,
                            testTag = "inline_generate_nursing_plan_btn_${article.articleKey.take(20)}",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EditorialPostCard(
    post: EditorialPost,
    isArabic: Boolean,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val badgeBg = if (post.hospitalProtocol) HospitalIndigoBg else MaterialTheme.colorScheme.secondaryContainer
    val badgeFg = if (post.hospitalProtocol) HospitalIndigo else MaterialTheme.colorScheme.onSecondaryContainer
    val badgeLabel = when {
        post.hospitalProtocol -> if (isArabic) "بروتوكول مستشفى الأنهار المحلي" else "Al-Anhar Local Hospital Protocol"
        post.contentType == "CLINICAL_GUIDELINE_UPDATE" -> if (isArabic) "تحديث إرشادات سريرية" else "Clinical Guideline Update"
        post.contentType == "RESEARCH_HIGHLIGHT" -> if (isArabic) "إضاءة بحثية" else "Research Highlight"
        else -> if (isArabic) "إعلان علمي تحريري" else "Hospital Editorial"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(badgeLabel, badgeBg, badgeFg, Icons.Filled.Verified)
                if (post.specialty.isNotBlank()) {
                    Text(
                        text = post.specialty,
                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isArabic && post.titleAr.isNotBlank()) post.titleAr else post.title,
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = post.summary.ifBlank { post.body },
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${post.authorName} • ${post.publicationDate.ifBlank { post.verifiedDate }}",
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (post.externalUrl.isNotBlank()) {
                    IconButton(
                        onClick = { onOpenUrl(post.externalUrl) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open editorial link",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RespiratoryCapsuleCard(
    capsule: com.example.domain.model.RespiratoryCapsule,
    isArabic: Boolean,
    onOpenAsArticle: (ResearchArticle) -> Unit,
    modifier: Modifier = Modifier,
    onExplainWithAi: (() -> Unit)? = null
) {
    var expanded by rememberSaveable(capsule.id) {
        mutableStateOf(false)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable { expanded = !expanded }
            .testTag("respiratory_capsule_card_${capsule.id.take(24)}"),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val specialtyLabel = when (capsule.specialty.uppercase()) {
                "INTERNAL_MEDICINE" -> if (isArabic) "الباطنية (Internal Medicine)" else "Internal Medicine"
                "SURGERY" -> if (isArabic) "الجراحة (Surgery)" else "Surgery"
                "ICU_CRITICAL_CARE" -> if (isArabic) "العناية المركزة (ICU)" else "ICU & Critical Care"
                else -> if (isArabic) "الرعاية التنفسية (Respiratory)" else "Respiratory Care"
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(
                    text = if (isArabic) com.example.core.i18n.HardenCacheStrings.CACHED_BADGE_AR else com.example.core.i18n.HardenCacheStrings.CACHED_BADGE_EN,
                    containerColor = PreprintAmberBg,
                    contentColor = PreprintAmber
                )
                StatusPill(
                    text = "مرجع موثق: ${capsule.cleanSourceBookTitle} - صـ ${capsule.page}",
                    containerColor = OpenAccessEmeraldBg,
                    contentColor = OpenAccessEmerald,
                    icon = Icons.Filled.Verified
                )
                StatusPill(
                    text = specialtyLabel,
                    containerColor = HospitalIndigoBg,
                    contentColor = HospitalIndigo
                )
                capsule.topics.take(4).forEach { topic ->
                    StatusPill(
                        text = topic,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Text(
                text = capsule.cleanSourceBookTitle,
                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = capsule.summary,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isArabic) {
                        if (expanded) "اضغط لطي الملخص" else "اضغط لعرض النص الكامل للكبسولة (ص ${capsule.page}/${capsule.totalBookPages})"
                    } else {
                        if (expanded) "Tap to collapse summary" else "Tap to expand full capsule (p. ${capsule.page}/${capsule.totalBookPages})"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = ClinicalMonoFamily,
                        textDirection = TextDirection.Content
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )

                androidx.compose.material3.TextButton(
                    onClick = { onOpenAsArticle(capsule.toResearchArticle()) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_capsule_article_${capsule.id.take(16)}")
                ) {
                    Text(
                        text = if (isArabic) "فتح ومناقشة" else "Open & Discuss",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (onExplainWithAi != null) {
                InlineAiExplainButton(
                    onClick = onExplainWithAi,
                    isArabic = isArabic,
                    testTag = "inline_ai_explain_btn_${capsule.id.take(20)}",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun CopyrightFooter(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    showDisclaimer: Boolean = true,
    testTag: String = "copyright_footer"
) {
    val strings = LocalAppStrings.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
        color = if (compact) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        else Color.Transparent
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (compact) 12.dp else 8.dp,
                    vertical = if (compact) 6.dp else 10.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
        ) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(bottom = if (compact) 2.dp else 4.dp)
            )
            Text(
                text = strings.copyrightNotice,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (showDisclaimer) {
                Text(
                    text = strings.copyrightDisclaimer,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
