package dev.servermonitor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val Canvas = Color(0xFF0B1017)
private val Panel = Color(0xFF121A24)
private val PanelRaised = Color(0xFF182331)
private val Muted = Color(0xFF8795A7)
private val TextPrimary = Color(0xFFEAF0F6)
private val Mint = Color(0xFF62E6B4)
private val Blue = Color(0xFF73A9FF)

private data class ServerConnection(val name: String, val address: String, val token: String)

private data class ServerMetrics(
    val hostname: String,
    val os: String,
    val uptimeSeconds: Long,
    val cpuPercent: Double,
    val memoryPercent: Double,
    val memoryUsedBytes: Long,
    val memoryTotalBytes: Long,
    val disks: List<DiskMetric>,
)

private data class DiskMetric(val mount: String, val percent: Double, val usedBytes: Long, val totalBytes: Long)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                ServerMonitorApp()
            }
        }
    }
}

@Composable
private fun ServerMonitorApp() {
    var showAddServer by remember { mutableStateOf(false) }
    var serverName by remember { mutableStateOf("") }
    var serverAddress by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var savedServer by remember { mutableStateOf<ServerConnection?>(null) }
    var metrics by remember { mutableStateOf<ServerMetrics?>(null) }
    var connectionError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(savedServer) {
        val server = savedServer ?: return@LaunchedEffect
        while (true) {
            try {
                metrics = withContext(Dispatchers.IO) { fetchMetrics(server) }
                connectionError = null
            } catch (error: Exception) {
                connectionError = error.message ?: "Could not reach server"
            }
            delay(5_000)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Canvas) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Header()
            SummaryCard(serverCount = if (savedServer == null) 0 else 1)
            SectionHeader(title = "YOUR SERVERS", action = if (savedServer == null) "" else "1 SERVER")
            if (savedServer == null) {
                EmptyServerCard(onAdd = { showAddServer = true })
            } else {
                ServerCard(name = savedServer!!.name, address = savedServer!!.address, metrics = metrics, error = connectionError)
            }
            SectionHeader(title = "QUICK START", action = "")
            QuickStartCard()
            Text(
                text = "LOCAL FIRST  ·  PRIVATE BY DESIGN",
                color = Muted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.3.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp, bottom = 8.dp),
            )
        }
    }

    if (showAddServer) {
        AlertDialog(
            onDismissRequest = { showAddServer = false },
            containerColor = PanelRaised,
            title = { Text("Add a server", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Add its name and local address. We'll connect it to a monitoring agent in the next step.", color = Muted)
                    OutlinedTextField(
                        value = serverName,
                        onValueChange = { serverName = it },
                        label = { Text("Server name") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = serverAddress,
                        onValueChange = { serverAddress = it },
                        label = { Text("Agent address (for example 192.168.1.20:8765)") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("Agent access token") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (serverName.isNotBlank() && serverAddress.isNotBlank() && token.isNotBlank()) {
                            savedServer = ServerConnection(serverName.trim(), serverAddress.trim(), token.trim())
                            metrics = null
                            showAddServer = false
                        }
                    },
                ) { Text("Save", color = Mint) }
            },
            dismissButton = { TextButton(onClick = { showAddServer = false }) { Text("Cancel", color = Muted) } },
        )
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Column {
            Text("SERVER", color = TextPrimary, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
            Text("MONITOR", color = Mint, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
        }
        Box(
            modifier = Modifier.size(44.dp).background(PanelRaised, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("⌁", color = Mint, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SummaryCard(serverCount: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("HOME LAB OVERVIEW", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text(if (serverCount == 0) "Ready when you are" else "1 server added", color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text("Your infrastructure, at a glance", color = Muted, fontSize = 12.sp)
        }
        Box(modifier = Modifier.size(48.dp).background(Color(0xFF16362F), CircleShape), contentAlignment = Alignment.Center) {
            Text("⌂", color = Mint, fontSize = 23.sp)
        }
    }
}

@Composable
private fun SectionHeader(title: String, action: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        if (action.isNotBlank()) Text(action, color = Blue, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

@Composable
private fun EmptyServerCard(onAdd: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(modifier = Modifier.size(42.dp).background(PanelRaised, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                Text("+", color = Mint, fontSize = 25.sp)
            }
            Column {
                Text("No servers connected", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.height(3.dp))
                Text("Start with any machine on your network", color = Muted, fontSize = 12.sp)
            }
        }
        Button(
            onClick = onAdd,
            modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Canvas),
        ) {
            Text("Add your first server", fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text("→", fontSize = 18.sp)
        }
    }
}

@Composable
private fun ServerCard(name: String, address: String, metrics: ServerMetrics?, error: String?) {
    Column(modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(modifier = Modifier.size(42.dp).background(Color(0xFF172B43), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                Text("▣", color = Blue, fontSize = 20.sp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(address, color = Muted, fontSize = 12.sp)
            }
            Box(modifier = Modifier.size(9.dp).background(if (metrics != null) Mint else Color(0xFFFFC76A), CircleShape))
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF263342)))
        if (metrics == null) {
            Text(if (error == null) "Connecting to monitoring agent…" else "Can't reach monitoring agent", color = Color(0xFFFFC76A), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(error ?: "Check that the address is reachable and the access token matches.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
        } else {
            Text("${metrics.hostname}  ·  ${metrics.os}", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile("CPU", "${metrics.cpuPercent.toInt()}%", Modifier.weight(1f))
                MetricTile("MEMORY", "${metrics.memoryPercent.toInt()}%", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile("UPTIME", formatUptime(metrics.uptimeSeconds), Modifier.weight(1f))
                MetricTile("STORAGE", "${metrics.disks.firstOrNull()?.percent?.toInt() ?: 0}%", Modifier.weight(1f))
            }
            metrics.disks.take(3).forEach { disk ->
                Text("${disk.mount}: ${formatBytes(disk.usedBytes)} / ${formatBytes(disk.totalBytes)}", color = Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.background(PanelRaised, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(value, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

private fun fetchMetrics(server: ServerConnection): ServerMetrics {
    val host = server.address.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
    val connection = (URL("http://$host/api/v1/metrics").openConnection() as HttpURLConnection).apply {
        connectTimeout = 3_000
        readTimeout = 3_000
        requestMethod = "GET"
        setRequestProperty("Authorization", "Bearer ${server.token}")
        setRequestProperty("Accept", "application/json")
    }
    try {
        val code = connection.responseCode
        if (code !in 200..299) throw IllegalStateException("Agent returned HTTP $code")
        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val memory = json.getJSONObject("memory")
        val disks = json.getJSONArray("disks")
        return ServerMetrics(
            hostname = json.getString("hostname"),
            os = json.getString("os"),
            uptimeSeconds = json.getLong("uptimeSeconds"),
            cpuPercent = json.getDouble("cpuPercent"),
            memoryPercent = memory.getDouble("percent"),
            memoryUsedBytes = memory.getLong("usedBytes"),
            memoryTotalBytes = memory.getLong("totalBytes"),
            disks = (0 until disks.length()).map { index ->
                val disk = disks.getJSONObject(index)
                DiskMetric(disk.getString("mount"), disk.getDouble("percent"), disk.getLong("usedBytes"), disk.getLong("totalBytes"))
            },
        )
    } finally {
        connection.disconnect()
    }
}

private fun formatUptime(seconds: Long): String {
    val days = seconds / 86_400
    val hours = (seconds % 86_400) / 3_600
    return if (days > 0) "${days}d ${hours}h" else "${hours}h ${(seconds % 3_600) / 60}m"
}

private fun formatBytes(bytes: Long): String {
    val gib = bytes / 1_073_741_824.0
    return if (gib >= 1) "${"%.1f".format(gib)} GB" else "${bytes / 1_048_576} MB"
}

@Composable
private fun QuickStartCard() {
    Column(modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        QuickStartRow(number = "01", title = "Add a server", detail = "Enter its name and network address", tint = Mint)
        QuickStartRow(number = "02", title = "Install the agent", detail = "A small service reports safe system stats", tint = Blue)
        QuickStartRow(number = "03", title = "Monitor anywhere", detail = "Check in from your Switch or phone", tint = Color(0xFFC69BFF))
    }
}

@Composable
private fun QuickStartRow(number: String, title: String, detail: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(modifier = Modifier.size(34.dp).background(tint.copy(alpha = 0.12f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Text(number, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Column {
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = Muted, fontSize = 11.sp)
        }
    }
}
