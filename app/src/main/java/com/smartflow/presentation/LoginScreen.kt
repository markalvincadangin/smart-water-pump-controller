package com.smartflow.presentation

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import com.smartflow.ui.theme.LocalSpacing

@Composable
fun LoginScreen(onLoginSuccess: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var infoMessage by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    val spacing = LocalSpacing.current
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val auth = FirebaseAuth.getInstance()
    val googleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        val account = try {
            task.getResult(ApiException::class.java)
        } catch (apiEx: ApiException) {
            isLoading = false
            // 12501 = GoogleSignInStatusCodes.SIGN_IN_CANCELLED
            if (apiEx.statusCode != 12501 && apiEx.statusCode != CommonStatusCodes.CANCELED) {
                error = "Google sign-in failed (code ${apiEx.statusCode}). Please try again."
            }
            return@rememberLauncherForActivityResult
        } catch (ex: Exception) {
            isLoading = false
            if (result.resultCode != Activity.RESULT_CANCELED) {
                error = ex.localizedMessage ?: "Google sign-in failed"
            }
            return@rememberLauncherForActivityResult
        }
        isLoading = true
        error = ""
        infoMessage = ""
        coroutineScope.launch {
            try {
                val credential = GoogleAuthProvider.getCredential(account.idToken, null)
                auth.signInWithCredential(credential).await()
                onLoginSuccess()
            } catch (exception: Exception) {
                error = exception.localizedMessage ?: "Google sign-in failed"
                isLoading = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.medium),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val themePref = com.smartflow.ui.theme.LocalThemePreference.current
        val isSystemDark = androidx.compose.foundation.isSystemInDarkTheme()
        val logoRes = when (themePref) {
            com.smartflow.ui.theme.ThemePreference.MONOCHROME_LIGHT -> com.smartflow.R.drawable.logo_stacked_black
            com.smartflow.ui.theme.ThemePreference.MONOCHROME_DARK -> com.smartflow.R.drawable.logo_stacked_white
            com.smartflow.ui.theme.ThemePreference.LIGHT -> com.smartflow.R.drawable.logo_stacked_light
            com.smartflow.ui.theme.ThemePreference.DARK -> com.smartflow.R.drawable.logo_stacked_dark
            com.smartflow.ui.theme.ThemePreference.SYSTEM_DEFAULT -> if (isSystemDark) com.smartflow.R.drawable.logo_stacked_dark else com.smartflow.R.drawable.logo_stacked_light
        }
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(id = logoRes),
            contentDescription = "SmartFlow Logo",
            modifier = Modifier.height(120.dp).fillMaxWidth().padding(horizontal = spacing.extraLarge),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit
        )
        Spacer(modifier = Modifier.height(spacing.extraLarge))
        Text(
            text = "Sign in to claim and control your devices.",
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(modifier = Modifier.height(spacing.large))
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(spacing.small))
        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(spacing.medium))
        if (error.isNotEmpty()) {
            Text(error, color = MaterialTheme.colorScheme.error)
            Spacer(modifier = Modifier.height(spacing.mediumSmall))
        }
        if (infoMessage.isNotEmpty()) {
            Text(infoMessage, color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(spacing.mediumSmall))
        }
        if (isLoading) {
            CircularProgressIndicator()
        } else {
            Button(onClick = {
                val trimmedEmail = email.trim()
                if (trimmedEmail.isBlank() || password.isBlank()) {
                    error = "Please enter both email and password."
                    return@Button
                }
                isLoading = true; error = ""
                coroutineScope.launch {
                    try {
                        auth.signInWithEmailAndPassword(trimmedEmail, password).await()
                        if (!auth.currentUser!!.isEmailVerified) {
                            auth.currentUser!!.sendEmailVerification().await()
                            error = "Verify your email before claiming or controlling a device."
                            isLoading = false
                        } else onLoginSuccess()
                    } catch (exception: Exception) {
                        error = exception.localizedMessage ?: "Sign-in failed"; isLoading = false
                    }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Sign In") }
            Spacer(modifier = Modifier.height(spacing.small))
            OutlinedButton(onClick = {
                val trimmedEmail = email.trim()
                if (trimmedEmail.isBlank() || password.isBlank()) {
                    error = "Please enter both email and password."
                    return@OutlinedButton
                }
                isLoading = true; error = ""; infoMessage = ""
                coroutineScope.launch {
                    try {
                        auth.createUserWithEmailAndPassword(trimmedEmail, password).await()
                        auth.currentUser!!.sendEmailVerification().await()
                        infoMessage = "Account created. Verify your email, then sign in."
                    } catch (exception: Exception) {
                        error = exception.localizedMessage ?: "Account creation failed"
                    } finally { isLoading = false }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Create Account") }
            Spacer(modifier = Modifier.height(spacing.small))
            OutlinedButton(onClick = {
                error = ""
                infoMessage = ""
                val webClientIdRes = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
                if (webClientIdRes == 0) {
                    error = "Google sign-in is not configured for this Firebase project yet. Add a Web client OAuth ID, then download google-services.json again."
                    return@OutlinedButton
                }
                val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestIdToken(context.getString(webClientIdRes))
                    .requestEmail()
                    .build()
                isLoading = true
                googleLauncher.launch(GoogleSignIn.getClient(context, options).signInIntent)
            }, modifier = Modifier.fillMaxWidth()) { Text("Continue with Google") }
        }
    }
}
