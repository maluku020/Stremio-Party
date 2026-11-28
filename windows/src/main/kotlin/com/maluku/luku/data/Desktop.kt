package com.maluku.luku.data

import java.io.File
import java.util.Properties

/** Waar Teyfey Luku zijn bestanden bewaart op Windows. */
object AppDirs {
    /** Instellingen: %APPDATA%\TeyfeyLuku */
    val data: File by lazy {
        val base = System.getenv("APPDATA")
        (if (!base.isNullOrBlank()) File(base, "TeyfeyLuku") else File(System.getProperty("user.home"), ".teyfeyluku")).apply { mkdirs() }
    }

    /** Tijdelijke bestanden (films die binnenkomen): %LOCALAPPDATA%\TeyfeyLuku\cache */
    val cache: File by lazy {
        val base = System.getenv("LOCALAPPDATA")
        (if (!base.isNullOrBlank()) File(base, "TeyfeyLuku\\cache") else File(data, "cache")).apply { mkdirs() }
    }
}

/** Vervanger van Android's SharedPreferences: één properties-bestand per naam. */
class SharedPrefs private constructor(private val file: File) {
    private val props = Properties()

    init {
        if (file.exists()) runCatching { file.inputStream().use { props.load(it) } }
    }

    @Synchronized fun getString(key: String, def: String?): String? = props.getProperty(key) ?: def
    @Synchronized fun getBoolean(key: String, def: Boolean): Boolean = props.getProperty(key)?.toBooleanStrictOrNull() ?: def
    @Synchronized fun getLong(key: String, def: Long): Long = props.getProperty(key)?.toLongOrNull() ?: def
    @Synchronized fun getInt(key: String, def: Int): Int = props.getProperty(key)?.toIntOrNull() ?: def

    fun edit() = Editor()

    inner class Editor {
        private val changes = LinkedHashMap<String, String?>()
        fun putString(k: String, v: String?) = apply { changes[k] = v }
        fun putBoolean(k: String, v: Boolean) = apply { changes[k] = v.toString() }
        fun putLong(k: String, v: Long) = apply { changes[k] = v.toString() }
        fun putInt(k: String, v: Int) = apply { changes[k] = v.toString() }
        fun remove(k: String) = apply { changes[k] = null }
        fun apply() = save()
        fun commit(): Boolean { save(); return true }

        private fun save() {
            synchronized(this@SharedPrefs) {
                changes.forEach { (k, v) -> if (v == null) props.remove(k) else props.setProperty(k, v) }
                runCatching {
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.outputStream().use { props.store(it, null) }
                    if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
                }
            }
        }
    }

    companion object {
        private val open = HashMap<String, SharedPrefs>()
        @Synchronized fun open(name: String): SharedPrefs = open.getOrPut(name) { SharedPrefs(File(AppDirs.data, "$name.properties")) }
    }
}
