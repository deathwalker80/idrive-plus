package it.deathwalker.idriveponte

import android.graphics.BitmapFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Il meteo per il riquadro vivo (plugin PlusTile da plustile11): un'immagine 360x225 a tavolozza, sotto i 64 KB. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RiquadroTest {

    private val uscita = File("build/pagine/" + BuildConfig.FLAVOR).apply { mkdirs() }

    @Test
    fun casellaDalNomeBluetooth() {
        val app = RuntimeEnvironment.getApplication()
        val d = Disegno(app)
        // nessuna auto vista: decide l'app
        assertEquals(BuildConfig.MARCA_AUTO == "MINI", d.casellaMini())
        Parco.ricorda(app, "BMW 12345")
        assertEquals(false, d.casellaMini())
        Parco.ricorda(app, "MINI12345")
        assertEquals(true, d.casellaMini())
        Parco.ricorda(app, "mini 67890")
        assertEquals(true, d.casellaMini())
        Parco.ricorda(app, "Toyota Supra 24680")
        assertEquals(false, d.casellaMini())
    }

    @Test
    fun immagineDelRiquadro() {
        val d = Disegno(RuntimeEnvironment.getApplication())
        val m = Dati.meteoDaJson(File("src/test/resources/dati/meteo.json").readText(), "La Spezia")
        val casi = listOf(
            "riquadro_giorno" to (Dati.iconaMeteo(m.codice, true) to cieloRiquadro(Dati.cielo(m.codice))),
            "riquadro_temporale" to ("temporale_intenso" to "Thunderstorm"),
            "riquadro_testo_lungo" to ("pioggia_neve" to "Freezing drizzle with a very long description"))
        for ((nome, caso) in casi) {
            val png = d.riquadroMeteo(m, caso.first, caso.second)
            File(uscita, "$nome.png").writeBytes(png)
            println("RIQUADRO $nome: ${png.size} byte")
            // firma PNG, 360x225, 8 bit, tipo 3 (tavolozza)
            assertEquals(0x89, png[0].toInt() and 0xFF)
            assertEquals("PNG", String(png, 1, 3, Charsets.US_ASCII))
            assertEquals(3, png[25].toInt())
            assertEquals(8, png[24].toInt())
            val b = BitmapFactory.decodeByteArray(png, 0, png.size)
            assertEquals(360, b.width)
            assertEquals(225, b.height)
            assertTrue("troppo grande per il plugin: ${png.size}", png.size in 1024 until 64 * 1024)
        }
    }

    /** ultima riga con almeno un pixel non trasparente */
    private fun ultimaRiga(png: ByteArray): Int {
        val b = BitmapFactory.decodeByteArray(png, 0, png.size)
        for (y in b.height - 1 downTo 0) for (x in 0 until b.width) if ((b.getPixel(x, y) ushr 24) != 0) return y
        return -1
    }

    /** sulla MINI l'altezza la chiede il plugin (?h=250); la BMW resta sempre la 360x225 di prima */
    @Test
    fun altezzaSceltaDalPlugin() {
        assertEquals(225, Server.altezzaRiquadro(""))
        assertEquals(260, Server.altezzaRiquadro("h=260"))
        assertEquals(225, Server.altezzaRiquadro("h=224"))
        assertEquals(225, Server.altezzaRiquadro("h=301"))
        assertEquals(225, Server.altezzaRiquadro("h=abc"))
        assertEquals(250, Server.altezzaRiquadro("x=1&h=250"))

        val app = RuntimeEnvironment.getApplication()
        val m = Dati.meteoDaJson(File("src/test/resources/dati/meteo.json").readText(), "La Spezia")
        val giorno = Dati.iconaMeteo(m.codice, true)
        val cielo = cieloRiquadro(Dati.cielo(m.codice))

        Parco.ricorda(app, "MINI12345")
        val d = Disegno(app)
        for ((icona, nome) in listOf(giorno to "riquadro_giorno", "temporale_intenso" to "riquadro_temporale")) for (h in listOf(225, 250, 260)) {
            val png = d.riquadroMeteo(m, icona, cielo, h)
            File(uscita, "${nome}_mini_$h.png").writeBytes(png)
            assertEquals(3, png[25].toInt()); assertEquals(8, png[24].toInt())
            val b = BitmapFactory.decodeByteArray(png, 0, png.size)
            assertEquals(360, b.width); assertEquals(h, b.height)
            assertTrue("troppo grande per il plugin: ${png.size}", png.size in 1024 until 64 * 1024)
            assertTrue("scritte fuori dall'immagine", ultimaRiga(png) in (h - 30) until h)
        }
        // senza parametro e con h=225 e' la stessa immagine
        assertTrue(d.riquadroMeteo(m, giorno, cielo).contentEquals(d.riquadroMeteo(m, giorno, cielo, 225)))

        // cache per altezza: disegnata una volta, svuotata dal riquadro nuovo, al massimo 4 altezze
        var disegni = 0
        Stato.nuovoRiquadro(d.riquadroMeteo(m, giorno, cielo)) { h -> disegni++; d.riquadroMeteo(m, giorno, cielo, h) }
        val a = Stato.riquadroAlto(250)!!
        assertTrue(a === Stato.riquadroAlto(250)); assertEquals(1, disegni)
        for (h in listOf(251, 252, 253, 254)) Stato.riquadroAlto(h)
        assertEquals(5, disegni)
        Stato.riquadroAlto(250); assertEquals(6, disegni)                 // la 250 era uscita dalle 4 tenute
        Stato.nuovoRiquadro(null, null)
        assertEquals(null, Stato.riquadroAlto(250))

        // BMW: l'altezza non conta, l'immagine e' quella di sempre
        Parco.ricorda(app, "BMW 12345")
        val bmw = d.riquadroMeteo(m, giorno, cielo)
        assertTrue(bmw.contentEquals(d.riquadroMeteo(m, giorno, cielo, 250)))
        val b = BitmapFactory.decodeByteArray(bmw, 0, bmw.size)
        assertEquals(225, b.height)
        File(uscita, "riquadro_giorno_bmw_225.png").writeBytes(bmw)
    }
}
