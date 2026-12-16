package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.AuthRepository
import com.example.data.FirestoreRepository
import com.example.data.PreferencesRepository
import com.example.data.configureAppCheck
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.WorkstationScreen
import com.example.ui.theme.FieldworkTheme
import com.example.viewmodel.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App Check MUST initialize with launch intent before setContent, ViewModels, or Firebase calls.
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        setContent {
            FieldworkTheme {
                FieldworkRoot()
            }
        }
    }
}

@Composable
private fun FieldworkRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authRepository = remember { AuthRepository() }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            authRepository = authRepository,
            onAuthenticated = { currentUser = Firebase.auth.currentUser },
        )
    } else {
        val uid = user.uid
        key(uid) {
            val viewModel: MainViewModel = viewModel(
                key = uid,
                factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        val appCtx = context.applicationContext
                        return MainViewModel(
                            userId = uid,
                            firestoreRepo = FirestoreRepository(appCtx),
                            prefsRepo = PreferencesRepository(appCtx),
                        ) as T
                    }
                },
            )
            WorkstationScreen(
                viewModel = viewModel,
                userEmail = user.email,
                onSignOut = {
                    scope.launch {
                        authRepository.signOut(context)
                        currentUser = null
                    }
                },
            )
        }
    }
}
