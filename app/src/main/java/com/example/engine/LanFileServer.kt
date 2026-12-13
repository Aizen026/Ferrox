package com.example.engine

import com.example.model.LanServerState
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class QrMatrix(
    val size: Int,
    val bits: BooleanArray
)

/**
 * Lightweight, zero-cloud Local Wi-Fi / LAN HTTP File Transfer Server.
 * Serves the active folder over local Wi-Fi so any PC, phone, or tablet browser
 * can browse, download, and upload files directly without cables or external servers.
 */
class LanFileServer(
    private val onFilesChanged: () -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var sharedRoot: File = File("/")

    private val _state = MutableStateFlow(LanServerState())
    val state: StateFlow<LanServerState> = _state.asStateFlow()

    fun start(rootDir: File, preferredPort: Int = 8080) {
        if (_state.value.isRunning) {
            sharedRoot = rootDir
            _state.update { it.copy(rootPath = rootDir.absolutePath) }
            appendLog("Switched shared folder -> ${rootDir.name}")
            return
        }
        sharedRoot = rootDir
        acceptJob = scope.launch {
            var boundSocket: ServerSocket? = null
            var boundPort = preferredPort
            for (candidatePort in preferredPort..(preferredPort + 9)) {
                val attempt = runCatching { ServerSocket(candidatePort) }.getOrNull()
                if (attempt != null) {
                    boundSocket = attempt
                    boundPort = candidatePort
                    break
                }
            }
            if (boundSocket == null) {
                appendLog("ERROR: No free port in $preferredPort..${preferredPort + 9}")
                return@launch
            }
            serverSocket = boundSocket
            val ip = resolveLocalIpv4Address() ?: "127.0.0.1"
            val url = "http://$ip:$boundPort"
            _state.value = LanServerState(
                isRunning = true,
                url = url,
                port = boundPort,
                rootPath = rootDir.absolutePath,
                recentLogs = listOf("${nowTime()} START $url (${rootDir.name})")
            )

            while (isActive && !boundSocket.isClosed) {
                val client = try {
                    boundSocket.accept()
                } catch (_: IOException) {
                    break
                }
                launch {
                    handleClient(client)
                }
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        val prevLogs = _state.value.recentLogs
        _state.value = LanServerState(
            isRunning = false,
            url = "",
            port = 8080,
            rootPath = "",
            recentLogs = (listOf("${nowTime()} STOP Server stopped") + prevLogs).take(30)
        )
    }

    fun shutdown() {
        stop()
        scope.cancel()
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 30_000
            val input = BufferedInputStream(client.getInputStream(), 64 * 1024)
            val output = BufferedOutputStream(client.getOutputStream(), 64 * 1024)

            val requestLine = readLineCrLf(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase(Locale.US)
            val rawTarget = parts[1]

            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = readLineCrLf(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim().lowercase(Locale.US)
                    val value = line.substring(colon + 1).trim()
                    headers[key] = value
                }
            }

            val pathPart = rawTarget.substringBefore('?')
            val queryParams = parseQueryParams(rawTarget.substringAfter('?', ""))
            val clientIp = client.inetAddress?.hostAddress ?: "client"

            when {
                method == "GET" && (pathPart == "/" || pathPart == "/browse") -> {
                    val relDir = queryParams["dir"].orEmpty()
                    val dir = resolveSafeChild(sharedRoot, relDir)
                    if (dir == null || !dir.exists() || !dir.isDirectory) {
                        sendTextResponse(output, 404, "Not Found", "Folder not found.")
                    } else {
                        appendLog("GET $clientIp /${relDir.trimStart('/')}")
                        val html = buildDirectoryHtml(dir, relDir)
                        sendHtmlResponse(output, html)
                    }
                }
                method == "GET" && pathPart == "/download" -> {
                    val relPath = queryParams["path"].orEmpty()
                    val file = resolveSafeChild(sharedRoot, relPath)
                    if (file == null || !file.exists() || !file.isFile) {
                        sendTextResponse(output, 404, "Not Found", "File not found.")
                    } else {
                        appendLog("DL  $clientIp ${file.name}")
                        sendFileDownload(output, file)
                    }
                }
                method == "POST" && pathPart == "/upload" -> {
                    val relDir = queryParams["dir"].orEmpty()
                    val targetDir = resolveSafeChild(sharedRoot, relDir)?.takeIf { it.isDirectory } ?: sharedRoot
                    val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L
                    val rawFileName = queryParams["name"].orEmpty()
                    if (rawFileName.isNotBlank() && contentLength >= 0L) {
                        val safeName = FileSystemEngine.sanitizeFileName(rawFileName)
                        val destFile = FileSystemEngine.resolveUniqueFile(targetDir, safeName)
                        streamFixedLengthToFile(input, destFile, contentLength)
                        appendLog("UP  $clientIp ${destFile.name} (${FileSystemEngine.formatBytes(destFile.length())})")
                        onFilesChanged()
                        sendTextResponse(output, 200, "OK", "Uploaded ${destFile.name}")
                    } else {
                        sendTextResponse(output, 400, "Bad Request", "Missing filename or content length.")
                    }
                }
                else -> {
                    sendTextResponse(output, 404, "Not Found", "Unknown endpoint.")
                }
            }
        }
    }

    private fun streamFixedLengthToFile(input: BufferedInputStream, destFile: File, contentLength: Long) {
        FileOutputStream(destFile).use { out ->
            val buf = ByteArray(32 * 1024)
            var remaining = contentLength
            while (remaining > 0L) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val read = input.read(buf, 0, toRead)
                if (read <= 0) break
                out.write(buf, 0, read)
                remaining -= read
            }
        }
    }

    private fun sendFileDownload(output: BufferedOutputStream, file: File) {
        val mime = FileSystemEngine.guessMimeType(file.name)
        val encodedName = URLEncoder.encode(file.name, "UTF-8").replace("+", "%20")
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Content-Length: ${file.length()}\r\n")
            append("Content-Disposition: attachment; filename*=UTF-8''$encodedName\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                output.write(buf, 0, read)
            }
        }
        output.flush()
    }

    private fun sendHtmlResponse(output: BufferedOutputStream, html: String) {
        val body = html.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        output.write(body)
        output.flush()
    }

    private fun sendTextResponse(output: BufferedOutputStream, statusCode: Int, statusText: String, bodyText: String) {
        val body = bodyText.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        output.write(body)
        output.flush()
    }

    private fun buildDirectoryHtml(dir: File, relDir: String): String {
        val cleanRel = relDir.trim('/')
        val children = dir.listFiles()
            ?.filter { !it.name.startsWith(".") }
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            .orEmpty()

        val rows = buildString {
            if (cleanRel.isNotEmpty()) {
                val parentRel = cleanRel.substringBeforeLast('/', "")
                val encodedParent = URLEncoder.encode(parentRel, "UTF-8")
                append("<tr><td><a href=\"/browse?dir=$encodedParent\">.. (Parent folder)</a></td><td>Folder</td><td></td></tr>")
            }
            children.forEach { child ->
                val childRel = if (cleanRel.isEmpty()) child.name else "$cleanRel/${child.name}"
                val encodedRel = URLEncoder.encode(childRel, "UTF-8")
                val safeName = escapeHtml(child.name)
                if (child.isDirectory) {
                    append("<tr><td><a class=\"dir\" href=\"/browse?dir=$encodedRel\">&#128193; $safeName</a></td><td>Folder</td><td></td></tr>")
                } else {
                    val size = FileSystemEngine.formatBytes(child.length())
                    append("<tr><td><a href=\"/download?path=$encodedRel\">&#128196; $safeName</a></td><td>$size</td><td><a class=\"btn\" href=\"/download?path=$encodedRel\">Download</a></td></tr>")
                }
            }
        }

        val encodedDir = URLEncoder.encode(cleanRel, "UTF-8")
        val titlePath = escapeHtml(if (cleanRel.isEmpty()) sharedRoot.name else "${sharedRoot.name}/$cleanRel")
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width,initial-scale=1"/>
            <title>Ferrox Wi-Fi Transfer — $titlePath</title>
            <style>
            body{margin:0;background:#101216;color:#ECEFF4;font-family:system-ui,-apple-system,sans-serif;padding:20px}
            .wrap{max-width:860px;margin:0 auto}
            h1{font-size:20px;margin:0 0 6px;color:#F08050}
            .sub{font-size:13px;color:#9BA3B0;margin-bottom:18px;font-family:monospace}
            .upload{background:#181B22;border:1px solid #2A303C;border-radius:14px;padding:16px;margin-bottom:18px;display:flex;gap:10px;align-items:center;flex-wrap:wrap}
            input[type=file]{color:#ECEFF4;flex:1}
            button,.btn{background:#F08050;color:#140905;border:none;border-radius:10px;padding:8px 14px;font-weight:700;cursor:pointer;text-decoration:none;font-size:13px}
            table{width:100%;border-collapse:collapse;background:#181B22;border-radius:14px;overflow:hidden}
            th,td{padding:12px 14px;text-align:left;border-bottom:1px solid #252A34;font-size:14px}
            th{color:#9BA3B0;font-size:12px;text-transform:uppercase;letter-spacing:.04em}
            a{color:#ECEFF4;text-decoration:none}
            a.dir{color:#F08050;font-weight:600}
            #status{font-size:13px;color:#52D69A;margin-left:8px}
            </style>
            </head>
            <body>
            <div class="wrap">
              <h1>Ferrox Local Wi-Fi Transfer</h1>
              <div class="sub">Folder: /$titlePath</div>
              <div class="upload">
                <input id="fileInput" type="file" multiple/>
                <button onclick="uploadFiles()">Upload to Phone</button>
                <span id="status"></span>
              </div>
              <table>
                <thead><tr><th>Name</th><th>Size</th><th>Action</th></tr></thead>
                <tbody>$rows</tbody>
              </table>
            </div>
            <script>
            async function uploadFiles(){
              const input=document.getElementById('fileInput');
              const status=document.getElementById('status');
              if(!input.files.length){status.textContent='Pick a file first.';return;}
              for(let i=0;i<input.files.length;i++){
                const f=input.files[i];
                status.textContent='Uploading '+f.name+' ('+(i+1)+'/'+input.files.length+')...';
                const res=await fetch('/upload?dir=$encodedDir&name='+encodeURIComponent(f.name),{method:'POST',body:f});
                if(!res.ok){status.textContent='Upload failed for '+f.name;return;}
              }
              status.textContent='Upload complete! Refreshing...';
              setTimeout(()=>location.reload(),600);
            }
            </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun resolveSafeChild(root: File, relative: String): File? {
        val rootCanonical = runCatching { root.canonicalPath }.getOrNull() ?: return null
        val cleaned = relative.replace('\\', '/').trimStart('/')
        val candidate = if (cleaned.isEmpty()) root else File(root, cleaned)
        val candCanonical = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        return if (candCanonical == rootCanonical || candCanonical.startsWith(rootCanonical + File.separator)) {
            candidate
        } else {
            null
        }
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        query.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    private fun readLineCrLf(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (out.size() == 0) null else out.toString("UTF-8")
            }
            if (b == '\n'.code) {
                val bytes = out.toByteArray()
                val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.UTF_8)
            }
            out.write(b)
            prev = b
        }
    }

    private fun escapeHtml(raw: String): String =
        raw.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

    private fun appendLog(entry: String) {
        val line = "${nowTime()} $entry"
        _state.update { current ->
            current.copy(recentLogs = (listOf(line) + current.recentLogs).take(30))
        }
    }

    private fun nowTime(): String = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    companion object {
        fun resolveLocalIpv4Address(): String? {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                val candidates = mutableListOf<Pair<String, String>>()
                for (iface in interfaces) {
                    if (!iface.isUp || iface.isLoopback) continue
                    for (addr in iface.inetAddresses.toList()) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val host = addr.hostAddress ?: continue
                            candidates += iface.name.lowercase(Locale.US) to host
                        }
                    }
                }
                candidates.firstOrNull { it.first.startsWith("wlan") }?.second
                    ?: candidates.firstOrNull { it.first.startsWith("ap") }?.second
                    ?: candidates.firstOrNull()?.second
            }.getOrNull()
        }

        fun generateQrMatrix(content: String): QrMatrix? {
            if (content.isBlank()) return null
            return runCatching {
                val hints = mapOf(EncodeHintType.MARGIN to 1)
                val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
                val w = matrix.width
                val bits = BooleanArray(w * w)
                for (y in 0 until w) {
                    for (x in 0 until w) {
                        bits[y * w + x] = matrix[x, y]
                    }
                }
                QrMatrix(size = w, bits = bits)
            }.getOrNull()
        }
    }
}
