package info.cafferata.duski.audio

import info.cafferata.duski.model.RuisKleur
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

// Duski-synthesemotor (#8): Kotlin-versie van Duski/Audio/Synth.swift (iOS).
// Houd beide gelijk; geluiden.json (assets) is voor beide apps hetzelfde bestand.

/** Eén laag uit een recept: motor ("e"), getal-parameters ("p"), tekst-parameters ("s"), versterking ("g"). */
class LaagSpec(val e: String, val p: Map<String, Double>, val s: Map<String, String>, val g: Double) {
    fun d(k: String, standaard: Double): Double = p[k] ?: standaard
    fun t(k: String, standaard: String): String = s[k] ?: standaard

    companion object {
        fun van(json: JSONObject): LaagSpec {
            val p = HashMap<String, Double>()
            json.optJSONObject("p")?.let { o -> o.keys().forEach { p[it] = o.getDouble(it) } }
            val s = HashMap<String, String>()
            json.optJSONObject("s")?.let { o -> o.keys().forEach { s[it] = o.getString(it) } }
            return LaagSpec(json.getString("e"), p, s, json.optDouble("g", 1.0))
        }
    }
}

/** Snelle, zaaibare ruisbron (xorshift32). */
class Toeval(zaad: Int) {
    private var x: Int = if (zaad == 0) 0x9E3779B9.toInt() else zaad
    fun volgende(): Int {
        x = x xor (x shl 13); x = x xor (x ushr 17); x = x xor (x shl 5)
        return x
    }
    /** Gelijkverdeeld in -1..1. */
    fun ruis(): Float = volgende().toFloat() / 2147483648f
    /** Gelijkverdeeld in 0..<1. */
    fun eenheid(): Float = (volgende() ushr 8).toFloat() / 16777216f
    /** 0 tot n-1. */
    fun index(n: Int): Int = ((volgende().toLong() and 0xFFFFFFFFL) % n).toInt()
}

fun eenPoolCoef(fc: Double, sr: Double): Float = (1 - exp(-2 * PI * max(1.0, fc) / sr)).toFloat()

class EenPool {
    var y = 0f
    fun laag(x: Float, a: Float): Float { y += a * (x - y); return y }
    fun hoog(x: Float, a: Float): Float { y += a * (x - y); return x - y }
}

/** RBJ-bandfilter (constante piekversterking 0 dB). */
class Band {
    private var b0 = 0f; private var b2 = 0f; private var a1 = 0f; private var a2 = 0f
    private var x1 = 0f; private var x2 = 0f; private var y1 = 0f; private var y2 = 0f
    fun zet(f: Double, q: Double, sr: Double) {
        val w = 2 * PI * min(f, sr * 0.45) / sr
        val alfa = sin(w) / (2 * max(0.3, q))
        val a0 = 1 + alfa
        b0 = (alfa / a0).toFloat(); b2 = -b0
        a1 = (-2 * cos(w) / a0).toFloat(); a2 = ((1 - alfa) / a0).toFloat()
    }
    fun stap(x: Float): Float {
        val y = b0 * x + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x; y2 = y1; y1 = y
        return y
    }
}

/** Gekleurde ruis (zelfde formules als iOS). */
class KleurRuis(private val kleur: String) {
    private var b0 = 0f; private var b1 = 0f; private var b2 = 0f; private var bruin = 0f; private var vorige = 0f
    fun stap(wit: Float): Float = when (kleur) {
        "roze" -> {
            b0 = 0.99765f * b0 + wit * 0.0990460f
            b1 = 0.96300f * b1 + wit * 0.2965164f
            b2 = 0.57000f * b2 + wit * 1.0526913f
            (b0 + b1 + b2 + wit * 0.1848f) * 0.22f
        }
        "bruin" -> { bruin = (bruin + 0.02f * wit) / 1.02f; bruin * 7f }
        "blauw" -> { val v = wit - vorige; vorige = wit; v * 0.7f }
        else -> wit
    }
}

