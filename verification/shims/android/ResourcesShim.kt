package android.content.res

/** TEST-ONLY Resources shim: resource ids are always resolvable, values come from the test. */
open class Resources {
    var siteKey: String = ""

    open fun getIdentifier(name: String, defType: String, defPackage: String?): Int =
        if (name == "recaptcha_site_key") 1 else 0

    open fun getString(id: Int): String = siteKey
}
