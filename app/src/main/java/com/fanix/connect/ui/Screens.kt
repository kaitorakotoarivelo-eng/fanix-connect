package com.fanix.connect.ui

import android.app.Activity
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fanix.connect.FanixApp
import com.fanix.connect.core.NetState
import com.fanix.connect.services.Device
import com.fanix.connect.services.FanixService
import com.fanix.connect.services.LinkState

private val BtnText = Color(0xFF00222A)

// ───────────────────────── Racine : 5 zones ─────────────────────────

@Composable
fun FanixRoot(app: FanixApp) {
    val fx = LocalFx.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val devices by app.manager.devices.collectAsState()
    val net by app.manager.net.collectAsState()
    val scanning by app.manager.scanning.collectAsState()
    val port by app.manager.port.collectAsState()
    val rejected by app.manager.rejected.collectAsState()

    val items = listOf(
        "Accueil" to Icons.Filled.Home,
        "Appareils" to Icons.Filled.Phone,
        "Recherche" to Icons.Filled.Search,
        "Réseau" to Icons.Filled.Info,
        "Réglages" to Icons.Filled.Settings,
    )

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(fx.bgTop, fx.bgBottom)))) {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                NavigationBar(containerColor = fx.card) {
                    items.forEachIndexed { i, (label, icon) ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Cyan, selectedTextColor = Cyan,
                                indicatorColor = Cyan.copy(alpha = 0.16f),
                                unselectedIconColor = fx.sub, unselectedTextColor = fx.sub,
                            )
                        )
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                Crossfade(targetState = tab, label = "tab") { t ->
                    when (t) {
                        0 -> Dashboard(devices, net, scanning)
                        1 -> DevicesScreen(
                            devices,
                            onConnect = { app.manager.connect(it) },
                            onReconnect = { app.manager.reconnect(it) }
                        )
                        2 -> SearchScreen(devices, scanning) { app.manager.refresh() }
                        3 -> NetworkScreen(app, net, port, rejected)
                        else -> SettingsScreen(app)
                    }
                }
            }
        }
    }
}

// ───────────────────────── A. Tableau de bord ─────────────────────────

