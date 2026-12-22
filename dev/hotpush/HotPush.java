import com.sun.tools.attach.VirtualMachine;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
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
        Set<String> leftEmpty = new LinkedHashSet<>();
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
                if (before.containsKey(entry.getKey())) leftEmpty.addAll(leftEmpty(before.get(entry.getKey()), entry.getValue()));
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
                game.loadAgent(agentJar.toString(), patch + "|" + report + "|" + textChanged + "|" + String.join(",", leftEmpty));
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

    /**
     * The fields a loaded class would find empty after the swap, as "class:field": its setup does not run again, so nothing fills the new static fields
     * that are set there (a new enum value is one too), or a new field of an enum's values.
     */
    private static Set<String> leftEmpty(byte[] before, byte[] after) {
        Set<String> known = new HashSet<>();
        read(before).fields.forEach(field -> known.add(field.name + field.desc));
        Set<String> empty = new LinkedHashSet<>();
        ClassNode now = read(after);
        String type = now.name.replace('/', '.') + ":";
        for (var field : now.fields) {
            if ((now.access & Opcodes.ACC_ENUM) != 0 && (field.access & Opcodes.ACC_STATIC) == 0 && !known.contains(field.name + field.desc)) empty.add(type + field.name);
        }
        for (var method : now.methods) {
            if (!method.name.equals("<clinit>")) continue;
            for (var step : method.instructions) {
                if (step.getOpcode() == Opcodes.PUTSTATIC && step instanceof FieldInsnNode set && set.owner.equals(now.name) && !known.contains(set.name + set.desc)) {
                    empty.add(type + set.name);
                }
            }
        }
        return empty;
    }

    private static ClassNode read(byte[] code) {
        ClassNode node = new ClassNode();
        new ClassReader(code).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return node;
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
