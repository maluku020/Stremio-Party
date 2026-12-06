package com.maluku.luku.data

import java.io.File
import java.util.Properties

/** Waar Teyfey Luku zijn bestanden bewaart (Windows en Mac). */
object AppDirs {
    val isMac: Boolean = System.getProperty("os.name").orEmpty().lowercase().contains("mac")
    private val home = System.getProperty("user.home")

    /** Instellingen: %APPDATA%\TeyfeyLuku of ~/Library/Application Support/TeyfeyLuku */
    val data: File by lazy {
        val base = System.getenv("APPDATA")
        when {
            isMac -> File(home, "Library/Application Support/TeyfeyLuku")
            !base.isNullOrBlank() -> File(base, "TeyfeyLuku")
            else -> File(home, ".teyfeyluku")
        }.apply { mkdirs() }
    }

    /** Logboeken: ~/Library/Logs/TeyfeyLuku (Mac) of %LOCALAPPDATA%\\TeyfeyLuku\\logs */
    val logs: File by lazy {
        (if (isMac) File(home, "Library/Logs/TeyfeyLuku") else File(cache.parentFile, "logs")).apply { mkdirs() }
    }

    /** Tijdelijke bestanden (films die binnenkomen): %LOCALAPPDATA%\TeyfeyLuku\cache of ~/Library/Caches/TeyfeyLuku */
    val cache: File by lazy {
        val base = System.getenv("LOCALAPPDATA")
        when {
            isMac -> File(home, "Library/Caches/TeyfeyLuku")
            !base.isNullOrBlank() -> File(base, "TeyfeyLuku\\cache")
            else -> File(data, "cache")
        }.apply { mkdirs() }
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
