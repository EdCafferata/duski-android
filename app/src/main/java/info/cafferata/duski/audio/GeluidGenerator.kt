package info.cafferata.duski.audio

import info.cafferata.duski.model.GeluidOptie

/**
 * Elke geluidslaag genereert zijn eigen audio sample-voor-sample — 100% zelf
 * geprogrammeerd, geen opnames of samples van derden nodig (geen rechtenrisico).
 */
interface GeluidGenerator {
    fun volgendeSample(sampleRate: Double): Float
}

/** Bouwt de generator voor een geluid uit geluiden.json. */
object GeluidGeneratorFabriek {
    fun maak(optie: GeluidOptie): GeluidGenerator = ReceptGenerator(optie.lagen, optie.norm, zaad(optie.id))

    /** Vast "toeval" per geluid (FNV-1a over de id), gelijk aan iOS. */
    fun zaad(id: String): Int {
        var h = 0x811C9DC5.toInt()
        for (b in id.toByteArray(Charsets.UTF_8)) h = (h xor (b.toInt() and 0xFF)) * 16777619
        return h
    }
}
