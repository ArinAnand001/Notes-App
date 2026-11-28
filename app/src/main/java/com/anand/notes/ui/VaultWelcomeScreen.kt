package com.anand.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val VaultBackground = Color(0xFF120C19)
private val VaultPanel = Color(0xFF21172B)
private val VaultPurple = Color(0xFF312249)
private val VaultGold = Color(0xFF312249)

@Composable
fun WelcomeLoadingScreen() {
    Box(Modifier.fillMaxSize().background(VaultBackground), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = VaultGold)
    }
}

@Composable
fun VaultWelcomeScreen(
    onGoogleSignIn: () -> Unit,
    onContinueAsGuest: () -> Unit
) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF312249), VaultBackground, Color(0xFF120C19)))
        ).padding(horizontal = 28.dp, vertical = 30.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().align(Alignment.Center).padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = VaultPurple.copy(alpha = 0.55f),
                modifier = Modifier.size(92.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Lock, contentDescription = null,
                        tint = VaultGold, modifier = Modifier.size(38.dp))
                }
            }
            Spacer(Modifier.height(22.dp))
            Text("MY NOTES", color = VaultGold, fontSize = 23.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
            Spacer(Modifier.height(10.dp))
            Text("Your private space for thoughts and ideas",
                color = Color.White.copy(alpha = 0.76f), fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(34.dp))
            Surface(
                color = VaultPanel.copy(alpha = 0.92f),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PRIVATE BY DESIGN", color = VaultGold, fontSize = 10.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp)
                    Spacer(Modifier.height(10.dp))
                    Text("Your notes. Your space.", color = Color.White,
                        fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text("Sign in to connect Google Drive backup, or continue as a guest and keep notes on this device.",
                        color = Color.White.copy(alpha = 0.76f), fontSize = 13.sp, lineHeight = 19.sp,
                        textAlign = TextAlign.Center)
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = onGoogleSignIn,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF312249),
                            contentColor = Color.White
                        )
                    ) {
                        Text("Continue with Google", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onContinueAsGuest,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = Color.White
                        )
                    ) {
                        Text("Continue as guest", fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Text("Encrypted account session  •  Local notes stay on this device",
            color = Color.White.copy(alpha = 0.76f), fontSize = 10.sp,
            modifier = Modifier.align(Alignment.BottomCenter), textAlign = TextAlign.Center)
    }
}
