package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppStrings
import com.example.domain.model.AiProviderId
import com.example.domain.model.ProviderSettingsItemState
import com.example.ui.theme.ClinicalMonoFamily

@Composable
fun AiProviderSettingsSection(
    strings: AppStrings,
    providers: List<ProviderSettingsItemState>,
    onSetProviderEnabled: (AiProviderId, Boolean) -> Unit,
    onAcceptConsentAndEnable: (AiProviderId) -> Unit,
    onSaveProviderKey: (AiProviderId, String) -> Unit,
    onDeleteProviderKey: (AiProviderId) -> Unit,
    onSelectProviderModel: (AiProviderId, String) -> Unit,
    onRefreshProviderModels: (AiProviderId) -> Unit,
    onTestProviderConnection: (AiProviderId) -> Unit,
    /**
     * When false (the default) this whole card is an administrator surface: clinicians never see a
     * key field, because the hospital default is already active. `ProfileAdminScreen` passes the
     * real value; nothing else has to change.
     */
    isAdmin: Boolean = false
) {
    val isArabic = strings.isArabic
    var consentTargetProvider by remember { mutableStateOf<AiProviderId?>(null) }
    val keyDrafts = remember { mutableStateMapOf<AiProviderId, String>() }
    val editingKeyMode = remember { mutableStateMapOf<AiProviderId, Boolean>() }
    val modelMenuExpanded = remember { mutableStateMapOf<AiProviderId, Boolean>() }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_providers_settings_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (isArabic) {
                    "مزوّدو الذكاء الاصطناعي لمحلل الحالات (تبديل احتياطي مجاني)"
                } else {
                    "Case Analyzer AI Providers (Free Failover Order)"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isArabic) {
                            "الترتيب: Gemini ← Groq ← OpenRouter. تُطبّق حدود الاستخدام المجاني، وقد تكون منخفضة وقابلة للتغيير. تنبيه: فحص البيانات الشخصية قبل الإرسال الخارجي مساعِد فقط وليس ضماناً لإخفاء الهوية."
                        } else {
                            "Order: Gemini → Groq → OpenRouter. Free limits apply, can be low, and can change. Note: Pre-send PII detection is not a guarantee of anonymity."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            // Zero-friction key architecture (§2). The default key ships with the build, so the
            // field below is normally absent: it only appears when an administrator is signed in
            // AND no working key exists. The support number is the documented escalation path.
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (isArabic) {
                            "مفتاح المستشفى مُدمج مسبقاً — لا حاجة لإدخال أي مفتاح. إعدادات المفاتيح مخصّصة لقسم تقنية المعلومات فقط."
                        } else {
                            "The hospital key is pre-provisioned — no key entry is needed. Key settings are for IT only."
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        text = if (isArabic) {
                            "للصيانة والدعم: واتساب ${com.example.core.registration.HospitalContact.ADMIN_WHATSAPP_NUMBER}"
                        } else {
                            "Maintenance and support: WhatsApp ${com.example.core.registration.HospitalContact.ADMIN_WHATSAPP_NUMBER}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            providers.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider()
                }
                val id = item.providerId
                // A clinician never gets an editable key field: only an admin, and only when no key
                // is working. That is the whole point of provisioning a default.
                val isEditingKey = isAdmin && (editingKeyMode[id] == true || !item.hasKey)
                val keyDraft = keyDrafts[id].orEmpty()
                val now = System.currentTimeMillis()
                val cooldownSec = if (item.cooldownUntilMillis > now) {
                    ((item.cooldownUntilMillis - now + 999L) / 1000L).coerceAtLeast(1L)
                } else {
                    0L
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("provider_section_${id.name.lowercase()}"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = id.displayName(isArabic),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            val subText = when {
                                id == AiProviderId.CLOUDFLARE ->
                                    if (isArabic) {
                                        "بوابة المستشفى السحابية • بدون مفتاح • ${id.baseUrl}"
                                    } else {
                                        "Hospital cloud gateway • no API key • ${id.baseUrl}"
                                    }
                                id == AiProviderId.GEMINI ->
                                    if (isArabic) "مدمج عبر Firebase AI • ${item.selectedModelId.orEmpty()}"
                                    else "Built-in Firebase AI • ${item.selectedModelId.orEmpty()}"
                                cooldownSec > 0L ->
                                    if (isArabic) "في فترة تهدئة (${cooldownSec}ث)" else "Cooldown active (${cooldownSec}s left)"
                                !item.hasKey ->
                                    if (isArabic) "أدخل مفتاح API مجاني للتفعيل" else "Add free API key to enable"
                                !item.consentAccepted ->
                                    if (isArabic) "بانتظار موافقة الخصوصية عند التفعيل" else "Privacy consent needed when enabling"
                                else ->
                                    if (isArabic) "جاهز بالخطة المجانية" else "Configured (free tier)"
                            }
                            Text(
                                text = subText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (cooldownSec > 0L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Switch(
                            checked = item.enabled,
                            onCheckedChange = { checked ->
                                if (checked && id.requiresConsent && !item.consentAccepted) {
                                    consentTargetProvider = id
                                } else {
                                    onSetProviderEnabled(id, checked)
                                }
                            },
                            modifier = Modifier.testTag("provider_switch_${id.name.lowercase()}")
                        )
                    }

                    if (id.requiresKey) {
                        if (item.hasKey && !isEditingKey) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Key,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = item.maskedKey ?: "••••••••",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = ClinicalMonoFamily),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("provider_masked_key_${id.name.lowercase()}")
                                )
                                OutlinedButton(
                                    onClick = { editingKeyMode[id] = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("provider_replace_key_${id.name.lowercase()}")
                                ) {
                                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isArabic) "تغيير" else "Replace")
                                }
                                OutlinedButton(
                                    onClick = {
                                        editingKeyMode[id] = false
                                        keyDrafts.remove(id)
                                        onDeleteProviderKey(id)
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("provider_delete_key_${id.name.lowercase()}")
                                ) {
                                    Icon(Icons.Filled.Delete, contentDescription = if (isArabic) "حذف المفتاح" else "Delete Key", modifier = Modifier.size(16.dp))
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = keyDraft,
                                onValueChange = { keyDrafts[id] = it },
                                label = {
                                    Text(
                                        if (isArabic) "مفتاح ${id.displayNameAr}" else "${id.displayNameEn} API Key"
                                    )
                                },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("provider_key_input_${id.name.lowercase()}")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = keyDraft.trim().isNotEmpty(),
                                    onClick = {
                                        val secret = keyDraft.trim()
                                        keyDrafts[id] = ""
                                        editingKeyMode[id] = false
                                        onSaveProviderKey(id, secret)
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("provider_save_key_${id.name.lowercase()}")
                                ) {
                                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isArabic) "حفظ مشفّر" else "Save Key")
                                }
                                if (item.hasKey) {
                                    TextButton(
                                        onClick = {
                                            keyDrafts[id] = ""
                                            editingKeyMode[id] = false
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text(if (isArabic) "إلغاء" else "Cancel")
                                    }
                                }
                            }
                        }

                        // Model Picker (Runtime-fetched free models only)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                OutlinedButton(
                                    enabled = item.availableModels.isNotEmpty(),
                                    onClick = { modelMenuExpanded[id] = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("provider_model_selector_${id.name.lowercase()}")
                                ) {
                                    Text(
                                        text = item.selectedModelId
                                            ?: if (isArabic) "اختر النموذج (بعد الجلب)" else "Select Model (Fetch first)",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Filled.ExpandMore, contentDescription = if (isArabic) "قائمة النماذج" else "Model List")
                                }
                                DropdownMenu(
                                    expanded = modelMenuExpanded[id] == true,
                                    onDismissRequest = { modelMenuExpanded[id] = false }
                                ) {
                                    item.availableModels.forEach { model ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = model.id,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = ClinicalMonoFamily)
                                                )
                                            },
                                            onClick = {
                                                modelMenuExpanded[id] = false
                                                onSelectProviderModel(id, model.id)
                                            }
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                enabled = item.hasKey && !item.modelsLoading,
                                onClick = { onRefreshProviderModels(id) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("provider_refresh_models_${id.name.lowercase()}")
                            ) {
                                if (item.modelsLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(if (isArabic) "تحديث" else "Models")
                            }
                        }

                        if (!item.modelsError.isNullOrBlank()) {
                            Text(
                                text = item.modelsError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    // Manual Test Connection (Fixed synthetic probe only — never user data)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            enabled = !item.testingConnection && (!id.requiresKey || item.hasKey),
                            onClick = { onTestProviderConnection(id) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("provider_test_conn_${id.name.lowercase()}")
                        ) {
                            if (item.testingConnection) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (isArabic) "اختبار الاتصال" else "Test connection")
                        }
                    }

                    if (!item.testStatusMessage.isNullOrBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (item.testSucceeded == true) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                                contentDescription = null,
                                tint = if (item.testSucceeded == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = item.testStatusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.testSucceeded == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }

    consentTargetProvider?.let { target ->
        AlertDialog(
            onDismissRequest = { consentTargetProvider = null },
            title = {
                Text(
                    text = "External AI Privacy Consent / موافقة الخصوصية للمزوّد الخارجي"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enabling ${target.displayNameEn} means clinical case text will leave this device to a third-party API provider (${target.baseUrl}), which may log requests under its own privacy policy. Do NOT enter patient names, phone numbers, email addresses, MRNs, or any personal identifiers.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "تفعيل ${target.displayNameAr} يعني خروج بيانات الحالة السريرية من الجهاز إلى طرف ثالث خارجي (${target.baseUrl}) قد يسجل الطلبات وفق سياسته الخاصة. يُمنع إدخال أسماء المرضى أو أرقام الملفات أو عناوين البريد الإلكتروني أو أي معرّفات شخصية.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chosen = target
                        consentTargetProvider = null
                        onAcceptConsentAndEnable(chosen)
                    },
                    modifier = Modifier.testTag("provider_consent_accept_btn")
                ) {
                    Text(if (isArabic) "أوافق وأفعّل" else "I Consent & Enable")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { consentTargetProvider = null },
                    modifier = Modifier.testTag("provider_consent_decline_btn")
                ) {
                    Text(if (isArabic) "إلغاء" else "Cancel")
                }
            }
        )
    }
}
