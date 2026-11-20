package it.deathwalker.idriveponte

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Il registro dell'app (2.43.1): le ultime 200 righe in files/log.txt, in logcat (tag iDrivePlus) e leggibili con
 * GET http://<telefono>:8765/log sul Wi-Fi dell'auto o di casa. Una riga per fatto, la piu' vecchia in cima.
 * Righe di oggi: servizio acceso, motore dall'auto, bollettino della Protezione Civile, allerta.
 */
object Registro {
    private const val MASSIMO = 200
    /** le righe in memoria, la piu' vecchia in testa */
    private val righe = java.util.ArrayDeque<String>()
    @Volatile private var file: File? = null
    private var caricato = false

    /** le righe salvate dalla volta prima (una volta per processo) */
    @Synchronized
    fun apri(ctx: Context) {
        if (caricato) return
        caricato = true
        val f = File(ctx.filesDir, "log.txt")
        file = f
        try {
            if (f.exists()) {
                val vecchie = f.readLines().takeLast(MASSIMO - righe.size)
                val nuove = ArrayList(righe)
                righe.clear()
                righe.addAll(vecchie)
                righe.addAll(nuove)
            }
        } catch (e: Exception) { }
    }

    @Synchronized
    fun scrivi(testo: String) {
        val riga = SimpleDateFormat("dd/MM HH:mm:ss", Locale.ITALY).apply { timeZone = Dati.ROMA }.format(Date()) + " " +
            testo.replace('\n', ' ')
        try { Log.i("iDrivePlus", testo) } catch (e: Throwable) { }
        righe.addLast(riga)
        while (righe.size > MASSIMO) righe.removeFirst()
        val f = file ?: return
        try {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(righe.joinToString("\n", postfix = "\n"))
            tmp.renameTo(f)
        } catch (e: Exception) { }
    }

    @Synchronized
    fun testo(): String =
        righe.joinToString("\n", postfix = if (righe.isEmpty()) "" else "\n")

    /** solo per i test */
    @Synchronized
    internal fun svuota() { righe.clear(); file = null; caricato = false }
}
