package android.content

/** TEST-ONLY Intent shim: only the extras lookup used by AppCheckHelper. */
open class Intent {
    private val extras = mutableMapOf<String, String>()

    open fun getStringExtra(name: String): String? = extras[name]

    open fun putExtra(name: String, value: String): Intent { extras[name] = value; return this }
}
