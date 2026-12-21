package com.sugarsnap.widget.ui

import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sugarsnap.widget.data.GlucoseFormatter
import com.sugarsnap.widget.data.GlucoseSettings
import com.sugarsnap.widget.data.NightscoutApi
import com.sugarsnap.widget.data.NightscoutClient
import com.sugarsnap.widget.data.SettingsStore
import com.sugarsnap.widget.ui.theme.SugarSnapTheme
import com.sugarsnap.widget.worker.GlucoseFetchWorker
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var isBatteryUnrestricted by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED)
        }

        isBatteryUnrestricted = checkBatteryUnrestricted()

        setContent {
            SugarSnapTheme {
                SettingsScreen(
                    context = this,
                    isWidgetConfigure = appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID,
                    isBatteryUnrestricted = isBatteryUnrestricted,
                    onOpenBatterySettings = { openBatteryOptimizationSettings() },
                    onSaved = {
                        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                            val resultIntent = Intent().putExtra(
                                AppWidgetManager.EXTRA_APPWIDGET_ID,
                                appWidgetId
                            )
                            setResult(RESULT_OK, resultIntent)
                            finish()
                        }
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isBatteryUnrestricted = checkBatteryUnrestricted()
    }

    private fun checkBatteryUnrestricted(): Boolean {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        return powerManager.isIgnoringBatteryOptimizations(packageName)
    }

    private fun openBatteryOptimizationSettings() {
        val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        try {
            startActivity(batteryIntent)
        } catch (_: ActivityNotFoundException) {
            val appDetailsIntent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)
            )
            runCatching { startActivity(appDetailsIntent) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(
    context: Context,
    isWidgetConfigure: Boolean,
    isBatteryUnrestricted: Boolean,
    onOpenBatterySettings: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val saved by SettingsStore.flow(context).collectAsState(initial = null)

    var initialized by rememberSaveable { mutableStateOf(false) }
    var url by rememberSaveable { mutableStateOf("") }
    var accessToken by rememberSaveable { mutableStateOf("") }
    var secret by rememberSaveable { mutableStateOf("") }
    var low by rememberSaveable { mutableStateOf(GlucoseSettings.DEFAULT_LOW.toString()) }
    var high by rememberSaveable { mutableStateOf(GlucoseSettings.DEFAULT_HIGH.toString()) }
    var urgentHigh by rememberSaveable { mutableStateOf(GlucoseSettings.DEFAULT_URGENT_HIGH.toString()) }
    var statusText by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }

    LaunchedEffect(saved) {
        val loaded = saved
        if (loaded != null && !initialized) {
            url = loaded.nightscoutUrl
            accessToken = loaded.accessToken
            secret = loaded.apiSecret
            low = loaded.lowThreshold.toString()
            high = loaded.highThreshold.toString()
            urgentHigh = loaded.urgentHighThreshold.toString()
            initialized = true
        }
    }

    fun buildCandidateSettings(): Result<GlucoseSettings> {
        val lowVal = low.trim().toIntOrNull()
            ?: return Result.failure(IllegalArgumentException("Enter a valid number for Low threshold."))
        val highVal = high.trim().toIntOrNull()
            ?: return Result.failure(IllegalArgumentException("Enter a valid number for High threshold."))
        val urgentVal = urgentHigh.trim().toIntOrNull()
            ?: return Result.failure(IllegalArgumentException("Enter a valid number for Urgent threshold."))

        return Result.success(
            GlucoseSettings(
                nightscoutUrl = NightscoutApi.normalizeBaseUrl(url),
                apiSecret = secret.trim(),
                accessToken = accessToken.trim(),
                lowThreshold = lowVal,
                highThreshold = highVal,
                urgentHighThreshold = urgentVal
            )
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SugarSnap Widget Settings") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Nightscout Connection",
                style = MaterialTheme.typography.titleMedium
            )

            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Nightscout URL") },
                placeholder = { Text("https://your-site.example.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    autoCorrectEnabled = false
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = accessToken,
                onValueChange = { accessToken = it },
                label = { Text("Access Token (optional, recommended)") },
                supportingText = { Text("Read-only Nightscout token sent as ?token=...") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = secret,
                onValueChange = { secret = it },
                label = { Text("API Secret (optional)") },
                supportingText = {
                    Text("Plaintext is hashed to SHA-1 before saving, or paste a 40-char SHA-1 hash.")
                },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Target Thresholds (mg/dL)",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = low,
                    onValueChange = { low = it },
                    label = { Text("Low") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = high,
                    onValueChange = { high = it },
                    label = { Text("High") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = urgentHigh,
                    onValueChange = { urgentHigh = it },
                    label = { Text("Urgent") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    enabled = initialized && !isBusy,
                    onClick = {
                        val urlError = NightscoutApi.validateBaseUrl(url, allowBlank = false)
                        if (urlError != null) {
                            isError = true
                            statusText = urlError
                            return@OutlinedButton
                        }
                        val candidate = GlucoseSettings(
                            nightscoutUrl = NightscoutApi.normalizeBaseUrl(url),
                            apiSecret = secret.trim(),
                            accessToken = accessToken.trim()
                        )
                        scope.launch {
                            isBusy = true
                            isError = false
                            statusText = "Testing connection..."
                            val result = NightscoutClient.fetchLatest(candidate)
                            result.onSuccess { reading ->
                                val arrow = GlucoseFormatter.directionToArrow(reading.direction)
                                val age = GlucoseFormatter.formatAge(reading.timestampMillis)
                                isError = false
                                statusText = "Connected: ${reading.sgv} $arrow ($age)"
                            }.onFailure { err ->
                                isError = true
                                val safeMsg = NightscoutApi.sanitizeErrorMessage(
                                    err.message ?: err.javaClass.simpleName
                                )
                                statusText = "Connection failed: $safeMsg"
                            }
                            isBusy = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Test")
                }

                Button(
                    enabled = initialized && !isBusy,
                    onClick = {
                        val urlError = NightscoutApi.validateBaseUrl(url, allowBlank = true)
                        if (urlError != null) {
                            isError = true
                            statusText = urlError
                            return@Button
                        }
                        val candidate = buildCandidateSettings().getOrElse { err ->
                            isError = true
                            statusText = err.message ?: "Invalid threshold values."
                            return@Button
                        }
                        val validationError = candidate.validateThresholds()
                        if (validationError != null) {
                            isError = true
                            statusText = validationError
                            return@Button
                        }
                        scope.launch {
                            isBusy = true
                            SettingsStore.save(context, candidate)
                            GlucoseFetchWorker.runNow(context)
                            isError = false
                            statusText = "Saved and refreshing widget..."
                            isBusy = false
                            onSaved()
                        }
                    },
                    modifier = Modifier.weight(2f)
                ) {
                    Text(if (isWidgetConfigure) "Save & Add Widget" else "Save & Refresh")
                }
            }

            if (statusText.isNotEmpty()) {
                Text(
                    text = statusText,
                    color = if (isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            BatteryOptimizationCard(
                isUnrestricted = isBatteryUnrestricted,
                onOpenSettings = onOpenBatterySettings
            )
        }
    }
}

@Composable
private fun BatteryOptimizationCard(
    isUnrestricted: Boolean,
    onOpenSettings: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isUnrestricted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isUnrestricted) {
                    "Battery Optimization: Unrestricted"
                } else {
                    "Battery Optimization Recommended"
                },
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = if (isUnrestricted) {
                    "Background 5-minute polling is permitted to run reliably."
                } else {
                    "Set SugarSnap Widget to Unrestricted in Android battery settings so Doze mode does not stall 5-minute glucose updates."
                },
                style = MaterialTheme.typography.bodySmall
            )
            if (!isUnrestricted) {
                OutlinedButton(onClick = onOpenSettings) {
                    Text("Open Battery Settings")
                }
            }
        }
    }
}
