package com.example.data.repository

import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

object ClinicalErrorMapper {

    enum class ErrorCategory {
        QUOTA_RATE_LIMIT,
        APP_CHECK,
        NETWORK,
        PERMISSION_AUTH,
        UNKNOWN
    }

    fun classify(error: Throwable): ErrorCategory {
        val chain = generateSequence(error) { it.cause }.toList()
        val fullMsg = chain.joinToString(" | ") { "${it::class.java.simpleName}: ${it.message.orEmpty()}" }
            .lowercase()

        if (
            "429" in fullMsg ||
            "resource_exhausted" in fullMsg ||
            "resource exhausted" in fullMsg ||
            "quota" in fullMsg ||
            "rate limit" in fullMsg ||
            "too many requests" in fullMsg
        ) {
            return ErrorCategory.QUOTA_RATE_LIMIT
        }

        if (
            "appcheck" in fullMsg ||
            "app check" in fullMsg ||
            "app_check" in fullMsg ||
            "attestation" in fullMsg ||
            "403" in fullMsg && ("app" in fullMsg || "token" in fullMsg || "integrity" in fullMsg)
        ) {
            return ErrorCategory.APP_CHECK
        }

        val firestoreException = chain.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
        if (firestoreException != null) {
            return when (firestoreException.code.name) {
                "PERMISSION_DENIED", "UNAUTHENTICATED" -> ErrorCategory.PERMISSION_AUTH
                "RESOURCE_EXHAUSTED" -> ErrorCategory.QUOTA_RATE_LIMIT
                "UNAVAILABLE", "DEADLINE_EXCEEDED" -> ErrorCategory.NETWORK
                else -> ErrorCategory.UNKNOWN
            }
        }

        if (
            "permission_denied" in fullMsg ||
            "permission denied" in fullMsg ||
            "unauthenticated" in fullMsg ||
            "sign in" in fullMsg ||
            chain.any { it is SecurityException }
        ) {
            return ErrorCategory.PERMISSION_AUTH
        }

        if (
            chain.any {
                it is TimeoutCancellationException ||
                    it is UnknownHostException ||
                    it is SocketTimeoutException ||
                    it is IOException
            } ||
            "timeout" in fullMsg ||
            "timed out" in fullMsg ||
            "network" in fullMsg ||
            "unable to resolve host" in fullMsg ||
            "offline" in fullMsg
        ) {
            return ErrorCategory.NETWORK
        }

        return ErrorCategory.UNKNOWN
    }

    fun mapAiError(error: Throwable, isArabic: Boolean): String = when (classify(error)) {
        ErrorCategory.QUOTA_RATE_LIMIT -> if (isArabic) {
            "تم الوصول إلى الحد المجاني المؤقت. انتظر دقيقة تقريباً ثم أعد المحاولة مرة واحدة."
        } else {
            "Free limit reached. Wait about a minute, then try once."
        }
        ErrorCategory.APP_CHECK -> if (isArabic) {
            "تعذر التحقق الأمني من التطبيق (App Check). تأكد من ضبط وقت الجهاز وحاول مجدداً من نسخة معتمدة."
        } else {
            "App verification (App Check) failed. Verify device date/time and retry from an authorized build."
        }
        ErrorCategory.NETWORK -> if (isArabic) {
            "انقطع الاتصال بالشبكة أو انتهت مهلة الطلب. تحقق من الإنترنت ثم أعد المحاولة."
        } else {
            "Network error or request timed out. Check your connection and try again."
        }
        ErrorCategory.PERMISSION_AUTH -> if (isArabic) {
            "رفض الوصول أو انتهاء الجلسة. يرجى إعادة تسجيل الدخول والمحاولة."
        } else {
            "Permission denied or session expired. Please sign in again and retry."
        }
        ErrorCategory.UNKNOWN -> if (isArabic) {
            "تعذر إكمال التحليل السريري. يرجى المحاولة لاحقاً."
        } else {
            "Clinical analysis could not be completed (${error.localizedMessage ?: "unexpected error"})."
        }
    }

    fun mapSaveError(error: Throwable, isArabic: Boolean): String = when (classify(error)) {
        ErrorCategory.PERMISSION_AUTH -> if (isArabic) {
            "تم إكمال التحليل لكن تعذر حفظ الجلسة في السحابة بسبب صلاحيات Firestore أو انتهاء تسجيل الدخول."
        } else {
            "Analysis completed, but saving to cloud failed due to Firestore permissions or expired sign-in."
        }
        ErrorCategory.NETWORK -> if (isArabic) {
            "تم إكمال التحليل لكن تعذر الحفظ في السحابة لعدم توفر الشبكة."
        } else {
            "Analysis completed, but saving to cloud failed due to network connectivity."
        }
        ErrorCategory.QUOTA_RATE_LIMIT -> if (isArabic) {
            "تم إكمال التحليل لكن تعذر الحفظ في السحابة مؤقتاً بسبب حد الاستخدام."
        } else {
            "Analysis completed, but cloud save was rate-limited. Wait briefly before saving again."
        }
        ErrorCategory.APP_CHECK -> if (isArabic) {
            "تم إكمال التحليل لكن فشل التحقق الأمني عند الحفظ في السحابة."
        } else {
            "Analysis completed, but cloud save failed App Check verification."
        }
        ErrorCategory.UNKNOWN -> if (isArabic) {
            "تم إكمال التحليل لكن تعذر حفظ الجلسة في السحابة (${error.localizedMessage ?: "خطأ غير متوقع"})."
        } else {
            "Analysis completed, but saving session failed (${error.localizedMessage ?: "unexpected error"})."
        }
    }
}
