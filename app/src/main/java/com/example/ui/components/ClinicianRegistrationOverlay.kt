package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.registration.ClinicianProfile
import com.example.core.registration.ClinicianRegistrationStore
import com.example.core.registration.RegistrationError
import com.example.ui.theme.HospitalIndigo
import com.example.ui.theme.MedicalNavy
import com.example.ui.theme.UrgentCrimson

/**
 * Sprint 6 §2 — بوابة جذب الأطباء.
 *
 * Rendered as a full-screen Surface *inside* the unlocked entry screen rather than as a nav
 * destination. MainActivity.kt is checksum-frozen, so a new route is not available to us; an overlay
 * achieves the same "shown once on fresh install" behaviour without touching the navigation graph.
 *
 * The emergency button is the first thing in the layout and is the strongest visual element on the
 * screen. That is intentional: a registrar arriving at 03:00 with a crashing patient must be able to
 * hit one target and be in the case form, and the tap must not require reading.
 */
@Composable
fun ClinicianRegistrationOverlay(
    isArabic: Boolean,
    onComplete: () -> Unit,
    onEmergencyBypass: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val store = remember(context) { ClinicianRegistrationStore(context) }
    var profile by remember { mutableStateOf(ClinicianProfile()) }
    var errors by remember { mutableStateOf<List<RegistrationError>>(emptyList()) }

    Surface(
        modifier = modifier.fillMaxSize().testTag("registration_overlay"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---- Emergency bypass: first, largest, highest contrast ----
            Button(
                onClick = {
                    store.markEmergencyBypass()
                    onEmergencyBypass()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .testTag("emergency_bypass_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = UrgentCrimson,
                    contentColor = Color.White
                ),
                border = BorderStroke(2.dp, Color.White.copy(alpha = 0.65f))
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.height(28.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (isArabic) "🚨 فتح حالات الطوارئ فوراً - Emergency Access"
                    else "🚨 Open Emergency Cases Now - Emergency Access",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = if (isArabic) "لا يتطلب التسجيل — يفتح محلل الحالات مباشرة."
                else "No registration required — opens the Case Analyzer immediately.",
                style = MaterialTheme.typography.labelSmall,
                color = UrgentCrimson,
                modifier = Modifier.padding(start = 4.dp)
            )

            Spacer(Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocalHospital, contentDescription = null, tint = HospitalIndigo)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isArabic) "تسجيل الكادر الطبي" else "Clinical staff registration",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = HospitalIndigo
                )
            }
            Text(
                text = if (isArabic) {
                    "مستشفى الأنهار التخصصي بالحديدة — يُحفظ على جهازك فقط ولا يُرسل لأي طرف."
                } else {
                    "Al-Anhar Specialized Hospital, Hodeidah — stored on this device only, never transmitted."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MedicalNavy.copy(alpha = 0.75f)
            )

            val nameError = errors.contains(RegistrationError.NAME_TOO_SHORT)
            OutlinedTextField(
                value = profile.fullName,
                onValueChange = { profile = profile.copy(fullName = it) },
                label = { Text(if (isArabic) "الاسم الكامل" else "Full name") },
                isError = nameError,
                supportingText = if (nameError) {
                    { Text(if (isArabic) "أدخل الاسم الكامل" else "Enter your full name") }
                } else null,
                modifier = Modifier.fillMaxWidth().testTag("reg_fullname")
            )

            val deptError = errors.contains(RegistrationError.DEPARTMENT_REQUIRED)
            OutlinedTextField(
                value = profile.department,
                onValueChange = { profile = profile.copy(department = it) },
                label = { Text(if (isArabic) "القسم / التخصص" else "Department / Specialty") },
                isError = deptError,
                modifier = Modifier.fillMaxWidth().testTag("reg_department")
            )

            val emailError = errors.contains(RegistrationError.EMAIL_INVALID)
            OutlinedTextField(
                value = profile.email,
                onValueChange = { profile = profile.copy(email = it) },
                label = { Text(if (isArabic) "البريد الإلكتروني" else "Email") },
                isError = emailError,
                supportingText = if (emailError) {
                    { Text(if (isArabic) "صيغة البريد غير صحيحة" else "Invalid email format") }
                } else null,
                modifier = Modifier.fillMaxWidth().testTag("reg_email")
            )

            val waError = errors.contains(RegistrationError.WHATSAPP_INVALID)
            OutlinedTextField(
                value = profile.whatsapp,
                onValueChange = { profile = profile.copy(whatsapp = it) },
                label = { Text(if (isArabic) "رقم الواتساب" else "WhatsApp number") },
                isError = waError,
                supportingText = if (waError) {
                    { Text(if (isArabic) "أدخل الرقم بصيغة دولية" else "Enter a full international number") }
                } else null,
                modifier = Modifier.fillMaxWidth().testTag("reg_whatsapp")
            )

            Button(
                onClick = {
                    errors = store.validate(profile)
                    if (errors.isEmpty()) {
                        store.save(profile)
                        onComplete()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("reg_submit"),
                colors = ButtonDefaults.buttonColors(containerColor = HospitalIndigo)
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isArabic) "تسجيل وفتح كل المزايا" else "Register and unlock everything",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            TextButton(
                onClick = {
                    store.markEmergencyBypass()
                    onEmergencyBypass()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(
                    text = if (isArabic) "تخطي الآن — الأدوات السريرية مفتوحة بالكامل"
                    else "Skip for now — all clinical tools stay fully open"
                )
            }

        }
    }
}

/**
 * Whether the overlay should be shown for this launch.
 *
 * A clinician who is registered never sees it. A clinician who has already tapped the emergency
 * bypass also does not see it again in the same installation — re-prompting someone who declined
 * once is how a growth gate turns into an obstacle.
 */
