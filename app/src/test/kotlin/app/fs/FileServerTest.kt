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

    @Test fun putCreatesFileAndFolders() {
        assertTrue(raw("/new/a/b.txt", "PUT", body = "hello").startsWith("HTTP/1.1 201"))
        assertEquals("hello", File(root, "new/a/b.txt").readText())
        assertTrue(raw("/new/a/b.txt", "PUT", body = "bye").startsWith("HTTP/1.1 204"))
        assertEquals("bye", File(root, "new/a/b.txt").readText())
    }

    @Test fun putOutsideRootForbidden() {
        for (p in listOf("/../evil.txt", "/%2e%2e/evil.txt", "/../root2/evil.txt", "/sub/../../evil.txt"))
            assertTrue(p, raw(p, "PUT", body = "x").startsWith("HTTP/1.1 403"))
        assertFalse(File(tmp.root, "evil.txt").exists() || File(tmp.root, "root2/evil.txt").exists())
    }

    @Test fun mkcol() {
        assertTrue(raw("/d", "MKCOL").startsWith("HTTP/1.1 201"))
        assertTrue(File(root, "d").isDirectory)
        assertTrue(raw("/d", "MKCOL").startsWith("HTTP/1.1 405"))
        assertTrue(raw("/../d", "MKCOL").startsWith("HTTP/1.1 403"))
    }

    @Test fun unknownMethodIs405() = assertTrue(raw("/", "DELETE").startsWith("HTTP/1.1 405"))

    @Test fun pageIsDarkWithFolderUpload() {
        val h = String(body(get("/")))
        assertTrue(h.contains("background:#000"))
        assertTrue(h.contains("webkitdirectory"))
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
