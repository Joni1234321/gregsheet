package com.gtceu.calcboard.compat;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreUtil.Reflect;
import com.gtceu.calcboard.core.CoreModelRecipe.Stack.Type;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import static com.gtceu.calcboard.core.CoreUtil.*;
/**
 * Which pipe a wire needs for its flow, in the mod picked in the Pipes menu: GregTech pipes (sizes and materials read from the game),
 * Pipez upgrades or AE2 acceleration cards. The numbers were read from the mods in Monifactory; Pipez uses the pack's own config.
 */
public final class CompatPipes {
    private CompatPipes() {}
    /** step 0-4 is the size or card count (sets wire thickness); count is how many side by side; tag is the short form on the wire label, or null. */
    public record Fit(int step, int count, String text, String tag) {}
    /** Per extracting pipe end, from pipez-server.toml: items every 20 ticks, and fluid mB per tick, times 20. */
    private static final double[] PIPEZ_ITEMS = {16, 32, 64, 128, 256}, PIPEZ_FLUID = {1000, 2000, 5000, 10000, 20000};
    /** An AE2 bus works every 5 ticks: 1, 8, 32, 64 or 96 items for 0-4 cards; 125 mB per item. */
    private static final double[] AE2_ITEMS = {4, 32, 128, 256, 384}, AE2_FLUID = {500, 4000, 16000, 32000, 48000};
    private static final String[] GT_SIZES = {"tiny", "small", "normal", "large", "huge"};
    /** Tiny to Huge, as on the wire label. */
    private static final String[] GT_LETTERS = {"T", "S", "N", "L", "H"};
    /** Fluid pipe mB/t and item pipe rate multipliers, smallest to Huge. */
    private static final int[] GT_FLUID_MULT = {1, 2, 6, 12, 24};
    private static final double[] GT_ITEM_MULT = {0, 0.5, 1, 2, 4};
    /** A GregTech pipe material: id like "steel", shown name, and base throughput. */
    public record Material(String id, String name, double base, Toggle gasProof, Toggle cryoProof, int maxTemp) {}
    private static List<Material> fluidPipes = List.of(), itemPipes = List.of();
    private static final Map<String, Fit> CACHE = new HashMap<>();

    /** The pipe for this flow per second, or null with Pipes off, for stress, or when the mod has no pipe for it. */
    public static Fit fit(CoreModelRecipe.Stack stack, double rate) {
        CoreModelTypes.PipeMod mod = CoreStorage.getInstance().getPipeMod();
        if (mod == CoreModelTypes.PipeMod.OFF || stack == null || stack.isStressUnit() || !(rate > 0)) return null;
        String key = mod + "|" + stack.id + "|" + stack.isFluid() + "|" + Math.round(rate * 1000) + "|" + CoreStorage.getInstance().getGtPipe(stack.type);
        if (CACHE.size() > 2000) CACHE.clear();
        return CACHE.computeIfAbsent(key, k -> switch (mod) {
            case PIPEZ -> steps(rate, stack.isFluid() ? PIPEZ_FLUID : PIPEZ_ITEMS, "pipez");
            case AE2 -> steps(rate, stack.isFluid() ? AE2_FLUID : AE2_ITEMS, "ae2");
            default -> gregtech(stack, rate);
        });
    }

    private static Fit steps(double rate, double[] caps, String mod) {
        for (int i = 0; i < caps.length; i++) { if (rate <= caps[i] + 1e-6) return new Fit(i, 1, tr(mod + "." + i), null); }
        int count = (int) Math.ceil(rate / caps[caps.length - 1] - 1e-6);
        return new Fit(caps.length - 1, count, tr(mod + ".many", count), "×" + count);
    }

    /** The material picked in the Pipes menu, at its smallest size that carries it; else the weakest material that can, then smaller pipes of stronger materials. */
    private static Fit gregtech(CoreModelRecipe.Stack stack, double rate) {
        loadGregtech();
        boolean fluid = stack.isFluid();
        var usable = new ArrayList<Material>();
        Object gtFluid = fluid ? fluid(stack.id) : null;
        Object state = Reflect.call(gtFluid, "getState");
        boolean gas = state != null ? !"LIQUID".equals(state.toString()) : gtFluid instanceof net.minecraft.world.level.material.Fluid f && f.getFluidType().isLighterThanAir();
        int temp = gtFluid instanceof net.minecraft.world.level.material.Fluid f ? f.getFluidType().getTemperature() : 300;
        for (Material m : materials(stack.type)) { if (!fluid || ((m.gasProof() == Toggle.ON || !gas) && m.maxTemp() >= temp && (m.cryoProof() == Toggle.ON || temp >= 120))) usable.add(m); }
        String pickedId = CoreStorage.getInstance().getGtPipe(stack.type);
        Material picked = materials(stack.type).stream().filter(m -> m.id().equals(pickedId)).findFirst().orElse(null);
        if (picked != null && usable.contains(picked)) return sized(picked, rate, stack.type);
        if (usable.isEmpty()) return null;
        Fit auto = weakest(usable, rate, stack.type);
        return picked == null ? auto : new Fit(auto.step(), auto.count(), tr("gt.cant", picked.name(), auto.text()), auto.tag());
    }

