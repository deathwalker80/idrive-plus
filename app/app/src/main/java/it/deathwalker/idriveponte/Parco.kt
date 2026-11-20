package it.deathwalker.idriveponte

import android.content.Context

/**
 * Parco vetture: ogni auto si riconosce dal suo nome Bluetooth ("MINI12345", "BMW 67890", ...) e si aggiunge da sola
 * la prima volta che il telefono si collega al suo Bluetooth (o a mano dalle auto associate al telefono).
 * Per ogni auto restano separati il nome da mostrare, il motore e il parcheggio (Parcheggio).
 * Il nome e' solo un'etichetta: l'auto si riconosce sempre dal nome Bluetooth vero, che resta salvato com'e'.
 * Un nome o un motore dato prima di aver mai collegato un'auto vale per tutte quelle che non ne hanno uno proprio.
 * L'auto "attuale" e' l'ultima che si e' collegata (o scollegata): e' quella dell'iDrive in questo momento.
 */
object Parco {

    const val MASSIMO = 24

    private const val ULTIMA = "auto_bt"            // ultimo nome Bluetooth di un'auto visto
    private const val NOTE = "auto_bt_note"         // tutti i nomi Bluetooth delle auto del parco
    private const val NOME = "nome_auto:"           // + nome Bluetooth ("" = vale per tutte)
    private const val VISTA = "auto_vista:"         // + nome Bluetooth: ultimo collegamento o scollegamento (ms)
    private const val CARBURANTE = "carburante"     // fino alla 3.30: codice MIMIT scelto (migraMotore lo trasforma in motore)
    private const val MOTORE = "motore"             // + ":" + nome Bluetooth; da solo = vale per tutte: b / d / i, scelta dell'utente
    private const val MOTORE_AUTO = "motore_auto"   // + ":" + nome Bluetooth: b / d, quello che ha detto l'auto (engine.info)
    private const val MOTORE_IGNORA = "motore_ignora" // + ":" + nome Bluetooth: il valore dell'auto per cui "Lascia così"
    private const val MOTORE_MIGRATO = "motore_migrato"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ponte", Context.MODE_PRIVATE)

    private fun note(ctx: Context): HashSet<String> = HashSet(prefs(ctx).getStringSet(NOTE, emptySet()).orEmpty())

    /** il ricevitore Bluetooth segna ogni auto che vede: entra nel parco (se non c'era) e diventa l'auto attuale */
    fun ricorda(ctx: Context, bt: String?) {
        val b = bt?.trim().orEmpty()
        if (b.isEmpty()) return
        val note = note(ctx)
        note.add(b)
        prefs(ctx).edit().putString(ULTIMA, b).putStringSet(NOTE, note).putLong(VISTA + b, System.currentTimeMillis()).apply()
    }

    /** aggiunge un'auto al parco senza farla diventare quella attuale (dalle auto associate al telefono) */
    fun aggiungi(ctx: Context, bt: String) {
        val b = bt.trim()
        if (b.isEmpty()) return
        val note = note(ctx)
        if (!note.add(b)) return
        val e = prefs(ctx).edit().putStringSet(NOTE, note)
        if (prefs(ctx).getString(ULTIMA, null) == null) e.putString(ULTIMA, b)
        e.apply()
    }

    /** toglie un'auto dal parco con nome, motore, parcheggio, storico viaggi, rifornimenti e foto; se si ricollega al Bluetooth torna da sola */
    fun togli(ctx: Context, bt: String) {
        val b = bt.trim()
        val note = note(ctx)
        note.remove(b)
        val p = prefs(ctx)
        val e = p.edit().putStringSet(NOTE, note).remove(NOME + b).remove("$CARBURANTE:$b").remove(VISTA + b)
            .remove("$MOTORE:$b").remove("$MOTORE_AUTO:$b").remove("$MOTORE_IGNORA:$b")
        if (p.getString(ULTIMA, null) == b) {
            val altra = note.maxByOrNull { p.getLong(VISTA + it, 0L) }
            if (altra != null) e.putString(ULTIMA, altra) else e.remove(ULTIMA)
        }
        e.apply()
        Parcheggio.cancella(ctx, b)
        Viaggio.cancella(ctx, b)
        Storico.cancella(ctx, b)
        Rifornimenti.cancella(ctx, b)
        Foto.cancella(ctx, b)
        PartiVisibili.cancella(ctx, b)
    }