@Composable
private fun Dashboard(devices: List<Device>, net: NetState, scanning: Boolean) {
    val fx = LocalFx.current
    val connected = devices.count { it.state == LinkState.CONNECTED }
    val detected = devices.count { it.visible || it.state == LinkState.CONNECTED }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FanixLogo(54.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text("FANIX CONNECT", color = fx.text, fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                Text("Connexion locale entre téléphones", color = fx.sub, fontSize = 13.sp)
            }
        }

        FxCard {
            val plural = if (connected > 1) "s" else ""
            val (col, title, sub) = when {
                connected > 0 -> Triple(Green, "$connected appareil$plural connecté$plural", "Liaison vérifiée en temps réel")
                scanning -> Triple(Cyan, "Recherche en cours…", "À l'écoute des autres téléphones")
                else -> Triple(Red, "Aucun appareil connecté", "Ouvrez FANIX CONNECT sur un autre téléphone")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlowDot(col, pulse = connected == 0 && scanning, dot = 14.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(title, color = fx.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(sub, color = fx.sub, fontSize = 13.sp)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Wi-Fi", if (net.wifi) "Connecté" else "Hors ligne", if (net.wifi) Green else Red, Modifier.weight(1f))
            StatTile("Réseau local", if (net.localOk) "Prêt" else "Indisponible", if (net.localOk) Green else Red, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Téléphones détectés", detected.toString(), Cyan, Modifier.weight(1f))
            StatTile("Téléphones connectés", connected.toString(), if (connected > 0) Green else Red, Modifier.weight(1f))
        }

        FxCard {
            Text(
                if (net.internet) "Internet est disponible, mais FANIX CONNECT n'en a pas besoin."
                else "Pas d'Internet sur ce Wi-Fi : FANIX CONNECT fonctionne quand même.",
                color = fx.sub, fontSize = 13.sp
            )
        }
    }
}

// ───────────────────────── B. Appareils ─────────────────────────

@Composable
private fun DevicesScreen(devices: List<Device>, onConnect: (String) -> Unit, onReconnect: (String) -> Unit) {
    val fx = LocalFx.current
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        ScreenTitle("Appareils", "${devices.size.coerceAtMost(7)} / 7 téléphones distants · 8 au total maximum")
        if (devices.isEmpty()) {
            FxCard {
                Text("En attente des téléphones de la famille", color = fx.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Installez FANIX CONNECT sur chaque téléphone, reliez-les au même Wi-Fi et saisissez le même PIN familial. La connexion se fera automatiquement. Maximum : 8 téléphones en comptant celui-ci.",
                    color = fx.sub, fontSize = 13.sp
                )
            }
        } else {
            FxCard(Modifier.padding(bottom = 12.dp)) {
                Text("Réseau familial sécurisé", color = fx.text, fontWeight = FontWeight.SemiBold)
                Text("Même Wi-Fi + même PIN = découverte et connexion automatiques.", color = fx.sub, fontSize = 13.sp)
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                items(devices, key = { it.id }) { d ->
                    DeviceCard(d, { onConnect(d.id) }, { onReconnect(d.id) })
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(d: Device, onConnect: () -> Unit, onReconnect: () -> Unit) {
    val fx = LocalFx.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(450)) + slideInVertically(tween(450)) { it / 2 } + expandVertically(tween(450))
    ) {
        FxCard(Modifier.padding(bottom = 12.dp)) {
            val col = when (d.state) {
                LinkState.CONNECTED -> Green
                LinkState.CONNECTING -> Orange
                LinkState.DISCONNECTED -> Red
            }
            val status = when (d.state) {
                LinkState.CONNECTED -> "Connecté" + (d.latencyMs?.let { " · $it ms" } ?: "")
                LinkState.CONNECTING -> "Connexion en cours…"
                LinkState.DISCONNECTED -> if (d.visible) "Détecté · pas encore connecté" else "Absent du réseau"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlowDot(col, pulse = d.state == LinkState.CONNECTING, dot = 11.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.name, color = fx.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        (d.host ?: "adresse inconnue") + if (d.port > 0) ":${d.port}" else "",
                        color = fx.sub, fontSize = 12.sp
                    )
                    Text(status, color = col, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                when (d.state) {
                    LinkState.DISCONNECTED -> Button(
                        onClick = onConnect,
                        enabled = d.visible && d.host != null && d.port > 0,
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = BtnText)
                    ) { Text("Connecter") }
                    LinkState.CONNECTED -> OutlinedButton(onClick = onReconnect) { Text("Reconnecter", color = Cyan) }
                    LinkState.CONNECTING -> {}
                }
            }
            if (d.state == LinkState.CONNECTING) {
                LinearProgressIndicator(
                    color = Orange, trackColor = Orange.copy(alpha = 0.2f),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(50))
                )
            }
        }
    }
}

// ───────────────────────── C. Recherche ─────────────────────────

@Composable
private fun SearchScreen(devices: List<Device>, scanning: Boolean, onRefresh: () -> Unit) {
    val fx = LocalFx.current
    val found = devices.filter { it.visible || it.state == LinkState.CONNECTED }
    val inf = rememberInfiniteTransition(label = "txt")
    val a by inf.animateFloat(
        initialValue = 0.45f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a"
    )
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(8.dp))
        Text("Recherche", color = fx.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        Radar(scanning, found.map { it.id }, Modifier.size(280.dp))
        Spacer(Modifier.height(18.dp))
        Text(
            if (scanning) "Recherche automatique…" else "Recherche en pause",
            color = if (scanning) Cyan.copy(alpha = a) else fx.sub,
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (found.isEmpty()) "Aucun appareil trouvé pour l'instant" else "${found.size} appareil(s) trouvé(s)",
            color = fx.sub, fontSize = 14.sp
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onRefresh,
            colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = BtnText)
        ) {
            Icon(Icons.Filled.Refresh, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Actualiser", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
        found.forEach { d ->
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                GlowDot(if (d.state == LinkState.CONNECTED) Green else Cyan, dot = 5.dp)
                Spacer(Modifier.width(8.dp))
                Text(d.name, color = fx.text, fontSize = 14.sp)
            }
        }
    }
}

// ───────────────────────── D. Informations réseau ─────────────────────────

@Composable
private fun NetworkScreen(app: FanixApp, net: NetState, port: Int, rejected: Int) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Spacer(Modifier.height(0.dp))
        ScreenTitle("Réseau", "Informations de ce téléphone")
        FxCard {
            InfoRow("Réseau Wi-Fi", net.ssid ?: if (net.wifi) "Nom masqué par Android" else "Non connecté", if (net.wifi) Green else Red)
            InfoRow("Adresse IP locale", net.ip ?: "—")
            InfoRow("Port utilisé", if (port > 0) port.toString() else "—")
            InfoRow("Réseau local", if (net.localOk) "Prêt" else "Indisponible", if (net.localOk) Green else Red)
            InfoRow("Internet", if (net.internet) "Disponible" else "Coupé (sans importance)", if (net.internet) Green else Orange)
            InfoRow("Connexions refusées", rejected.toString())
            InfoRow("Identifiant", app.prefs.deviceId.take(8).uppercase())
        }
    }
}

// ───────────────────────── E. Paramètres ─────────────────────────

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val fx = LocalFx.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = fx.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(sub, color = fx.sub, fontSize = 12.sp)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Cyan, checkedThumbColor = Color.White)
        )
    }
}

