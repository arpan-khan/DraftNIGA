package com.draftniga.app.design

import com.draftniga.app.testutil.ProjectPaths
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow








class ContrastTest {

    private data class Ink(val name: String, val tokens: Map<String, String>)

    private val themes get() = listOf(
        Ink("Ink (dark)", loadTokens("DarkInk")),
        Ink("Paper (light)", loadTokens("LightInk")),
    )

    
    private val textPairs = listOf(
        "ink" to "bg", "ink" to "surface", "ink" to "raised",
        "ink2" to "bg", "ink2" to "surface", "ink2" to "raised",
        "ink3" to "bg", "ink3" to "surface", "ink3" to "raised",
        "accentInk" to "bg", "accentInk" to "surface", "accentInk" to "raised",
        "onAccent" to "accent",
        "ember" to "bg", "ember" to "surface", "ember" to "raised",
        "onEmber" to "ember",
        "amber" to "bg", "amber" to "surface", "amber" to "raised",
    )

    @Test
    fun textPairsMeetWcagAaInBothThemes() {
        val failures = mutableListOf<String>()
        themes.forEach { theme ->
            textPairs.forEach { (fg, bg) ->
                val fgHex = theme.tokens.getValue(fg)
                val bgHex = theme.tokens.getValue(bg)
                val ratio = contrast(fgHex, bgHex)
                if (ratio < 4.5) {
                    failures += "${theme.name}: $fg ($fgHex) on $bg ($bgHex) = ${"%.2f".format(ratio)} < 4.5"
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun tokenTablesComplete() {
        themes.forEach { theme ->
            val expected = setOf(
                "bg", "surface", "raised", "hair", "hairStrong",
                "ink", "ink2", "ink3", "accent", "accentInk", "onAccent",
                "ember", "onEmber", "amber",
            )
            assertTrue("${theme.name} missing tokens: ${expected - theme.tokens.keys}", theme.tokens.keys.containsAll(expected))
            theme.tokens.values.forEach { hex ->
                assertTrue("bad hex $hex", Regex("^#[0-9A-F]{6}$").matches(hex))
            }
        }
    }

    private fun loadTokens(themeName: String): Map<String, String> {
        val file = File(ProjectPaths.root, "app/src/main/java/com/draftniga/app/ui/theme/Tokens.kt")
        assertTrue("Tokens.kt not found at ${file.path}", file.isFile)
        val text = file.readText()
        val block = Regex("""val\s+$themeName\s*=\s*InkColors\((.*?)\n\)""", RegexOption.DOT_MATCHES_ALL)
            .find(text)?.groupValues?.get(1)
            ?: error("$themeName block not found in Tokens.kt")
        return Regex("""(\w+)\s*=\s*Color\(0x([0-9A-Fa-f]{8})\)""")
            .findAll(block)
            .associate { m -> m.groupValues[1] to "#" + m.groupValues[2].substring(2) }
    }

    private fun luminance(hex: String): Double {
        val r = hex.substring(1, 3).toInt(16) / 255.0
        val g = hex.substring(3, 5).toInt(16) / 255.0
        val b = hex.substring(5, 7).toInt(16) / 255.0
        fun channel(v: Double) = if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    private fun contrast(a: String, b: String): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }
}
