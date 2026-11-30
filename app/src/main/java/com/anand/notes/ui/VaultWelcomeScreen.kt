package com.anand.notes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anand.notes.R
import com.anand.notes.ui.theme.MidnightPlumTheme
import com.anand.notes.ui.theme.plum
import com.anand.notes.ui.theme.plumHero
import com.anand.notes.ui.theme.plumPalette

/** Shown while the saved Google session is being restored. */
@Composable
fun WelcomeLoadingScreen(darkTheme: Boolean = true) {
    MidnightPlumTheme(darkTheme) {
        val plum = MaterialTheme.plum
        Box(
            Modifier.fillMaxSize().plumHero(plumPalette(darkTheme)),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = plum.accent, trackColor = plum.line)
        }
    }
}

/** First-run screen (Midnight Plum "Sign in" layout): logo, headline, three facts, two actions. */
@Composable
fun VaultWelcomeScreen(
    darkTheme: Boolean = true,
    onGoogleSignIn: () -> Unit,
    onContinueAsGuest: () -> Unit
) {
    MidnightPlumTheme(darkTheme) {
        val plum = MaterialTheme.plum
        Column(
            Modifier.fillMaxSize().plumHero(plumPalette(darkTheme)).systemBarsPadding()
                .padding(horizontal = 28.dp, vertical = 28.dp)
        ) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painterResource(R.drawable.ic_plum_logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(72.dp)
                        .shadow(24.dp, RoundedCornerShape(19.dp), ambientColor = plum.glow, spotColor = plum.glow)
                )
                Spacer(Modifier.height(30.dp))
                Text(
                    buildAnnotatedString {
                        append("Every thought,\n")
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = plum.accent)) {
                            append("beautifully")
                        }
                        append(" kept.")
                    },
                    style = MaterialTheme.typography.displaySmall,
                    color = plum.ink
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "Your private space for thoughts and ideas.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = plum.ink2
                )
                Spacer(Modifier.height(30.dp))
                WelcomeFact(Icons.Default.PhoneAndroid, "Notes are saved on this device first")
                Spacer(Modifier.height(14.dp))
                WelcomeFact(Icons.Default.Cloud, "Optional backup to your private Google Drive folder")
                Spacer(Modifier.height(14.dp))
                WelcomeFact(Icons.Default.Lock, "Optional 4-digit PIN lock")
            }
            Spacer(Modifier.height(20.dp))
            // .gbtn - the high-contrast primary action: ink fill, page-coloured label.
            Button(
                onClick = onGoogleSignIn,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = plum.ink, contentColor = plum.bg)
            ) {
                Text("Continue with Google", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(14.dp))
            // .btn.ghost.guestbtn
            OutlinedButton(
                onClick = onContinueAsGuest,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, plum.line2),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = plum.ink2)
            ) {
                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Continue as guest", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "As a guest, notes stay on this phone only.",
                modifier = Modifier.fillMaxWidth(),
                color = plum.ink3,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun WelcomeFact(icon: ImageVector, text: String) {
    val plum = MaterialTheme.plum
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = plum.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, color = plum.ink2, fontSize = 14.sp)
    }
}
