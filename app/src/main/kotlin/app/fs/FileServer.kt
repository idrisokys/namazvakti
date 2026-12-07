package app.fs

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.Executors

class FileServer(root: File, port: Int = 8080) {
    private val base = root.canonicalFile
    private val ss = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(port)) }
    private val pool = Executors.newCachedThreadPool()
    val port get() = ss.localPort

    fun start() = pool.execute {
        while (!ss.isClosed) try {
            val s = ss.accept()
            pool.execute { s.use { handle(it) } }
        } catch (_: IOException) {}
    }

    fun stop() { ss.close(); pool.shutdownNow() }

    private fun handle(s: Socket) = try {
        s.soTimeout = 30000
        val inp = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val req = inp.readLine().split(" ")
        var range: String? = null
        while (true) {
            val l = inp.readLine()
            if (l.isNullOrEmpty()) break
            if (l.startsWith("range:", true)) range = l.substring(6).trim()
        }
        val out = s.getOutputStream()
        val path = try { URI(req[1]).path } catch (_: Exception) { null }
        val f = path?.let { File(base, it).canonicalFile }
        when {
            f == null -> text(out, "400 Bad Request", "bad request")
            f != base && !f.path.startsWith(base.path + File.separator) -> text(out, "403 Forbidden", "forbidden")
            !f.exists() -> text(out, "404 Not Found", "not found")
            f.isDirectory -> text(out, "200 OK", listing(f, path.orEmpty()))
            else -> sendFile(out, f, range)
        }
    } catch (_: Exception) {}

    private fun listing(dir: File, path: String): String {
        val d = path.trimEnd('/')
        val rows = dir.listFiles().orEmpty().sortedBy { it.name.lowercase() }.joinToString("") {
            val n = it.name + if (it.isDirectory) "/" else ""
            val href = URLEncoder.encode("$d/$n", "UTF-8").replace("+", "%20").replace("%2F", "/")
            "<a href=\"$href\">${n.replace("&", "&amp;").replace("<", "&lt;")}</a><br>"
        }
        return "<meta name=viewport content='width=device-width'>$rows"
    }

    private fun sendFile(out: OutputStream, f: File, range: String?) {
        val len = f.length()
        var a = 0L
        var b = len - 1
        var code = "200 OK"
        var extra = ""
        val p = range?.removePrefix("bytes=")?.split("-")
        if (p != null && p.size == 2) {
            val x = p[0].toLongOrNull()
            val y = p[1].toLongOrNull()
            if (x == null) a = maxOf(0, len - (y ?: 0)) else { a = x; if (y != null) b = minOf(y, b) }
            if (a > b) return text(out, "416 Range Not Satisfiable", "", "Content-Range: bytes */$len\r\n")
            code = "206 Partial Content"
            extra = "Content-Range: bytes $a-$b/$len\r\n"
        }
        head(out, code, mime(f.name), b - a + 1, extra)
        RandomAccessFile(f, "r").use { r ->
            r.seek(a)
            var left = b - a + 1
            val buf = ByteArray(65536)
            while (left > 0) {
                val n = r.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                out.write(buf, 0, n)
                left -= n
            }
        }
    }

    private fun head(out: OutputStream, code: String, type: String, len: Long, extra: String = "") =
        out.write("HTTP/1.1 $code\r\nContent-Type: $type\r\nContent-Length: $len\r\nAccept-Ranges: bytes\r\nConnection: close\r\n$extra\r\n".toByteArray())

    private fun text(out: OutputStream, code: String, body: String, extra: String = "") {
        val b = body.toByteArray()
        head(out, code, "text/html; charset=utf-8", b.size.toLong(), extra)
        out.write(b)
    }

    private fun mime(n: String) = when (n.substringAfterLast('.').lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mp3" -> "audio/mpeg"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        else -> "application/octet-stream"
    }
}
