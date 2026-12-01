package com.hydrobox.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hydrobox.app.api.DemoDomainApi
import com.hydrobox.app.auth.data.UserEntity
import com.hydrobox.app.ui.navigation.AccountScreen
import com.hydrobox.app.ui.navigation.MainScaffold

class DemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HydroBoxContent {
                var signedIn by rememberSaveable { mutableStateOf(true) }
                if (signedIn) {
                    DemoSession(onLogout = { signedIn = false })
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("HydroBox", style = MaterialTheme.typography.headlineLarge)
                        Button(onClick = { signedIn = true }) { Text("Entrar") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DemoSession(onLogout: () -> Unit) {
    val api = remember { DemoDomainApi() }
    var profile by remember {
        mutableStateOf(UserEntity(
            name = "Usuario",
            lastName = "HydroBox",
            email = "usuario@example.test",
            roleKey = "administrator",
            phonePrefix = "+52"
        ))
    }
    MainScaffold(api = api, user = profile, scopes = demoScopes, isDemo = true, onLogout = onLogout) {
        AccountScreen(profile) { updated, onSaved ->
            profile = updated
            onSaved()
        }
    }
}

private val demoScopes = setOf(
    "cycle:write", "command:read", "command:write", "dosing:read", "dosing:write",
    "automation:read", "automation:write", "alert:read", "alert:acknowledge", "camera:read"
)
