package it.deathwalker.idriveponte

/**
 * Stato condiviso tra servizio, server HTTP e schermata.
 * I dati pronti per l'iDrive sono sempre sostituiti in blocco (mai modificati sul posto),
 * cosi' il server puo' leggerli da un altro thread senza lock.
 */
class NotiziaPronta(
    val titolo: String,
    val ora: String,
    val pagina: ByteArray,
    val mini: ByteArray,
    val anteprima: ByteArray,
    /** versione della riga (Stato vettura): il plugin riscarica pagina e miniatura solo quando cambia; 0 = sempre */
    val versione: Long = 0L,
)

/** una pagina singola per l'iDrive (Meteo, Carburanti, Traffico, Stato auto) */
class Pagina(val nome: String) {
    @Volatile var png: ByteArray? = null
    @Volatile var epoch = 0L                    // secondi; cambia a ogni nuova pagina
    @Volatile var esito = "mai aggiornato"
    @Volatile var ultimo = 0L                   // millisecondi dell'ultimo tentativo riuscito

    fun metti(nuova: ByteArray) {
        png = nuova
        epoch = System.currentTimeMillis() / 1000
    }

    /** la pagina non vale piu' (disegnata per un'altra marca): come mai preparata */
    fun svuota(perche: String) {
        png = null
        epoch = 0L
        ultimo = 0L
        esito = perche
    }
}

/** un elenco per l'iDrive (Notizie, Notizie locali, Stato vettura) */
class Elenco(val nome: String) {
    @Volatile var notizie: List<NotiziaPronta> = emptyList()
    @Volatile var epoch = 0L
    @Volatile var esito = "mai aggiornate"
    @Volatile var ultimo = 0L

    fun metti(nuove: List<NotiziaPronta>) {
        notizie = nuove
        epoch = System.currentTimeMillis() / 1000
    }

    /** l'elenco non vale piu' (disegnato per un'altra marca): come mai preparato */
    fun svuota(perche: String) {
        notizie = emptyList()
        epoch = 0L
        ultimo = 0L
        esito = perche
    }
}

object Stato {
    const val VERSIONE = BuildConfig.VERSION_NAME
    const val PORTA = 8765

    @Volatile var servizioAttivo = false
    @Volatile var avviatoDa = ""                // "Bluetooth <nome auto>" oppure "a mano"

    val meteo = Pagina("Meteo")
    val carburanti = Pagina("Carburanti")
    val traffico = Pagina("Traffico")
    val auto = Pagina("Stato auto")
    val notizie = Elenco("Notizie")
    val locali = Elenco("Notizie locali")
    /** Stato vettura: riga 0 Riepilogo, riga 1 Porte, finestrini e tetto (plugin Auto v9) */
    val vettura = Elenco("Stato vettura")
    /** Meteo coi giorni selezionabili (plugin Meteo v12): una riga per giorno, oggi + i 5 seguenti */
    val meteoGiorni = Elenco("Meteo")

    /**
     * plugin Notizie, Notizie locali e Carburanti v13: le stesse notizie e distributori da scegliere con la manopola.
     * Riga = pagina che si apre (notizia o scheda del distributore), mini = pezzo di pagina sotto il pulsante,
     * anteprima = pagina con la riga scelta evidenziata (notizie: in primo piano a sinistra)
     */
    val notizieScelta = Elenco("Notizie")
    val localiScelta = Elenco("Notizie locali")
    val carburantiScelta = Elenco("Carburanti")

    /** quando l'app ha ripreso a raccogliere i dati dell'auto (secondi, DatiAuto.azzera): se cambia, il plugin
     *  capisce che il telefono e' ripartito da zero e rimanda tutti gli ultimi valori, anche quelli fermi */
    @Volatile var avvio = System.currentTimeMillis() / 1000

    /** in breve, per le icone della home dell'app: temperatura e cielo, il distributore migliore, il traffico */
    class MeteoBreve(val citta: String, val temp: Int, val cielo: String, val icona: String)
    @Volatile var meteoBreve: MeteoBreve? = null
    /**
     * Il meteo per il riquadro vivo della casella ConnectedDrive / MINI Connected come un'unica immagine 360x225
     * (PNG a tavolozza): icona grande, minima/massima, temperatura e cielo. Il plugin la manda al riquadro come dati.
     */
    @Volatile var riquadroPng: ByteArray? = null

    /** come ridisegnare il riquadro a un'altra altezza (la chiede il plugin: /riquadro.png?h=250); null = non si puo' */
    @Volatile var riquadroDisegna: ((Int) -> ByteArray)? = null
    private val riquadroAlti = LinkedHashMap<Int, ByteArray>()

    /** un riquadro nuovo a 225: le altre altezze si rifanno alla prima richiesta */
    fun nuovoRiquadro(png: ByteArray?, disegna: ((Int) -> ByteArray)?) {
        synchronized(riquadroAlti) {
            riquadroAlti.clear()
            riquadroDisegna = disegna
            riquadroPng = png
        }
    }

    /** il riquadro all'altezza h (non 225), disegnato una volta e tenuto (al massimo 4 altezze); null = non c'e' */
    fun riquadroAlto(h: Int): ByteArray? = synchronized(riquadroAlti) {
        riquadroAlti[h]?.let { return it }
        val disegna = riquadroDisegna ?: return null
        val png = try { disegna(h) } catch (e: Throwable) { return null }
        if (riquadroAlti.size >= 4) riquadroAlti.remove(riquadroAlti.keys.first())
        riquadroAlti[h] = png
        png
    }
    /**
     * La marca (Marca.attuale: quella dell'auto collegata) per cui sono state disegnate le pagine pronte qui sopra;
     * "" = ancora nessuna. Se l'auto attuale e' di un'altra marca le pagine si buttano (Preparazione.controllaMarca).
     */
    @Volatile var marcaPagine = ""
    /** i campi del motore in fondo a /ponte (Parco.campiPonte), per l'auto collegata adesso; li aggiorna chi ha un Context */
    @Volatile var motorePonte = " motore=- motoreda=- motoreauto=-"
    @Volatile var carburantiBreve: Pair<String, String>? = null     // "Benzina 1,975 €" to "Q8 · 1,2 km"
    @Volatile var trafficoBreve: Pair<String, String>? = null       // "3 eventi entro 100 km" to "A12: coda 2 km"

    @Volatile var aggiornamentoInCorso = ""     // cosa si sta scaricando adesso ("" = niente)
    @Volatile var fonteCitta = ""
    @Volatile var allerta = ""                  // riassunto dell'ultima allerta letta

    @Volatile var wifiAuto: String? = null      // IP del telefono sul Wi-Fi della macchina
    @Volatile var ultimaRichiestaAuto = 0L      // millisecondi
    @Volatile var ipAuto = ""
    @Volatile var richiesteAuto = 0L
    /**
     * Le sezioni che l'iDrive ha chiesto da quando il servizio e' acceso (nomi come in Preparazione): in auto si
     * aggiornano solo quelle, cosi' il telefono non scarica e non disegna pagine per plugin che sulla testata non ci sono.
     */
    val sezioniChieste: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    @Volatile var erroreServer = ""
}
