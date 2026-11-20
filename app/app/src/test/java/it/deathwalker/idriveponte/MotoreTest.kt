package it.deathwalker.idriveponte

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.Socket
import java.util.Locale

/**
 * Il motore dell'auto (b benzina, d diesel, i ibrida benzina plug-in), scelto dall'utente o detto dall'auto
 * con engine.info, i campi per il riquadro in fondo a /ponte e le schermate (finestra dell'auto, avviso nella home).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotoreTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    private fun prefs() = ctx.getSharedPreferences("ponte", Context.MODE_PRIVATE)
    private val bt = "MINI70001"

    @Test
    fun passaggioDalCarburante() {
        prefs().edit().putInt("carburante:A", 2).putInt("carburante:B", 1).putInt("carburante:C", 3).putInt("carburante:D", 4)
            .putInt("carburante", 2).apply()
        assertEquals("d", Parco.motoreScelto(ctx, "A"))
        assertEquals("b", Parco.motoreScelto(ctx, "B"))
        assertEquals("b", Parco.motoreScelto(ctx, "C"))
        assertEquals("b", Parco.motoreScelto(ctx, "D"))
        assertEquals("d", Parco.motoreScelto(ctx, "E"))           // quello per tutte
        assertTrue(prefs().all.keys.none { it == "carburante" || it.startsWith("carburante:") })
        // secondo avvio: niente cambia, e un vecchio valore rimesso a mano non viene piu' letto
        val prima = HashMap(prefs().all)
        prefs().edit().putInt("carburante:B", 2).apply()
        Parco.migraMotore(ctx)
        assertEquals("b", Parco.motoreScelto(ctx, "B"))
        prefs().edit().remove("carburante:B").apply()
        assertEquals(prima, HashMap(prefs().all))
    }

    @Test
    fun senzaNienteSalvatoNessunMotore() {
        assertNull(Parco.motoreScelto(ctx, bt))
        assertNull(Parco.motore(ctx, bt))
        assertEquals(1, Parco.carburante(ctx, bt))                // prezzi: benzina, come prima
        assertTrue(prefs().getBoolean("motore_migrato", false))
    }

    @Test
    fun engineInfoDalPlugin() {
        Parco.ricorda(ctx, bt)
        fun arriva(json: String): Boolean {
            val ok = DatiAuto.ricevi("n=engine.info&v=" + java.net.URLEncoder.encode(json, "UTF-8"))
            if (ok) Parco.impostaMotoreAuto(ctx, Parco.ultima(ctx), DatiAuto.fuelType(DatiAuto.grezzi["engine.info"]))
            return ok
        }
        assertTrue(arriva("""{"info":{"fuelType":15}}"""))        // non valido: preso (OK) ma ignorato
        assertNull(Parco.motoreAuto(ctx, bt))
        assertTrue(arriva("""{"info":{}}"""))
        assertNull(Parco.motoreAuto(ctx, bt))
        assertTrue(arriva("""{"info":{"fuelType":"x"}}"""))
        assertNull(Parco.motoreAuto(ctx, bt))
        assertTrue(arriva("""{"info":{"fuelType":6}}"""))
        assertEquals("d", Parco.motoreAuto(ctx, bt))
        assertTrue(arriva("""{"info":{"fuelType":1}}"""))
        assertEquals("b", Parco.motoreAuto(ctx, bt))
        assertFalse(arriva("""{"info":{"fuelType":6"""))          // JSON rotto: 400 come gli altri dati
        assertEquals("b", Parco.motoreAuto(ctx, bt))
    }

    @Test
    fun motoreValidoEPrezzi() {
        assertEquals(1, Parco.carburante(ctx, bt))
        Parco.impostaMotoreAuto(ctx, bt, 6)
        assertEquals("d", Parco.motore(ctx, bt)); assertEquals(2, Parco.carburante(ctx, bt))
        Parco.impostaMotore(ctx, bt, "i")                          // l'utente vince; l'ibrida e' benzina per i prezzi
        assertEquals("i", Parco.motore(ctx, bt)); assertEquals(1, Parco.carburante(ctx, bt))
        Parco.impostaMotore(ctx, bt, "b")
        assertEquals("b", Parco.motore(ctx, bt)); assertEquals(1, Parco.carburante(ctx, bt))
        Parco.impostaMotore(ctx, bt, "x")                          // valore sconosciuto: non si salva
        assertEquals("b", Parco.motore(ctx, bt))
        Parco.togli(ctx, bt)
        assertNull(Parco.motore(ctx, bt)); assertNull(Parco.motoreAuto(ctx, bt))
    }

    /** le stesse stringhe che il telefono finto del riquadro mette con FINTO_MOTORE (tileprova-mini11/fake-phone) */
    @Test
    fun campiDiPonte() {
        Parco.ricorda(ctx, bt)
        assertEquals(" motore=- motoreda=- motoreauto=-", Parco.campiPonte(ctx))
        Parco.impostaMotoreAuto(ctx, bt, 6)
        assertEquals(" motore=d motoreda=a motoreauto=d", Parco.campiPonte(ctx))
        Parco.impostaMotore(ctx, bt, "b")
        assertEquals(" motore=b motoreda=u motoreauto=d", Parco.campiPonte(ctx))
        Parco.impostaMotore(ctx, bt, "i"); Parco.impostaMotoreAuto(ctx, bt, 1)
        assertEquals(" motore=i motoreda=u motoreauto=b", Parco.campiPonte(ctx))
        // scelta dell'utente senza il valore dell'auto: il plugin deve mandare engine.info
        Parco.ricorda(ctx, "MINI70002"); Parco.impostaMotore(ctx, "MINI70002", "d")
        assertEquals(" motore=d motoreda=u motoreauto=-", Parco.campiPonte(ctx))

        // la riga vera del server: i campi di prima identici e nello stesso ordine, i tre nuovi in fondo
        Stato.motorePonte = Parco.campiPonte(ctx)
        val server = Server {}
        server.avvia()
        try {
            var riga = ""
            for (k in 0 until 50) {
                try {
                    riga = Socket("127.0.0.1", Stato.PORTA).use { s ->
                        s.getOutputStream().write("GET /ponte HTTP/1.0\r\n\r\n".toByteArray()); s.getOutputStream().flush()
                        String(s.getInputStream().readBytes(), Charsets.ISO_8859_1).substringAfter("\r\n\r\n")
                    }
                    break
                } catch (e: Exception) { Thread.sleep(100) }
            }
            val attesa = "IDRIVEPONTE ${Stato.VERSIONE} meteo=${Stato.meteo.epoch} notizie=${Stato.notizie.epoch} n=${Stato.notizie.notizie.size} " +
                "locali=${Stato.locali.epoch} carburanti=${Stato.carburanti.epoch} traffico=${Stato.traffico.epoch} " +
                "auto=${Stato.auto.epoch} vettura=${Stato.vettura.epoch} avvio=${Stato.avvio} meteogiorni=${Stato.meteoGiorni.epoch} " +
                "notiziesel=${Stato.notizieScelta.epoch} localisel=${Stato.localiScelta.epoch} carburantisel=${Stato.carburantiScelta.epoch}" +
                " motore=d motoreda=u motoreauto=-\n"
            assertEquals(attesa, riga)
        } finally {
            server.ferma()
            Stato.motorePonte = " motore=- motoreda=- motoreauto=-"
        }
    }

    @Test
    fun discordanza() {
        fun caso(scelta: String, fuel: Int): Pair<String, String>? {
            Parco.togli(ctx, bt)
            Parco.impostaMotore(ctx, bt, scelta); Parco.impostaMotoreAuto(ctx, bt, fuel)
            return Parco.discordanza(ctx, bt)
        }
        assertEquals("d" to "b", caso("d", 1))
        assertEquals("b" to "d", caso("b", 6))
        assertEquals("i" to "d", caso("i", 6))
        assertNull(caso("i", 1))
        assertNull(caso("b", 1))
        assertNull(caso("d", 6))
        // "Lascia così" nasconde; un valore diverso dell'auto la fa tornare
        assertEquals("b" to "d", caso("b", 6))
        Parco.lasciaMotore(ctx, bt)
        assertNull(Parco.discordanza(ctx, bt))
        Parco.impostaMotoreAuto(ctx, bt, 1)
        assertNull(Parco.discordanza(ctx, bt))
        Parco.impostaMotore(ctx, bt, "d")
        assertEquals("d" to "b", Parco.discordanza(ctx, bt))
        // senza scelta dell'utente non c'e' mai discordanza
        Parco.togli(ctx, bt); Parco.impostaMotoreAuto(ctx, bt, 6)
        assertNull(Parco.discordanza(ctx, bt))
    }

    /** anteprime: la finestra dell'auto nei tre casi e la home con l'avviso, in italiano e in inglese */
    @Test
    fun anteprime() {
        val uscita = File("build/pagine/motore").apply { mkdirs() }
        val lingua = Locale.getDefault()
        try {
            for ((sigla, loc) in listOf("it" to Locale.ITALY, "en" to Locale.UK)) {
                Locale.setDefault(loc)
                for (caso in listOf("1-nessun-dato", "2-dall-auto", "3-scelta-diversa")) {
                    prefs().edit().clear().apply()
                    Parco.ricorda(ctx, bt)
                    if (caso != "1-nessun-dato") Parco.impostaMotoreAuto(ctx, bt, 6)
                    if (caso == "3-scelta-diversa") Parco.impostaMotore(ctx, bt, "b")
                    val att = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup().get()
                    att.modificaAuto(bt)
                    val d = org.robolectric.shadows.ShadowDialog.getLatestDialog()
                    val v = (d.findViewById<android.view.ViewGroup>(android.R.id.content)).getChildAt(0)
                    scatta(v, 440, File(uscita, "finestra-$caso-$sigla.png"), android.graphics.Color.rgb(10, 12, 15))
                    d.dismiss()
                    if (caso == "3-scelta-diversa") {
                        val radice = att.window.decorView.findViewById<android.view.ViewGroup>(android.R.id.content)
                        val col = (radice.getChildAt(0) as android.widget.ScrollView).getChildAt(0)
                        scatta(col, 540, File(uscita, "home-avviso-$sigla.png"), android.graphics.Color.rgb(10, 12, 15))
                    }
                    att.finish()
                }
            }
        } finally {
            Locale.setDefault(lingua)
        }
    }

    private fun scatta(v: android.view.View, larghezza: Int, f: File, fondo: Int) {
        val ws = android.view.View.MeasureSpec.makeMeasureSpec(larghezza, android.view.View.MeasureSpec.EXACTLY)
        val hs = android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED)
        v.measure(ws, hs); v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val shot = android.graphics.Bitmap.createBitmap(v.measuredWidth, v.measuredHeight, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(shot); cv.drawColor(fondo); v.draw(cv)
        f.outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