object SynthFabriek {
    fun maak(l: LaagSpec, zaad: Int): GeluidGenerator = when (l.e) {
        "ruis" -> RuisLaag(l, zaad)
        "druppels" -> DruppelLaag(l, zaad)
        "golf" -> GolfLaag(l, zaad)
        "toon" -> ToonLaag(l, zaad)
        "puls" -> PulsLaag(l, zaad)
        "vogel" -> VogelLaag(l, zaad)
        "bel" -> BelLaag(l, zaad)
        "melodie" -> MelodieLaag(l, zaad)
        else -> object : GeluidGenerator { override fun volgendeSample(sampleRate: Double) = 0f }
    }
}

private fun Int.mod1000(m: Int): Double = ((this.toLong() and 0xFFFFFFFFL) % m).toDouble() / m

class RuisLaag(private val l: LaagSpec, zaad: Int) : GeluidGenerator {
    private val rng = Toeval(zaad)
    private val kleur = KleurRuis(l.t("k", "wit"))
    private val hp1 = EenPool(); private val hp2 = EenPool(); private val lp1 = EenPool(); private val lp2 = EenPool()
    private var aH = 0f; private var aL = 0f; private var sr = 0.0
    private var fase1 = zaad.mod1000(1000); private var fase2 = 0.0
    private val hp = l.d("hp", 0.0); private val lp = l.d("lp", 0.0); private val diepte = l.d("diepte", 0.0)
    private val lfo = l.d("lfo", 0.08); private val lfo2 = l.d("lfo2", 0.031); private val g = l.g.toFloat()
    override fun volgendeSample(sampleRate: Double): Float {
        if (sr != sampleRate) {
            sr = sampleRate
            aH = eenPoolCoef(l.d("hp", 20.0), sr); aL = eenPoolCoef(l.d("lp", sr * 0.45), sr)
        }
        var x = kleur.stap(rng.ruis())
        if (hp > 0) x = hp2.hoog(hp1.hoog(x, aH), aH)
        if (lp > 0) x = lp2.laag(lp1.laag(x, aL), aL)
        var mod = 1.0
        if (diepte > 0) {
            fase1 += lfo / sr; if (fase1 >= 1) fase1 -= 1
            fase2 += lfo2 / sr; if (fase2 >= 1) fase2 -= 1
            val golf = 0.6 * sin(2 * PI * fase1) + 0.4 * sin(2 * PI * fase2)
            mod = 1 - diepte * 0.5 * (1 - golf)
        }
        return x * mod.toFloat() * g * 0.5f
    }
}

class DruppelLaag(private val l: LaagSpec, zaad: Int) : GeluidGenerator {
    private class Stem { val band = Band(); var energie = 0f; var verval = 0f }
    private val rng = Toeval(zaad)
    private val stemmen = Array(6) { Stem() }
    private var volgendeStem = 0
    private val bedLp = EenPool(); private val bedLp2 = EenPool()
    private var aBed = 0f; private var sr = 0.0; private var fase = 0.0
    private var eerste = true
    override fun volgendeSample(sampleRate: Double): Float {
        if (sr != sampleRate) { sr = sampleRate; aBed = eenPoolCoef(l.d("bedLp", 3000.0), sr) }
        fase += l.d("golf", 0.05) / sr; if (fase >= 1) fase -= 1
        val dichtheid = l.d("dichtheid", 20.0) * (1 - l.d("golfD", 0.0) * 0.5 * (1 - sin(2 * PI * fase)))
        if (eerste || rng.eenheid().toDouble() < dichtheid / sr) {
            eerste = false
            val s = stemmen[volgendeStem]
            val spreiding = l.d("var", 0.3)
            val f = l.d("f", 2500.0) * 2.0.pow(rng.ruis().toDouble() * spreiding * 1.5)
            s.band.zet(f, l.d("q", 2.0), sr)
            val luid = l.d("luid", 0.6)
            s.energie = (1 - luid * rng.eenheid()).toFloat()
            s.verval = exp(-1 / (max(0.0005, l.d("decay", 0.01) * (0.6 + 0.8 * rng.eenheid())) * sr)).toFloat()
            volgendeStem = (volgendeStem + 1) % stemmen.size
        }
        var uit = 0f
        for (st in stemmen) {
            if (st.energie > 0.0001f) {
                uit += st.band.stap(rng.ruis() * st.energie)
                st.energie *= st.verval
            }
        }
        val bed = l.d("bed", 0.0).toFloat()
        if (bed > 0) uit += bedLp2.laag(bedLp.laag(rng.ruis(), aBed), aBed) * bed * 1.5f
        return uit * l.g.toFloat() * 1.4f
    }
}

