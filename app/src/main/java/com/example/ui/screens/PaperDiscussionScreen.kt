package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAppStrings
import com.example.data.repository.AiCaseFailoverOrchestrator
import com.example.data.repository.GeminiScientificAssistant
import com.example.domain.model.ResearchArticle
import com.example.ui.components.CopyrightFooter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PaperDiscussionScreen(
    article: ResearchArticle,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    var questionDraft by remember { mutableStateOf("") }
    var answerText by remember { mutableStateOf(if (strings.isArabic) "اسأل سؤالاً استشارياً حول هذه الدراسة للحصول على تحليل علمي." else "Ask a clinical question about this publication to generate an educational AI response.") }
    var activeProvider by remember { mutableStateOf("Firebase AI Logic (Gemini)") }
    var activeModel by remember { mutableStateOf("gemini-3.8-flash") }
    var isLoading by remember { mutableStateOf(false) }

    BackHandler {
        onBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (strings.isArabic) "مناقشة البحث بالذكاء الاصطناعي" else "AI Paper Discussion", softWrap = true) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "discussion_article_header", contentType = "article_header") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = article.title,
                            style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.Bold,
                            softWrap = true
                        )
                        Text(
                            text = "${article.journal} • ${article.publicationDate}",
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.primary,
                            softWrap = true
                        )
                        if (article.abstractText.isNotBlank()) {
                            Text(
                                text = article.abstractText,
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                softWrap = true
                            )
                        }
                    }
                }
            }

            item(key = "discussion_question_box", contentType = "question_box") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (strings.isArabic) "مساعد مناقشة الدراسات" else "Paper Discussion Assistant",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                softWrap = true
                            )
                        }
                        OutlinedTextField(
                            value = questionDraft,
                            onValueChange = { questionDraft = it },
                            label = { Text(if (strings.isArabic) "اطرح سؤالاً علمياً..." else "Ask a scientific question...") },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            minLines = 3,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { focusManager.clearFocus() }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewRequester(bringIntoViewRequester)
                                .onFocusEvent { state ->
                                    if (state.isFocused) {
                                        scope.launch {
                                            bringIntoViewRequester.bringIntoView()
                                        }
                                    }
                                }
                                .testTag("paper_discussion_input")
                        )
                        Button(
                            onClick = {
                                val q = questionDraft.trim()
                                if (q.isBlank()) return@Button
                                focusManager.clearFocus()
                                isLoading = true
                                scope.launch {
                                    try {
                                        val assistant = GeminiScientificAssistant()
                                        val effectiveArabic = strings.isArabic || q.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }
                                        val res = assistant.discussResearchPaper(
                                            article = article,
                                            history = emptyList(),
                                            userQuestion = q,
                                            isArabic = effectiveArabic
                                        )
                                        if (res.isSuccess && res.getOrNull()?.isNotBlank() == true) {
                                            answerText = res.getOrDefault("")
                                            activeProvider = "Multi-AI Cascade"
                                            activeModel = "gemini-3.8-flash"
                                        } else {
                                            answerText = AiCaseFailoverOrchestrator.buildLevel4PaperDiscussionFallback(
                                                article = article,
                                                userQuestion = q,
                                                isArabic = effectiveArabic
                                            )
                                            activeProvider = "Level-4 Local Clinical & Pharmacological Engine"
                                            activeModel = "Offline Safety/Dosage Synthesis"
                                        }
                                    } catch (_: Throwable) {
                                        val effectiveArabic = strings.isArabic || q.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }
                                        answerText = AiCaseFailoverOrchestrator.buildLevel4PaperDiscussionFallback(
                                            article = article,
                                            userQuestion = q,
                                            isArabic = effectiveArabic
                                        )
                                        activeProvider = "Level-4 Local Clinical & Pharmacological Engine"
                                        activeModel = "Offline Safety/Dosage Synthesis"
                                    } finally {
                                        isLoading = false
                                    }
                                }
                            },
                            enabled = !isLoading && questionDraft.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().testTag("paper_discussion_send_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (strings.isArabic) "إرسال السؤال" else "Send Question")
                            }
                        }
                    }
                }
            }

            item(key = "discussion_answer_card", contentType = "answer_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (strings.isArabic) "الإجابة العلمية" else "AI Educational Answer",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                                softWrap = true
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = "$activeProvider ($activeModel)",
                                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    softWrap = true
                                )
                            }
                        }
                        Text(
                            text = answerText,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            softWrap = true,
                            modifier = Modifier.testTag("paper_discussion_answer_text")
                        )
                    }
                }
            }

            item(key = "discussion_copyright_footer", contentType = "footer") {
                CopyrightFooter(testTag = "discussion_copyright_footer")
            }
        }
    }
}
