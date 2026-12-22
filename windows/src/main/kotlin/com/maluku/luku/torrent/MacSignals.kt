package com.maluku.luku.torrent

import com.maluku.luku.data.AppDirs
import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Mac: Java vangt zelf kleine geheugenfoutjes op (via SIGSEGV/SIGBUS). Als een ingebouwde bibliotheek
 * (zoals de torrent-motor) die opvang overneemt, valt de app om bij het eerste foutje.
 * Dit onthoudt Java's opvangers bij de start en zet ze terug als iemand ze vervangt.
 * Alles wat er gebeurt komt in ~/Library/Application Support/TeyfeyLuku/signals.log.
 */
object MacSignals {
    private val enabled = AppDirs.isMac
    private val log = File(AppDirs.logs, "signals.log")
    private val signals = mapOf(4 to "SIGILL", 5 to "SIGTRAP", 8 to "SIGFPE", 10 to "SIGBUS", 11 to "SIGSEGV")
    private val saved = HashMap<Int, ByteArray>()
    private var savedPorts: IntArray? = null

    private val libc by lazy { NativeLibrary.getInstance("c") }
    private fun fn(name: String): Function = libc.getFunction(name)

    private fun write(msg: String) {
        runCatching { log.appendText(SimpleDateFormat("HH:mm:ss").format(Date()) + "  " + msg + "\n") }
    }

    private fun readAction(sig: Int): ByteArray? = runCatching {
        val m = Memory(16)
        m.clear()
        val r = fn("sigaction").invokeInt(arrayOf(sig, null, m))
        if (r != 0) null else m.getByteArray(0, 16)
    }.getOrNull()

    private fun handlerName(action: ByteArray): String {
        val ptr = java.nio.ByteBuffer.wrap(action).order(java.nio.ByteOrder.LITTLE_ENDIAN).getLong(0)
        if (ptr == 0L) return "SIG_DFL"
        if (ptr == 1L) return "SIG_IGN"
        return runCatching {
            val info = Memory(32)
            info.clear()
            val ok = fn("dladdr").invokeInt(arrayOf(Pointer(ptr), info))
            if (ok == 0) "0x" + ptr.toString(16) else {
                val f = info.getPointer(0)?.getString(0) ?: "?"
                val s = info.getPointer(16)?.getString(0) ?: "?"
                f.substringAfterLast('/') + ":" + s
            }
        }.getOrDefault("0x" + ptr.toString(16))
    }

    private fun taskSelf(): Int = libc.getGlobalVariableAddress("mach_task_self_").getInt(0)

    /** EXC_MASK_BAD_ACCESS | BAD_INSTRUCTION | ARITHMETIC */
    private const val EXC_MASKS = (1 shl 1) or (1 shl 2) or (1 shl 3)

    private fun readPorts(): IntArray? = runCatching {
        val n = 32
        val masks = Memory(4L * n); val ports = Memory(4L * n); val beh = Memory(4L * n); val fl = Memory(4L * n)
        val cnt = Memory(4); cnt.setInt(0, n)
        val r = fn("task_get_exception_ports").invokeInt(arrayOf(taskSelf(), EXC_MASKS, masks, cnt, ports, beh, fl))
        if (r != 0) return@runCatching null
        val c = cnt.getInt(0)
        IntArray(c * 2) { i -> if (i % 2 == 0) masks.getInt(4L * (i / 2)) else ports.getInt(4L * (i / 2)) }
    }.getOrNull()

    /** Bij de start, vóór de torrent-motor: Java's opvangers onthouden. */
    fun snapshot() {
        if (!enabled) return
        runCatching { if (log.length() > 200_000) log.delete() }
        write("---- start, Java ${System.getProperty("java.version")}")
        signals.forEach { (sig, name) ->
            readAction(sig)?.let { saved[sig] = it; write("$name = ${handlerName(it)}") }
        }
        savedPorts = readPorts()
        write("mach exception ports = ${savedPorts?.joinToString()}")
    }

    /** Controleren en zo nodig terugzetten. */
    fun check(where: String) {
        if (!enabled || saved.isEmpty()) return
        signals.forEach { (sig, name) ->
            val now = readAction(sig) ?: return@forEach
            val old = saved[sig] ?: return@forEach
            if (!now.contentEquals(old)) {
                write("[$where] $name was vervangen door ${handlerName(now)} -> Java's opvanger teruggezet")
                val m = Memory(16)
                m.write(0, old, 0, 16)
                runCatching { fn("sigaction").invokeInt(arrayOf(sig, m, null)) }
            }
        }
        val ports = readPorts()
        if (ports != null && savedPorts != null && !ports.contentEquals(savedPorts!!)) {
            write("[$where] mach exception ports veranderd: ${ports.joinToString()} -> teruggezet")
            runCatching {
                // Terug naar "geen eigen opvanger": dan maakt de kernel er weer een gewoon signaal van voor Java
                fn("task_set_exception_ports").invokeInt(arrayOf(taskSelf(), EXC_MASKS, 0, 1, 0))
            }
            savedPorts = readPorts()
        }
    }

    /**
     * Heel vaak controleren (20x per seconde). Zolang de torrent-motor Java's opvanger heeft vervangen,
     * laat elk klein foutje de app omvallen; met 1x per seconde was dat gat nog te groot (crash 15 dec).
     */
    fun startWatching() {
        if (!enabled) return
        Thread({
            while (true) {
                runCatching { check("bewaking") }
                Thread.sleep(50)
            }
        }, "mac-signals").apply { isDaemon = true; priority = Thread.MAX_PRIORITY; start() }
    }
}
