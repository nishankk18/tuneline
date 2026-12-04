package io.github.nishankk18.tuneline.provider

import io.github.nishankk18.tuneline.data.repo.ParentalControl
import io.github.nishankk18.tuneline.provider.stalker.PortalDiscovery
import io.github.nishankk18.tuneline.provider.stalker.StalkerIdentity
import io.github.nishankk18.tuneline.provider.stalker.extractStreamUrl
import io.github.nishankk18.tuneline.provider.xtream.XtreamCredentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderHelpersTest {
    @Test fun macNormalisation() {
        assertEquals("00:1A:79:AB:CD:EF", StalkerIdentity.normalizeMac("00-1a-79-ab-cd-ef"))
        assertEquals("00:1A:79:AB:CD:EF", StalkerIdentity.normalizeMac("001A79ABCDEF"))
        assertTrue(StalkerIdentity.isValidMac("00:1a:79:ab:cd:ef"))
        assertFalse(StalkerIdentity.isValidMac("00:1A:79:"))
    }

    @Test fun identityIsDeterministicAndOverridable() {
        val a = StalkerIdentity.derive("00:1A:79:00:00:01")
        val b = StalkerIdentity.derive("00:1a:79:00:00:01")
        assertEquals(a, b)
        assertEquals(13, a.serial.length)
        assertEquals(64, a.deviceId.length)
        assertEquals(a.deviceId, a.deviceId2)
        val o = StalkerIdentity.derive("00:1A:79:00:00:01", serial = "SN123", deviceId = "D1", signature = "SIG")
        assertEquals("SN123", o.serial)
        assertEquals("D1", o.deviceId2) // device_id2 follows device_id when only that is given
        assertEquals("SIG", o.signature)
    }

    @Test fun portalCandidates() {
        assertEquals(
            listOf("http://p.tv:8080/portal.php", "http://p.tv:8080/stalker_portal/server/load.php", "http://p.tv:8080/server/load.php"),
            PortalDiscovery.candidates("p.tv:8080/c/"),
        )
        assertEquals(
            listOf("http://p.tv/stalker_portal/server/load.php", "http://p.tv/portal.php"),
            PortalDiscovery.candidates("http://p.tv/stalker_portal/c/index.html"),
        )
        assertEquals(listOf("http://p.tv/x/portal.php"), PortalDiscovery.candidates("http://p.tv/x/portal.php"))
        assertEquals("http://p.tv/stalker_portal/c/", PortalDiscovery.refererFor("http://p.tv/stalker_portal/server/load.php"))
        assertEquals("http://p.tv/c/", PortalDiscovery.refererFor("http://p.tv/portal.php"))
    }

    @Test fun stalkerCmdPrefixes() {
        assertEquals("http://s/x.ts?play_token=1", extractStreamUrl("ffmpeg http://s/x.ts?play_token=1"))
        assertEquals("http://s/y", extractStreamUrl("auto http://s/y"))
        assertEquals("http://s/z", extractStreamUrl("http://s/z"))
        assertEquals(null, extractStreamUrl(""))
    }

    @Test fun xtreamCredentialsFromAnyInput() {
        val a = XtreamCredentials.from("http://host:8080/get.php?username=u1&password=p1&type=m3u_plus", "", "")
        assertEquals(XtreamCredentials("http://host:8080", "u1", "p1"), a)
        val b = XtreamCredentials.from("host.tv", "u", "p")
        assertEquals("http://host.tv", b.base)
        val c = XtreamCredentials.from("https://host.tv:443/player_api.php", "u", "p")
        assertEquals("https://host.tv", c.base)
    }

    @Test fun adultDetection() {
        assertTrue(isAdultName("XXX Adults"))
        assertTrue(isAdultName("For Adults 18+"))
        assertFalse(isAdultName("Middlesex News"))
        assertFalse(isAdultName("Kids"))
    }

    @Test fun pinHash() {
        val h1 = ParentalControl.hash("1234", "00ff00ff00ff00ff")
        assertEquals(h1, ParentalControl.hash("1234", "00ff00ff00ff00ff"))
        assertNotEquals(h1, ParentalControl.hash("1235", "00ff00ff00ff00ff"))
        assertNotEquals(h1, ParentalControl.hash("1234", "11ff00ff00ff00ff"))
    }
}
