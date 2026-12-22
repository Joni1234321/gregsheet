import java.io.InputStream;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/**
 * Runs inside the game. Replaces loaded classes all at once, so a push either fully applies or changes nothing.
 */
public final class HotPushAgent {
    private static final String OUR_CLASSES = "com.gregsheet.";
    private static final String SCREEN = OUR_CLASSES + "client.ClientGuiScreen";

    public static void agentmain(String args, Instrumentation instrumentation) throws Exception {
        String[] parts = args.split("\\|");
        if (parts[0].equals("check")) {
            Files.writeString(Path.of(parts[3]), check(parts[1], parts[2], instrumentation));
            return;
        }
        String report;
        try {
            report = apply(Path.of(parts[0]), instrumentation, Boolean.parseBoolean(parts[2]), parts.length > 3 ? parts[3].split(",") : new String[0]);
        } catch (UnsupportedOperationException e) {
            report = "RESTART NEEDED: this change adds or removes methods or fields, which this Java cannot swap live ("
                    + e.getMessage() + "). Nothing was changed.\n";
        } catch (Throwable e) {
            report = "FAILED: " + e + "\n";
        }
        Files.writeString(Path.of(parts[1]), report);
    }

    /** Runs a check from dev/check.ps1 inside the game (ClientGuiScreen.runCheck) and returns its report. */
    private static String check(String name, String outDir, Instrumentation instrumentation) {
        try {
            for (Class<?> type : instrumentation.getAllLoadedClasses()) {
                if (!type.getName().equals(SCREEN)) continue;
                return type.getMethod("runCheck", String.class, String.class).invoke(null, name, outDir) + "\n";
            }
            return "FAILED: the calculator mod is not loaded in this game.\n";
        } catch (NoSuchMethodException e) {
            return "FAILED: the game runs a version from before checks were added. Push or install first.\n";
        } catch (InvocationTargetException e) {
            return "FAILED: " + e.getCause() + "\n";
        } catch (Throwable e) {
            return "FAILED: " + e + "\n";
        }
    }

    private static String apply(Path patch, Instrumentation instrumentation, boolean textChanged, String[] leftEmpty) throws Exception {
        Map<String, Class<?>> loaded = new HashMap<>();
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (type.getName().startsWith(OUR_CLASSES)) loaded.put(type.getName(), type);
        }
        if (loaded.isEmpty()) return "FAILED: the calculator mod is not loaded in this game.\n";

        List<String> empty = new ArrayList<>();
        for (String field : leftEmpty) {
            if (loaded.containsKey(field.split(":")[0])) empty.add(field.substring(field.lastIndexOf('.') + 1).replace(':', '.'));
        }
        if (!empty.isEmpty()) {
            return "RESTART NEEDED: the game already uses these classes, so their new fields would stay empty and crash it: " + String.join(", ", empty)
                    + ". Nothing was changed. Put them in a new nested class, or install with the game closed (dev/LIVE_UPDATES.md, Limits to expect).\n";
        }