class GolfLaag(private val l: LaagSpec, zaad: Int) : GeluidGenerator {
    private val rng = Toeval(zaad)
    private val kleur = KleurRuis(l.t("k", "roze"))
    private val hp1 = EenPool(); private val lp1 = EenPool(); private val lp2 = EenPool()
    private var sr = 0.0; private var aH = 0f
    private var fase = zaad.mod1000(997); private var periode = l.d("periode", 8.0)
    override fun volgendeSample(sampleRate: Double): Float {
        if (sr != sampleRate) { sr = sampleRate; aH = eenPoolCoef(l.d("hp", 30.0), sr) }
        fase += 1 / (periode * sr)
        if (fase >= 1) {
            fase -= 1
            periode = l.d("periode", 8.0) * (1 + l.d("var", 0.2) * rng.ruis())
        }
        val aanloop = l.d("aanloop", 0.4)
        val env = if (fase < aanloop) sin(PI / 2 * fase / aanloop) else cos(PI / 2 * (fase - aanloop) / (1 - aanloop))
        val vorm = env * env
        val laag = l.d("min", 0.15)
        val amp = laag + (1 - laag) * vorm
        val aL = eenPoolCoef(l.d("lp", 2500.0) + l.d("sweep", 0.0) * vorm, sr)
        var x = kleur.stap(rng.ruis())
        x = hp1.hoog(x, aH)
        x = lp2.laag(lp1.laag(x, aL), aL)
        return x * (amp * l.g).toFloat() * 0.9f
    }
}

class ToonLaag(private val l: LaagSpec, zaad: Int) : GeluidGenerator {
    private val rng = Toeval(zaad)
    private val fasen = DoubleArray(16)
    private var fase2 = 0.0; private var vibFase = 0.0; private var tremFase = 0.0
    private var driftFase = zaad.mod1000(991)
    private val ruisLp = EenPool(); private val ruisLp2 = EenPool()
    private var sr = 0.0; private var aR = 0f
    private val gewichten: DoubleArray
    init {
        val n = max(1, min(16, l.d("n", 4.0).toInt()))
        val roll = l.d("roll", 0.5); val even = l.d("even", 1.0)
        val w = DoubleArray(n) { k -> roll.pow(k) * (if ((k + 1) % 2 == 0) even else 1.0) }
        val som = max(w.sum(), 0.0001)
        gewichten = DoubleArray(n) { w[it] / som }
    }
    override fun volgendeSample(sampleRate: Double): Float {
        if (sr != sampleRate) { sr = sampleRate; aR = eenPoolCoef(l.d("ruisLp", 1200.0), sr) }
        vibFase += l.d("vib", 0.0) / sr; if (vibFase >= 1) vibFase -= 1
        tremFase += l.d("trem", 0.0) / sr; if (tremFase >= 1) tremFase -= 1
        driftFase += 0.013 / sr; if (driftFase >= 1) driftFase -= 1
        val centen = l.d("vibD", 0.0) * sin(2 * PI * vibFase) + l.d("drift", 0.0) * sin(2 * PI * driftFase)
        val f = l.d("f", 110.0) * 2.0.pow(centen / 1200)
        var x = 0.0
        for (k in gewichten.indices) {
            val fk = f * (k + 1)
            if (fk > sr * 0.45) break
            fasen[k] += fk / sr; if (fasen[k] >= 1) fasen[k] -= 1
            x += gewichten[k] * sin(2 * PI * fasen[k])
        }
        val zweef = l.d("zweef", 0.0)
        if (zweef > 0) {
            fase2 += (f + zweef) / sr; if (fase2 >= 1) fase2 -= 1
            x = 0.6 * x + 0.6 * sin(2 * PI * fase2)
        }
        val trem = 1 - l.d("tremD", 0.0) * 0.5 * (1 - sin(2 * PI * tremFase))
        var uit = (x * trem).toFloat() * 0.5f
        val r = l.d("ruis", 0.0).toFloat()
        if (r > 0) uit += ruisLp2.laag(ruisLp.laag(rng.ruis(), aR), aR) * r * 1.2f
        return uit * l.g.toFloat()
    }
}

