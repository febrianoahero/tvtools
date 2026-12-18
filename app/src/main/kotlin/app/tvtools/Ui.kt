package app.tvtools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.Locale

private fun fmtSize(b: Long): String = when {
    b <= 0 -> ""
    b >= 1_048_576 -> String.format(Locale.US, "%.1f MB", b / 1_048_576.0)
    else -> String.format(Locale.US, "%d KB", b / 1024)
}

@Composable
fun App(vm: ToolsViewModel = viewModel()) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) vm.setFolder(uri)
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        vm.addPicked(uris)
    }
    val connected = vm.conn is Conn.Connected

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.systemBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
            ConnectionCard(vm)
            Box(Modifier.fillMaxWidth().height(3.dp).padding(vertical = 1.dp)) {
                if (vm.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            vm.progress?.let {
                Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Tabs(tab) { tab = it }
            Box(Modifier.weight(1f)) {
                if (tab == 0) InstallTab(vm, connected, { pickFiles.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) }, { pickTree.launch(null) })
                else UninstallTab(vm, connected)
            }
            LogBox(vm.logLines)
        }
    }

    if (vm.confirmUninstall) {
        val n = vm.packages.count { it.checked }
        AlertDialog(
            onDismissRequest = { vm.confirmUninstall = false },
            title = { Text("Hapus $n aplikasi dari TV?") },
            text = {
                Text(
                    if (vm.showSystem) "Mode app sistem aktif. Menghapus app sistem yang salah bisa membuat TV bermasalah. " +
                        "App sistem hanya dihapus untuk pengguna utama dan bisa dikembalikan dengan perintah cmd package install-existing."
                    else "Aplikasi yang dicentang akan dihapus dari TV."
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.confirmUninstall = false; vm.uninstallSelected() }) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { vm.confirmUninstall = false }) { Text("Batal") } },
        )
    }
}

@Composable
private fun ConnectionCard(vm: ToolsViewModel) {
    val c = vm.conn
    val (dot, title, sub) = when (c) {
        Conn.Idle -> Triple(Color(0xFFC4C9D2), "Belum terhubung", "Aktifkan ADB debugging di TV, lalu masukkan IP-nya.")
        Conn.Connecting -> Triple(Color(0xFFF59E0B), "Menghubungkan ...", "")
        is Conn.Allow -> Triple(Color(0xFFF59E0B), "Menunggu izin di TV", "Lihat layar TV, pilih Izinkan (centang Selalu izinkan). Sidik jari: ${c.fingerprint}")
        is Conn.Connected -> Triple(Color(0xFF16A34A), "Terhubung", c.title)
        is Conn.Failed -> Triple(MaterialTheme.colorScheme.error, "Gagal terhubung", c.message)
    }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(8.dp))
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
            if (sub.isNotEmpty()) {
                Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = vm.ip,
                    onValueChange = { vm.ip = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    enabled = !vm.busy,
                    label = { Text("IP TV") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = { vm.connect() }, enabled = !vm.busy, shape = RoundedCornerShape(10.dp)) { Text("Hubungkan") }
            }
        }
    }
}

@Composable
private fun Tabs(selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        listOf("Install APK", "Uninstall").forEachIndexed { i, label ->
            val on = i == selected
            Column(
                Modifier.weight(1f).clickable { onSelect(i) }.padding(top = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    label,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent))
            }
        }
    }
}

@Composable
private fun CheckRow(checked: Boolean, enabled: Boolean, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onClick() }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (sub.isNotEmpty()) Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun InstallTab(vm: ToolsViewModel, connected: Boolean, onPickFiles: () -> Unit, onPickFolder: () -> Unit) {
    Column(Modifier.padding(top = 12.dp)) {
        Text("Pilih file APK dari penyimpanan HP, atau pilih satu folder (diingat untuk berikutnya).",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPickFiles, shape = RoundedCornerShape(10.dp)) { Text("Pilih file") }
            OutlinedButton(onClick = onPickFolder, shape = RoundedCornerShape(10.dp)) { Text("Pilih folder") }
            if (vm.folderName != null) TextButton(onClick = { vm.rescanFolder() }) { Text("Muat ulang") }
        }
        vm.folderName?.let {
            Text("Folder: $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { vm.setAllApks(true) }) { Text("Pilih semua") }
            TextButton(onClick = { vm.setAllApks(false) }) { Text("Kosongkan") }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(vm.apks, key = { it.uri.toString() }) { a ->
                CheckRow(a.checked, true, a.name, fmtSize(a.size)) { vm.toggleApk(a.uri) }
            }
        }
        val n = vm.apks.count { it.checked }
        Button(
            onClick = { vm.installSelected() },
            enabled = connected && !vm.busy && n > 0,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) { Text(if (connected) "Pasang terpilih ($n)" else "Hubungkan ke TV dulu") }
    }
}

@Composable
private fun UninstallTab(vm: ToolsViewModel, connected: Boolean) {
    Column(Modifier.padding(top = 12.dp)) {
        Text("Muat daftar aplikasi dari TV, lalu centang yang mau dihapus.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { vm.loadPackages() }, enabled = connected && !vm.busy, shape = RoundedCornerShape(10.dp)) { Text("Muat daftar") }
            Spacer(Modifier.width(12.dp))
            Row(Modifier.clickable { vm.showSystem = !vm.showSystem }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = vm.showSystem, onCheckedChange = null)
                Spacer(Modifier.width(6.dp))
                Text("App sistem (hati-hati)", fontSize = 13.sp)
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(vm.packages, key = { it.name }) { p ->
                CheckRow(p.checked, !p.locked, p.name, if (p.locked) "Dilindungi" else "") { vm.togglePackage(p.name) }
            }
        }
        val n = vm.packages.count { it.checked }
        Button(
            onClick = { vm.confirmUninstall = true },
            enabled = connected && !vm.busy && n > 0,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) { Text("Hapus terpilih ($n)") }
    }
}

@Composable
private fun LogBox(lines: List<String>) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Column(Modifier.padding(10.dp).height(96.dp), verticalArrangement = Arrangement.Bottom) {
            if (lines.isEmpty()) Text("Log muncul di sini.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            lines.takeLast(6).forEach { l ->
                val bad = l.contains("GAGAL")
                Text(l, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
