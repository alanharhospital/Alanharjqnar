package android.content

import android.content.res.Resources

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
    open val packageName: String = "com.example"
    open val resources: Resources = Resources()

    open fun getString(id: Int): String = resources.getString(id)

    private val prefs = SharedPreferences()

    open fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs

    companion object {
        const val MODE_PRIVATE: Int = 0
    }
    open fun getFilesDir(): java.io.File = java.io.File(".").absoluteFile
}

/**
 * TEST-ONLY SharedPreferences shim.
 *
 * Added for Sprint 6's registration store. It supports the synchronous [Editor.commit] path (which is
 * all the store uses) so the gate logic can be compiled headlessly. `apply()` is present because real
 * Android code sometimes calls it, but it is a no-op here — the probe only exercises `commit`.
 */
open class SharedPreferences {
    private val values = java.util.concurrent.ConcurrentHashMap<String, Any?>()

    open fun getString(key: String, defValue: String?): String? =
        (values[key] as? String) ?: defValue

    open fun getBoolean(key: String, defValue: Boolean): Boolean =
        (values[key] as? Boolean) ?: defValue

    open fun getLong(key: String, defValue: Long): Long =
        (values[key] as? Long) ?: defValue

    open fun contains(key: String): Boolean = values.containsKey(key)

    open fun edit(): Editor = Editor()

    inner class Editor {
        private val staged = mutableMapOf<String, Any?>()
        private val removals = mutableSetOf<String>()

        open fun putString(key: String, value: String?): Editor {
            if (value == null) removals += key else staged[key] = value
            return this
        }

        open fun putBoolean(key: String, value: Boolean): Editor {
            staged[key] = value
            return this
        }

        open fun putLong(key: String, value: Long): Editor {
            staged[key] = value
            return this
        }

        open fun remove(key: String): Editor {
            removals += key
            return this
        }

        open fun clear(): Editor {
            removals += values.keys
            return this
        }

        open fun commit(): Boolean {
            removals.forEach { values.remove(it) }
            staged.forEach { (k, v) -> values[k] = v }
            return true
        }

        open fun apply() {
            commit()
        }
    }
}
