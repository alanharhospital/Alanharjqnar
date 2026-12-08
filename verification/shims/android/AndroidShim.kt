package android.content

/** TEST-ONLY Android shim (Context/AssetManager/Log) for head-less JVM verification. */
open class AssetManager {
    private val root: java.io.File? = listOf(
        java.io.File("app/src/main/assets"),
        java.io.File("src/main/assets"),
        java.io.File("../app/src/main/assets")
    ).firstOrNull { it.exists() }

    open fun open(path: String): java.io.InputStream {
        val base = root ?: throw java.io.FileNotFoundException(path)
        val file = java.io.File(base, path)
        if (!file.exists()) throw java.io.FileNotFoundException(path)
        return file.inputStream()
    }
}

open class Context {
    open val assets: AssetManager = AssetManager()
    open val applicationContext: Context get() = this
}
