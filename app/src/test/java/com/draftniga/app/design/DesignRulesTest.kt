package com.draftniga.app.design

import com.draftniga.app.testutil.ProjectPaths
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File








class DesignRulesTest {

    private data class Finding(val file: String, val line: Int, val rule: String, val snippet: String)

    @Test
    fun bannedPatternsReported() {
        val appRoot = File(ProjectPaths.root, "app/src/main/java/com/draftniga/app")
        val roots = listOf(File(appRoot, "ui"), File(appRoot, "overlay"))
        roots.forEach { root ->
            assertTrue("expected source root ${root.path}", root.isDirectory)
        }
        val files = roots.flatMap { root ->
            root.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.toList()
        }
        assertTrue("expected Kotlin sources under ui/ and overlay/", files.isNotEmpty())

        val findings = mutableListOf<Finding>()
        files.forEach { file -> scan(file, appRoot, findings) }

        val report = buildString {
            appendLine("DesignRulesTest report (warn-only=${!FAIL_ON_VIOLATION})")
            appendLine("Scanned ${files.size} files under ui/ and overlay/")
            appendLine("Findings: ${findings.size}")
            val byRule = findings.groupBy { it.rule }.toSortedMap()
            byRule.forEach { (rule, list) -> appendLine("  $rule: ${list.size}") }
            appendLine()
            findings.forEach { f ->
                appendLine("${f.file}:${f.line}: [${f.rule}] ${f.snippet}")
            }
        }
        val out = File(ProjectPaths.root, "build/reports/design-rules.txt")
        out.parentFile?.mkdirs()
        out.writeText(report)
        println(report.lineSequence().take(1 + 1 + 1 + 20).joinToString("\n"))

        if (FAIL_ON_VIOLATION) {
            assertTrue(
                "Banned design patterns found (${findings.size}); see build/reports/design-rules.txt",
                findings.isEmpty(),
            )
        }
    }

    private fun scan(file: File, appRoot: File, findings: MutableList<Finding>) {
        val rel = file.relativeTo(appRoot).invariantSeparatorsPath
        val inTheme = rel.startsWith("ui/theme/")
        val lines = file.readLines()
        lines.forEachIndexed { index, raw ->
            val lineNo = index + 1
            val line = raw.trim()
            if (line.startsWith("//") || line.startsWith("*") || line.startsWith("/*")) return@forEachIndexed
            val snippet = line.take(160)

            fun flag(rule: String) {
                findings += Finding(rel, lineNo, rule, snippet)
            }

            if (raw.contains("Brush.linearGradient")) flag("Brush.linearGradient")
            if (raw.contains("Brush.radialGradient")) flag("Brush.radialGradient")
            if (raw.contains(".shadow(")) flag(".shadow(")
            if (raw.contains(".blur(")) flag(".blur(")
            if (raw.contains(".border(")) flag(".border( (hairline outlines and empty slot only)")
            if (!inTheme) {
                RADIUS_LITERAL.findAll(raw).forEach { m ->
                    val value = m.groupValues[1].toDouble()
                    if (value !in ALLOWED_RADII) flag("RoundedCornerShape(${m.groupValues[1]}.dp) not in 4/8/12")
                }
            }
            listOf(
                "AlertDialog",
                "DropdownMenu",
                "Switch(",
                "FilterChip",
                "AssistChip",
                "NavigationBar",
                "NavigationRail",
                "CircularProgressIndicator",
                "rememberInfiniteTransition",
            ).forEach { token ->
                val pattern = if (token.endsWith("(")) {
                    Regex("""\b${Regex.escape(token)}""")
                } else {
                    Regex("""\b${Regex.escape(token)}\b""")
                }
                if (pattern.containsMatchIn(raw)) flag(token)
            }
            if (Regex("""\bCard\(""").containsMatchIn(raw)) flag("Card(")
            if (!inTheme && raw.contains("Color(0x")) flag("raw Color(0x outside ui/theme/")

            STRING_LITERAL.findAll(raw).forEach { m ->
                val value = m.groupValues[1]
                if (value.length > 3 && ALL_CAPS_LITERAL.matches(value)) {
                    flag("all-caps literal \"$value\"")
                }
            }
        }
    }

    private companion object {
        const val FAIL_ON_VIOLATION = true
        val ALLOWED_RADII = setOf(4.0, 8.0, 12.0)
        val RADIUS_LITERAL = Regex("""RoundedCornerShape\(\s*([0-9]+(?:\.[0-9]+)?)\.dp\s*\)""")
        val STRING_LITERAL = Regex(""""((?:[^"\\]|\\.)*)"""")
        val ALL_CAPS_LITERAL = Regex("""^[A-Z0-9+.,:&/%!?…·—-]+$""")
    }
}
