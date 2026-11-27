package com.anand.notes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val VaultBackground = Color(0xFF120C19)
private val VaultPanel = Color(0xFF21172B)
private val VaultPurple = Color(0xFF312249)
private val VaultText = Color.White
private val VaultMuted = Color.White.copy(alpha = 0.78f)

@Composable
fun WelcomeLoadingScreen() {
    Box(Modifier.fillMaxSize().background(VaultBackground), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = VaultText)
    }
}

@Composable
fun VaultWelcomeScreen(
    onGoogleSignIn: () -> Unit,
    onContinueAsGuest: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().background(VaultBackground)
            .padding(horizontal = 28.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(
            color = VaultPurple,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.size(58.dp),
            border = BorderStroke(1.dp, VaultPurple)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Description, contentDescription = "My Notes",
                    tint = VaultText, modifier = Modifier.size(30.dp))
            }
        }

        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start
        ) {
            Text("Every thought,", color = VaultText, fontSize = 29.sp,
                lineHeight = 35.sp, fontFamily = FontFamily.Serif)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("beautifully", color = VaultText, fontSize = 29.sp,
                    lineHeight = 35.sp, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic)
                Text(" kept.", color = VaultText, fontSize = 29.sp,
                    lineHeight = 35.sp, fontFamily = FontFamily.Serif)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Rich notes, photos and checklists, privately synced to every phone you sign in on.",
                color = VaultMuted, fontSize = 14.sp, lineHeight = 21.sp
            )
            Spacer(Modifier.height(22.dp))
            WelcomeBenefit(Icons.Default.Shield, "Only your account can read your notes")
            Spacer(Modifier.height(12.dp))
            WelcomeBenefit(Icons.Default.Cloud, "Works offline, syncs when you're back")
            Spacer(Modifier.height(12.dp))
            WelcomeBenefit(Icons.Default.Lock, "Optional fingerprint lock")
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onGoogleSignIn,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VaultPurple,
                    contentColor = VaultText
                )
            ) {
                Text("Continue with Google", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Default.ArrowForward, contentDescription = null)
            }
            Surface(
                color = VaultPanel,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, VaultPurple),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(Modifier.fillMaxWidth().height(52.dp).clickable(onClick = onContinueAsGuest), contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = null,
                            tint = VaultText, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Continue as guest", color = VaultText, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Text(
                "Google is asked only for your name, email and photo. As a guest, notes stay on this phone only and are deleted if the app is uninstalled.",
                color = VaultMuted, fontSize = 10.sp, lineHeight = 15.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp)
            )
        }
    }
}

@Composable
private fun WelcomeBenefit(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = VaultText, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = VaultText, fontSize = 13.sp)
    }
}
