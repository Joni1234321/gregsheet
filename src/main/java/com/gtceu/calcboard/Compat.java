package com.gtceu.calcboard;

import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/** Registers the built-in mod adapters. Loaded by name at run time. */
public final class Compat {

    private Compat() {}

    public static void registerBuiltinAdapters() {
        CoreMods.register(new CompatSteam());     // Priority 110
        CoreMods.register(new CompatStarTech());  // Priority 105
        CoreMods.register(new CompatNewAge());    // Priority 105
        CoreMods.register(new CompatThermal());   // Priority 100
        CoreMods.register(new CompatGregtech());  // Priority 100
        CoreMods.register(new CompatDiesel());    // Priority 95
        CoreMods.register(new CompatCreate());    // Priority 90
        CompatVanilla vanilla = new CompatVanilla();
        CoreMods.register(vanilla);               // Priority 0
        CoreMods.setFallbackAdapter(vanilla);
    }

    /** Whether one of the mods is loaded, or with orDev also in a dev run. Tests have no mod list and count as loaded. */
    static boolean anyModLoaded(boolean orDev, String... modIds) {
        try {
            net.minecraftforge.fml.ModList list = net.minecraftforge.fml.ModList.get();
            if (list == null) return true;
            for (String id : modIds) {
                if (list.isLoaded(id)) return true;
            }
            return orDev && !net.minecraftforge.fml.loading.FMLLoader.isProduction();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Reads an EMI recipe's category. Its own class, so EMI classes load only when it is used. */
    static final class EmiCategory {
        static ResourceLocation of(Object emiRecipe) {
            if (emiRecipe instanceof dev.emi.emi.api.recipe.EmiRecipe recipe && recipe.getCategory() != null) {
                return recipe.getCategory().getId();
            }
            return null;
        }
    }

    public static final class Categories {

        private Categories() {}

        /** Generator categories whose path does not end in _generator, _turbine or _dynamo. */
        private static final Set<ResourceLocation> OTHER_GENERATOR_CATEGORIES = Set.of(
                ResourceLocation.tryParse("thermal:stirling_fuel"),
                ResourceLocation.tryParse("thermal:compression_fuel"),
                ResourceLocation.tryParse("thermal:magmatic_fuel"),
                ResourceLocation.tryParse("thermal:numismatic_fuel"),
                ResourceLocation.tryParse("thermal:lapidary_fuel"),
                ResourceLocation.tryParse("thermal:disenchantment_fuel"),
                ResourceLocation.tryParse("thermal:gourmand_fuel"),
                ResourceLocation.tryParse("createdieselgenerators:diesel_engine"),
                ResourceLocation.tryParse("createdieselgenerators:large_diesel_engine"),
                ResourceLocation.tryParse("create_new_age:generator_coil"),
                ResourceLocation.tryParse("create_new_age:motor"),
                ResourceLocation.tryParse("gtcalcboard:kinetic_generation")
        );

        private static final Set<ResourceLocation> KINETIC_SEARCH_IDS = Set.of(
                ResourceLocation.tryParse("create:stress_units"),
                ResourceLocation.tryParse("create:cogwheel"),
                ResourceLocation.tryParse("create:large_cogwheel"),
                ResourceLocation.tryParse("create:shaft")
        );

        public static boolean isGeneratorOrBoilerCategory(ResourceLocation categoryId) {
            if (CompatGregtechPower.Boilers.isBoilerCategory(categoryId)) return true;
            if (categoryId == null) return false;
            if (OTHER_GENERATOR_CATEGORIES.contains(categoryId)) return true;
            String path = categoryId.getPath();
            return path.endsWith("_generator") || path.equals("generator")
                    || path.endsWith("_turbine") || path.equals("turbine")
                    || path.endsWith("_dynamo") || path.equals("dynamo");
        }

        public static boolean isKineticUnitOrGear(ResourceLocation id) {
            return id != null && KINETIC_SEARCH_IDS.contains(id);
        }
    }
}