class PulsLaag(private val l: LaagSpec, zaad: Int) : GeluidGenerator {
    private val rng = Toeval(zaad)
    private val patroon: FloatArray = l.t("patroon", "1").split(",").mapNotNull { it.trim().toFloatOrNull() }
        .ifEmpty { listOf(1f) }.toFloatArray()
    private var stap = 0
    private var teller = 0.0; private var volgendeTik = 0.0
    private var env = 0f; private var verval = 0f
    private var toonFase = 0.0; private var toonF = 0.0
    private val tikBand = Band(); private val bedLp = EenPool(); private val bedLp2 = EenPool()
    private var sr = 0.0; private var aBed = 0f
    override fun volgendeSample(sampleRate: Double): Float {
        if (sr != sampleRate) {
            sr = sampleRate
            aBed = eenPoolCoef(l.d("bedLp", 400.0), sr)
            tikBand.zet(l.d("lp", 2000.0), 1.2, sr)
            verval = exp(-1 / (max(0.002, l.d("decay", 0.08)) * sr)).toFloat()
        }
        teller += 1
        if (teller >= volgendeTik) {
            val sterkte = patroon[stap % patroon.size]
            if (sterkte > 0) {
                env = sterkte * (1 - 0.25 * l.d("jitter", 0.0) * rng.eenheid()).toFloat()
                toonF = l.d("f", 60.0) * (1 + 0.02 * rng.ruis())
                toonFase = 0.0
            }
            val stapDuur = 60 / (max(1.0, l.d("bpm", 60.0)) * max(1.0, l.d("sub", 1.0))) * sr
            val swing = (if (stap % 2 == 0) 1 else -1) * l.d("swing", 0.0) * 0.3
            val jitter = l.d("jitter", 0.0) * 0.15 * rng.ruis()
            volgendeTik = teller + stapDuur * (1 + swing + jitter)
            stap += 1
        }
        var uit = 0f
        if (env > 0.0001f) {
            if (toonF > 0) {
                toonFase += toonF / sr; if (toonFase >= 1) toonFase -= 1
                uit += sin(2 * PI * toonFase).toFloat() * env * (1 - l.d("ruis", 0.0)).toFloat()
            }
            val r = if (toonF > 0) l.d("ruis", 0.0).toFloat() else 1f
            if (r > 0) uit += tikBand.stap(rng.ruis()) * env * r * 2.5f
            env *= verval
        }
        val bed = l.d("bed", 0.0).toFloat()
        if (bed > 0) uit += bedLp2.laag(bedLp.laag(rng.ruis(), aBed), aBed) * bed * 2f
        return uit * l.g.toFloat() * 0.8f
    }
}