        Class<?> neighbour = loaded.values().iterator().next();
        List<ClassDefinition> replacements = new ArrayList<>();
        Map<String, byte[]> added = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> entry : readClasses(patch).entrySet()) {
            Class<?> type = loaded.containsKey(entry.getKey())
                    ? loaded.get(entry.getKey())
                    : loadFromRunningJar(entry.getKey(), neighbour.getClassLoader());
            if (type != null) {
                replacements.add(new ClassDefinition(type, entry.getValue()));
            } else {
                added.put(entry.getKey(), entry.getValue());
            }
        }
        String rebuilt = System.getProperty("hotpush.startup") == null ? rebuiltByJava(replacements, instrumentation) : null;
        if (rebuilt != null) {
            return "RESTART NEEDED: this game was started without the push helper (dev/LIVE_UPDATES.md, The special Java), and this push would make Java rebuild "
                    + rebuilt + ", which crashes the game. Nothing was changed.\n";
        }
        String saved;
        try {
            saved = (String) Class.forName(SCREEN, true, neighbour.getClassLoader())
                    .getMethod("beforeHotPush").invoke(null);
        } catch (NoSuchMethodException e) {
            saved = " The world was not saved first: the game runs a version from before that was added.";
        } catch (Throwable e) {
            saved = " The world was not saved first (" + e + ").";
        }
        // New classes go first, because swapped code may use them on the very next frame.
        defineAdded(added, neighbour, instrumentation);
        if (!replacements.isEmpty()) {
            instrumentation.redefineClasses(replacements.toArray(ClassDefinition[]::new));
        }
        String result = "OK: swapped " + replacements.size() + " classes and added " + added.size() + "." + saved;
        try {
            Class<?> toggle = Class.forName(OUR_CLASSES + "core.Toggle", true, neighbour.getClassLoader());
            Class.forName(SCREEN, true, neighbour.getClassLoader()).getMethod("afterHotPush", toggle).invoke(null, toggle.getField(textChanged ? "ON" : "OFF").get(null));
            result += " The calculator reopens by itself" + (textChanged ? " and the button text is loaded." : ".");
        } catch (Throwable e) {
            result += " Close and reopen the calculator to see it (" + e + ").";
        }
        return result + "\n";
    }

    /**
     * The JetBrains Java also redefines every loaded subclass and implementor of a swapped class, rebuilding its bytes from memory.
     * Without HotPushStartup it kept no method order for classes loaded before the first push, and that rebuild crashes the game.
     * Lambdas are hidden from getAllLoadedClasses, so any swapped interface counts. Returns what would be rebuilt, or null.
     */
    private static String rebuiltByJava(List<ClassDefinition> replacements, Instrumentation instrumentation) {
        Set<Class<?>> swapped = new HashSet<>();
        for (ClassDefinition definition : replacements) swapped.add(definition.getDefinitionClass());
        Class<?>[] all = instrumentation.getAllLoadedClasses();
        for (Class<?> type : swapped) {
            if (type.isInterface()) return "everything that implements " + type.getName();
            for (Class<?> other : all) {
                if (!swapped.contains(other) && type.isAssignableFrom(other)) return other.getName();
            }
        }
        return null;
    }

    /**
     * A class the game has not used yet would be read from the old jar later, so it is loaded now and then swapped.
     */
    private static Class<?> loadFromRunningJar(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }

    private static Map<String, byte[]> readClasses(Path patch) throws Exception {
        Map<String, byte[]> classes = new LinkedHashMap<>();
        try (JarFile jar = new JarFile(patch.toFile())) {
            for (ZipEntry entry : (Iterable<ZipEntry>) jar.stream().map(ZipEntry.class::cast)::iterator) {
                try (InputStream in = jar.getInputStream(entry)) {
                    String name = entry.getName().substring(0, entry.getName().length() - ".class".length()).replace('/', '.');
                    classes.put(name, in.readAllBytes());
                }
            }
        }
        return classes;
    }

    /**
     * A new class can need a parent that is also new, so passes repeat until nothing more can be defined.
     */
    private static void defineAdded(Map<String, byte[]> added, Class<?> neighbour, Instrumentation instrumentation) throws Exception {
        if (added.isEmpty()) return;
        instrumentation.redefineModule(Object.class.getModule(), Set.of(), Map.of(),
                Map.of("java.lang", Set.of(HotPushAgent.class.getModule())), Set.of(), Map.of());
        Method define = ClassLoader.class.getDeclaredMethod("defineClass", String.class, byte[].class, int.class, int.class, ProtectionDomain.class);
        define.setAccessible(true);

        Map<String, byte[]> remaining = new LinkedHashMap<>(added);
        Throwable lastProblem = null;
        int before = -1;
        while (!remaining.isEmpty() && remaining.size() != before) {
            before = remaining.size();
            for (String name : List.copyOf(remaining.keySet())) {
                byte[] code = remaining.get(name);
                try {
                    define.invoke(neighbour.getClassLoader(), name, code, 0, code.length, neighbour.getProtectionDomain());
                    remaining.remove(name);
                } catch (InvocationTargetException e) {
                    lastProblem = e.getCause();
                }
            }
        }
        if (!remaining.isEmpty()) throw new IllegalStateException("could not add " + remaining.keySet(), lastProblem);
    }
}
