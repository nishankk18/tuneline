package io.github.nishankk18.tuneline.player

import androidx.media3.exoplayer.Renderer
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

/** The subtitle-sync control works by shifting the clock the subtitle renderer sees. */
class SubtitleDelayTest {
    private fun recordingRenderer(seen: MutableList<Long>): Renderer =
        Proxy.newProxyInstance(Renderer::class.java.classLoader, arrayOf(Renderer::class.java)) { _, method, args ->
            if (method.name == "render") seen += args!![0] as Long
            when (method.returnType) {
                java.lang.Boolean.TYPE -> false
                Integer.TYPE -> 0
                java.lang.Long.TYPE -> 0L
                else -> null
            }
        } as Renderer

    @Test
    fun delayShiftsTheSubtitleClock() {
        val seen = mutableListOf<Long>()
        val delay = SubtitleDelay()
        val renderer = DelayedTextRenderer(recordingRenderer(seen), delay)

        renderer.render(10_000_000, 0)         // in sync
        delay.offsetUs = 3_000_000             // "+3 s": subtitles appear 3 s later
        renderer.render(10_000_000, 0)
        delay.offsetUs = -500_000              // "−0.5 s": subtitles appear earlier
        renderer.render(10_000_000, 0)
        delay.offsetUs = 20_000_000            // never before the start of the video
        renderer.render(10_000_000, 0)

        assertEquals(listOf(10_000_000L, 7_000_000L, 10_500_000L, 0L), seen)
    }
}
