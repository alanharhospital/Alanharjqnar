package com.example.data.repository

import com.example.data.remote.AcademicHttpException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

object ClinicalErrorMapper {

    enum class ErrorCategory {
        QUOTA_RATE_LIMIT,
        APP_CHECK,
        SERVER_ERROR,
        LOCAL_TIMEOUT,
        NETWORK,
        PERMISSION_AUTH,
        UNKNOWN
    }

    private val HTTP_5XX_REGEX = Regex("\\b(?:http\\s*)?5(?:0[0-9]|1[0-1])\\b")

    fun classify(error: Throwable): ErrorCategory {
        val chain = generateSequence(error) { it.cause }.toList()
        val fullMsg = chain.joinToString(" | ") { "${it::class.java.simpleName}: ${it.message.orEmpty()}" }
            .lowercase()

        if ("timed out after 60 seconds" in fullMsg) {
            return ErrorCategory.LOCAL_TIMEOUT
        }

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
            ("403" in fullMsg && ("app" in fullMsg || "token" in fullMsg || "integrity" in fullMsg))
        ) {
            return ErrorCategory.APP_CHECK
        }

        val httpException = chain.filterIsInstance<AcademicHttpException>().firstOrNull()
        if (httpException != null) {
            return when (httpException.statusCode) {
                429 -> ErrorCategory.QUOTA_RATE_LIMIT
                in 500..599 -> ErrorCategory.SERVER_ERROR
                401, 403 -> ErrorCategory.PERMISSION_AUTH
                else -> ErrorCategory.UNKNOWN
            }
        }

        // Check HTTP 5xx and server-side errors before any network check
        if (
            chain.any {
                val cls = it::class.java
                cls.simpleName.equals("ServerException", ignoreCase = true) ||
                    (cls.name.contains("firebase.ai", ignoreCase = true) && cls.simpleName.contains("Server", ignoreCase = true))
            } ||
            HTTP_5XX_REGEX.containsMatchIn(fullMsg) ||
            "internal server error" in fullMsg ||
            "bad gateway" in fullMsg ||
            "service unavailable" in fullMsg ||
            "gateway timeout" in fullMsg ||
            "server error" in fullMsg ||
            "backend error" in fullMsg
        ) {
            return ErrorCategory.SERVER_ERROR
        }

        val firestoreException = chain.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
        if (firestoreException != null) {
            return when (firestoreException.code.name) {
                "PERMISSION_DENIED", "UNAUTHENTICATED" -> ErrorCategory.PERMISSION_AUTH
                "RESOURCE_EXHAUSTED" -> ErrorCategory.QUOTA_RATE_LIMIT
                "INTERNAL", "DATA_LOSS", "UNIMPLEMENTED" -> ErrorCategory.SERVER_ERROR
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
                it is UnknownHostException ||
                    it is SocketTimeoutException ||
                    it is ConnectException
            }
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
        ErrorCategory.SERVER_ERROR -> if (isArabic) {
            "واجه الخادم خطأً مؤقتاً في الخدمة (5xx). يرجى الانتظار قليلاً ثم المحاولة مرة أخرى."
        } else {
            "The server returned a temporary error (5xx). Please wait a moment and try again."
        }
        ErrorCategory.LOCAL_TIMEOUT -> if (isArabic) {
            "لم يستجب النموذج خلال 60 ثانية؛ قد يكون ذلك بسبب ضغط الخدمة أو حد الاستخدام وليس بالضرورة انقطاع الشبكة."
        } else {
            "The model did not answer within 60 seconds; this may be due to load or quota rather than a network loss."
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
            "Clinical analysis could not be completed. Please try again later."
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
        ErrorCategory.SERVER_ERROR -> if (isArabic) {
            "تم إكمال التحليل لكن واجه الخادم خطأً مؤقتاً عند الحفظ في السحابة."
        } else {
            "Analysis completed, but the server encountered a temporary error while saving."
        }
        ErrorCategory.LOCAL_TIMEOUT -> if (isArabic) {
            "تم إكمال التحليل لكن استغرق الحفظ وقتاً أطول من المتوقع."
        } else {
            "Analysis completed, but saving timed out locally before confirmation."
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
            "تم إكمال التحليل لكن تعذر حفظ الجلسة في السحابة. يرجى المحاولة لاحقاً."
        } else {
            "Analysis completed, but saving session failed. Please try again later."
        }
    }
}
