package app.fs

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL

class FileServerTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var srv: FileServer
    private lateinit var root: File
    private val data = ByteArray(1000) { (it % 251).toByte() }

    @Before fun up() {
        root = tmp.newFolder("root")
        File(root, "v ideo.mp4").writeBytes(data)
        File(root, "sub").mkdir()
        File(root, "sub/a.txt").writeText("hi")
        tmp.newFolder("root2")
        File(tmp.root, "root2/secret.txt").writeText("x")
        File(tmp.root, "secret.txt").writeText("x")
        srv = FileServer(root, 0).also { it.start() }
    }

    @After fun down() = srv.stop()

    private fun get(path: String, range: String? = null) =
        (URL("http://127.0.0.1:${srv.port}$path").openConnection() as HttpURLConnection).apply {
            range?.let { setRequestProperty("Range", it) }
        }

    private fun body(c: HttpURLConnection) =
        (if (c.responseCode < 400) c.inputStream else c.errorStream).readBytes()

    private fun raw(path: String, method: String = "GET", hdr: String = "", body: String = "") =
        Socket("127.0.0.1", srv.port).use { s ->
            val cl = if (body.isNotEmpty()) "Content-Length: ${body.length}\r\n" else ""
            s.getOutputStream().write("$method $path HTTP/1.1\r\nHost: x\r\n$hdr$cl\r\n$body".toByteArray())
            s.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
        }

    @Test fun rootListing() {
        val h = String(body(get("/")))
        assertTrue(h.contains("/v%20ideo.mp4"))
        assertTrue(h.contains("/sub/"))
    }

    @Test fun subdirListing() = assertTrue(String(body(get("/sub/"))).contains("/sub/a.txt"))

    @Test fun fullDownload() {
        val c = get("/v%20ideo.mp4")
        assertEquals(200, c.responseCode)
        assertEquals("video/mp4", c.contentType)
        assertArrayEquals(data, body(c))
    }

    @Test fun rangeMiddle() {
        val c = get("/v%20ideo.mp4", "bytes=10-19")
        assertEquals(206, c.responseCode)
        assertEquals("bytes 10-19/1000", c.getHeaderField("Content-Range"))
        assertArrayEquals(data.copyOfRange(10, 20), body(c))
    }

    @Test fun rangeOpenEnd() {
        val c = get("/v%20ideo.mp4", "bytes=990-")
        assertEquals(206, c.responseCode)
        assertArrayEquals(data.copyOfRange(990, 1000), body(c))
    }

    @Test fun rangeSuffix() {
        val c = get("/v%20ideo.mp4", "bytes=-5")
        assertEquals(206, c.responseCode)
        assertArrayEquals(data.copyOfRange(995, 1000), body(c))
    }

    @Test fun rangeBeyondEnd() = assertEquals(416, get("/v%20ideo.mp4", "bytes=5000-").responseCode)

    @Test fun missingIs404() = assertEquals(404, get("/nope").responseCode)

    @Test fun optionsAdvertisesDav() {
        val r = raw("/", "OPTIONS")
        assertTrue(r.startsWith("HTTP/1.1 200"))
        assertTrue(r.contains("DAV: 1"))
        assertTrue(r.contains("Allow: OPTIONS, GET, HEAD, PROPFIND"))
        assertFalse(r.contains("PUT"))
    }

    @Test fun propfindDepth1() {
        val r = raw("/", "PROPFIND", "Depth: 1\r\n")
        assertTrue(r.startsWith("HTTP/1.1 207"))
        assertTrue(r.contains("<D:href>/v%20ideo.mp4</D:href>"))
        assertTrue(r.contains("<D:getcontentlength>1000</D:getcontentlength>"))
        assertTrue(r.contains("<D:collection/>"))
    }

    @Test fun propfindDepth0() = assertFalse(raw("/", "PROPFIND", "Depth: 0\r\n").contains("ideo.mp4"))

    @Test fun propfindMissingIs404() = assertTrue(raw("/nope", "PROPFIND", "Depth: 0\r\n").startsWith("HTTP/1.1 404"))

    @Test fun headHasNoBody() {
        val r = raw("/v%20ideo.mp4", "HEAD")
        assertTrue(r.startsWith("HTTP/1.1 200"))
        assertTrue(r.contains("Content-Length: 1000"))
        assertEquals("", r.substringAfter("\r\n\r\n"))
    }

    @Test fun writeMethodsAreRejected() {
        for (m in listOf("PUT", "MKCOL", "DELETE", "MOVE", "COPY", "POST", "PROPPATCH", "LOCK")) {
            val r = raw("/new/a.txt", m, body = "hello")
            assertTrue("$m -> $r", r.startsWith("HTTP/1.1 405"))
            assertTrue(r.contains("Allow: OPTIONS, GET, HEAD, PROPFIND"))
        }
        assertFalse(File(root, "new").exists())
    }

    @Test fun existingFilesAreNeverTouched() {
        for (m in listOf("PUT", "DELETE", "MOVE"))
            assertTrue(raw("/sub/a.txt", m, body = "evil").startsWith("HTTP/1.1 405"))
        assertEquals("hi", File(root, "sub/a.txt").readText())
        assertArrayEquals(data, File(root, "v ideo.mp4").readBytes())
    }

    @Test fun writeOutsideRootForbidden() {
        for (m in listOf("PUT", "MKCOL", "DELETE"))
            for (p in listOf("/../evil.txt", "/%2e%2e/evil.txt", "/../root2/evil.txt", "/sub/../../evil.txt"))
                assertTrue("$m $p", raw(p, m, body = "x").startsWith("HTTP/1.1 403"))
        assertFalse(File(tmp.root, "evil.txt").exists() || File(tmp.root, "root2/evil.txt").exists())
    }

    @Test fun pageIsDarkWithoutUploadForm() {
        val h = String(body(get("/")))
        assertTrue(h.contains("background:#000"))
        assertFalse(h.contains("<input"))
        assertFalse(h.contains("webkitdirectory"))
        assertFalse(h.contains("<script"))
    }

    @Test fun headOnDirectoryHasNoBody() {
        val r = raw("/", "HEAD")
        assertTrue(r.startsWith("HTTP/1.1 200"))
        assertEquals("", r.substringAfter("\r\n\r\n"))
    }

    @Test fun malformedRequestLineIs400() =
        Socket("127.0.0.1", srv.port).use { s ->
            s.getOutputStream().write("GARBAGE\r\n\r\n".toByteArray())
            assertTrue(s.getInputStream().readBytes().toString(Charsets.ISO_8859_1).startsWith("HTTP/1.1 400"))
        }

    @Test fun oversizedHeaderLineIsDropped() =
        Socket("127.0.0.1", srv.port).use { s ->
            s.getOutputStream().write(("GET / HTTP/1.1\r\nX: " + "a".repeat(20000) + "\r\n\r\n").toByteArray())
            // Sunucu bağlantıyı keser; okuma sırasında "reset" olabilir, ikisi de kabul.
            val r = runCatching { s.getInputStream().readBytes().toString(Charsets.ISO_8859_1) }.getOrDefault("")
            assertFalse(r.startsWith("HTTP/1.1 200"))
        }

    @Test fun parallelDownloadsWork() {
        val bad = java.util.concurrent.atomic.AtomicInteger()
        val ts = List(12) { Thread { if (!body(get("/v%20ideo.mp4")).contentEquals(data)) bad.incrementAndGet() } }
        ts.forEach { it.start() }
        ts.forEach { it.join() }
        assertEquals(0, bad.get())
    }

    @Test fun stopClosesActiveConnections() {
        val s = Socket("127.0.0.1", srv.port)
        s.soTimeout = 5000
        Thread.sleep(200)
        srv.stop()
        assertEquals(-1, s.getInputStream().read())
        s.close()
    }

    @Test fun traversalIsForbidden() {
        for (p in listOf("/../secret.txt", "/%2e%2e/secret.txt", "/../root2/secret.txt", "/sub/../../secret.txt"))
            assertTrue(p, raw(p).startsWith("HTTP/1.1 403"))
    }

    @Test fun stopClosesPort() {
        val p = srv.port
        srv.stop()
        try { Socket("127.0.0.1", p).close(); fail("port still open") } catch (_: IOException) {}
    }
}
