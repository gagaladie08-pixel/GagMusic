package com.gagmusic.app

import com.gagmusic.app.ui.components.GlossFont
import com.gagmusic.app.ui.components.traced
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GlossFontTest {
    private val font = GlossFont.parse(File("src/main/assets/scene-fonts/gloss-script.txt").readLines())

    @Test fun frenchLyricsAreSupportedAndOtherScriptsFallBack() {
        assertTrue(font.supports("Ça a été l’été… « où ça ? » Cœur"))
        assertFalse(font.supports("사랑해"))
    }

    @Test fun shortAndLongLinesStayOnThePage() {
        val long = "Je te confie mon secret et je le garde au fond de ce journal ".repeat(3)
        listOf("Oui", "Je te confie mon secret", long, "anticonstitutionnellement").forEach { text ->
            val page = font.layout(text, 700f, 40f, 22)
            assertEquals(text.trim().split(Regex("\\s+")).size, page.words.size)
            page.words.flatMap { it.strokes }.forEach { stroke ->
                for (i in 0 until stroke.points.size / 2) {
                    assertTrue(text, stroke.points[i * 2] in -380f..380f)
                    assertTrue(text, stroke.points[i * 2 + 1] in -60f..900f)
                }
            }
        }
    }

    @Test fun aStrokeStopsExactlyUnderThePen() {
        val stroke = font.layout("l", 700f, 40f, 22).words[0].strokes[0]
        val part = traced(stroke, stroke.length / 2)
        var run = 0f
        for (i in 1 until part.size / 2) run += kotlin.math.hypot(part[i * 2] - part[i * 2 - 2], part[i * 2 + 1] - part[i * 2 - 1])
        assertEquals(stroke.length / 2, run, .5f)
    }
}
