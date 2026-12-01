package com.hydrobox.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.hydrobox.app.api.DemoDomainApi
import com.hydrobox.app.auth.data.UserEntity
import com.hydrobox.app.ui.navigation.AccountScreen
import com.hydrobox.app.ui.navigation.MainScaffold

class DemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HydroBoxContent {
                val api = remember { DemoDomainApi() }
                var profile by remember {
                    mutableStateOf(UserEntity(
                        name = "Perfil",
                        lastName = "de demostración",
                        email = "demo@example.test",
                        roleKey = "administrator",
                        phonePrefix = "+52"
                    ))
                }

                MainScaffold(api = api, user = profile, scopes = demoScopes) {
                    AccountScreen(profile) { updated, onSaved ->
                        profile = updated
                        onSaved()
                    }
                }
            }
        }
    }
}

private val demoScopes = setOf(
    "cycle:write", "command:read", "command:write", "dosing:read", "dosing:write",
    "automation:read", "automation:write", "alert:read", "alert:acknowledge", "camera:read"
)