    /** This material at its smallest size that carries the flow, or as many Huge pipes as it takes. */
    private static Fit sized(Material m, double rate, Type type) {
        for (int size = smallest(type); size < GT_SIZES.length; size++) { if (capacity(m, size, type) >= rate - 1e-6) return new Fit(size, 1, pipe(size, m), "[" + GT_LETTERS[size] + "]"); }
        int count = (int) Math.ceil(rate / capacity(m, 4, type) - 1e-6);
        return new Fit(4, count, tr("gt.many", count, pipe(4, m)), "[" + count + "×H]");
    }

    private static Fit weakest(List<Material> usable, double rate, Type type) {
        Material main = usable.stream().filter(m -> capacity(m, 4, type) >= rate - 1e-6).findFirst().orElse(null);
        if (main == null) return sized(usable.get(usable.size() - 1), rate, type);
        Fit fit = sized(main, rate, type);
        var options = new ArrayList<String>(List.of(fit.text()));
        for (int size = fit.step() - 1; size >= smallest(type) && options.size() < 3; size--) {
            for (Material m : usable) {
                if (capacity(m, size, type) >= rate - 1e-6) { options.add(pipe(size, m)); break; }
            }
        }
        return new Fit(fit.step(), 1, String.join(tr("gt.or"), options), fit.tag());
    }

    /** Item pipes have no Tiny size. */
    private static int smallest(Type type) { return type == Type.FLUID ? 0 : 1; }
    private static String pipe(int size, Material m) { return tr("gt.pipe", tr("gt." + GT_SIZES[size]), m.name()); }
    /** Per second: mB for fluid pipes, items for item pipes. */
    private static double capacity(Material m, int size, Type type) { return type == Type.FLUID ? m.base() * GT_FLUID_MULT[size] * 20 : m.base() * GT_ITEM_MULT[size] * 64; }
    /** Every GregTech fluid or item pipe material, weakest first. */
    public static List<Material> materials(Type type) {
        loadGregtech();
        return type == Type.FLUID ? fluidPipes : itemPipes;
    }

    /** What a Normal pipe of this material carries, as GregTech shows it: mB/t for fluids, items/s for items. */
    public static String normalRate(Material m, Type type) { return type == Type.FLUID ? Math.round(m.base() * GT_FLUID_MULT[2]) + " mB/t" : Math.round(capacity(m, 2, type)) + "/s"; }

    /** The id of this material's Normal pipe item. */
    public static ResourceLocation pipeId(Material m, Type type) { return ResourceLocation.tryParse("gtceu:" + m.id() + "_normal_" + (type == Type.FLUID ? "fluid" : "item") + "_pipe"); }

    /** The Normal pipe item of this material, or empty if the pack has none. */
    public static ItemStack icon(Material m, Type type) {
        Item item = item(pipeId(m, type));
        return item == null || item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    /** Every GregTech material with a fluid or item pipe, weakest first. Read once the game has registered them. */
    private static void loadGregtech() {
        if (!fluidPipes.isEmpty() || !itemPipes.isEmpty()) return;
        Class<?> keys = Reflect.cls("com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey");
        Object manager = Reflect.getStatic(Reflect.cls("com.gregtechceu.gtceu.api.GTCEuAPI"), "materialManager");
        if (!(Reflect.call(manager, "getRegisteredMaterials") instanceof Collection<?> all)) return;
        Object fluidKey = Reflect.getStatic(keys, "FLUID_PIPE"), itemKey = Reflect.getStatic(keys, "ITEM_PIPE");
        List<Material> fluids = new ArrayList<>(), items = new ArrayList<>();
        for (Object material : all) {
            String id = String.valueOf(Reflect.call(material, "getName"));
            String name = Reflect.call(material, "getLocalizedName") instanceof Component c ? c.getString() : id;
            if (Boolean.TRUE.equals(Reflect.call(material, "hasProperty", fluidKey))) {
                Object p = Reflect.call(material, "getProperty", fluidKey);
                if (Reflect.call(p, "getThroughput") instanceof Integer t && Reflect.call(p, "getMaxFluidTemperature") instanceof Integer max) { fluids.add(new Material(id, name, t, Boolean.TRUE.equals(Reflect.call(p, "isGasProof")) ? Toggle.ON : Toggle.OFF, Boolean.TRUE.equals(Reflect.call(p, "isCryoProof")) ? Toggle.ON : Toggle.OFF, max)); }
            }
            if (Boolean.TRUE.equals(Reflect.call(material, "hasProperty", itemKey)) && Reflect.call(Reflect.call(material, "getProperty", itemKey), "getTransferRate") instanceof Float r) { items.add(new Material(id, name, r, Toggle.ON, Toggle.ON, Integer.MAX_VALUE)); }
        }
        fluids.sort(Comparator.comparingDouble(Material::base));
        items.sort(Comparator.comparingDouble(Material::base));
        fluidPipes = fluids;
        itemPipes = items;
    }

    private static String tr(String key, Object... args) { return text("gui.gtcalcboard.pipes." + key, args); }
}
