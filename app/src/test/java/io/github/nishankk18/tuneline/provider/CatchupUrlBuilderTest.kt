package io.github.nishankk18.tuneline.provider

import io.github.nishankk18.tuneline.provider.catchup.CatchupUrlBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset

class CatchupUrlBuilderTest {
    // 2026-01-01 12:00:00 UTC, one hour long; "now" is 15:00 UTC.
    private val start = 1767268800L
    private val end = start + 3600
    private val b = CatchupUrlBuilder(zone = ZoneOffset.UTC, nowSec = { start + 3 * 3600 })

    @Test fun defaultMode_expandsAllVariables() {
        val url = b.build(
            "http://live/ch.m3u8", "default",
            "http://arch/ch.m3u8?s={utc}&e={utcend}&n={lutc}&d={duration}&m={duration:60}&o={offset}&t={Y}-{m}-{d}T{H}:{M}:{S}",
            start, end,
        )
        assertEquals(
            "http://arch/ch.m3u8?s=1767268800&e=1767272400&n=1767279600&d=3600&m=60&o=10800&t=2026-01-01T12:00:00",
            url,
        )
    }

    @Test fun kodiFormattedTimes() {
        assertEquals(
            "http://a/x?b=2026-01-01 12:00&e=13:00",
            b.build("http://live", "default", "http://a/x?b=\${(b)yyyy-MM-dd HH:mm}&e=\${(e)HH:mm}", start, end),
        )
    }

    @Test fun appendMode() {
        assertEquals("http://live/ch.ts?utc=1767268800", b.build("http://live/ch.ts", "append", "?utc={utc}", start, end))
    }

    @Test fun shiftMode() {
        assertEquals("http://live/ch.ts?utc=1767268800&lutc=1767279600", b.build("http://live/ch.ts", "shift", null, start, end))
        assertEquals("http://live/ch.ts?a=1&utc=1767268800&lutc=1767279600", b.build("http://live/ch.ts?a=1", "timeshift", null, start, end))
    }

    @Test fun flussonic() {
        assertEquals(
            "http://fs:8080/sky/index-1767268800-3600.m3u8?token=x",
            b.build("http://fs:8080/sky/index.m3u8?token=x", "flussonic", null, start, end),
        )
        assertEquals(
            "http://fs:8080/sky/timeshift_abs-1767268800.ts",
            b.build("http://fs:8080/sky/mpegts", "flussonic", null, start, end),
        )
    }

    @Test fun xtreamRewrite() {
        assertEquals(
            "http://xc:80/timeshift/user/pass/60/2026-01-01:12-00/123.ts",
            b.build("http://xc:80/live/user/pass/123.ts", "xc", null, start, end),
        )
    }

    @Test fun relativeSourceIsAppended_andNoSourceMeansNoCatchup() {
        assertEquals("http://live/ch?x=1767268800", b.build("http://live/ch", null, "?x={utc}", start, end))
        assertNull(b.build("http://live/ch", null, null, start, end))
    }
}
