package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.firebase.authStateFlow
import com.example.core.firebase.signOutUser
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAppStrings
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CrownGamingApp
import com.example.ui.theme.CrownGamingTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            CrownGamingTheme {
                AppRoot()
            }
        }
    }
}

@Composable
private fun AppRoot() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var preAuthLanguage by remember { mutableStateOf(AppLanguage.ARABIC) }

    val user = currentUser
    if (user == null) {
        val strings = if (preAuthLanguage == AppLanguage.FRENCH) FrenchStrings else ArabicStrings
        CompositionLocalProvider(
            LocalAppStrings provides strings,
            LocalLayoutDirection provides preAuthLanguage.layoutDirection
        ) {
            AuthScreen(
                language = preAuthLanguage,
                onToggleLanguage = {
                    preAuthLanguage = if (preAuthLanguage == AppLanguage.ARABIC) {
                        AppLanguage.FRENCH
                    } else {
                        AppLanguage.ARABIC
                    }
                },
                onAuthSuccess = { /* AuthStateListener drives navigation reactively */ }
            )
        }
    } else {
        key(user.uid) {
            CrownGamingApp(
                currentUserId = user.uid,
                userEmail = user.email,
                onSignOut = {
                    signOutUser(credentialManager = credentialManager, scope = scope)
                }
            )
        }
    }
}
