package com.gtceu.calcboard;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Every key the code names exists in en_us.json. */
class LangKeysTest {
    private static final Path LANG = Path.of("src/main/resources/assets/gtcalcboard/lang");

    @Test
    void codeKeysExist() throws Exception {
        Pattern[] patterns = {
            Pattern.compile("(?:translatable|\\btext)\\(\\s*\"((?:gui|message|item|block)\\.gtcalcboard\\.[^\"]+)\""),
            Pattern.compile("\"(gui\\.gtcalcboard\\.hotkey_hud\\.[^\"]+)\""),
        };
        TreeSet<String> keys = new TreeSet<>();
        try (Stream<Path> s = Files.walk(Path.of("src/main/java"))) {
            for (Path p : s.filter(p -> p.toString().endsWith(".java") || p.toString().endsWith(".kt")).toList()) {
                String src = Files.readString(p);
                for (Pattern pt : patterns) for (Matcher m = pt.matcher(src); m.find(); ) keys.add(m.group(1));
            }
        }
        JsonObject json = JsonParser.parseString(Files.readString(LANG.resolve("en_us.json"))).getAsJsonObject();
        TreeSet<String> missing = new TreeSet<>(keys);
        // A key ending in "." (Java "prefix." + x) or holding a Kotlin "$x" is completed at run time: at least one key must start with the fixed part.
        missing.removeIf(k -> k.endsWith(".") || k.contains("$") ? json.keySet().stream().anyMatch(j -> j.startsWith(k.split("\\$")[0])) : json.has(k));
        assertTrue(missing.isEmpty(), "missing: " + missing);
    }
}
