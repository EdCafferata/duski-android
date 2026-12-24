package info.cafferata.duski

import info.cafferata.duski.audio.GeluidGeneratorFabriek
import info.cafferata.duski.model.GeluidBibliotheek
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

class GeluidenTest {
    companion object {
        @BeforeClass @JvmStatic fun laad() {
            GeluidBibliotheek.laad(File("src/main/assets/geluiden.json").readText(), "nl")
        }
    }

    @Test fun bibliotheekIsCompleet() {
        val alle = GeluidBibliotheek.alleOpties
        assertEquals(499, alle.size)
        assertEquals(alle.size, alle.map { it.id }.toSet().size)
        // Precies het eerste geluid van elke rij is gratis.
        assertEquals(GeluidBibliotheek.rijen.map { it.opties.first().id }.toSet(), alle.filter { !it.isPremium }.map { it.id }.toSet())
        assertEquals(12, GeluidBibliotheek.rijen.size)
        assertTrue(GeluidBibliotheek.zoek("rain").isNotEmpty())
    }

    @Test fun alleGeluidenGevenGeldigeSamples() {
        val sr = 44100.0
        val stil = mutableListOf<String>()
        for (optie in GeluidBibliotheek.alleOpties) {
            val g = GeluidGeneratorFabriek.maak(optie)
            var som = 0.0; var piek = 0f
            repeat((sr * 3).toInt()) {
                val x = g.volgendeSample(sr)
                assertFalse("${optie.id} geeft NaN", x.isNaN() || x.isInfinite())
                som += x * x; piek = maxOf(piek, abs(x))
            }
            assertTrue("${optie.id} piekt te hard ($piek)", piek <= 2f)
            if (sqrt(som / (sr * 3)) < 0.003) stil += optie.id
        }
        // Een paar geluiden met zeldzame aanslagen (gong, uil) mogen in 3 s even stil zijn.
        assertTrue("te veel stille geluiden: $stil", stil.size <= 5)
    }
}
