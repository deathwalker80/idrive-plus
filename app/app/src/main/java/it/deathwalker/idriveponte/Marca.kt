package it.deathwalker.idriveponte

import android.content.Context

/**
 * Quello che cambia tra MINI Plus, BMW Plus e Supra Plus: arriva dalla marca scelta in app/build.gradle
 * (productFlavors mini / bmw / supra). Tutto il resto del codice e' lo stesso.
 * Dalla 2.41 la marca dell'auto (grafica, colore e testi per l'iDrive) viene dal nome Bluetooth dell'auto attuale
 * (attuale, di); restano dell'app il nome, l'icona, il colore dell'interfaccia del telefono, il titolo della notifica
 * e lo User-Agent.
 */
object Marca {
    const val AUTO = BuildConfig.MARCA_AUTO               // "MINI", "BMW", "Supra": nei testi ("Portami alla ...")
    const val APP = BuildConfig.MARCA_APP                 // "MINI Plus", "BMW Plus", "Supra Plus"
    const val ACCENTO = BuildConfig.MARCA_ACCENTO         // colore del "+": azzurro MINI, giallo BMW, rosso Supra
    const val SU_ACCENTO = BuildConfig.MARCA_SU_ACCENTO   // testo sopra il colore (nero su azzurro e giallo, bianco sul rosso)

    /** marca di un'auto del parco dal suo nome Bluetooth ("BMW 67890" -> "BMW"); senza nome, quella dell'app */
    fun di(bt: String?): String {
        val b = bt?.trim()?.uppercase().orEmpty()
        return when {
            b.startsWith("MINI") -> "MINI"
            b.startsWith("BMW") -> "BMW"
            b.startsWith("SUPRA") || b.startsWith("TOYOTA") -> "Supra"
            else -> AUTO
        }
    }

    /** marca dell'auto attuale (l'ultima collegata al Bluetooth); senza auto vista, quella dell'app */
    fun attuale(ctx: Context): String = di(Parco.ultima(ctx))

    /** marca di cui l'iDrive usa la grafica: Supra e' una NBT EVO BMW */
    fun grafica(marca: String): String = if (marca == "MINI") "MINI" else "BMW"

    /** colore della marca per quello che si disegna per l'iDrive: azzurro MINI, giallo BMW, rosso Supra */
    fun accento(marca: String): Int = when (marca) {
        "MINI" -> 0xFF29B6F6.toInt()
        "BMW" -> 0xFFFFCE00.toInt()
        "Supra" -> 0xFFEB0A1E.toInt()
        else -> ACCENTO
    }

    /** "alla MINI" / "dalla BMW": la marca dell'auto bt, o quella dell'app */
    fun alla(bt: String? = null): String = "alla ${di(bt)}"

    fun dalla(bt: String? = null): String = "dalla ${di(bt)}"
}
