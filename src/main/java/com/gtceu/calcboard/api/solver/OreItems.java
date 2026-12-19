package com.gtceu.calcboard.api.solver;

import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Reads the material out of ore item names, so a line for one ore can be translated to another.
 * Only paths are compared: vanilla and GregTech items of the same material live in different namespaces.
 */
public final class OreItems {

    private static final String ORE_SUFFIX = "_ore";

    /** Rocks an ore can sit in. Longest first, so "red_granite_" wins over "granite_". */
    private static final List<String> STONES = List.of(
            "deepslate", "netherrack", "nether", "endstone", "end", "stone", "granite", "red_granite", "diorite",
            "andesite", "marble", "basalt", "blackstone", "tuff", "sand", "red_sand", "gravel",
            "moon", "mars", "mercury", "venus", "glacio"
    ).stream().sorted(Comparator.comparingInt(String::length).reversed()).toList();

    private OreItems() {}

    public enum Form { ORE, RAW, RAW_BLOCK, CRUSHED, PURIFIED, REFINED }

    /**
     * @param stone the rock around the ore, or empty
     */
    public record OreItem(Form form, String material, String stone) {}

    /**
     * The words that differ between an item and its counterpart of another material.
     */
    public record MaterialChange(String from, String to) {}

    /**
     * Returns null when the item is not a stage of ore processing.
     */
    public static OreItem parse(ResourceLocation id) {
        if (id == null) return null;
        String path = id.getPath();
        if (path.startsWith("raw_")) return parseRaw(path.substring("raw_".length()));
        if (!path.endsWith(ORE_SUFFIX)) return null;

        String name = path.substring(0, path.length() - ORE_SUFFIX.length());
        if (name.startsWith("crushed_")) return of(Form.CRUSHED, name.substring("crushed_".length()), "");
        if (name.startsWith("purified_")) return of(Form.PURIFIED, name.substring("purified_".length()), "");
        if (name.startsWith("refined_")) return of(Form.REFINED, name.substring("refined_".length()), "");
        // "nether" belongs to the material here, not to the rock.
        if (name.equals("nether_quartz")) return of(Form.ORE, name, "");
        for (String stone : STONES) {
            if (name.startsWith(stone + "_")) return of(Form.ORE, name.substring(stone.length() + 1), stone);
        }
        return of(Form.ORE, name, "");
    }

    private static OreItem parseRaw(String name) {
        if (name.endsWith("_block")) return of(Form.RAW_BLOCK, name.substring(0, name.length() - "_block".length()), "");
        if (name.endsWith("_dust") || name.endsWith("_ingot")) return null;
        return of(Form.RAW, name, "");
    }

    private static OreItem of(Form form, String material, String stone) {
        return material.isEmpty() ? null : new OreItem(form, material, stone);
    }

    /**
     * Finds what was replaced between two names, e.g. "nickel" and "gold" for nickel_dust and gold_dust.
     */
    public static MaterialChange changeBetween(ResourceLocation from, ResourceLocation to) {
        OreItem fromOre = parse(from);
        OreItem toOre = parse(to);
        if (fromOre != null && toOre != null) return new MaterialChange(fromOre.material(), toOre.material());

        String[] a = from.getPath().split("_");
        String[] b = to.getPath().split("_");
        int shortest = Math.min(a.length, b.length);
        int end = 0;
        while (end < shortest - 1 && a[a.length - 1 - end].equals(b[b.length - 1 - end])) end++;
        int start = 0;
        while (start < shortest - 1 - end && a[start].equals(b[start])) start++;
        return new MaterialChange(join(a, start, a.length - end), join(b, start, b.length - end));
    }

    private static String join(String[] words, int from, int to) {
        return String.join("_", Arrays.copyOfRange(words, from, to));
    }

    public static boolean mentions(ResourceLocation id, String material) {
        return id != null && !material.isEmpty() && ("_" + id.getPath() + "_").contains("_" + material + "_");
    }

    /**
     * Swaps the material inside an item name. Only whole words count, so "tin" leaves "platinum" alone.
     */
    public static String rename(String path, MaterialChange change) {
        if (change.from().isEmpty()) return path;
        String renamed = ("_" + path + "_").replace("_" + change.from() + "_", "_" + change.to() + "_");
        return renamed.substring(1, renamed.length() - 1);
    }
}
