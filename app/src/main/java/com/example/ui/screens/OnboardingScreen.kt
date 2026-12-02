package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.StatusStale
import com.example.ui.theme.StatusValid
import com.example.ui.theme.TextSecondary

@Composable
fun OnboardingScreen(
    projectName: String,
    onContinueToAdapterSetup: () -> Unit,
    onStartDemoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    var safetyAccepted by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = projectName,
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Peugeot 206 & Standard OBD-II Diagnostics",
            style = MaterialTheme.typography.titleMedium,
            color = TextSecondary
        )

        Image(
            painter = painterResource(id = R.drawable.img_peugeot_diagnostic_hero),
            contentDescription = "Peugeot 206 diagnostic wireframe illustration",
            modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .clip(RoundedCornerShape(16.dp)),
            contentScale = ContentScale.Crop
        )

        SafetyNoticeItem(
            icon = Icons.Default.Shield,
            title = stringResource(R.string.safety_disclaimer_title),
            body = stringResource(R.string.safety_disclaimer_body)
        )
        SafetyNoticeItem(
            icon = Icons.Default.Lock,
            title = "Read-Only by Default & Zero Fabricated Data",
            body = "The app discovers which PIDs and services your vehicle ECU reports as supported. Generic OBD-II is strictly separated from unverified Peugeot/AL4 parameters. No ECU coding, adaptation resets, or write commands are performed."
        )
        SafetyNoticeItem(
            icon = Icons.Default.DirectionsCar,
            title = "Local Privacy & Permissions",
            body = "Session logs, VINs, and notes remain stored locally on your device. Permissions are requested only for the connection type you select (Bluetooth, Wi-Fi, or USB OTG)."
        )

        Surface(
            color = CockpitSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, if (safetyAccepted) StatusValid else StatusStale)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = safetyAccepted,
                    onCheckedChange = { safetyAccepted = it },
                    modifier = Modifier.testTag("onboarding_safety_checkbox")
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "I understand this is an informational tool and will not operate the phone while driving.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Button(
            onClick = onContinueToAdapterSetup,
            enabled = safetyAccepted,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("onboarding_connect_adapter_button")
        ) {
            Icon(Icons.Default.BluetoothSearching, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Connect Real OBD-II Adapter")
        }

        OutlinedButton(
            onClick = onStartDemoMode,
            enabled = safetyAccepted,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("onboarding_demo_mode_button")
        ) {
            Icon(Icons.Default.Science, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Explore with Simulated Demo ECU")
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SafetyNoticeItem(
    icon: ImageVector,
    title: String,
    body: String
) {
    Surface(
        color = CockpitSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CockpitBorder)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(text = body, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
    }
}