    /** ultima auto vista; per chi aggiorna l'app la si ritrova nel parcheggio o nell'ultimo evento Bluetooth */
    fun ultima(ctx: Context): String? {
        val p = prefs(ctx)
        p.getString(ULTIMA, null)?.let { return it }
        val vecchia = listOfNotNull(p.getString("park_auto", null), p.getString("ultimo_bt", null))
            .firstNotNullOfOrNull { AutoBtReceiver.trovaAuto(it) } ?: return null
        ricorda(ctx, vecchia)
        return vecchia
    }

    /** le auto del parco, dall'ultima vista alla meno recente */
    fun elenco(ctx: Context): List<String> {
        ultima(ctx)
        val p = prefs(ctx)
        return note(ctx).sortedWith(compareByDescending<String> { p.getLong(VISTA + it, 0L) }.thenBy { it })
    }

    /** ultimo collegamento o scollegamento dell'auto (ms), 0 se mai visto da quando c'e' il parco */
    fun vista(ctx: Context, bt: String): Long = prefs(ctx).getLong(VISTA + bt.trim(), 0L)

    // ---- motore ---------------------------------------------------------------------------------------------------
    // b = benzina, d = diesel, i = ibrida benzina plug-in. Vale la scelta dell'utente; se non ha mai scelto, quello
    // che ha detto l'auto (engine.info, fuelType: 6 = diesel, un altro valore valido = benzina; l'ibrida l'auto non
    // la dice). Dal motore vengono il carburante dei prezzi MIMIT e la scala del contagiri del riquadro.

    private fun chiave(base: String, bt: String?): String { val b = bt?.trim().orEmpty(); return if (b.isEmpty()) base else "$base:$b" }

    private fun valido(m: String?, ibrida: Boolean): String? = when (m) { "b", "d" -> m; "i" -> if (ibrida) m else null; else -> null }

    /**
     * Una volta sola, al primo avvio dopo la 3.30: il carburante scelto a mano (codice MIMIT) diventa il motore scelto
     * dall'utente (2 = diesel; 1, 3 e 4 = benzina: metano e GPL non si considerano piu'). Dove non c'era niente di
     * salvato il motore resta vuoto: lo dira' l'auto.
     */
    @Synchronized
    fun migraMotore(ctx: Context) {
        val p = prefs(ctx)
        if (p.getBoolean(MOTORE_MIGRATO, false)) return
        val e = p.edit()
        for ((k, v) in p.all) {
            if (k != CARBURANTE && !k.startsWith("$CARBURANTE:")) continue
            val codice = v as? Int
            val nuova = MOTORE + k.removePrefix(CARBURANTE)
            if (codice != null && !p.contains(nuova)) e.putString(nuova, if (codice == 2) "d" else "b")
            e.remove(k)
        }
        e.putBoolean(MOTORE_MIGRATO, true).apply()
    }

    /** la scelta dell'utente per questa auto (la sua, altrimenti quella per tutte); null = mai scelto */
    fun motoreScelto(ctx: Context, bt: String?): String? {
        migraMotore(ctx)
        val p = prefs(ctx)
        return valido(p.getString(chiave(MOTORE, bt), null), true) ?: valido(p.getString(MOTORE, null), true)
    }

    /** quello che ha detto l'auto (b / d); null = mai ricevuto */
    fun motoreAuto(ctx: Context, bt: String?): String? = valido(prefs(ctx).getString(chiave(MOTORE_AUTO, bt), null), false)

    /** il motore che vale: utente, altrimenti auto, altrimenti null */
    fun motore(ctx: Context, bt: String?): String? = motoreScelto(ctx, bt) ?: motoreAuto(ctx, bt)

    fun impostaMotore(ctx: Context, bt: String?, m: String) {
        migraMotore(ctx)
        if (valido(m, true) == null) return
        prefs(ctx).edit().putString(chiave(MOTORE, bt), m).apply()
    }

