package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import com.example.core.firebase.attemptAutoSignIn
import com.example.core.firebase.onGoogleSignInClicked
import com.example.core.i18n.LocalAppStrings
import com.example.domain.model.HospitalConfig
import com.example.ui.components.CopyrightFooter
import com.example.ui.theme.MedicalNavy
import com.example.ui.theme.PureWhite

internal fun formatIndexedDatabasesTitle(sources: List<String>, isArabic: Boolean): String {
    val count = sources.count { it.isNotBlank() }
    return if (isArabic) "$count قواعد بيانات طبية دولية" else "$count Indexed Academic Databases"
}

internal fun formatIndexedDatabasesDesc(sources: List<String>, isArabic: Boolean): String {
    val clean = sources.filter { it.isNotBlank() }
    return if (isArabic) clean.joinToString(" و")
    else "Real-time search across ${clean.joinToString(", ")}"
}

@Composable
fun AuthScreen(
    isArabic: Boolean,
    onToggleLanguage: () -> Unit,
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val strings = LocalAppStrings.current

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    // The bypass has its own flag: a Google sign-in can sit for seconds on the network, while the
    // clinical entry is a local call, and showing one spinner for both would make a failed network
    // sign-in look like a broken bypass.
    var isClinicalEntryLoading by remember { mutableStateOf(false) }
    var clinicalEntryError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    /**
     * Emergency clinical access — one tap, no Google account.
     *
     * ## Why this is an anonymous Firebase session and not a local "logged-in" boolean
     *
     * The app's gate is `Firebase.auth.currentUser == null` in `MainActivity`, and every downstream screen
     * keys itself off `user.uid` (Room database factory, `JournalViewModel.currentUserId`, Firestore
     * `users/{uid}`). A UI-only flag would therefore either be ignored by the gate or open the shell with a
     * null uid — the first is a dead button, the second is a crash waiting for the first read.
     *
     * An anonymous session gives a *real* uid, a real auth token, and a session that survives process death
     * and reboots, with no edit to any of the 14 hash-sealed files (`MainActivity`, `AuthManager`, ...).
     * The Firestore rules already accept it: identity is `request.auth.uid`, and `email` is optional in
     * `isValidUserProfile`, so an account without an email address writes under `isOwner(userId)` like any
     * other. Local Room data is not scoped by uid, so nothing a guest saves is stranded if they later sign
     * in with Google.
     *
     * ## What it does not do
     *
     * It does not grant admin. `isAdmin()` in `firestore.rules` checks the bootstrapped verified email or
     * the `admins/{uid}` document, and an anonymous uid has neither — so publishing and moderation stay
     * closed. The bypass opens the clinical tools, which is exactly what was asked for.
     *
     * ## Honest failure
     *
     * Anonymous auth is a Firebase Console switch ("Anonymous" sign-in provider). If it is off, or the
     * device is offline with no cached credential, the call fails — and the failure is reported to the
     * clinician in words that name the fix, instead of a silent no-op.
     */
    fun enterClinicalAccess() {
        if (isClinicalEntryLoading) return
        isClinicalEntryLoading = true
        clinicalEntryError = null
        scope.launch {
            try {
                Firebase.auth.signInAnonymously().await()
                onAuthSuccess()
            } catch (_: Exception) {
                clinicalEntryError = if (isArabic) {
                    "تعذّر الدخول السريري المباشر: تأكد من تفعيل «Anonymous» في Firebase Console ← Authentication ← Sign-in method، أو من توفر اتصال بالإنترنت."
                } else {
                    "Clinical access could not start: enable the Anonymous provider in Firebase Console → Authentication → Sign-in method, or check the connection."
                }
            } finally {
                isClinicalEntryLoading = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    )
                )
            )
            .statusBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = onToggleLanguage,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("auth_language_toggle")
                ) {
                    Icon(Icons.Filled.Language, contentDescription = "Switch language", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isArabic) "English" else "العربية")
                }
            }

            Spacer(Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .clip(RoundedCornerShape(20.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_journal),
                    contentDescription = "Al-Anhar Scientific Journal Hero",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MedicalNavy.copy(alpha = 0.72f))
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = PureWhite.copy(alpha = 0.16f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocalHospital,
                                contentDescription = strings.hospitalName,
                                tint = PureWhite,
                                modifier = Modifier.padding(8.dp).size(26.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = strings.journalTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = PureWhite,
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = strings.journalArabicTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = PureWhite.copy(alpha = 0.9f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = strings.tagline,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(12.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (errorMessage != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            isLoading = true
                            errorMessage = null
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    isLoading = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isLoading = false
                                    errorMessage = msg
                                },
                                scope = scope,
                                onAuthCancelled = {
                                    isLoading = false
                                    errorMessage = if (isArabic) {
                                        "لم يكتمل تسجيل الدخول: تأكد من اختيار حساب Google، أو أضف بصمة SHA-1 الخاصة بالنسخة في Firebase Console."
                                    } else {
                                        "Sign-in was cancelled. Select a Google account or verify this build's SHA-1 fingerprint in Firebase Console."
                                    }
                                }
                            )
                        },
                        enabled = !isLoading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("google_sign_in_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Filled.AccountCircle, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Text(strings.signInButton, style = MaterialTheme.typography.titleSmall)
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Emergency clinical access: a clinician with no Google account, or on a ward with no
                    // usable network, must reach the assistant, the case analyzer and the calculators.
                    // Deliberately an outlined (secondary) button: full access, visibly the fallback path.
                    OutlinedButton(
                        onClick = { enterClinicalAccess() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("clinical_access_button"),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.secondary
                        )
                    ) {
                        if (isClinicalEntryLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.secondary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Filled.LocalHospital, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (isArabic) "تخطٍّ — دخول سريري مباشر"
                                else "Skip — Emergency Clinical Access",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }

                    Text(
                        text = if (isArabic)
                            "وصول كامل للمساعد القحوي ومحلل الحالات والمقاييس السريرية بلا حساب Google. لا يمنح لوحة النشر أو الإدارة."
                        else
                            "Full access to the assistant, case analyzer and clinical calculators without a Google account. Does not grant publishing or admin.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )

                    clinicalEntryError?.let { message ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clinical_access_error")
                        )
                    }

                    Text(
                        text = if (isArabic)
                            "ادخل ببريدك الإلكتروني في Google: يفتح حساب المالك لوحة الإدارة والنشر تلقائياً، وتُفتح لجميع المستخدمين بوابة أحدث الدراسات والمناقشة مع Gemini."
                        else
                            "Sign in with your Google Email: the owner email unlocks hospital publishing controls, while all users access latest studies, saving, copying, and Gemini study discussions.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )

                    val configuredSources = remember { HospitalConfig().enabledSources }
                    FeatureRow(
                        icon = Icons.Filled.MenuBook,
                        title = formatIndexedDatabasesTitle(configuredSources, isArabic),
                        desc = formatIndexedDatabasesDesc(configuredSources, isArabic)
                    )
                    FeatureRow(
                        icon = Icons.Filled.MedicalServices,
                        title = if (isArabic) "الذكاء السريري والتخصصات الدقيقة" else "Al-Anhar Clinical Intelligence",
                        desc = if (isArabic) "محلل الحالات، كاشف البيانات الناقصة، الإرشادات، وتقارير PDF تعليمية"
                        else "Case Analyzer, Safety Screening, 17-point Diagnosis Explorer, Guidelines & De-identified PDF Reports"
                    )
                    FeatureRow(
                        icon = Icons.Filled.AutoAwesome,
                        title = if (isArabic) "مكتبة شخصية ومساعد Gemini العلمي" else "Personal Research Library & Gemini AI",
                        desc = if (isArabic) "مجموعات خاصة، ملفات PDF قانونية بدون إنترنت، وتنبيهات التحديث التلقائي"
                        else "Personal collections, private notes, offline legal PDFs, and automatic specialty update alerts"
                    )

                    Text(
                        text = strings.clinicalDisclaimer,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    CopyrightFooter(testTag = "auth_copyright_footer")
                }
            }
        }
    }
}

@Composable
private fun FeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(8.dp).size(20.dp)
            )
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
