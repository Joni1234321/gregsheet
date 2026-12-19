package com.gtceu.calcboard;

import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * Bootstrap registrar that loads concrete mod compatibility adapters into the pure domain SPI registry.
 */
public final class Compat {

    private Compat() {}

    public static void registerBuiltinAdapters() {
        CoreMods.register(new CompatSteam());               // Priority 110
        CoreMods.register(new CompatStarTech());                  // Priority 105
        CoreMods.register(new CompatNewAge());           // Priority 105
        CoreMods.register(new CompatThermal());                // Priority 100
        CoreMods.register(new CompatGregtech());                  // Priority 100
        CoreMods.register(new CompatDiesel()); // Priority 95
        CoreMods.register(new CompatCreate());                 // Priority 90
        CompatVanilla vanilla = new CompatVanilla();
        CoreMods.register(vanilla);                                // Priority 0
        CoreMods.setFallbackAdapter(vanilla);
    }

    public static final class Categories {

        private Categories() {}

        private static final Set<ResourceLocation> DEDICATED_GENERATOR_CATEGORIES = Set.of(
                ResourceLocation.tryParse("gtceu:steam_turbine"),
                ResourceLocation.tryParse("gtceu:gas_turbine"),
                ResourceLocation.tryParse("gtceu:plasma_generator"),
                ResourceLocation.tryParse("gtceu:combustion_generator"),
                ResourceLocation.tryParse("gtceu:semi_fluid_generator"),
                ResourceLocation.tryParse("systeams:steam_dynamo"),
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

        public static boolean isBoilerCategory(ResourceLocation categoryId) {
            return CompatGregtechPower.Boilers.isBoilerCategory(categoryId);
        }

        public static boolean isGeneratorCategory(ResourceLocation categoryId) {
            if (categoryId == null) return false;
            if (DEDICATED_GENERATOR_CATEGORIES.contains(categoryId)) return true;
            String path = categoryId.getPath();
            return path.endsWith("_generator") || path.equals("generator")
                    || path.endsWith("_turbine") || path.equals("turbine")
                    || path.endsWith("_dynamo") || path.equals("dynamo");
        }

        public static boolean isGeneratorOrBoilerCategory(ResourceLocation categoryId) {
            return isBoilerCategory(categoryId) || isGeneratorCategory(categoryId);
        }

        public static boolean isKineticUnitOrGear(ResourceLocation id) {
            if (id == null) return false;
            if (KINETIC_SEARCH_IDS.contains(id)) return true;
            if (!"create".equals(id.getNamespace())) return false;
            String path = id.getPath();
            return "stress_units".equals(path) || "cogwheel".equals(path) || "large_cogwheel".equals(path);
        }
    }
}