    /** engine.info dell'auto: fuelType 6 = diesel, 0..14 = benzina, il resto si ignora. Ritorna il motore preso (null = ignorato) */
    fun impostaMotoreAuto(ctx: Context, bt: String?, fuelType: Int?): String? {
        val m = when (fuelType) { null -> return null; 6 -> "d"; in 0..14 -> "b"; else -> return null }
        if (motoreAuto(ctx, bt) != m) prefs(ctx).edit().putString(chiave(MOTORE_AUTO, bt), m).apply()
        return m
    }

    /** codice MIMIT del carburante dei prezzi (Fonti.CARBURANTI): gasolio per il diesel, benzina per tutto il resto */
    fun carburante(ctx: Context, bt: String?): Int = if (motore(ctx, bt) == "d") 2 else 1

    /**
     * La scelta dell'utente non va d'accordo con l'auto: (scelta, auto), altrimenti null. Ibrida scelta e auto che
     * dice benzina vanno d'accordo (l'auto non dice se e' ibrida). Nascosta dopo "Lascia così" finche' l'auto non
     * dice un altro valore.
     */
    fun discordanza(ctx: Context, bt: String?): Pair<String, String>? {
        val scelta = motoreScelto(ctx, bt) ?: return null
        val auto = motoreAuto(ctx, bt) ?: return null
        if ((scelta == "d") == (auto == "d")) return null
        if (prefs(ctx).getString(chiave(MOTORE_IGNORA, bt), null) == auto) return null
        return scelta to auto
    }

    /** "Lascia così": l'avviso torna solo se l'auto dice un altro valore */
    fun lasciaMotore(ctx: Context, bt: String?) {
        val auto = motoreAuto(ctx, bt) ?: return
        prefs(ctx).edit().putString(chiave(MOTORE_IGNORA, bt), auto).apply()
    }

    /** i tre campi in fondo a /ponte per il riquadro, per l'auto collegata adesso: " motore=d motoreda=a motoreauto=d" */
    fun campiPonte(ctx: Context): String {
        val bt = ultima(ctx)
        val scelto = motoreScelto(ctx, bt)
        val auto = motoreAuto(ctx, bt)
        return " motore=${scelto ?: auto ?: "-"} motoreda=${if (scelto != null) "u" else if (auto != null) "a" else "-"} motoreauto=${auto ?: "-"}"
    }

    // ---- nome da mostrare ---------------------------------------------------------------------------------------

    /** il nome dato proprio a questa auto (null = quello per tutte); "" se non ce n'e' */
    fun proprio(ctx: Context, bt: String?): String = prefs(ctx).getString(NOME + bt?.trim().orEmpty(), null).orEmpty()

    /** il nome che si vede ora per questa auto, se gliene e' stato dato uno (suo o quello per tutte); "" se no */
    fun scelto(ctx: Context, bt: String?): String = proprio(ctx, bt).ifEmpty { proprio(ctx, "") }

    /** salva il nome; vuoto = torna al nome Bluetooth. Con l'auto nota il nome diventa suo e quello "per tutte" sparisce */
    fun imposta(ctx: Context, bt: String?, nome: String) {
        val n = nome.trim().replace(Regex("\\s+"), " ").take(MASSIMO)
        val b = bt?.trim().orEmpty()
        prefs(ctx).edit().apply {
            if (n.isEmpty()) remove(NOME + b) else putString(NOME + b, n)
            if (b.isNotEmpty()) remove(NOME)
        }.apply()
    }

    /** come mostrare l'auto con questo nome Bluetooth */
    fun mostra(ctx: Context, bt: String?): String {
        val b = bt?.trim().orEmpty()
        return scelto(ctx, b).ifEmpty { b }
    }

    /** sostituisce in un testo gia' scritto ("acceso da MINI12345 - ...") i nomi Bluetooth delle auto con i loro nomi */
    fun nelTesto(ctx: Context, testo: String): String {
        val note = note(ctx)
        ultima(ctx)?.let { note.add(it) }
        var t = testo
        for (bt in note.sortedByDescending { it.length }) {
            val n = mostra(ctx, bt)
            if (n != bt) t = t.replace(bt, n)
        }
        return t
    }
}
