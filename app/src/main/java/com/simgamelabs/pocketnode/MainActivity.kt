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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Blue = Color(0xFF1769D2)
private val PaleBlue = Color(0xFFEAF3FF)
private val Ink = Color(0xFF17243A)
private val Muted = Color(0xFF66758B)
private val Page = Color(0xFFF6F8FC)
private val Green = Color(0xFF16845B)

class MainActivity : ComponentActivity() {
    private var selectedFolder by mutableStateOf<Uri?>(null)

    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: SecurityException) { }
            selectedFolder = uri
            Toast.makeText(this, "Folder selected. Server integration is the next phase.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PocketNodeScreen(
                selectedFolder = selectedFolder,
                onChooseFolder = { folderPicker.launch(null) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PocketNodeScreen(selectedFolder: Uri?, onChooseFolder: () -> Unit) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    var showCredentials by remember { mutableStateOf(false) }
    var showThemes by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var themeName by remember { mutableStateOf("Light") }

    val folderLabel = selectedFolder?.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
        ?.takeIf { it.isNotBlank() } ?: "No folder selected"
    val lanIp = remember { findLanIp() }
    val accessUrl = if (lanIp != null) "http://" + lanIp + ":8080" else "Connect to Wi-Fi to get an IP"

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Blue, onPrimary = Color.White, background = Page,
            surface = Color.White, onSurface = Ink, secondary = Green
        )
    ) {
        Scaffold(
            containerColor = Page,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("PocketNode", fontWeight = FontWeight.Bold, color = Ink, fontSize = 21.sp)
                            Text("Your phone. Your private cloud.", color = Muted, fontSize = 11.sp)
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More options", tint = Ink)
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Themes") },
                                    leadingIcon = { Icon(Icons.Default.Palette, null) },
                                    onClick = { menuOpen = false; showThemes = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("About PocketNode") },
                                    leadingIcon = { Icon(Icons.Default.Info, null) },
                                    onClick = { menuOpen = false; showAbout = true }
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Page)
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(52.dp).background(PaleBlue, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Cloud, contentDescription = null, tint = Blue, modifier = Modifier.size(30.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Global file access", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Ink)
                                Text("Host your selected phone folder", color = Muted, fontSize = 12.sp)
                            }
                            Surface(color = Color(0xFFF0F2F6), shape = CircleShape) {
                                Text("OFF", Modifier.padding(horizontal = 11.dp, vertical = 6.dp), color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        HorizontalDivider(color = Color(0xFFEDF0F5))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Server control", fontWeight = FontWeight.SemiBold, color = Ink)
                                Text("Server engine not connected yet", fontSize = 12.sp, color = Muted)
                            }
                            Button(
                                onClick = { Toast.makeText(context, "Dashboard ready; server engine is not implemented yet.", Toast.LENGTH_LONG).show() },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 15.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Default.PowerSettingsNew, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("Start")
                            }
                        }
                        Text("Start will activate after the local server and secure access modules are implemented.", color = Muted, fontSize = 11.sp)
                    }
                }

                SectionHeading("SETUP", "Configure before starting")
                ActionCard(
                    icon = { Icon(Icons.Default.FolderOpen, null, tint = Blue) },
                    title = "Select folder",
                    subtitle = if (selectedFolder == null) "Choose which folder PocketNode can access" else folderLabel,
                    actionLabel = if (selectedFolder == null) "Choose" else "Change",
                    onClick = onChooseFolder
                )
                ActionCard(
                    icon = { Icon(Icons.Default.Security, null, tint = Blue) },
                    title = "Username & password",
                    subtitle = if (username.isBlank()) "Set credentials for your private website" else "Username: " + username + " · password entered",
                    actionLabel = "Configure",
                    onClick = { showCredentials = true }
                )

                SectionHeading("CONNECTION INFO", "Local address · Port 8080")
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        InfoRow(Icons.Default.Router, "Phone IP address", lanIp ?: "Not connected to Wi-Fi")
                        InfoRow(Icons.Default.NetworkCheck, "Website link", accessUrl)
                        InfoRow(Icons.Default.Storage, "Port", "8080")
                        InfoRow(Icons.Default.Cloud, "Global access", "Not configured")
                        HorizontalDivider(color = Color(0xFFEDF0F5))
                        Text(
                            "Preview only: the website is not serving yet. This HTTP address will be local-network only, not global HTTPS.",
                            color = Color(0xFF8A5B00), fontSize = 11.sp
                        )
                        OutlinedButton(
                            onClick = {
                                val clip = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                clip.setPrimaryClip(android.content.ClipData.newPlainText("PocketNode address", accessUrl))
                                Toast.makeText(context, "Address copied", Toast.LENGTH_SHORT).show()
                            },
                            enabled = lanIp != null,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(13.dp)
                        ) { Text("Copy local link") }
                    }
                }

                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = PaleBlue)) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Default.Info, null, tint = Blue)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Setup checklist", fontWeight = FontWeight.SemiBold, color = Ink)
                            Text(
                                "Folder: " + (if (selectedFolder != null) "selected" else "needed") +
                                    " · Login: " + (if (username.isNotBlank() && password.length >= 8) "entered for preview" else "needed"),
                                color = Muted, fontSize = 12.sp
                            )
                            Text("Credentials are not saved yet. Do not use this prototype to expose files.", color = Muted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        if (showCredentials) {
            AlertDialog(
                onDismissRequest = { showCredentials = false },
                title = { Text("Website login") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, singleLine = true)
                        OutlinedTextField(
                            value = password, onValueChange = { password = it },
                            label = { Text("Password (8+ characters)") }, singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
                        )
                        Text("Prototype only: values stay in screen memory and are not persisted or used for authentication.", color = Muted, fontSize = 11.sp)
                    }
                },
                confirmButton = { TextButton(onClick = { showCredentials = false }) { Text("Save for preview") } },
                dismissButton = { TextButton(onClick = { showCredentials = false }) { Text("Cancel") } }
            )
        }

        if (showThemes) {
            AlertDialog(
                onDismissRequest = { showThemes = false },
                title = { Text("Themes") },
                text = {
                    Column {
                        listOf("Light", "Midnight", "Ocean").forEach { option ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = themeName == option, onClick = { themeName = option })
                                Text(option, modifier = Modifier.weight(1f))
                            }
                        }
                        Text("Light theme is active in this first UI pass. Theme switching will be wired in the next UI refinement.", color = Muted, fontSize = 11.sp)
                    }
                },
                confirmButton = { TextButton(onClick = { showThemes = false }) { Text("Done") } }
            )
        }

        if (showAbout) {
            AlertDialog(
                onDismissRequest = { showAbout = false },
                icon = { Icon(Icons.Default.Cloud, null, tint = Blue) },
                title = { Text("PocketNode") },
                text = { Text("A personal cloud hosted on your Android phone. By SimGamelabs.\n\nDashboard prototype · v0.1.0") },
                confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Close") } }
            )
        }
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = Blue, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        Text(subtitle, color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun ActionCard(icon: @Composable () -> Unit, title: String, subtitle: String, actionLabel: String, onClick: () -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).background(PaleBlue, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) { icon() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, color = Ink, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onClick) { Text(actionLabel) }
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
            val networkInterface = interfaces.nextElement()
            val addresses = networkInterface.inetAddresses
            while (addresses.hasMoreElements()) {
                val address = addresses.nextElement()
                if (!address.isLoopbackAddress && address is java.net.Inet4Address && address.hostAddress.startsWith("192.168.")) {
                    return address.hostAddress
                }
            }
        }
        null
    } catch (_: Exception) { null }
}
