package com.gregsheet
import com.google.gson.JsonParser
import java.nio.file.*
import java.util.TreeSet
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** Every key the code names exists in en_us.json. */
class LangKeysTest {
    @Test
    fun codeKeysExist() {
        val ours = Regex("(?<![.\\w])(?:tr|label)\\((?:if \\((?:[^()\"]|\\([^()\"]*\\))*\\) )?\"([^\"]+)\"(?: else \"([^\"]+)\")?")
        val patterns = listOf(Regex("(?:translatable|\\b(?:text|notice|problem))\\(\\s*\"((?:gui|message|item|block)\\.gregsheet\\.[^\"]+)\""), Regex("\"(gui\\.gregsheet\\.hotkey_hud\\.[^\"]+)\""))
        val keys = TreeSet<String>()
        Files.walk(Path.of("src/main/java")).use { s -> s.filter { it.toString().endsWith(".java") || it.toString().endsWith(".kt") }.forEach { p -> Files.readString(p).let { src -> patterns.forEach { pt -> pt.findAll(src).forEach { keys.add(it.groupValues[1]) } }; ours.findAll(src).forEach { m -> m.groupValues.drop(1).filter { it.isNotEmpty() }.forEach { keys.add("gui.gregsheet.$it") } } } } }
        val json = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/gregsheet/lang/en_us.json"))).asJsonObject
        // A key ending in "." or "_" ("prefix." + x) or holding a Kotlin "$x" is completed at run time: at least one key must start with the fixed part.
        val missing = keys.filterNot { k -> if (k.last() in "._" || k.contains("$")) json.keySet().any { it.startsWith(k.split("$")[0]) } else json.has(k) }
        assertTrue(missing.isEmpty(), "missing: $missing")
    }
}
