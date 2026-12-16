package app.lekha.core.mac

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MacLinkTest {
    @Test
    fun `a tailscale name is accepted with or without a port`() {
        assertEquals(MacAddress("my-mac.tail1a2b.ts.net", 8787), MacAddress.parse("my-mac.tail1a2b.ts.net"))
        assertEquals(MacAddress("my-mac.tail1a2b.ts.net", 9000), MacAddress.parse(" My-Mac.tail1a2b.ts.net:9000/ "))
        assertEquals("http://m.t.ts.net:8787", MacAddress.parse("m.t.ts.net")?.baseUrl)
    }

    @Test
    fun `anything that is not a tailscale name is refused`() {
        assertNull(MacAddress.parse("192.168.1.5"))
        assertNull(MacAddress.parse("100.101.102.103:8787"))
        assertNull(MacAddress.parse("example.com"))
        assertNull(MacAddress.parse("evil.com/x.ts.net"))
        assertNull(MacAddress.parse("http://my-mac.t.ts.net"))
        assertNull(MacAddress.parse("my-mac.t.ts.net:abc"))
        assertNull(MacAddress.parse("my-mac.t.ts.net:0"))
        assertNull(MacAddress.parse("ts.net"))
        assertNull(MacAddress.parse(""))
    }

    @Test
    fun `home network addresses are accepted, public ones are not`() {
        assertEquals(MacAddress("192.168.88.2", 8787), MacAddress.parseLocal("192.168.88.2"))
        assertEquals(MacAddress("10.0.0.5", 9000), MacAddress.parseLocal("10.0.0.5:9000"))
        assertEquals(MacAddress("172.20.1.1", 8787), MacAddress.parseLocal("172.20.1.1"))
        assertEquals(
            MacAddress("abhisheks-macbook-pro.local", 8787),
            MacAddress.parseLocal("Abhisheks-MacBook-Pro.local")
        )
        assertNull(MacAddress.parseLocal("8.8.8.8"))
        assertNull(MacAddress.parseLocal("172.32.0.1"))
        assertNull(MacAddress.parseLocal("192.168.300.1"))
        assertNull(MacAddress.parseLocal("example.com"))
        assertNull(MacAddress.parseLocal("192.168.1.1:99999"))
        assertNull(MacAddress.parseLocal(""))
    }

    @Test
    fun `the proof matches the server's`() {
        // Same value the server's test computes with HMAC-SHA256.
        val proof = MacLink.proof("secret", "abcdefgh12345678")
        assertEquals("9ed9a2ce2c4d756b0b2ffdccc832f5827b93fe5b68d6e6690b1806841e5341e6", proof)
        assertTrue(MacLink.verifyHello("""{"proof": "$proof"}""", "secret", "abcdefgh12345678"))
        assertFalse(MacLink.verifyHello("""{"proof": "$proof"}""", "other", "abcdefgh12345678"))
        assertFalse(MacLink.verifyHello("""{"proof": "$proof"}""", "secret", "another-nonce-1234"))
        assertFalse(MacLink.verifyHello("nope", "secret", "abcdefgh12345678"))
    }

    @Test
    fun `results are read`() {
        val body = """{"now": 100.5, "results": [
            {"id": "2026-12-15_1000", "title": "t", "status": "done", "error": "", "finished": 99.0,
             "transcript": "[00:00] hi", "notes_text": "LEKHA-NOTES v1"},
            {"id": "b", "status": "failed", "error": "notes: X", "finished": 98.0}]}"""
        val parsed = assertNotNull(MacLink.parseResults(body))
        assertEquals(100.5, parsed.now)
        assertEquals(2, parsed.results.size)
        assertTrue(parsed.results[0].done)
        assertEquals("[00:00] hi", parsed.results[0].transcript)
        assertFalse(parsed.results[1].done)
        assertEquals("notes: X", parsed.results[1].error)
        assertEquals("", parsed.results[1].notesText)
    }

    @Test
    fun `a reply that is not the server's is refused`() {
        assertNull(MacLink.parseResults("<html>"))
        assertNull(MacLink.parseResults("""{"results": []}"""))
        assertNull(MacLink.parseStatus("nope"))
        assertEquals("queued", MacLink.parseStatus("""{"id":"a","status":"queued"}"""))
    }

    @Test
    fun `ids match the server's rule`() {
        assertTrue(MacLink.isValidId("2026-12-15_100000"))
        assertFalse(MacLink.isValidId("a b"))
        assertFalse(MacLink.isValidId(""))
        assertFalse(MacLink.isValidId("x".repeat(65)))
    }
}