class VogelLaag(private val l: LaagSpec, zaad: Int) : GeluidGenerator {
    private class Roep { var actief = false; var t = 0.0; var f = 0.0; var tjilp = 0; var aantal = 1; var fase = 0.0; var amp = 1f }
    private val rng = Toeval(zaad)
    private val roepen = Array(4) { Roep() }
    private var trillFase = 0.0
    private val ruisBand = Band()
    private var sr = 0.0
    private var eerste = true
    override fun volgendeSample(sampleRate: Double): Float {
        if (sr != sampleRate) { sr = sampleRate; ruisBand.zet(l.d("f", 3000.0), 4.0, sr) }
        if (eerste || rng.eenheid().toDouble() < l.d("dichtheid", 0.4) / sr) {
            roepen.firstOrNull { !it.actief }?.let { r ->
                eerste = false
                val spreiding = l.d("var", 0.15)
                r.actief = true; r.t = 0.0; r.tjilp = 0; r.fase = 0.0
                r.f = l.d("f", 3000.0) * 2.0.pow(rng.ruis().toDouble() * spreiding)
                r.aantal = max(1, (l.d("herhaal", 3.0) * (0.7 + 0.6 * rng.eenheid())).toInt())
                r.amp = 0.5f + 0.5f * rng.eenheid()
            }
        }
        trillFase += l.d("trill", 0.0) / sr; if (trillFase >= 1) trillFase -= 1
        val duur = max(0.005, l.d("duur", 0.08)); val pauze = l.d("pauze", 0.06)
        var uit = 0f
        for (r in roepen) {
            if (!r.actief) continue
            r.t += 1 / sr
            val cyclus = duur + pauze
            val binnen = r.t - r.tjilp * cyclus
            if (binnen >= cyclus) { r.tjilp += 1; if (r.tjilp >= r.aantal) { r.actief = false; continue } }
            if (binnen < duur) {
                val x = binnen / duur
                val env = sin(PI * x)
                val f = r.f + l.d("bereik", 1000.0) * (x - 0.5)
                r.fase += f / sr; if (r.fase >= 1) r.fase -= 1
                var s = sin(2 * PI * r.fase) + l.d("harm", 0.2) * sin(4 * PI * r.fase)
                val trill = if (l.d("trill", 0.0) > 0) 0.5 + 0.5 * sin(2 * PI * trillFase) else 1.0
                s *= env * trill
                uit += s.toFloat() * r.amp
                if (l.d("ruis", 0.0) > 0) uit += ruisBand.stap(rng.ruis()) * (env * l.d("ruis", 0.0)).toFloat() * r.amp
            }
        }
        return uit * l.g.toFloat() * 0.35f
    }
}

class BelLaag(private val l: LaagSpec, zaad: Int) : GeluidGenerator {
    private class Stem { var f = 0.0; var fase = 0.0; var modFase = 0.0; var env = 0f; var verval = 0f }
    private val rng = Toeval(zaad)
    private val noten: DoubleArray = l.t("noten", "0,2,4,7,9").split(",").mapNotNull { it.trim().toDoubleOrNull() }
        .ifEmpty { listOf(0.0) }.toDoubleArray()
    private val stemmen = Array(8) { Stem() }
    private var volgende = 0
    private var eerste = true
    override fun volgendeSample(sampleRate: Double): Float {
        val sr = sampleRate
        if (eerste || rng.eenheid().toDouble() < l.d("dichtheid", 0.5) / sr) {
            eerste = false
            val toon = noten[rng.index(noten.size)]
            val centen = l.d("var", 5.0) * rng.ruis()
            val s = stemmen[volgende]
            s.f = l.d("basis", 523.25) * 2.0.pow((toon * 100 + centen) / 1200)
            s.fase = 0.0; s.modFase = 0.0
            s.env = 0.5f + 0.5f * rng.eenheid()
            s.verval = exp(-1 / (max(0.05, l.d("decay", 2.0)) * sr)).toFloat()
            volgende = (volgende + 1) % stemmen.size
        }
        val fm = l.d("fm", 3.5); val fmI = l.d("fmI", 1.2); val helder = l.d("helder", 0.5).toFloat()
        var uit = 0f
        for (s in stemmen) {
            if (s.env <= 0.0005f) continue
            s.modFase += s.f * fm / sr; if (s.modFase >= 1) s.modFase -= 1
            val mod = sin(2 * PI * s.modFase) * fmI * (s.env * helder + (1 - helder) * 0.2f)
            s.fase += s.f / sr; if (s.fase >= 1) s.fase -= 1
            uit += sin(2 * PI * s.fase + mod).toFloat() * s.env
            s.env *= s.verval
        }
        return uit * l.g.toFloat() * 0.3f
    }
}

