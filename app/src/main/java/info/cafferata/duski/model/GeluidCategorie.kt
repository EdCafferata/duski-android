package info.cafferata.duski.model

import androidx.annotation.StringRes
import info.cafferata.duski.R

/**
 * Groepen voor de screensaver-kiezer. De geluiden zelf staan sinds #8 in
 * assets/geluiden.json (zie GeluidBibliotheek).
 */
enum class GeluidCategorie(@StringRes val titelRes: Int) {
    KLEURRUIS(R.string.categorie_kleurruis),
    NATUUR(R.string.categorie_natuur),
    LICHAAM(R.string.categorie_lichaam),
    OVERIGE(R.string.categorie_overige);
}

enum class RuisKleur { WIT, ROZE, BRUIN, GRIJS, BLAUW }
