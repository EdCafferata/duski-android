package info.cafferata.duski.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import info.cafferata.duski.R
import info.cafferata.duski.audio.GeluidsMixer
import info.cafferata.duski.audio.SlaapTimer
import info.cafferata.duski.billing.AbonnementManager
import info.cafferata.duski.model.Favorieten
import info.cafferata.duski.model.GeluidBibliotheek
import info.cafferata.duski.model.GeluidOptie
import info.cafferata.duski.model.LeeftijdsGroep
import kotlinx.coroutines.delay

/**
 * Hoofdscherm: kies losse geluidslagen en mix ze — zelfde interactiepatroon
 * als de meeste succesvolle slaap-apps (Noisli, BetterSleep).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MixerScreen(
    leeftijdsGroep: LeeftijdsGroep,
    mixer: GeluidsMixer,
    slaapTimer: SlaapTimer,
    abonnement: AbonnementManager,
    onWijzigGroep: () -> Unit,
    onPremium: () -> Unit,
    onScreensaver: () -> Unit,
) {
    var toontVeiligheidsBanner by remember { mutableStateOf(true) }
    val context = LocalContext.current
    var zoekTekst by remember { mutableStateOf("") }
    val favorieten = remember { mutableStateListOf<String>().apply { addAll(Favorieten.laad(context)) } }
    fun schakelFavoriet(id: String) {
        if (id in favorieten) favorieten.remove(id) else favorieten.add(0, id)
        Favorieten.bewaar(context, favorieten.toList())
    }
    val actieveOptieId = mixer.actieveOptieId.value
    val heeftPremium by abonnement.heeftPremium

    LaunchedEffect(leeftijdsGroep) {
        mixer.stelMaximaalVolumeIn(leeftijdsGroep.maximaalVolume)
    }

    // Stopt een lopend premium-geluid zodra het abonnement niet (meer) actief is.
    LaunchedEffect(heeftPremium, actieveOptieId) {
        if (heeftPremium || actieveOptieId == null) return@LaunchedEffect
        // De "Voor jou"-mix is altijd gratis en staat niet in de lijst, dus die speelt door.
        // Een voorproef van 30 seconden mag ook zonder abonnement spelen.
        val actieve = GeluidBibliotheek.optie(actieveOptieId)
        if (actieve?.isPremium == true && mixer.voorproefId.value != actieveOptieId) mixer.stopAlles()
    }

    // 65+: standaard wat grotere letters (wie zelf al groter heeft ingesteld, houdt dat).
    val dichtheid = LocalDensity.current
    val schaal = if (leeftijdsGroep == LeeftijdsGroep.OUDERE) maxOf(dichtheid.fontScale, 1.2f) else dichtheid.fontScale
    CompositionLocalProvider(LocalDensity provides Density(dichtheid.density, schaal)) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${leeftijdsGroep.emoji} ${stringResource(leeftijdsGroep.titelRes)}", fontSize = 18.sp) },
                navigationIcon = {
                    if (!heeftPremium) {
                        Text(
                            stringResource(R.string.premium),
                            modifier = Modifier
                                .padding(start = 16.dp)
                                .clickable(onClick = onPremium),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                actions = {
                    Text(
                        stringResource(R.string.wijzig),
                        modifier = Modifier
                            .padding(end = 16.dp)
                            .clickable {
                                mixer.stopAlles()
                                onWijzigGroep()
                            },
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            item {
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = zoekTekst,
                    onValueChange = { zoekTekst = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.zoek_geluiden, GeluidBibliotheek.alleOpties.size)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (zoekTekst.isNotEmpty()) IconButton(onClick = { zoekTekst = "" }) { Icon(Icons.Default.Close, contentDescription = null) }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    shape = RoundedCornerShape(14.dp),
                )
            }

            if (zoekTekst.isNotBlank()) {
                item {
                    val treffers = GeluidBibliotheek.zoek(zoekTekst)
                    if (treffers.isEmpty()) {
                        Text(stringResource(R.string.geen_geluiden), modifier = Modifier.fillMaxWidth().padding(top = 32.dp), textAlign = TextAlign.Center)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            treffers.forEach { optie ->
                                GeluidTegel(optie, mixer, optie.isPremium && !heeftPremium, optie.id in favorieten, onPremium) { schakelFavoriet(optie.id) }
                            }
                        }
                    }
                }
                return@LazyColumn
            }

            item {
                if (leeftijdsGroep == LeeftijdsGroep.BABY) {
                    AnimatedVisibility(visible = toontVeiligheidsBanner) {
                        VeiligheidsBanner(onVerlopen = { toontVeiligheidsBanner = false })
                    }
                }
            }

            item { VoorJouKaart(groep = leeftijdsGroep, mixer = mixer) }

            // Direct onder "Voor jou" zodat je niet hoeft te scrollen (duski#7).
            item {
                SlaapTimerKaart(
                    timer = slaapTimer,
                    mixer = mixer,
                    actieveOptieId = actieveOptieId,
                    toontScreensaverKnop = actieveOptieId != null,
                    onScreensaver = onScreensaver,
                )
            }

            val favorieteOpties = favorieten.mapNotNull { GeluidBibliotheek.optie(it) }
            if (favorieteOpties.isNotEmpty()) {
                item(key = "favorieten") {
                    GeluidRijWeergave("⭐️", stringResource(R.string.favorieten), favorieteOpties.size) {
                        items(favorieteOpties, key = { "fav_" + it.id }) { optie ->
                            GeluidTegel(optie, mixer, optie.isPremium && !heeftPremium, true, onPremium) { schakelFavoriet(optie.id) }
                        }
                    }
                }
            }

            items(GeluidBibliotheek.rijen, key = { it.id }) { rij ->
                GeluidRijWeergave(rij.emoji, rij.titel, rij.opties.size) {
                    items(rij.opties, key = { it.id }) { optie ->
                        GeluidTegel(optie, mixer, optie.isPremium && !heeftPremium, optie.id in favorieten, onPremium) { schakelFavoriet(optie.id) }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
    }
}

@Composable
private fun GeluidRijWeergave(emoji: String, titel: String, aantal: Int, inhoud: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$emoji $titel", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            Text("$aantal", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), content = inhoud)
    }
}

/**
 * Eén tegel voor een geluidslaag: aan/uit + volumeslider zodra actief.
 * Premium-geluiden tonen een slotje en openen de paywall in plaats van te spelen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GeluidTegel(
    optie: GeluidOptie,
    mixer: GeluidsMixer,
    vergrendeld: Boolean,
    isFavoriet: Boolean,
    onVergrendeldTikken: () -> Unit,
    onFavoriet: () -> Unit,
) {
    val actief = !vergrendeld && mixer.isActief(optie)
    val voorproef = vergrendeld && mixer.voorproefId.value == optie.id
    val breedte = 104.dp
    var menuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .width(breedte)
            .background(
                if (actief || voorproef) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                else MaterialTheme.colorScheme.surface,
                RoundedCornerShape(14.dp),
            )
            .combinedClickable(
                onClick = { if (vergrendeld) onVergrendeldTikken() else mixer.schakel(optie) },
                onLongClick = { menuOpen = true },
            )
            .alpha(if (vergrendeld && !voorproef) 0.6f else 1f)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Text(optie.emoji, fontSize = 24.sp)
            if (isFavoriet) {
                Icon(
                    Icons.Default.Star,
                    contentDescription = null,
                    modifier = Modifier.size(10.dp).offset(x = (-30).dp, y = (-3).dp),
                    tint = androidx.compose.ui.graphics.Color(0xFFFFC107),
                )
            }
            if (vergrendeld) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(11.dp).offset(x = 9.dp, y = (-3).dp),
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(optie.titel, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 2, textAlign = TextAlign.Center,
            lineHeight = 13.sp, modifier = Modifier.height(28.dp))
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (isFavoriet) R.string.favoriet_verwijderen else R.string.favoriet_toevoegen)) },
                leadingIcon = { Icon(Icons.Default.Star, contentDescription = null) },
                onClick = { menuOpen = false; onFavoriet() },
            )
        }

        if (vergrendeld) {
            VoorproefKnop(optie, mixer, voorproef)
        }

        if (actief) {
            val volume = mixer.volumes[optie.id] ?: 0.7f
            Slider(
                value = volume,
                onValueChange = { mixer.zetVolume(optie, it) },
                modifier = Modifier.width(breedte - 14.dp).padding(top = 6.dp),
                colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/** Knop onder een vergrendeld geluid: 30 seconden gratis luisteren, met aftellen. */
@Composable
private fun VoorproefKnop(optie: GeluidOptie, mixer: GeluidsMixer, speelt: Boolean) {
    var resterend by remember { mutableStateOf(GeluidsMixer.VOORPROEF_MS / 1000) }
    LaunchedEffect(speelt) {
        while (speelt) {
            resterend = ((mixer.voorproefEinde - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0)
            delay(250)
        }
    }
    val omschrijving = stringResource(if (speelt) R.string.voorproef_stoppen else R.string.voorproef_starten)
    Row(
        modifier = Modifier
            .padding(top = 6.dp)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = if (speelt) 0.35f else 0.15f), RoundedCornerShape(50))
            .clickable { mixer.schakelVoorproef(optie) }
            .semantics { contentDescription = omschrijving }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (speelt) Icons.Default.Stop else Icons.Default.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(3.dp))
        Text(
            "${if (speelt) resterend else GeluidsMixer.VOORPROEF_MS / 1000} s",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
