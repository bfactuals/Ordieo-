package com.example

import com.example.data.offline.PcmAudioDecoder
import com.example.data.offline.TinyAsrService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TinyAsrServiceTest {

    @Test
    fun sanitizeHindiText_stripsUrduAndKeepsDevanagariAndEnglish() {
        val mixed = "आज का video बहुत अच्छा ہے thanks"
        val cleaned = TinyAsrService.sanitizeHindiText(mixed)
        assertFalse(cleaned.contains('ہ'))
        assertFalse(cleaned.contains('ے'))
        assertTrue(cleaned.contains("आज का video बहुत अच्छा"))
        assertTrue(cleaned.contains("thanks"))
        assertFalse(cleaned.contains("  "))
    }

    @Test
    fun parseSegments_dropsUrduOnlySegmentInHindiMode() {
        val json = """
            [
              {"text":"नमस्ते everyone","start":0.2,"end":1.5},
              {"text":"السلام علیکم","start":1.6,"end":2.4},
              {"text":"ये demo है","start":2.5,"end":4.0}
            ]
        """.trimIndent()
        val segs = TinyAsrService.parseSegments(json, fallbackDurationMs = 5000L, stripUrduScript = true)
        assertEquals(2, segs.size)
        assertEquals("नमस्ते everyone", segs[0].text)
        assertEquals(200L, segs[0].startMs)
        assertEquals(1500L, segs[0].endMs)
        assertEquals("ये demo है", segs[1].text)
    }

    @Test
    fun parseSegments_keepsUrduInUrduMode() {
        val json = """[{"text":"السلام علیکم","start":0.0,"end":1.2}]"""
        val segs = TinyAsrService.parseSegments(json, fallbackDurationMs = 2000L, stripUrduScript = false)
        assertEquals(1, segs.size)
        assertEquals("السلام علیکم", segs[0].text)
    }

    @Test
    fun resampleLinear_downsamples48kTo16k() {
        val input = FloatArray(4800) { i -> kotlin.math.sin(i * 0.05).toFloat() }
        val out = PcmAudioDecoder.resampleLinear(input, 48000, 16000)
        assertEquals(1600, out.size)
    }
}
