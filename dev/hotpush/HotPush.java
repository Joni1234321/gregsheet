import com.sun.tools.attach.VirtualMachine;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;

/**
 * Sends the classes that changed between two jars into a running game.
 * Usage: HotPush [pid] [agent jar] [jar the game is running] [new jar]
 * or: HotPush check [pid] [agent jar] [check name] [folder for its pictures], which runs a check inside the game (dev/check.ps1).
 */
public final class HotPush {
    private static final String OUR_CLASSES = "com/gregsheet/";

    public static void main(String[] args) throws Exception {
        if (args[0].equals("check")) {
            Path report = Files.createTempFile("hotpush-check", ".txt");
            try {
                VirtualMachine game = VirtualMachine.attach(args[1]);
                try {
                    game.loadAgent(Path.of(args[2]).toAbsolutePath().toString(), "check|" + args[3] + "|" + Path.of(args[4]).toAbsolutePath() + "|" + report);
                } finally {
                    game.detach();
                }
                String result = Files.readString(report);
                System.out.print(result);
                if (!result.startsWith("OK")) System.exit(2);
            } finally {
                Files.deleteIfExists(report);
            }
            return;
        }
        String pid = args[0];
        Path agentJar = Path.of(args[1]).toAbsolutePath();
        Path runningJar = Path.of(args[2]);
        Path newJar = Path.of(args[3]);

        Map<String, byte[]> before = readEntries(runningJar);
        Map<String, byte[]> after = readEntries(newJar);
        Map<String, byte[]> changed = new LinkedHashMap<>();
        boolean textChanged = false;
        boolean webChanged = false;
        boolean imagesChanged = false;
        for (Map.Entry<String, byte[]> entry : after.entrySet()) {
            if (Arrays.equals(entry.getValue(), before.get(entry.getKey()))) continue;
            if (entry.getKey().startsWith(OUR_CLASSES + "mixin/")) {
                System.out.println("NOTE: a mixin changed. It only works after a restart.");
                continue;
            }
            if (entry.getKey().startsWith(OUR_CLASSES) && entry.getKey().endsWith(".class")) {
                changed.put(entry.getKey(), entry.getValue());
            } else if (entry.getKey().startsWith("assets/gregsheet/lang/") || entry.getKey().startsWith("assets/gregsheet/gregsheet_notes/")) {
                textChanged = true;
            } else if (entry.getKey().startsWith("assets/gregsheet/web/")) {
                webChanged = true;
            } else if (entry.getKey().startsWith("assets/")) {
                imagesChanged = true;
            }
        }
        if (webChanged) {
            System.out.println("NOTE: web page changed. Refresh the browser to see it.");
        }
        if (imagesChanged) {
            System.out.println("NOTE: images changed. Those only show up after a restart.");
        }
        if (changed.isEmpty() && !textChanged) {
            System.out.println("No code or button text changes to push.");
            Files.copy(newJar, runningJar, StandardCopyOption.REPLACE_EXISTING);
            return;
        }

        Path patch = Files.createTempFile("hotpush", ".jar");
        Path report = Files.createTempFile("hotpush", ".txt");
        try {
            writeJar(patch, changed);
            VirtualMachine game = VirtualMachine.attach(pid);
            try {
                game.loadAgent(agentJar.toString(), patch + "|" + report + "|" + textChanged);
            } finally {
                game.detach();
            }
            String result = Files.readString(report);
            System.out.print(result);
            if (!result.startsWith("OK")) System.exit(2);
            Files.copy(newJar, runningJar, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(report);
            patch.toFile().deleteOnExit();
        }
    }

    private static Map<String, byte[]> readEntries(Path jar) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (JarFile file = new JarFile(jar.toFile())) {
            for (ZipEntry entry : (Iterable<ZipEntry>) file.stream().map(ZipEntry.class::cast)::iterator) {
                if (entry.isDirectory()) continue;
                try (InputStream in = file.getInputStream(entry)) {
                    entries.put(entry.getName(), in.readAllBytes());
                }
            }
        }
        return entries;
    }

    private static void writeJar(Path target, Map<String, byte[]> entries) throws IOException {
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(target))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
    }
}
