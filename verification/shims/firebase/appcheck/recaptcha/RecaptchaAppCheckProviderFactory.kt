package com.google.firebase.appcheck.recaptcha

/** TEST-ONLY stand-in; the constructor argument mirrors the real site key parameter. */
class RecaptchaAppCheckProviderFactory private constructor(val siteKey: String?) {
    companion object {
        @JvmStatic
        fun getInstance(siteKey: String?): RecaptchaAppCheckProviderFactory =
            RecaptchaAppCheckProviderFactory(siteKey)
    }
}
