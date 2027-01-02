package com.simgamelabs.pocketnode

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

private val Blue = Color(0xFF1769D2)
private val Green = Color(0xFF08764C)
private val Ink = Color(0xFF17243A)
private val Muted = Color(0xFF66758B)
private val Page = Color(0xFFF5F7FB)

class MainActivity : ComponentActivity() {
    private var selectedFolder by mutableStateOf<Uri?>(null)
    private var running by mutableStateOf(false)
    private var configured by mutableStateOf(false)
    private var pairedUrl by mutableStateOf("")

    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                Toast.makeText(this, "Storage permission could not be retained. Select the folder again.", Toast.LENGTH_LONG).show()
                return@registerForActivityResult
            }
            selectedFolder = uri
            getSharedPreferences("pocketnode_host", MODE_PRIVATE).edit().putString("tree_uri", uri.toString()).apply()
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        startHostingService()
    }

    private fun startHostingService() {
        try {
            ContextCompat.startForegroundService(this, Intent(this, PocketNodeService::class.java))
            running = true
        } catch (e: Exception) {
            running = false
            Toast.makeText(this, "Could not start hosting: " + (e.message ?: "unknown error"), Toast.LENGTH_LONG).show()
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "No browser app found to open $url", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("pocketnode_host", MODE_PRIVATE)
        selectedFolder = prefs.getString("tree_uri", null)?.let(Uri::parse)
        running = prefs.getBoolean("running", false)
        pairedUrl = SecretStore(this).load()?.publicUrl.orEmpty()
        configured = NodeCredentials(this).isConfigured()
        setContent {
            PocketNodeScreen(
                selectedFolder = selectedFolder,
                running = running,
                configured = configured,
                ip = findLanIp(),
                publicOrigin = pairedUrl,
                onChooseFolder = { folderPicker.launch(selectedFolder) },
                onPair = { code ->
                    try {
                        SecretStore(this).save(code)
                        pairedUrl = SecretStore(this).load()?.publicUrl.orEmpty()
                        Toast.makeText(this, "Paired. Start hosting to go online.", Toast.LENGTH_LONG).show()
                        true
                    } catch (e: Exception) {
                        Toast.makeText(this, e.message ?: "Could not pair.", Toast.LENGTH_LONG).show()
                        false
                    }
                },
                onUnpair = {
                    SecretStore(this).clear()
                    pairedUrl = ""
                },
                onBatterySettings = {
                    runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                        .onFailure { Toast.makeText(this, "Open Settings > Battery and allow PocketNode.", Toast.LENGTH_LONG).show() }
                },
                onSaveCredentials = { user, pass ->
                    try {
                        NodeCredentials(this).configure(user, pass.toCharArray())
                        configured = true
                        Toast.makeText(this, "Credentials saved securely on this phone.", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        Toast.makeText(this, e.message ?: "Could not save credentials.", Toast.LENGTH_LONG).show()
                    }
                },
                onOpenUrl = ::openUrl,
                onToggleServer = {
                    if (running) {
                        startService(Intent(this, PocketNodeService::class.java).setAction(PocketNodeService.ACTION_STOP))
                        running = false
                    } else if (selectedFolder == null || !configured) {
                        Toast.makeText(this, "Select a folder and save login credentials first.", Toast.LENGTH_LONG).show()
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        startHostingService()
                    }
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        val prefs = getSharedPreferences("pocketnode_host", MODE_PRIVATE)
        running = prefs.getBoolean("running", false)
        pairedUrl = SecretStore(this).load()?.publicUrl.orEmpty()
        configured = NodeCredentials(this).isConfigured()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PocketNodeScreen(
    selectedFolder: Uri?,
    running: Boolean,
    configured: Boolean,
    ip: String?,
    publicOrigin: String,
    onChooseFolder: () -> Unit,
    onPair: (String) -> Boolean,
    onUnpair: () -> Unit,
    onBatterySettings: () -> Unit,
    onSaveCredentials: (String, String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onToggleServer: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var showCredentials by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pairingInput by remember { mutableStateOf("") }
    var tunnel by remember { mutableStateOf(NodeStats.tunnel) }
    LaunchedEffect(Unit) {
        while (true) {
            tunnel = NodeStats.tunnel
            delay(1000)
        }
    }
    val folderLabel = selectedFolder?.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "No folder selected"
    val localUrl = if (ip != null) "http://$ip:${PocketNodeService.PORT}" else null
    val activeUrl = publicOrigin.ifBlank { localUrl }
    val readyToHost = selectedFolder != null && configured

    MaterialTheme(colorScheme = lightColorScheme(primary = Blue, onPrimary = Color.White, background = Page, surface = Color.White, onSurface = Ink)) {
        Scaffold(containerColor = Page, topBar = {
            TopAppBar(title = {
                Column {
                    Text("PocketNode", fontWeight = FontWeight.Bold, fontSize = 21.sp, color = Ink)
                    Text("Your phone. Your private cloud.", color = Muted, fontSize = 11.sp)
                }
            })
        }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(50.dp).background(Color(0xFFEAF3FF), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Cloud, null, tint = Blue, modifier = Modifier.size(30.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(if (publicOrigin.isBlank()) "Local file cloud" else "Global HTTPS cloud", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                Text(
                                    if (publicOrigin.isBlank()) "Access your selected folder on Wi-Fi"
                                    else "Paired with $publicOrigin",
                                    color = Muted,
                                    fontSize = 12.sp
                                )
                            }
                            Surface(color = if (running) Color(0xFFE1F7ED) else Color(0xFFF0F2F6), shape = RoundedCornerShape(30.dp)) {
                                Text(
                                    if (running) "LIVE" else "OFF",
                                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    color = if (running) Green else Muted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Button(onClick = onToggleServer, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp)) {
                            Icon(Icons.Default.PowerSettingsNew, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (running) "Stop hosting" else "Start hosting")
                        }
                        if (running && activeUrl != null) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { clipboard.setText(AnnotatedString(activeUrl)) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy link")
                                }
                                OutlinedButton(
                                    onClick = { onOpenUrl(activeUrl) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.OpenInBrowser, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open web")
                                }
                            }
                        }
                        Text(
                            when {
                                running -> "Hosting is active. Use Stop hosting here or in the notification when finished."
                                readyToHost -> "Ready to start. Tap Start hosting to open your website workspace."
                                else -> "Complete the 2 setup items below before starting."
                            },
                            color = Muted,
                            fontSize = 12.sp
                        )
                    }
                }

                Card(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("SETUP", color = Blue, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.2.sp)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(if (selectedFolder != null) Icons.Default.CheckCircle else Icons.Default.FolderOpen, null, tint = if (selectedFolder != null) Green else Blue)
                            Column(Modifier.weight(1f)) {
                                Text("1. Selected folder", fontWeight = FontWeight.SemiBold)
                                Text(folderLabel, color = Muted, fontSize = 12.sp)
                            }
                            TextButton(onClick = onChooseFolder, enabled = !running) { Text(if (selectedFolder == null) "Choose" else "Change") }
                        }
                        HorizontalDivider(color = Color(0xFFE9EDF4))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(if (configured) Icons.Default.CheckCircle else Icons.Default.Security, null, tint = if (configured) Green else Blue)
                            Column(Modifier.weight(1f)) {
                                Text("2. Website login", fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (configured) "Salted PBKDF2 password verifier saved" else "Use a unique 12+ character password",
                                    color = Muted,
                                    fontSize = 12.sp
                                )
                            }
                            TextButton(onClick = { showCredentials = true }, enabled = !running) { Text(if (configured) "Change" else "Set up") }
                        }
                    }
                }

                Card(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("GLOBAL ACCESS · YOUR VPS", color = Blue, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.2.sp)
                        if (publicOrigin.isBlank()) {
                            OutlinedTextField(
                                value = pairingInput,
                                onValueChange = { pairingInput = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Pairing code from your VPS") },
                                supportingText = { Text("Run the installer on your VPS and paste the pocketnode:// code it prints.", color = Muted, fontSize = 11.sp) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                enabled = !running
                            )
                            Button(
                                onClick = { if (onPair(pairingInput)) pairingInput = "" },
                                enabled = !running && pairingInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Pair with VPS") }
                        } else {
                            InfoRow(Icons.Default.Router, "Global address", publicOrigin)
                            InfoRow(
                                Icons.Default.Cloud, "VPS connection",
                                when (tunnel.state) {
                                    TunnelState.ONLINE -> "Connected"
                                    TunnelState.CONNECTING -> "Connecting…"
                                    TunnelState.RETRYING -> "Retrying (${tunnel.reconnects}). ${tunnel.lastError.orEmpty()}"
                                    TunnelState.OFF -> "Off until you start hosting"
                                }
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onBatterySettings, modifier = Modifier.weight(1f)) { Text("Battery settings") }
                                OutlinedButton(onClick = onUnpair, enabled = !running) { Text("Unpair") }
                            }
                            Text("To stay online with the screen off, set PocketNode to Unrestricted in battery settings.", color = Color(0xFF8A5B00), fontSize = 12.sp)
                        }
                        InfoRow(Icons.Default.Storage, "Local Wi-Fi address", localUrl ?: "Not connected to Wi-Fi")
                        Text("Do not port-forward 8080; internet access goes only through your VPS.", color = Muted, fontSize = 12.sp)
                    }
                }
                Text("PocketNode 0.5.0 · SimGamelabs", color = Muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
        if (showCredentials) {
            AlertDialog(
                onDismissRequest = { showCredentials = false },
                title = { Text("Configure website login") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username (3–32 characters)") }, singleLine = true)
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password (12+ characters)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation()
                        )
                        Text("Only a salted password verifier is stored. Never reuse another account's password.", color = Muted, fontSize = 11.sp)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        onSaveCredentials(username.trim(), password)
                        password = ""
                        showCredentials = false
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { showCredentials = false }) { Text("Cancel") } }
            )
        }
    }
}

@Composable
private fun InfoRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, tint = Blue, modifier = Modifier.size(19.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = Muted, fontSize = 11.sp)
            Text(value, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

private fun findLanIp(): String? {
    return try {
        val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
        while (interfaces.hasMoreElements()) {
            val addresses = interfaces.nextElement().inetAddresses
            while (addresses.hasMoreElements()) {
                val address = addresses.nextElement()
                if (!address.isLoopbackAddress && address is java.net.Inet4Address &&
                    (address.isSiteLocalAddress || address.hostAddress?.startsWith("100.64.") == true)) {
                    return address.hostAddress
                }
            }
        }
        null
    } catch (_: Exception) {
        null
    }
}
