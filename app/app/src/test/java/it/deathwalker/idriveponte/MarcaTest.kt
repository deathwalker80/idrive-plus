package it.deathwalker.idriveponte

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 2.41: la marca dell'auto (grafica, colore, testi per l'iDrive) viene dal nome Bluetooth dell'auto attuale. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MarcaTest {

    @Test
    fun marcaDalNomeBluetooth() {
        val app = RuntimeEnvironment.getApplication()
        // nessuna auto vista: quella dell'app
        assertEquals(Marca.AUTO, Marca.attuale(app))
        Parco.ricorda(app, "MINI12345")
        assertEquals("MINI", Marca.attuale(app))
        Parco.ricorda(app, "BMW 12345")
        assertEquals("BMW", Marca.attuale(app))
        Parco.ricorda(app, "Toyota Supra 24680")
        assertEquals("Supra", Marca.attuale(app))
    }

    @Test
    fun graficaEColore() {
        assertEquals("MINI", Marca.grafica("MINI"))
        assertEquals("BMW", Marca.grafica("BMW"))
        assertEquals("BMW", Marca.grafica("Supra"))
        assertEquals(0xFF29B6F6.toInt(), Marca.accento("MINI"))
        assertEquals(0xFFFFCE00.toInt(), Marca.accento("BMW"))
        assertEquals(0xFFEB0A1E.toInt(), Marca.accento("Supra"))
        assertEquals(Marca.ACCENTO, Marca.accento("Fiat"))
    }

    @Test
    fun cambioDAutoButtaLePagine() {
        val app = RuntimeEnvironment.getApplication()
        Parco.ricorda(app, "MINI12345")
        Stato.marcaPagine = ""
        assertFalse(Preparazione.controllaMarca(app))
        Stato.meteo.metti(byteArrayOf(1, 2, 3))
        Stato.riquadroPng = byteArrayOf(4)
        // stessa marca, altra auto: le pagine restano
        Parco.ricorda(app, "MINI 67890")
        assertFalse(Preparazione.controllaMarca(app))
        assertTrue(Stato.meteo.png != null)
        // un'altra marca: si buttano e si ridisegnano ai giri dopo
        Parco.ricorda(app, "BMW 12345")
        assertTrue(Preparazione.controllaMarca(app))
        assertNull(Stato.meteo.png)
        assertNull(Stato.riquadroPng)
        assertEquals("BMW", Stato.marcaPagine)
        assertTrue(Stato.meteo.esito.endsWith("BMW"))
        // e al contrario
        Stato.meteo.metti(byteArrayOf(1))
        Parco.ricorda(app, "MINI12345")
        assertTrue(Preparazione.controllaMarca(app))
        assertNull(Stato.meteo.png)
        assertEquals("MINI", Stato.marcaPagine)
    }
}
