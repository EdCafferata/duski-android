package info.cafferata.duski.model

import android.content.Context
import info.cafferata.duski.audio.LaagSpec
import org.json.JSONObject

/**
 * Eén losse, mixbare geluidslaag uit geluiden.json (#8). Gratis zijn witte ruis,
 * regen, hartslag en klankschaal (plus altijd de "Voor jou"-mix) — gelijk aan iOS.
 */
data class GeluidOptie(
    val id: String,
    val titel: String,
    val emoji: String,
    val isPremium: Boolean,
    val lagen: List<LaagSpec>,
    val norm: Double,
    /** Alle namen in alle talen, in kleine letters (zoeken op "rain" of "Regen" werkt allebei). */
    val zoekTekst: String,
)

/** Een rij op het hoofdscherm (Ruis, Regen, Water, …). */
data class GeluidRij(val id: String, val titel: String, val emoji: String, val opties: List<GeluidOptie>)

/**
 * Alle geluiden van Duski uit assets/geluiden.json — hetzelfde bestand als de iOS-app
 * (gemaakt door tools/geluiden/maak_geluiden.py in de iOS-repo).
 */
object GeluidBibliotheek {
    var rijen: List<GeluidRij> = emptyList(); private set
    var alleOpties: List<GeluidOptie> = emptyList(); private set
    private var index: Map<String, GeluidOptie> = emptyMap()

    fun init(context: Context) {
        if (rijen.isNotEmpty()) return
        val tekst = context.assets.open("geluiden.json").bufferedReader().use { it.readText() }
        laad(tekst, taalVan(context.resources.configuration.locales[0].language))
    }

    fun taalVan(code: String): String = if (code in setOf("nl", "en", "de", "fr", "es", "it", "ja", "pt")) code else "en"

    fun laad(json: String, taal: String) {
        val root = JSONObject(json)
        val rijenJson = root.getJSONArray("rijen")
        fun naam(o: JSONObject): String = o.optString(taal).ifEmpty { o.optString("en") }
        rijen = (0 until rijenJson.length()).map { i ->
            val r = rijenJson.getJSONObject(i)
            val geluiden = r.getJSONArray("geluiden")
            GeluidRij(r.getString("id"), naam(r.getJSONObject("titel")), r.getString("emoji"), (0 until geluiden.length()).map { j ->
                val g = geluiden.getJSONObject(j)
                val titels = g.getJSONObject("titel")
                val lagen = g.getJSONArray("lagen")
                GeluidOptie(
                    id = g.getString("id"),
                    titel = naam(titels),
                    emoji = g.getString("emoji"),
                    isPremium = g.getBoolean("premium"),
                    lagen = (0 until lagen.length()).map { LaagSpec.van(lagen.getJSONObject(it)) },
                    norm = g.optDouble("norm", 1.0),
                    zoekTekst = titels.keys().asSequence().joinToString(" ") { titels.getString(it) }.lowercase(),
                )
            })
        }
        alleOpties = rijen.flatMap { it.opties }
        index = alleOpties.associateBy { it.id }
    }

    fun optie(id: String): GeluidOptie? = index[id]

    /** Zoekt in de namen (alle talen); namen die met de zoekterm beginnen eerst. */
    fun zoek(tekst: String): List<GeluidOptie> {
        val t = tekst.trim().lowercase()
        if (t.isEmpty()) return emptyList()
        val treffers = alleOpties.filter { t in it.zoekTekst }
        return treffers.sortedBy { if (it.titel.lowercase().startsWith(t)) 0 else 1 }
    }
}

/** Favoriete geluiden (lang indrukken op een tegel), bewaard op het toestel. */
object Favorieten {
    private const val SLEUTEL = "favorieteGeluiden"
    fun laad(context: Context): List<String> =
        context.getSharedPreferences("duski", Context.MODE_PRIVATE).getString(SLEUTEL, "")!!.split(",").filter { it.isNotBlank() }
    fun bewaar(context: Context, ids: List<String>) =
        context.getSharedPreferences("duski", Context.MODE_PRIVATE).edit().putString(SLEUTEL, ids.joinToString(",")).apply()
}
