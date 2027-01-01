package com.simgamelabs.pocketnode

import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

private val Blue = Color(0xFF1769D2)
private val Ink = Color(0xFF17243A)
private val Muted = Color(0xFF66758B)
private val Page = Color(0xFFF5F7FB)

class MainActivity : ComponentActivity() {
    private var selectedFolder by mutableStateOf<Uri?>(null)
    private var running by mutableStateOf(false)
    private var configured by mutableStateOf(false)
    private var publicOrigin by mutableStateOf("")

    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (_: SecurityException) {
                Toast.makeText(this, "Storage permission could not be retained. Select the folder again.", Toast.LENGTH_LONG).show()
                return@registerForActivityResult
            }
            selectedFolder = uri
            getSharedPreferences("pocketnode_host", MODE_PRIVATE).edit().putString("tree_uri", uri.toString()).apply()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("pocketnode_host", MODE_PRIVATE)
        selectedFolder = prefs.getString("tree_uri", null)?.let(Uri::parse)
        running = prefs.getBoolean("running", false)
        publicOrigin = prefs.getString("public_origin", "") ?: ""
        configured = NodeCredentials(this).isConfigured()
        setContent {
            PocketNodeScreen(
                selectedFolder = selectedFolder,
                running = running,
                configured = configured,
                ip = findLanIp(),
                publicOrigin = publicOrigin,
                onChooseFolder = { folderPicker.launch(selectedFolder) },
                onSavePublicOrigin = { raw ->
                    try {
                        val normalized = normalizePublicOrigin(raw)
                        prefs.edit().putString("public_origin", normalized).apply()
                        publicOrigin = normalized
                        Toast.makeText(this, if (normalized.isBlank()) "Public domain cleared." else "HTTPS domain saved. Restart hosting to apply.", Toast.LENGTH_LONG).show()
                    } catch (e: IllegalArgumentException) {
                        Toast.makeText(this, e.message ?: "Invalid HTTPS domain.", Toast.LENGTH_LONG).show()
                    }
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
                onToggleServer = {
                    if (running) {
                        startService(Intent(this, PocketNodeService::class.java).setAction(PocketNodeService.ACTION_STOP))
                        running = false
                    } else if (selectedFolder == null || !configured) {
                        Toast.makeText(this, "Select a folder and save login credentials first.", Toast.LENGTH_LONG).show()
                    } else {
                        try {
                            ContextCompat.startForegroundService(this, Intent(this, PocketNodeService::class.java))
                            running = true
                        } catch (e: Exception) {
                            running = false
                            Toast.makeText(this, "Could not start hosting: " + (e.message ?: "unknown error"), Toast.LENGTH_LONG).show()
                        }
                    }
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        val prefs = getSharedPreferences("pocketnode_host", MODE_PRIVATE)
        running = prefs.getBoolean("running", false)
        publicOrigin = prefs.getString("public_origin", "") ?: ""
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
    onSavePublicOrigin: (String) -> Unit,
    onSaveCredentials: (String, String) -> Unit,
    onToggleServer: () -> Unit
) {
    var showCredentials by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var publicOriginInput by remember(publicOrigin) { mutableStateOf(publicOrigin) }
    val folderLabel = selectedFolder?.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "No folder selected"
    val localUrl = if (ip != null) "http://$ip:8080" else "Connect to the same Wi-Fi network"
    val accessUrl = publicOrigin.ifBlank { localUrl }

    MaterialTheme(colorScheme = lightColorScheme(primary = Blue, onPrimary = Color.White, background = Page, surface = Color.White, onSurface = Ink)) {
        Scaffold(containerColor = Page, topBar = {
            TopAppBar(title = { Column {
                Text("PocketNode", fontWeight = FontWeight.Bold, fontSize = 21.sp, color = Ink)
                Text("Your phone. Your private cloud.", color = Muted, fontSize = 11.sp)
            } })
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
                                Text(if (publicOrigin.isBlank()) "Local file cloud" else "Private cloud · HTTPS domain", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                Text(if (publicOrigin.isBlank()) "Access your selected folder on the same Wi-Fi" else "Public access routes through your configured tunnel", color = Muted, fontSize = 12.sp)
                            }
                            Surface(color = if (running) Color(0xFFE1F7ED) else Color(0xFFF0F2F6), shape = RoundedCornerShape(30.dp)) {
                                Text(if (running) "ON" else "OFF", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = if (running) Color(0xFF08764C) else Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Button(onClick = onToggleServer, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp)) {
                            Icon(Icons.Default.PowerSettingsNew, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (running) "Stop hosting" else "Start hosting")
                        }
                        Text(if (running) "Keep PocketNode running in the foreground notification while you use it." else "Choose a folder and configure your login before starting.", color = Muted, fontSize = 12.sp)
                    }
                }

                Card(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("SETUP", color = Blue, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.2.sp)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.FolderOpen, null, tint = Blue)
                            Column(Modifier.weight(1f)) {
                                Text("Selected folder", fontWeight = FontWeight.SemiBold)
                                Text(folderLabel, color = Muted, fontSize = 12.sp)
                            }
                            TextButton(onClick = onChooseFolder, enabled = !running) { Text(if (selectedFolder == null) "Choose" else "Change") }
                        }
                        HorizontalDivider(color = Color(0xFFE9EDF4))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Security, null, tint = Blue)
                            Column(Modifier.weight(1f)) {
                                Text("Website login", fontWeight = FontWeight.SemiBold)
                                Text(if (configured) "Password verifier saved on this phone" else "Not configured · use a strong 12+ character password", color = Muted, fontSize = 12.sp)
                            }
                            TextButton(onClick = { showCredentials = true }, enabled = !running) { Text(if (configured) "Change" else "Set up") }
                        }
                    }
                }

                Card(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("PUBLIC HTTPS DOMAIN", color = Blue, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.2.sp)
                        OutlinedTextField(
                            value = publicOriginInput,
                            onValueChange = { publicOriginInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("https://cloud.example.com") },
                            supportingText = { Text("Enter your exact HTTPS origin. Configure the Cloudflare Tunnel hostname separately.", color = Muted, fontSize = 11.sp) },
                            singleLine = true,
                            enabled = !running
                        )
                        Button(onClick = { onSavePublicOrigin(publicOriginInput) }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                            Text("Save HTTPS domain")
                        }
                        InfoRow(Icons.Default.Router, "Browser address", if (running) accessUrl else "Start hosting to open this link")
                        if (publicOrigin.isNotBlank()) {
                            InfoRow(Icons.Default.Storage, "Local Wi-Fi address", localUrl)
                            Text("The domain is a setting, not proof that the tunnel is online. Your tunnel gateway must stay running and be able to reach this phone.", color = Color(0xFF8A5B00), fontSize = 12.sp)
                        } else {
                            InfoRow(Icons.Default.Storage, "Port", "8080 · local network only")
                            Text("No public tunnel is configured. Do not port-forward 8080 or expose the HTTP link to the public internet.", color = Color(0xFF8A5B00), fontSize = 12.sp)
                        }
                    }
                }
                Text("PocketNode 0.4.0 · SimGamelabs", color = Muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
        if (showCredentials) {
            AlertDialog(
                onDismissRequest = { showCredentials = false },
                title = { Text("Configure website login") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username (3–32 characters)") }, singleLine = true)
                        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password (12+ characters)") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                        Text("Only a salted password verifier is stored. Choose a password you do not use elsewhere.", color = Muted, fontSize = 11.sp)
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
                    (address.isSiteLocalAddress || address.hostAddress.startsWith("100.64."))) {
                    return address.hostAddress
                }
            }
        }
        null
    } catch (_: Exception) {
        null
    }
}
