package app.tvtools

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.cleanyour.adb.session.AdbSessionManager
import tv.cleanyour.core.model.BlobRef
import tv.cleanyour.core.model.Endpoint
import tv.cleanyour.core.model.PACKAGE_RE
import tv.cleanyour.core.model.RawShell
import tv.cleanyour.core.model.Sha256
import tv.cleanyour.core.model.ShellLine
import tv.cleanyour.core.session.InstallOutcome
import tv.cleanyour.core.session.OpenResult
import tv.cleanyour.core.session.TvSession
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface Conn {
    data object Idle : Conn
    data object Connecting : Conn
    data class Allow(val fingerprint: String) : Conn
    data class Connected(val title: String) : Conn
    data class Failed(val message: String) : Conn
}

data class ApkItem(val uri: Uri, val name: String, val size: Long, val fromFolder: Boolean, val checked: Boolean = false)
data class PkgItem(val name: String, val locked: Boolean, val checked: Boolean = false)

private val IPV4 = Regex("^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$")

// Paket yang tidak boleh dihapus lewat aplikasi ini (daftar ini tidak lengkap).
private val PROTECTED = setOf(
    "android", "com.android.settings", "com.android.systemui", "com.android.shell", "com.android.vending",
    "com.android.providers.settings", "com.android.inputdevices", "com.android.packageinstaller",
    "com.google.android.packageinstaller", "com.google.android.gms", "com.google.android.gsf",
    "com.google.android.tvlauncher", "com.google.android.leanbacklauncher", "com.android.tv.settings",
    "com.google.android.tv.remote.service", "com.android.networkstack", "com.android.wifi",
)

@OptIn(RawShell::class)
private fun sh(command: String) = ShellLine(command)

private fun hint(code: String): String = when (code) {
    "INSTALL_FAILED_VERSION_DOWNGRADE" -> "versi lebih lama dari yang sudah terpasang"
    "INSTALL_FAILED_UPDATE_INCOMPATIBLE" -> "tanda tangan berbeda dari versi terpasang; hapus yang lama dulu"
    "INSTALL_FAILED_INSUFFICIENT_STORAGE" -> "penyimpanan TV penuh"
    "INSTALL_FAILED_OLDER_SDK" -> "APK butuh Android yang lebih baru dari TV ini"
    "INSTALL_FAILED_NO_MATCHING_ABIS" -> "APK tidak cocok dengan prosesor TV"
    "INSTALL_PARSE_FAILED_NOT_APK" -> "bukan file APK (mungkin .apks/.xapk, belum didukung)"
    else -> ""
}

class ToolsViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("tvtools", Context.MODE_PRIVATE)
    private val resolver = app.contentResolver

    var ip by mutableStateOf(prefs.getString("ip", "") ?: "")
    var conn by mutableStateOf<Conn>(Conn.Idle)
        private set
    var busy by mutableStateOf(false)
        private set
    var progress by mutableStateOf<String?>(null)
        private set
    var apks by mutableStateOf<List<ApkItem>>(emptyList())
        private set
    var folderName by mutableStateOf<String?>(null)
        private set
    var packages by mutableStateOf<List<PkgItem>>(emptyList())
        private set
    var showSystem by mutableStateOf(false)
    var logLines by mutableStateOf<List<String>>(emptyList())
        private set
    var confirmUninstall by mutableStateOf(false)

    private var signer: FileAdbSigner? = null
    private var manager: AdbSessionManager? = null
    private var session: TvSession? = null

    init {
        prefs.getString("folder", null)?.let { saved ->
            try {
                scanFolder(Uri.parse(saved))
            } catch (e: Exception) {
                prefs.edit().remove("folder").apply()
            }
        }
    }

    private fun log(text: String) {
        val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        logLines = (logLines + "$t  $text").takeLast(200)
    }

    // ---------- koneksi ----------

    fun connect() {
        val raw = ip.trim()
        val host = raw.substringBefore(':')
        val port = raw.substringAfter(':', "5555").toIntOrNull() ?: 0
        if (!IPV4.matches(host) || port !in 1..65535) {
            conn = Conn.Failed("Alamat IP tidak valid. Contoh: 192.168.1.50")
            return
        }
        prefs.edit().putString("ip", raw).apply()
        viewModelScope.launch {
            busy = true
            conn = Conn.Connecting
            try {
                val sig = signer ?: FileAdbSigner.create(getApplication<Application>()).also { signer = it }
                val mgr = manager ?: AdbSessionManager(TcpSocketFactory(), sig).also { manager = it }
                when (val r = mgr.open(Endpoint.PlainTcp(host, port), null) { fp -> conn = Conn.Allow(fp) }) {
                    is OpenResult.Ok -> {
                        session = r.session
                        val id = r.session.identity
                        val title = "${id.model} (${id.device}), Android API ${id.sdk}"
                        conn = Conn.Connected(title)
                        log("Terhubung: $title")
                    }
                    is OpenResult.Failed -> {
                        conn = Conn.Failed(describe(r.error))
                        log("Gagal terhubung: ${describe(r.error)}")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                conn = Conn.Failed(describe(e))
                log("Gagal terhubung: ${describe(e)}")
            } finally {
                busy = false
            }
        }
    }

    // ---------- install APK ----------

    fun setFolder(tree: Uri) {
        try {
            resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
        }
        try {
            scanFolder(tree)
            prefs.edit().putString("folder", tree.toString()).apply()
        } catch (e: Exception) {
            log("Folder tidak bisa dibaca: ${describe(e)}")
        }
    }

    fun rescanFolder() {
        prefs.getString("folder", null)?.let { saved ->
            try {
                scanFolder(Uri.parse(saved))
            } catch (e: Exception) {
                log("Folder tidak bisa dibaca: ${describe(e)}")
            }
        }
    }

    private fun scanFolder(tree: Uri) {
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        val found = ArrayList<ApkItem>()
        resolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
                found += ApkItem(uri, name, if (c.isNull(2)) 0L else c.getLong(2), fromFolder = true)
            }
        }
        val before = apks.associate { it.uri.toString() to it.checked }
        val kept = apks.filter { !it.fromFolder }
        apks = (found.sortedBy { it.name.lowercase() }.map { it.copy(checked = before[it.uri.toString()] == true) } + kept)
        folderName = (tree.lastPathSegment ?: "folder").substringAfterLast(':').ifEmpty { "Penyimpanan internal" }
    }

    fun addPicked(uris: List<Uri>) {
        val have = apks.map { it.uri.toString() }.toSet()
        val added = uris.filter { it.toString() !in have }.map { uri ->
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
            var name = uri.lastPathSegment ?: "file.apk"
            var size = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
            ApkItem(uri, name, size, fromFolder = false, checked = true)
        }
        apks = apks + added
    }

    fun toggleApk(uri: Uri) {
        apks = apks.map { if (it.uri == uri) it.copy(checked = !it.checked) else it }
    }

    fun setAllApks(on: Boolean) {
        apks = apks.map { it.copy(checked = on) }
    }

    fun removeUnchecked() {
        apks = apks.filter { it.fromFolder || it.checked }
    }

    private fun stage(item: ApkItem): BlobRef {
        val out = File(getApplication<Application>().cacheDir, "stage-${System.nanoTime()}.apk")
        val md = MessageDigest.getInstance("SHA-256")
        var total = 0L
        val input = resolver.openInputStream(item.uri) ?: error("File tidak bisa dibuka")
        input.use { src ->
            out.outputStream().use { dst ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = src.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                    dst.write(buf, 0, n)
                    total += n
                }
            }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        return BlobRef(Sha256(hex), total, out.absolutePath)
    }

    fun installSelected() {
        val s = session ?: return
        val chosen = apks.filter { it.checked }
        if (chosen.isEmpty()) {
            log("Pilih APK yang mau dipasang dulu.")
            return
        }
        viewModelScope.launch {
            busy = true
            var ok = 0
            try {
                s.hold().use {
                    for ((i, item) in chosen.withIndex()) {
                        progress = "(${i + 1}/${chosen.size}) ${item.name}"
                        log("Memasang ${item.name} ...")
                        var blob: BlobRef? = null
                        try {
                            val staged = withContext(Dispatchers.IO) { stage(item) }
                            blob = staged
                            val total = staged.size.coerceAtLeast(1)
                            when (val r = s.installStream(staged, staged.size) { sent ->
                                progress = "(${i + 1}/${chosen.size}) ${item.name}: ${sent * 100 / total}%"
                            }) {
                                InstallOutcome.Installed -> {
                                    ok++
                                    log("OK: ${item.name} terpasang")
                                }
                                is InstallOutcome.Failed -> {
                                    val h = hint(r.code)
                                    log("GAGAL: ${item.name}: ${r.code}${if (h.isNotEmpty()) " ($h)" else ""}")
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            log("GAGAL: ${item.name}: ${describe(e)}")
                        } finally {
                            blob?.let { File(it.path).delete() }
                        }
                    }
                }
                log("Selesai: $ok dari ${chosen.size} APK terpasang.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("GAGAL: ${describe(e)}")
            } finally {
                progress = null
                busy = false
            }
        }
    }

    // ---------- uninstall ----------

    fun loadPackages() {
        val s = session ?: return
        viewModelScope.launch {
            busy = true
            progress = "Memuat daftar aplikasi ..."
            try {
                val r = s.exec(sh(if (showSystem) "pm list packages" else "pm list packages -3"))
                val keep = packages.filter { it.checked }.map { it.name }.toSet()
                packages = r.stdout.lineSequence()
                    .map { it.trim().removePrefix("package:") }
                    .filter { PACKAGE_RE.matches(it) || it == "android" }
                    .distinct().sorted()
                    .map { PkgItem(it, locked = it in PROTECTED, checked = it in keep) }
                    .toList()
                log("${packages.size} aplikasi dimuat.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("GAGAL memuat daftar: ${describe(e)}")
            } finally {
                progress = null
                busy = false
            }
        }
    }

    fun togglePackage(name: String) {
        packages = packages.map { if (it.name == name && !it.locked) it.copy(checked = !it.checked) else it }
    }

    fun uninstallSelected() {
        val s = session ?: return
        val chosen = packages.filter { it.checked && !it.locked && PACKAGE_RE.matches(it.name) }.map { it.name }
        if (chosen.isEmpty()) return
        viewModelScope.launch {
            busy = true
            var ok = 0
            try {
                s.hold().use {
                    for ((i, pkg) in chosen.withIndex()) {
                        progress = "(${i + 1}/${chosen.size}) $pkg"
                        try {
                            val r = s.exec(sh("pm uninstall --user 0 $pkg"))
                            if (r.stdout.contains("Success")) {
                                ok++
                                log("OK: $pkg dihapus")
                            } else {
                                log("GAGAL: $pkg: ${(r.stdout + r.stderr).trim().take(120)}")
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            log("GAGAL: $pkg: ${describe(e)}")
                        }
                    }
                }
                log("Selesai: $ok dari ${chosen.size} aplikasi dihapus.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("GAGAL: ${describe(e)}")
            } finally {
                progress = null
                busy = false
            }
            loadPackages()
        }
    }

    override fun onCleared() {
        val m = manager
        if (m != null) CoroutineScope(Dispatchers.IO).launch { runCatching { m.closeAll() } }
        super.onCleared()
    }
}
