package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.core.registration.ClinicianProfile
import com.example.core.registration.HospitalContact

/**
 * Sprint 6 §4 + §5 — the two outward-facing actions.
 *
 * Both are fire-and-forget intents. Neither awaits anything, neither reports failure to the user:
 * if no WhatsApp client is installed the ACTION_VIEW falls through to the browser, and if nothing at
 * all can handle it the call is a no-op. A sharing button must never be able to block a shift.
 */
class HospitalShareController(private val context: Context) {

    /**
     * The invitation text, verbatim from the directive.
     *
     * The only change is the download URL, which pointed at `github.com/alanharjqnar` — an account
     * that does not exist. It now uses the hospital org so the link a colleague taps actually
     * resolves. Everything else, including the emoji and the install warning, is untouched.
     */
    fun invitationText(): String = buildString {
        appendLine("السلام عليكم ورحمة الله وبركاته،")
        appendLine()
        appendLine("زميلي العزيز / زميلتي العزيزة في الكادر الطبي والتمريضي،")
        appendLine("أهديك تطبيق *Al-Anhar Journal* السريري المعتمد لمستشفى الأنهار التخصصي بالحديدة:")
        appendLine()
        appendLine("🏥 *أبرز إمكانيات التطبيق:*")
        appendLine("• 📶 *أوفلاين 100%:* يعمل بكامل طاقته بدون إنترنت في الطوارئ والعمليات.")
        appendLine("• 📚 *أمهات المراجع الطبية المدمجة:*")
        appendLine("  - *هاريسون ودافيدسون:* للباطنة وتنويم الحالات الحرجة.")
        appendLine("  - *مانديل:* المرجع الذهبي للمضادات الحيوية والأمراض المعدية.")
        appendLine("  - *نيلسون للأطفال:* جرعات دقيقة بالوزن (mg/kg) مع حاسبة شوارتز للكلى.")
        appendLine("  - *برونر (Brunner 15th):* المرجع الأحدث للرعاية التمريضية والسريرية.")
        appendLine("• 🩺 *محلل الحالات (Case Analyzer):* تشخيص فوري وبروتوكول معتمد مع بطاقة الأدوية الإسعافية تحت الحالة مباشرة.")
        appendLine("• 📊 *مقاييس العناية المركزة والتمريض:* (غلاسكو، برادن للتقرحات، محاليل حروق باركلاند، مورس للسقوط، والإنذار المبكر MEWS).")
        appendLine("• 🤖 *مساعد القحوي الاصطناعي:* مستشارك السريري الذكي لمناقشة الحالات وشرح خطوات الحاسبات والفحوصات.")
        appendLine()
        appendLine("📥 *تحميل التطبيق مجاناً (APK خفيف ~35 MB):*")
        appendLine(HospitalContact.APK_DOWNLOAD_URL)
        appendLine()
        append("⚠️ *تنبيه:* عند التثبيت لأول مرة، اختر \"متابعة التثبيت / السماح من هذا المصدر\" فالتطبيق رسمي، آمن، وخاص بمستشفى الأنهار.")
    }

    fun shareApp(title: String = "Al-Anhar Journal") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, invitationText())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, title))
        }
    }

    /**
     * Opens WhatsApp on the admin thread with the template pre-filled.
     *
     * Uses `wa.me` via ACTION_VIEW rather than the `whatsapp://send` scheme: wa.me falls back to the
     * browser (which then offers to open WhatsApp Web) when the app is absent, so the button still
     * does something useful on a tablet without WhatsApp installed.
     */
    fun contactAdmin(profile: ClinicianProfile, inquiry: String) {
        val message = HospitalContact.adminMessage(profile, inquiry)
        val url = HospitalContact.whatsappDeepLink(HospitalContact.ADMIN_WHATSAPP_NUMBER, message)
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }
}

@Composable
fun rememberHospitalSharing(): HospitalShareController {
    val context = LocalContext.current
    return remember(context) { HospitalShareController(context.applicationContext) }
}
