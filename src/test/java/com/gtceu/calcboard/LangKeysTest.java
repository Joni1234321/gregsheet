package com.gtceu.calcboard;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Every lang file has the same keys and %-tokens as en_us, and every key the code names exists. */
class LangKeysTest {
    private static final Path LANG = Path.of("src/main/resources/assets/gtcalcboard/lang");
    private static final Pattern TOKEN = Pattern.compile("%[sdfx]");

    private static Map<String, JsonObject> langs() throws Exception {
        Map<String, JsonObject> out = new TreeMap<>();
        try (Stream<Path> s = Files.list(LANG)) {
            for (Path p : s.filter(p -> p.toString().endsWith(".json")).toList())
                out.put(p.getFileName().toString(), JsonParser.parseString(Files.readString(p)).getAsJsonObject());
        }
        assertTrue(out.containsKey("en_us.json"));
        return out;
    }

    private static int tokens(String s) {
        Matcher m = TOKEN.matcher(s);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    @Test
    void allFilesMatchEnglish() throws Exception {
        Map<String, JsonObject> langs = langs();
        JsonObject en = langs.get("en_us.json");
        langs.forEach((name, other) -> {
            assertEquals(new TreeSet<>(en.keySet()), new TreeSet<>(other.keySet()), "keys differ in " + name);
            for (String k : en.keySet())
                assertEquals(tokens(en.get(k).getAsString()), tokens(other.get(k).getAsString()), "%-tokens differ for " + k + " in " + name);
        });
    }

    @Test
    void codeKeysExist() throws Exception {
        Pattern[] patterns = {
            Pattern.compile("translatable\\(\\s*\"((?:gui|message|item|block)\\.gtcalcboard\\.[^\"]+)\""),
            Pattern.compile("\"(gui\\.gtcalcboard\\.hotkey_hud\\.[^\"]+)\""),
        };
        Pattern toolbar = Pattern.compile("new\\s+ToolbarButtonDef\\(\\s*\"([a-zA-Z0-9_]+)\"");
        TreeSet<String> keys = new TreeSet<>();
        try (Stream<Path> s = Files.walk(Path.of("src/main/java"))) {
            for (Path p : s.filter(p -> p.toString().endsWith(".java")).toList()) {
                String src = Files.readString(p);
                for (Pattern pt : patterns) for (Matcher m = pt.matcher(src); m.find(); ) keys.add(m.group(1));
                for (Matcher m = toolbar.matcher(src); m.find(); ) keys.add("gui.gtcalcboard.tooltip.btn_" + m.group(1));
            }
        }
        langs().forEach((name, json) -> {
            TreeSet<String> missing = new TreeSet<>(keys);
            // A key ending in "." is a prefix the code completes at run time: at least one key must start with it.
            missing.removeIf(k -> k.endsWith(".") ? json.keySet().stream().anyMatch(j -> j.startsWith(k)) : json.has(k));
            assertTrue(missing.isEmpty(), "missing in " + name + ": " + missing);
        });
    }
}
