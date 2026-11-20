package it.deathwalker.idriveponte

import java.util.Locale

/**
 * I testi del motore dell'auto (Parco: b = benzina, d = diesel, i = ibrida benzina plug-in), in italiano sui telefoni
 * in italiano e in inglese sugli altri.
 */
object Motore {

    val TUTTI = listOf("b", "d", "i")

    fun lingua(italiano: String, inglese: String): String = if (Locale.getDefault().language == "it") italiano else inglese

    fun nome(m: String): String = when (m) {
        "d" -> "Diesel"
        "i" -> lingua("Ibrida benzina (plug-in)", "Petrol plug-in hybrid")
        else -> lingua("Benzina", "Petrol")
    }

    /** la riga piccola sotto i chip: cosa ha detto l'auto */
    fun rilevato(auto: String?): String = when (auto) {
        "d" -> lingua("Rilevato dall'auto: Diesel", "Detected from the car: Diesel")
        "b" -> lingua("Rilevato dall'auto: benzina (l'auto non dice se è ibrida)", "Detected from the car: petrol (the car does not say whether it is a hybrid)")
        else -> lingua("Non ancora rilevato dall'auto", "Not yet detected from the car")
    }

    /** "Hai scelto Benzina per <auto>, ma l'auto dice Diesel." */
    fun avviso(scelta: String, auto: String, nomeAuto: String): String =
        lingua("Hai scelto ${nome(scelta)} per $nomeAuto, ma l'auto dice ${nome(auto)}.",
            "You chose ${nome(scelta)} for $nomeAuto, but the car says ${nome(auto)}.")
}
