package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalAppStrings
import com.example.domain.model.PaperDiscussionMessage

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaperGeminiDiscussionCard(
    messages: List<PaperDiscussionMessage>,
    isLoading: Boolean,
    errorMessage: String?,
    hasAiSummary: Boolean,
    savedStatus: String?,
    onSendQuestion: (String) -> Unit,
    onSaveDiscussion: () -> Unit
) {
    val strings = LocalAppStrings.current
    val clipboard = LocalClipboardManager.current
    var questionDraft by remember { mutableStateOf("") }
    var copiedReplyToast by remember { mutableStateOf(false) }

    val quickPrompts = if (strings.isArabic) {
        listOf(
            "اشرح لي نتائج هذه الدراسة بأسلوب مبسط",
            "ما نقاط القوة والضعف في تصميم البحث؟",
            "ما الفائدة العملية والسريرية المستخلصة؟"
        )
    } else {
        listOf(
            "Explain the study findings simply",
            "What are the methodological strengths & limits?",
            "Key clinical & respiratory takeaways"
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Forum, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (strings.isArabic) "ناقش الدراسة وافهمها مع Gemini" else "Discuss & Understand Study with Gemini",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = if (strings.isArabic)
                    "اسأل Gemini أي سؤال لشرح تفاصيل الدراسة أو الإحصائيات أو النتائج، ثم احفظ المناقشة في مكتبتك أو انسخها."
                else
                    "Ask Gemini follow-up questions to clarify study design, statistics, or results, then copy or save the discussion to your library.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickPrompts.forEachIndexed { idx, promptText ->
                    AssistChip(
                        onClick = { if (!isLoading) onSendQuestion(promptText) },
                        label = { Text(promptText, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("gemini_quick_prompt_$idx")
                    )
                }
            }

            if (messages.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    messages.forEach { msg ->
                        val isUser = msg.role == "user"
                        Surface(
                            color = if (isUser) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isUser) {
                                            if (strings.isArabic) "سؤالك" else "You"
                                        } else {
                                            "Gemini"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!isUser) {
                                        IconButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(msg.text))
                                                copiedReplyToast = true
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                Icons.Filled.ContentCopy,
                                                contentDescription = if (strings.isArabic) "نسخ الإجابة" else "Copy reply",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            if (isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = if (strings.isArabic) "جاري التحليل مع Gemini..." else "Gemini is responding...",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (copiedReplyToast) {
                Text(
                    text = if (strings.isArabic) "تم نسخ إجابة Gemini إلى الحافظة." else "Gemini response copied to clipboard.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = questionDraft,
                    onValueChange = { questionDraft = it },
                    label = { Text(if (strings.isArabic) "اكتب سؤالك حول الدراسة..." else "Ask a question about this study...") },
                    minLines = 1,
                    maxLines = 4,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gemini_discussion_input")
                )
                Button(
                    onClick = {
                        val q = questionDraft.trim()
                        if (q.isNotBlank()) {
                            onSendQuestion(q)
                            questionDraft = ""
                        }
                    },
                    enabled = !isLoading && questionDraft.isNotBlank(),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(52.dp)
                        .testTag("gemini_discussion_send_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = if (strings.isArabic) "إرسال" else "Send"
                    )
                }
            }

            if (messages.isNotEmpty() || hasAiSummary) {
                OutlinedButton(
                    onClick = onSaveDiscussion,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_gemini_discussion_button")
                ) {
                    Icon(Icons.Filled.BookmarkAdded, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (strings.isArabic) "حفظ الملخص والمناقشة في مكتبتي"
                        else "Save Gemini Summary & Discussion to Library"
                    )
                }
            }

            if (!savedStatus.isNullOrBlank()) {
                Text(
                    text = savedStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}