class MelodieLaag(private val l: LaagSpec, zaad: Int) : GeluidGenerator {
    private class Noot(val f: Double, val tellen: Double)
    private val rng = Toeval(zaad)
    private val klank = l.t("klank", "speeldoos")
    private val noten: List<Noot>
    private var index = 0
    private var tijdInNoot = 0.0; private var nootDuur = 0.0
    private var fase = 0.0; private var fase2 = 0.0
    private var sr = 0.0
    private var huidige = Noot(0.0, 1.0)
    init {
        val oct = l.d("oct", 0.0)
        val lijst = l.t("noten", "C4:1").split(" ").filter { it.isNotBlank() }.map { stuk ->
            val delen = stuk.split(":")
            val tellen = if (delen.size > 1) delen[1].toDoubleOrNull() ?: 1.0 else 1.0
            Noot(frequentie(delen[0]) * 2.0.pow(oct), tellen)
        }.toMutableList()
        lijst.add(Noot(0.0, l.d("pauze", 2.0)))
        noten = lijst
    }

    companion object {
        fun frequentie(naam: String): Double {
            if (naam == "R" || naam.isEmpty()) return 0.0
            val basis = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)
            var halve = basis[naam[0]] ?: 0
            var rest = naam.substring(1)
            if (rest.startsWith("#")) { halve += 1; rest = rest.substring(1) } else if (rest.startsWith("b")) { halve -= 1; rest = rest.substring(1) }
            val octaaf = rest.toIntOrNull() ?: 4
            val midi = (octaaf + 1) * 12 + halve
            return 440 * 2.0.pow((midi - 69) / 12.0)
        }
    }

    override fun volgendeSample(sampleRate: Double): Float {
        if (sr != sampleRate) { sr = sampleRate; nootDuur = 0.0 }
        if (tijdInNoot >= nootDuur) {
            huidige = noten[index % noten.size]; index += 1
            nootDuur = huidige.tellen * 60 / max(20.0, l.d("bpm", 72.0)) * sr
            tijdInNoot = 0.0
            if (huidige.f > 0) { fase = 0.0; fase2 = 0.0 }
        }
        tijdInNoot += 1
        if (huidige.f <= 0) return 0f
        val f = huidige.f
        fase += f / sr; if (fase >= 1) fase -= 1
        fase2 += f * 2.0 / sr; if (fase2 >= 1) fase2 -= 1
        val t = tijdInNoot / sr
        val legato = l.d("legato", 0.6)
        val loslaten = if (tijdInNoot < nootDuur * legato) 1.0 else max(0.0, 1 - (tijdInNoot - nootDuur * legato) / (nootDuur * (1 - legato) + 1))
        val (s, amp) = when (klank) {
            "fluit" -> (sin(2 * PI * fase) + 0.08 * sin(2 * PI * fase2) + 0.02 * rng.ruis()) to min(1.0, t / 0.06) * loslaten
            "strijkers" -> (sin(2 * PI * fase) + 0.5 * sin(2 * PI * fase2) + 0.25 * sin(6 * PI * fase)) to min(1.0, t / 0.25) * loslaten
            "piano" -> (sin(2 * PI * fase) + 0.35 * sin(2 * PI * fase2) + 0.12 * sin(6 * PI * fase)) to min(1.0, t / 0.004) * exp(-t / 0.9)
            "harp" -> (sin(2 * PI * fase) + 0.25 * sin(2 * PI * fase2)) to min(1.0, t / 0.003) * exp(-t / 1.4)
            "marimba" -> (sin(2 * PI * fase) + 0.2 * sin(2 * PI * fase * 4)) to min(1.0, t / 0.002) * exp(-t / 0.35)
            "celesta" -> sin(2 * PI * fase + 0.8 * sin(2 * PI * fase * 3.5) * exp(-t / 0.2)) to min(1.0, t / 0.002) * exp(-t / 1.1)
            else -> (sin(2 * PI * fase + 1.2 * sin(2 * PI * fase * 5.4) * exp(-t / 0.08)) + 0.15 * sin(2 * PI * fase2)) to min(1.0, t / 0.002) * exp(-t / 0.7)
        }
        return (s * amp).toFloat() * l.g.toFloat() * 0.32f
    }
}

