package info.cafferata.duski.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import info.cafferata.duski.audio.GeluidsMixer
import info.cafferata.duski.audio.SlaapTimer
import androidx.compose.ui.res.stringResource
import info.cafferata.duski.R

/** Kaart op het mixer-scherm (direct onder "Voor jou") waarmee je een sleeptimer instelt. */
@Composable
fun SlaapTimerKaart(
    timer: SlaapTimer,
    mixer: GeluidsMixer,
    actieveOptieId: String?,
    toontScreensaverKnop: Boolean,
    onScreensaver: () -> Unit,
) {
    val opties = listOf(15, 30, 45, 60, 90)
    val resterend = timer.resterendeSeconden.value
    val altijdAan = timer.isAltijdAan.value

    Column {
        // De screensaver-knop staat in de titelregel, zodat de rij eronder ook op
        // smalle telefoons ruimte heeft voor 5 tijden + "Altijd aan" (duski#7).
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.sleeptimer), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (toontScreensaverKnop) {
                ScreensaverKnop(onScreensaver)
            }
        }
        Spacer12()

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (resterend != null || altijdAan) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (resterend != null) tijdText(resterend) else "∞  " + stringResource(R.string.altijd_aan),
                        fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    )
                    Button(
                        onClick = { timer.stop() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935)),
                    ) {
                        Text(stringResource(R.string.stop))
                    }
                }
            } else {
                opties.forEach { minuten ->
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .rondeKnop()
                            .background(Color(0xFF3A3A4A), CircleShape)
                            .clickable {
                                actieveOptieId?.let { timer.start(minuten, mixer, it) }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("$minuten", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.minuten_kort), fontSize = 10.sp)
                    }
                }

                val altijdAanLabel = stringResource(R.string.altijd_aan)
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .rondeKnop()
                        .background(Color(0xFFE53935), CircleShape)
                        .clickable { if (actieveOptieId != null) timer.startAltijdAan() }
                        .semantics { contentDescription = altijdAanLabel },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("∞", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}

/** Ronde knop die meekrimpt (44–60 dp) zodat 6 knoppen ook op smalle telefoons passen. */
private fun Modifier.rondeKnop(): Modifier = this.widthIn(min = 44.dp, max = 60.dp).aspectRatio(1f)

@Composable
private fun ScreensaverKnop(onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .size(44.dp)
            .background(Color(0xFF6366F1).copy(alpha = 0.18f), CircleShape)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("🌙", fontSize = 20.sp)
    }
}

@Composable
private fun Spacer12() {
    androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 6.dp))
}

private fun tijdText(seconden: Int): String {
    val m = seconden / 60
    val s = seconden % 60
    return "%02d:%02d".format(m, s)
}
