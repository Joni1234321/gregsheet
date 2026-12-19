package com.gtceu.calcboard;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public final class CompatGregtechMcf {
    private CompatGregtechMcf() {}

    /** Fuels for GTCEu combustion engines and the Star Technology modular combustion frame. */
    public enum Fuel {
        CETANE_DIESEL("Cetane Diesel", "cetane_boosted_diesel", 720.0),
        DIESEL("Diesel", "diesel", 480.0),
        HIGH_OCTANE_GASOLINE("High Octane Gas", "high_octane_gasoline", 3200.0),
        GASOLINE("Gasoline", "gasoline", 1600.0),
        BIO_DIESEL("Bio Diesel", "bio_diesel", 256.0),
        ROCKET_FUEL("Rocket Fuel", "rocket_fuel", 5120.0),
        RP_1("RP-1", "rp_1", 7680.0),
        MONOMETHYLHYDRAZINE("Monomethylhydrazine", "monomethylhydrazine", 12800.0),
        SORBITOL_HYPERGOLIC_FUEL("Sorbitol Hypergolic Fuel", "sorbitol_hypergolic_fuel", 20480.0);

        private final String displayName;
        private final ResourceLocation fluidId;
        private final double energyPerMb;

        Fuel(String displayName, String fluid, double energyPerMb) {
            this.displayName = displayName;
            this.fluidId = ResourceLocation.tryParse("gtceu:" + fluid);
            this.energyPerMb = energyPerMb;
        }

        public String getDisplayName() { return displayName; }
        public ResourceLocation getFluidId() { return fluidId; }
        public double getEnergyPerMb() { return energyPerMb; }

        public static Fuel fromFluidId(ResourceLocation id) {
            for (Fuel f : values()) if (f.fluidId.equals(id)) return f;
            return null;
        }

        static Fuel fromIdOrDefault(String id, ModuleType moduleType) {
            for (Fuel f : values()) {
                if (f.fluidId.toString().equalsIgnoreCase(id) || f.name().equalsIgnoreCase(id) || f.displayName.equalsIgnoreCase(id)) return f;
            }
            return moduleType.getDefaultFuel();
        }
    }

    /** One docked module slot of the Modular Combustion Frame. */
    public static class Slot {
        private final int slotIndex;
        private boolean enabled;
        private ModuleType moduleType;
        private Fuel fuel;
        private boolean oxidizerBoosted;

        Slot(int slotIndex, boolean enabled, ModuleType moduleType, Fuel fuel, boolean oxidizerBoosted) {
            this.slotIndex = slotIndex;
            this.enabled = enabled;
            this.moduleType = moduleType;
            setFuel(fuel);
            this.oxidizerBoosted = oxidizerBoosted;
        }

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public ModuleType getModuleType() { return moduleType; }
        public Fuel getFuel() { return fuel; }
        public boolean isOxidizerBoosted() { return oxidizerBoosted; }
        public void setOxidizerBoosted(boolean oxidizerBoosted) { this.oxidizerBoosted = oxidizerBoosted; }

        public void setModuleType(ModuleType moduleType) {
            this.moduleType = moduleType != null ? moduleType : ModuleType.UCM;
            setFuel(fuel);
        }

        public void setFuel(Fuel fuel) {
            this.fuel = fuel != null && moduleType.getAvailableFuels().contains(fuel) ? fuel : moduleType.getDefaultFuel();
        }

        JsonObject toJson() {
            JsonObject json = new JsonObject();
            json.addProperty("slot", slotIndex);
            json.addProperty("enabled", enabled);
            json.addProperty("type", moduleType.name());
            json.addProperty("fuel", fuel.name());
            json.addProperty("oxBoost", oxidizerBoosted);
            return json;
        }

        static Slot fromJson(JsonObject json) {
            ModuleType type = ModuleType.fromNameOrDefault(json.has("type") ? json.get("type").getAsString() : "UCM");
            return new Slot(json.has("slot") ? json.get("slot").getAsInt() : 0,
                    json.has("enabled") && json.get("enabled").getAsBoolean(),
                    type,
                    Fuel.fromIdOrDefault(json.has("fuel") ? json.get("fuel").getAsString() : "CETANE_DIESEL", type),
                    !json.has("oxBoost") || json.get("oxBoost").getAsBoolean());
        }
    }

    /** Star Technology modular combustion and rocket modules. */
    public enum ModuleType {
        UCM("UCM (LuV)", CompatGregtechCombustion.START_T1_COMBUSTION, CoreModelTypes.Voltage.LuV, 1, 5,
                CompatGregtechCombustion.LUBRICANT, 100.0, CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID, 324.0),
        SCM("SCM (ZPM)", CompatGregtechCombustion.START_T2_COMBUSTION, CoreModelTypes.Voltage.ZPM, 1, 6,
                CompatGregtechCombustion.LUBRICANT, 200.0, CompatGregtechCombustion.RED_FUMING_NITRIC_ACID, 432.0),
        SRM("SRM (UV)", CompatGregtechCombustion.START_T3_ROCKET, CoreModelTypes.Voltage.UV, 2, 8,
                CompatGregtechCombustion.TUNGSTEN_DISULFIDE, 200.0, CompatGregtechCombustion.DIOXYGEN_DIFLUORIDE, 756.0),
        NRM("NRM (UEV)", CompatGregtechCombustion.START_T4_ROCKET, CoreModelTypes.Voltage.UEV, 2, 12,
                CompatGregtechCombustion.TUNGSTEN_DISULFIDE, 400.0, CompatGregtechCombustion.FERROCENIUM_SUPEROXIDE, 864.0);

        private static final List<Fuel> COMBUSTION_FUELS = List.of(Fuel.CETANE_DIESEL, Fuel.HIGH_OCTANE_GASOLINE, Fuel.GASOLINE, Fuel.DIESEL, Fuel.BIO_DIESEL);
        private static final List<Fuel> ROCKET_FUELS = List.of(Fuel.ROCKET_FUEL, Fuel.RP_1, Fuel.MONOMETHYLHYDRAZINE, Fuel.SORBITOL_HYPERGOLIC_FUEL);

        private final String displayName;
        private final ResourceLocation machineId;
        private final CoreModelTypes.Voltage tier;
        private final int baseAmps;
        private final int boostAmps;
        private final ResourceLocation lubricantFluid;
        private final double lubricantMbPerPeriod;
        private final ResourceLocation oxidizerFluid;
        private final double oxidizerMbPerPeriod;

        ModuleType(String displayName, ResourceLocation machineId, CoreModelTypes.Voltage tier, int baseAmps, int boostAmps,
                   ResourceLocation lubricantFluid, double lubricantMbPerPeriod, ResourceLocation oxidizerFluid, double oxidizerMbPerPeriod) {
            this.displayName = displayName;
            this.machineId = machineId;
            this.tier = tier;
            this.baseAmps = baseAmps;
            this.boostAmps = boostAmps;
            this.lubricantFluid = lubricantFluid;
            this.lubricantMbPerPeriod = lubricantMbPerPeriod;
            this.oxidizerFluid = oxidizerFluid;
            this.oxidizerMbPerPeriod = oxidizerMbPerPeriod;
        }

        public String getDisplayName() { return displayName; }
        public ResourceLocation getMachineId() { return machineId; }
        public CoreModelTypes.Voltage getTier() { return tier; }
        public int getBaseAmps() { return baseAmps; }
        public int getBoostAmps() { return boostAmps; }
        public ResourceLocation getLubricantFluid() { return lubricantFluid; }
        public double getLubricantMbPerPeriod() { return lubricantMbPerPeriod; }
        public ResourceLocation getOxidizerFluid() { return oxidizerFluid; }
        public double getOxidizerMbPerPeriod() { return oxidizerMbPerPeriod; }

        /** The addon that turns on this module's oxidizer boost: t1 for UCM up to t4 for NRM. */
        public String getOxidizerAddonId() { return "start_core:t" + (ordinal() + 1) + "_oxidizer_boost"; }

        public ModuleType next() { return values()[(ordinal() + 1) % values().length]; }

        List<Fuel> getAvailableFuels() { return this == SRM || this == NRM ? ROCKET_FUELS : COMBUSTION_FUELS; }

        Fuel getDefaultFuel() { return getAvailableFuels().get(0); }

        public Fuel getNextFuel(Fuel current) { return stepFuel(current, 1); }

        public Fuel getPreviousFuel(Fuel current) { return stepFuel(current, -1); }

        private Fuel stepFuel(Fuel current, int step) {
            List<Fuel> fuels = getAvailableFuels();
            int idx = fuels.indexOf(current);
            return idx < 0 ? getDefaultFuel() : fuels.get((idx + step + fuels.size()) % fuels.size());
        }

        public static ModuleType fromMachineId(ResourceLocation id) {
            for (ModuleType t : values()) if (t.machineId.equals(id)) return t;
            return null;
        }

        static ModuleType fromNameOrDefault(String name) {
            for (ModuleType t : values()) {
                if (t.name().equalsIgnoreCase(name) || t.displayName.equalsIgnoreCase(name)) return t;
            }
            return UCM;
        }
    }

    /** The 8 docked module slots of a Modular Combustion Frame, saved as JSON in the node's properties. */
    public static class SlotConfig {
        public static final int MAX_SLOTS = 8;
        private final Slot[] slots = new Slot[MAX_SLOTS];

        public SlotConfig() {
            for (int i = 0; i < MAX_SLOTS; i++) slots[i] = new Slot(i, false, ModuleType.UCM, Fuel.CETANE_DIESEL, true);
        }

        public Slot getSlot(int index) { return slots[index]; }

        public int getActiveSlotCount() { return getActiveSlots().size(); }

        public List<Slot> getActiveSlots() {
            List<Slot> list = new ArrayList<>();
            for (Slot slot : slots) if (slot.enabled) list.add(slot);
            return Collections.unmodifiableList(list);
        }

        public void applyPreset8xUCM() { fillAll(ModuleType.UCM); }

        public void applyPreset8xSCM() { fillAll(ModuleType.SCM); }

        private void fillAll(ModuleType type) {
            for (Slot slot : slots) {
                slot.enabled = true;
                slot.setModuleType(type);
                slot.setFuel(Fuel.CETANE_DIESEL);
                slot.oxidizerBoosted = true;
            }
        }

        public void clearAll() {
            for (Slot slot : slots) slot.enabled = false;
        }

        public static SlotConfig readFromNode(CoreModelNode node) {
            try {
                SlotConfig config = new SlotConfig();
                for (JsonElement elem : JsonParser.parseString(node.getProperties().get(CompatGregtech.Properties.MCF_SLOTS_DATA)).getAsJsonArray()) {
                    if (!elem.isJsonObject()) continue;
                    Slot slot = Slot.fromJson(elem.getAsJsonObject());
                    if (slot.slotIndex >= 0 && slot.slotIndex < MAX_SLOTS) config.slots[slot.slotIndex] = slot;
                }
                return config;
            } catch (Exception e) {
                return new SlotConfig();
            }
        }

        public void saveToNode(CoreModelNode node) {
            com.google.gson.JsonArray array = new com.google.gson.JsonArray();
            for (Slot slot : slots) array.add(slot.toJson());
            node.getProperties().set(CompatGregtech.Properties.MCF_SLOTS_DATA, array.toString());
        }
    }
}