/** De 29 geluiden van vóór #8 houden hun eigen generator ({"e":"bestaand","s":{"id":…}}). */
object BestaandeGeluiden {
    fun maak(id: String): GeluidGenerator? = when (id) {
        "wit" -> RuisGenerator(RuisKleur.WIT)
        "roze" -> RuisGenerator(RuisKleur.ROZE)
        "bruin" -> RuisGenerator(RuisKleur.BRUIN)
        "grijs" -> RuisGenerator(RuisKleur.GRIJS)
        "blauw" -> RuisGenerator(RuisKleur.BLAUW)
        "regen" -> RegenGenerator()
        "golven" -> GolvenGenerator()
        "wind" -> WindGenerator()
        "vuur" -> VuurGenerator()
        "beek" -> BeekGenerator()
        "onweer" -> OnweerGenerator()
        "hartslag" -> HartslagGenerator()
        "baarmoeder" -> BaarmoederGenerator()
        "ademhaling" -> AdemhalingGenerator()
        "sussen" -> SussenGenerator()
        "fohn" -> FohnGenerator()
        "stofzuiger" -> StofzuigerGenerator()
        "klankschaal" -> KlankschaalGenerator()
        "ventilator" -> VentilatorGenerator()
        "trein" -> TreinGenerator()
        "klok" -> KlokGenerator()
        "vliegtuigcabine" -> VliegtuigcabineGenerator()
        "autorijden" -> AutorijdenGenerator()
        "speeldoos" -> SpeeldoosGenerator()
        "bachprelude" -> BachPreludeGenerator()
        "bachair" -> BachAirGenerator()
        "canon" -> CanonGenerator()
        "gymnopedie" -> GymnopedieGenerator()
        "clairdelune" -> ClairDeLuneGenerator()
        else -> null
    }
}

/** Speelt alle lagen van een recept tegelijk, op gelijke luidheid (`norm`). */
class ReceptGenerator(specs: List<LaagSpec>, norm: Double, zaad: Int) : GeluidGenerator {
    private val lagen: List<GeluidGenerator>
    private val norm = norm.toFloat()
    private val begrens = !(specs.size == 1 && specs[0].e == "bestaand")
    init {
        val gemaakt = ArrayList<GeluidGenerator>()
        specs.forEachIndexed { i, spec ->
            if (spec.e == "bestaand") {
                BestaandeGeluiden.maak(spec.t("id", ""))?.let { bron ->
                    val g = spec.g.toFloat()
                    gemaakt.add(object : GeluidGenerator {
                        override fun volgendeSample(sampleRate: Double) = bron.volgendeSample(sampleRate) * g
                    })
                }
            } else {
                gemaakt.add(SynthFabriek.maak(spec, zaad + i * 7919))
            }
        }
        lagen = gemaakt
    }
    override fun volgendeSample(sampleRate: Double): Float {
        var som = 0f
        for (laag in lagen) som += laag.volgendeSample(sampleRate)
        val x = som * norm
        if (!begrens) return x
        val a = abs(x)
        if (a <= 0.7f) return x
        val y = 0.7f + 0.3f * tanh((a - 0.7f) / 0.3f)
        return if (x < 0) -y else y
    }
}
