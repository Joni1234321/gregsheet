package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreUtil.Reflect;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraftforge.registries.ForgeRegistries;
/**
 * Which pipe a wire needs for its flow, in the mod picked under Board Settings > Pipes: GregTech pipes (sizes and materials read from the game),
 * Pipez upgrades or AE2 acceleration cards. The numbers were read from the mods in Monifactory; Pipez uses the pack's own config.
 */
public final class CompatPipes {
    private CompatPipes() {}
    /** step 0 to 4 is the size, upgrade or card count (it sets the wire's thickness); count is how many are needed side by side; text says what to build. */
    public record Fit(int step, int count, String text) {}
    /** Per extracting pipe end, from pipez-server.toml: items every 20 ticks, and fluid mB per tick, times 20. */
    private static final double[] PIPEZ_ITEMS = {16, 32, 64, 128, 256}, PIPEZ_FLUID = {1000, 2000, 5000, 10000, 20000};
    /** An import or export bus works at most every 5 ticks: 1, 8, 32, 64 or 96 items per go for 0 to 4 cards, and 125 mB of fluid per item. */
    private static final double[] AE2_ITEMS = {4, 32, 128, 256, 384}, AE2_FLUID = {500, 4000, 16000, 32000, 48000};
    private static final String[] GT_SIZES = {"tiny", "small", "normal", "large", "huge"};
    /** Fluid pipes carry the material's mB per tick times these, Tiny to Huge; item pipes 64 items/s times the material's rate times these, Small to Huge. */
    private static final int[] GT_FLUID_MULT = {1, 2, 6, 12, 24};
    private static final double[] GT_ITEM_MULT = {0, 0.5, 1, 2, 4};
    private record Material(String name, double base, boolean gasProof, boolean cryoProof, int maxTemp) {}
    private static List<Material> fluidPipes = List.of(), itemPipes = List.of();
    private static final Map<String, Fit> CACHE = new HashMap<>();
    /** The pipe for this flow per second, or null with Pipes off, for stress, or when the mod has no pipe for it. */
    public static Fit fit(CoreModelRecipe.Stack stack, double rate) {
        CoreModelTypes.PipeMod mod = CoreStorage.getInstance().getPipeMod();
        if (mod == CoreModelTypes.PipeMod.OFF || stack == null || stack.isStressUnit() || !(rate > 0)) return null;
        String key = mod + "|" + stack.id + "|" + stack.isFluid() + "|" + Math.round(rate * 1000);
        if (CACHE.size() > 2000) CACHE.clear();
        return CACHE.computeIfAbsent(key, k -> switch (mod) {
            case PIPEZ -> steps(rate, stack.isFluid() ? PIPEZ_FLUID : PIPEZ_ITEMS, "pipez");
            case AE2 -> steps(rate, stack.isFluid() ? AE2_FLUID : AE2_ITEMS, "ae2");
            default -> gregtech(stack, rate);
        });
    }
    private static Fit steps(double rate, double[] caps, String mod) {
        for (int i = 0; i < caps.length; i++) { if (rate <= caps[i] + 1e-6) return new Fit(i, 1, tr(mod + "." + i)); }
        int count = (int) Math.ceil(rate / caps[caps.length - 1] - 1e-6);
        return new Fit(caps.length - 1, count, tr(mod + ".many", count));
    }
    /** The weakest material that can carry it, at its smallest size that does, then smaller pipes of stronger materials. */
    private static Fit gregtech(CoreModelRecipe.Stack stack, double rate) {
        loadGregtech();
        boolean fluid = stack.isFluid();
        List<Material> usable = new ArrayList<>();
        Object gtFluid = fluid ? ForgeRegistries.FLUIDS.getValue(stack.id) : null;
        Object state = Reflect.call(gtFluid, "getState");
        boolean gas = state != null ? !"LIQUID".equals(state.toString()) : gtFluid instanceof net.minecraft.world.level.material.Fluid f && f.getFluidType().isLighterThanAir();
        int temp = gtFluid instanceof net.minecraft.world.level.material.Fluid f ? f.getFluidType().getTemperature() : 300;
        for (Material m : fluid ? fluidPipes : itemPipes) { if (!fluid || ((m.gasProof() || !gas) && m.maxTemp() >= temp && (m.cryoProof() || temp >= 120))) usable.add(m); }
        if (usable.isEmpty()) return null;
        int step = -1;
        Material main = null;
        for (Material m : usable) {
            for (int size = fluid ? 0 : 1; size < GT_SIZES.length && step < 0; size++) { if (capacity(m, size, fluid) >= rate - 1e-6) step = size; }
            if (step >= 0) { main = m; break; }
        }
        if (main == null) {
            Material best = usable.get(usable.size() - 1);
            int count = (int) Math.ceil(rate / capacity(best, 4, fluid) - 1e-6);
            return new Fit(4, count, tr("gt.many", count, pipe(4, best)));
        }
        List<String> options = new ArrayList<>(List.of(pipe(step, main)));
        for (int size = step - 1; size >= (fluid ? 0 : 1) && options.size() < 3; size--) {
            for (Material m : usable) {
                if (capacity(m, size, fluid) >= rate - 1e-6) { options.add(pipe(size, m)); break; }
            }
        }
        return new Fit(step, 1, String.join(tr("gt.or"), options));
    }
    private static String pipe(int size, Material m) { return tr("gt.pipe", tr("gt." + GT_SIZES[size]), m.name()); }
    /** Per second: mB for fluid pipes, items for item pipes. */
    private static double capacity(Material m, int size, boolean fluid) { return fluid ? m.base() * GT_FLUID_MULT[size] * 20 : m.base() * GT_ITEM_MULT[size] * 64; }
    /** Every GregTech material with a fluid or item pipe, weakest first. Read once the game has registered them. */
    private static void loadGregtech() {
        if (!fluidPipes.isEmpty() || !itemPipes.isEmpty()) return;
        Class<?> keys = Reflect.cls("com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey");
        Object manager = Reflect.getStatic(Reflect.cls("com.gregtechceu.gtceu.api.GTCEuAPI"), "materialManager");
        if (!(Reflect.call(manager, "getRegisteredMaterials") instanceof Collection<?> all)) return;
        Object fluidKey = Reflect.getStatic(keys, "FLUID_PIPE"), itemKey = Reflect.getStatic(keys, "ITEM_PIPE");
        List<Material> fluids = new ArrayList<>(), items = new ArrayList<>();
        for (Object material : all) {
            String name = Reflect.call(material, "getLocalizedName") instanceof Component c ? c.getString() : String.valueOf(Reflect.call(material, "getName"));
            if (Boolean.TRUE.equals(Reflect.call(material, "hasProperty", fluidKey))) {
                Object p = Reflect.call(material, "getProperty", fluidKey);
                if (Reflect.call(p, "getThroughput") instanceof Integer t && Reflect.call(p, "getMaxFluidTemperature") instanceof Integer max) {
                    fluids.add(new Material(name, t, Boolean.TRUE.equals(Reflect.call(p, "isGasProof")), Boolean.TRUE.equals(Reflect.call(p, "isCryoProof")), max));
                }
            }
            if (Boolean.TRUE.equals(Reflect.call(material, "hasProperty", itemKey)) && Reflect.call(Reflect.call(material, "getProperty", itemKey), "getTransferRate") instanceof Float r) {
                items.add(new Material(name, r, true, true, Integer.MAX_VALUE));
            }
        }
        fluids.sort(Comparator.comparingDouble(Material::base));
        items.sort(Comparator.comparingDouble(Material::base));
        fluidPipes = fluids;
        itemPipes = items;
    }
    private static String tr(String key, Object... args) { return Component.translatable("gui.gtcalcboard.pipes." + key, args).getString(); }
}
