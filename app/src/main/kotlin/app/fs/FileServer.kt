package app.fs

import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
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
        val inp = BufferedInputStream(s.getInputStream(), 65536)
        val req = line(inp)!!.split(" ")
        val h = HashMap<String, String>()
        while (true) {
            val l = line(inp)
            if (l.isNullOrEmpty()) break
            h[l.substringBefore(':').lowercase()] = l.substringAfter(':').trim()
        }
        val m = req[0]
        val len = h["content-length"]?.toLongOrNull() ?: -1
        val out = s.getOutputStream()
        val path = try { URI(req[1]).path } catch (_: Exception) { null }
        val f = path?.let { File(base, it).canonicalFile }
        val ok = f != null && m == "PUT" && len >= 0 && inside(f) && !f.isDirectory
        if (!ok) drain(inp, maxOf(len, 0))
        when {
            m == "OPTIONS" -> head(out, "200 OK", "text/plain", 0, "DAV: 1\r\nAllow: OPTIONS, GET, HEAD, PROPFIND, PUT, MKCOL\r\n")
            f == null -> text(out, "400 Bad Request", "bad request")
            !inside(f) -> text(out, "403 Forbidden", "forbidden")
            m == "PUT" || m == "MKCOL" -> write(inp, out, m, f, len)
            m == "PROPFIND" -> if (f.exists()) propfind(out, f, h["depth"]) else text(out, "404 Not Found", "not found")
            m != "GET" && m != "HEAD" -> text(out, "405 Method Not Allowed", "")
            !f.exists() -> text(out, "404 Not Found", "not found")
            f.isDirectory -> text(out, "200 OK", listing(f, path.orEmpty()))
            else -> sendFile(out, f, h["range"], m == "HEAD")
        }
    } catch (_: Exception) {}

    private fun listing(dir: File, path: String): String {
        val d = path.trimEnd('/')
        val rows = dir.listFiles().orEmpty().sortedBy { it.name.lowercase() }.joinToString("") {
            val n = it.name + if (it.isDirectory) "/" else ""
            "<a href=\"${enc("$d/$n")}\">${esc(n)}</a><br>"
        }
        return PAGE + rows
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%2F", "/")

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")

    private fun inside(f: File) = f == base || f.path.startsWith(base.path + File.separator)

    private fun line(i: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = i.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
        }
    }

    private fun drain(i: InputStream, n: Long) {
        var left = n
        while (left > 0) {
            val k = i.skip(left)
            if (k > 0) left -= k else if (i.read() < 0) break else left--
        }
    }

    private fun write(inp: InputStream, out: OutputStream, m: String, f: File, len: Long) {
        if (m == "MKCOL")
            return if (f.exists()) text(out, "405 Method Not Allowed", "exists")
            else if (f.mkdirs()) text(out, "201 Created", "")
            else text(out, "409 Conflict", "")
        if (len < 0) return text(out, "411 Length Required", "")
        if (f.isDirectory) return text(out, "405 Method Not Allowed", "directory")
        val existed = f.exists()
        f.parentFile?.mkdirs()
        var left = len
        try {
            f.outputStream().use { o ->
                val buf = ByteArray(65536)
                while (left > 0) {
                    val n = inp.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) break
                    o.write(buf, 0, n)
                    left -= n
                }
            }
        } catch (e: IOException) { f.delete(); throw e }
        if (left > 0) { f.delete(); return }
        text(out, if (existed) "204 No Content" else "201 Created", "")
    }

    private fun propfind(out: OutputStream, f: File, depth: String?) {
        val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }
        val items = if (f.isDirectory && depth != "0") listOf(f) + f.listFiles().orEmpty() else listOf(f)
        val xml = items.joinToString("", "<?xml version=\"1.0\" encoding=\"utf-8\"?><D:multistatus xmlns:D=\"DAV:\">", "</D:multistatus>") {
            val rel = it.relativeTo(base).path
            val href = enc("/$rel" + if (it.isDirectory && rel.isNotEmpty()) "/" else "")
            val kind = if (it.isDirectory) "<D:resourcetype><D:collection/></D:resourcetype>"
                else "<D:resourcetype/><D:getcontentlength>${it.length()}</D:getcontentlength><D:getcontenttype>${mime(it.name)}</D:getcontenttype>"
            "<D:response><D:href>$href</D:href><D:propstat><D:prop><D:displayname>${esc(it.name)}</D:displayname>$kind" +
                "<D:getlastmodified>${fmt.format(Date(it.lastModified()))}</D:getlastmodified></D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>"
        }
        text(out, "207 Multi-Status", xml, type = "application/xml; charset=utf-8")
    }

    private fun sendFile(out: OutputStream, f: File, range: String?, headOnly: Boolean) {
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
        if (headOnly) return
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

    private fun text(out: OutputStream, code: String, body: String, extra: String = "", type: String = "text/html; charset=utf-8") {
        val b = body.toByteArray()
        head(out, code, type, b.size.toLong(), extra)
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

    private companion object {
        const val PAGE = "<meta charset=utf-8><meta name=viewport content='width=device-width'>" +
            "<style>body{background:#000;color:#fff;font:18px sans-serif}a{color:#fff;line-height:2}</style>" +
            "Dosya <input type=file id=f multiple> Klasör <input type=file id=d webkitdirectory> " +
            "<button onclick=up()>Yükle (bu klasöre)</button> <span id=s></span><hr>" +
            "<script>async function up(){const b=(location.pathname+'/').replace('//','/');for(const i of [f,d])for(const x of i.files){s.textContent=x.name;" +
            "const r=await fetch(b+(x.webkitRelativePath||x.name).split('/').map(encodeURIComponent).join('/'),{method:'PUT',body:x});" +
            "if(!r.ok){s.textContent='Hata '+r.status;return}}s.textContent='Bitti';location.reload()}</script>"
    }
}