@Composable
private fun SettingsScreen(app: FanixApp) {
    val fx = LocalFx.current
    val ctx = LocalContext.current
    val name by app.prefs.name.collectAsState()
    val auto by app.prefs.autoDiscovery.collectAsState()
    val notif by app.prefs.notifications.collectAsState()
    val dark by app.prefs.darkMode.collectAsState()
    var nameField by remember(name) { mutableStateOf(name) }
    var pinField by remember { mutableStateOf("") }
    var pinMsg by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenTitle("Réglages", "Personnalisez FANIX CONNECT")

        FxCard {
            Text("Nom de ce téléphone", color = fx.text, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = nameField, onValueChange = { nameField = it.take(24) },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    app.prefs.setName(nameField)
                    app.manager.reregister()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = BtnText)
            ) { Text("Enregistrer") }
        }

        FxCard {
            SwitchRow("Découverte automatique", "Recherche et reconnexion automatiques", auto) { app.prefs.setAuto(it) }
            SwitchRow("Notifications", "Prévenir quand un téléphone se connecte ou se déconnecte", notif) { app.prefs.setNotifications(it) }
            SwitchRow("Mode sombre", "Thème de l'interface", dark) { app.prefs.setDark(it) }
        }

        FxCard {
            Text("Code famille", color = fx.text, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Il protège et chiffre les échanges. Si vous le changez ici, changez-le aussi sur tous les autres téléphones.",
                color = fx.sub, fontSize = 12.sp
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = pinField, onValueChange = { pinField = it.filter(Char::isDigit).take(8) },
                label = { Text("Nouveau code (4 à 8 chiffres)") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
            )
            Spacer(Modifier.height(8.dp))
            Button(
                enabled = pinField.length >= 4,
                onClick = {
                    app.prefs.setPin(pinField)
                    app.manager.restart()
                    pinField = ""
                    pinMsg = "Code modifié. Les connexions sont relancées."
                },
                colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = BtnText)
            ) { Text("Changer le code") }
            pinMsg?.let { Text(it, color = Cyan, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
        }

        FxCard {
            Text("À propos", color = fx.text, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text("FANIX CONNECT · version 0.1.0", color = fx.sub, fontSize = 13.sp)
            Text(
                "Connexion directe entre téléphones sur le même Wi-Fi, sans Internet, sans compte, sans publicité. Aucune donnée ne quitte votre réseau local.",
                color = fx.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)
            )
        }

        OutlinedButton(
            onClick = {
                ctx.stopService(Intent(ctx, FanixService::class.java))
                app.manager.stop()
                (ctx as? Activity)?.finishAffinity()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Quitter complètement", color = Red) }
        Spacer(Modifier.height(8.dp))
    }
}

// ───────────────────────── Premier lancement : code famille ─────────────────────────

@Composable
fun PinSetup(onDone: (String) -> Unit) {
    val fx = LocalFx.current
    var pin by remember { mutableStateOf("") }
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(fx.bgTop, fx.bgBottom))),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FanixLogo(96.dp)
            Spacer(Modifier.height(16.dp))
            Text("FANIX CONNECT", color = fx.text, fontSize = 28.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                "Choisissez un PIN familial de 4 à 8 chiffres.\nSaisissez exactement le même PIN sur chacun de vos téléphones. Connectés au même Wi-Fi, ils se détecteront et se connecteront automatiquement. Maximum : 8 téléphones au total.",
                color = fx.sub, fontSize = 14.sp, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(8) },
                label = { Text("Code famille") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onDone(pin) },
                enabled = pin.length >= 4,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = BtnText)
            ) { Text("Activer FANIX CONNECT", fontWeight = FontWeight.Bold) }
        }
    }
}
