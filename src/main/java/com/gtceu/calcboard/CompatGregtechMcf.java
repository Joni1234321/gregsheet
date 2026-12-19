package com.gtceu.calcboard;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public final class CompatGregtechMcf {
    private CompatGregtechMcf() {}

    /**
     * Standard fuels supported in GTCEu combustion engines and Star Technology modular complex.
     */
    public enum Fuel {
        CETANE_DIESEL("Cetane Diesel", ResourceLocation.tryParse("gtceu:cetane_boosted_diesel"), 720.0),
        DIESEL("Diesel", ResourceLocation.tryParse("gtceu:diesel"), 480.0),
        HIGH_OCTANE_GASOLINE("High Octane Gas", ResourceLocation.tryParse("gtceu:high_octane_gasoline"), 3200.0),
        GASOLINE("Gasoline", ResourceLocation.tryParse("gtceu:gasoline"), 1600.0),
        BIO_DIESEL("Bio Diesel", ResourceLocation.tryParse("gtceu:bio_diesel"), 256.0),
        ROCKET_FUEL("Rocket Fuel", ResourceLocation.tryParse("gtceu:rocket_fuel"), 5120.0),
        RP_1("RP-1", ResourceLocation.tryParse("gtceu:rp_1"), 7680.0),
        MONOMETHYLHYDRAZINE("Monomethylhydrazine", ResourceLocation.tryParse("gtceu:monomethylhydrazine"), 12800.0),
        SORBITOL_HYPERGOLIC_FUEL("Sorbitol Hypergolic Fuel", ResourceLocation.tryParse("gtceu:sorbitol_hypergolic_fuel"), 20480.0);

        private final String displayName;
        private final ResourceLocation fluidId;
        private final double energyPerMb;

        Fuel(String displayName, ResourceLocation fluidId, double energyPerMb) {
            this.displayName = displayName;
            this.fluidId = fluidId;
            this.energyPerMb = energyPerMb;
        }

        public String getDisplayName() {
            return displayName;
        }

        public ResourceLocation getFluidId() {
            return fluidId;
        }

        public double getEnergyPerMb() {
            return energyPerMb;
        }

        public Fuel next() {
            Fuel[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static Fuel fromFluidId(ResourceLocation id) {
            if (id == null) return null;
            for (Fuel f : values()) {
                if (id.equals(f.fluidId)) {
                    return f;
                }
            }
            return null;
        }

        public static Fuel fromIdOrDefault(String id) {
            return fromIdOrDefault(id, null);
        }

        public static Fuel fromIdOrDefault(String id, ModuleType moduleType) {
            Fuel defaultFuel = (moduleType != null) ? moduleType.getDefaultFuel() : CETANE_DIESEL;
            if (id == null || id.isBlank()) return defaultFuel;
            for (Fuel f : values()) {
                if (f.fluidId.toString().equalsIgnoreCase(id) || f.name().equalsIgnoreCase(id) || f.displayName.equalsIgnoreCase(id)) {
                    return f;
                }
            }
            return defaultFuel;
        }
    }

    /**
     * Individual slot descriptor for docked module multis inside Modular Combustion Frame.
     */
    public static class Slot {

        private final int slotIndex;
        private boolean enabled;
        private ModuleType moduleType;
        private Fuel fuel;
        private boolean oxidizerBoosted;

        public Slot(int slotIndex) {
            this(slotIndex, false, ModuleType.UCM, Fuel.CETANE_DIESEL, true);
        }

        public Slot(int slotIndex, boolean enabled, ModuleType moduleType, Fuel fuel, boolean oxidizerBoosted) {
            this.slotIndex = slotIndex;
            this.enabled = enabled;
            this.moduleType = moduleType != null ? moduleType : ModuleType.UCM;
            this.fuel = (fuel != null && this.moduleType.isValidFuel(fuel)) ? fuel : this.moduleType.getDefaultFuel();
            this.oxidizerBoosted = oxidizerBoosted;
        }

        public int getSlotIndex() {
            return slotIndex;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public ModuleType getModuleType() {
            return moduleType;
        }

        public void setModuleType(ModuleType moduleType) {
            this.moduleType = moduleType != null ? moduleType : ModuleType.UCM;
            if (!this.moduleType.isValidFuel(this.fuel)) {
                this.fuel = this.moduleType.getDefaultFuel();
            }
        }

        public Fuel getFuel() {
            return fuel;
        }

        public void setFuel(Fuel fuel) {
            this.fuel = (fuel != null && this.moduleType.isValidFuel(fuel)) ? fuel : this.moduleType.getDefaultFuel();
        }

        public boolean isOxidizerBoosted() {
            return oxidizerBoosted;
        }

        public void setOxidizerBoosted(boolean oxidizerBoosted) {
            this.oxidizerBoosted = oxidizerBoosted;
        }

        public JsonObject toJson() {
            JsonObject json = new JsonObject();
            json.addProperty("slot", slotIndex);
            json.addProperty("enabled", enabled);
            json.addProperty("type", moduleType.name());
            json.addProperty("fuel", fuel.name());
            json.addProperty("oxBoost", oxidizerBoosted);
            return json;
        }

        public static Slot fromJson(JsonObject json) {
            if (json == null) return new Slot(0);
            int slot = json.has("slot") ? json.get("slot").getAsInt() : 0;
            boolean enabled = json.has("enabled") && json.get("enabled").getAsBoolean();
            String typeName = json.has("type") ? json.get("type").getAsString() : "UCM";
            String fuelName = json.has("fuel") ? json.get("fuel").getAsString() : "CETANE_DIESEL";
            boolean oxBoost = !json.has("oxBoost") || json.get("oxBoost").getAsBoolean();

            ModuleType type = ModuleType.fromNameOrDefault(typeName);
            Fuel fuel = Fuel.fromIdOrDefault(fuelName, type);
            return new Slot(slot, enabled, type, fuel, oxBoost);
        }

        public Slot copy() {
            return new Slot(slotIndex, enabled, moduleType, fuel, oxidizerBoosted);
        }
    }

    /**
     * Enumeration of Star Technology modular combustion and rocket module multiblock archetypes.
     */
    public enum ModuleType {
        UCM("UCM (LuV)", CompatGregtechCombustion.START_T1_COMBUSTION, CoreModelTypes.Voltage.LuV, 1, 5,
                CompatGregtechCombustion.LUBRICANT, 100.0, CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID, 324.0),
        SCM("SCM (ZPM)", CompatGregtechCombustion.START_T2_COMBUSTION, CoreModelTypes.Voltage.ZPM, 1, 6,
                CompatGregtechCombustion.LUBRICANT, 200.0, CompatGregtechCombustion.RED_FUMING_NITRIC_ACID, 432.0),
        SRM("SRM (UV)", CompatGregtechCombustion.START_T3_ROCKET, CoreModelTypes.Voltage.UV, 2, 8,
                CompatGregtechCombustion.TUNGSTEN_DISULFIDE, 200.0, CompatGregtechCombustion.DIOXYGEN_DIFLUORIDE, 756.0),
        NRM("NRM (UEV)", CompatGregtechCombustion.START_T4_ROCKET, CoreModelTypes.Voltage.UEV, 2, 12,
                CompatGregtechCombustion.TUNGSTEN_DISULFIDE, 400.0, CompatGregtechCombustion.FERROCENIUM_SUPEROXIDE, 864.0);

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
                      ResourceLocation lubricantFluid, double lubricantMbPerPeriod,
                      ResourceLocation oxidizerFluid, double oxidizerMbPerPeriod) {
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

        public String getDisplayName() {
            return displayName;
        }

        public ResourceLocation getMachineId() {
            return machineId;
        }

        public CoreModelTypes.Voltage getTier() {
            return tier;
        }

        public int getBaseAmps() {
            return baseAmps;
        }

        public int getBoostAmps() {
            return boostAmps;
        }

        public ResourceLocation getLubricantFluid() {
            return lubricantFluid;
        }

        public double getLubricantMbPerPeriod() {
            return lubricantMbPerPeriod;
        }

        public ResourceLocation getOxidizerFluid() {
            return oxidizerFluid;
        }

        public double getOxidizerMbPerPeriod() {
            return oxidizerMbPerPeriod;
        }

        public ModuleType next() {
            ModuleType[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public boolean isRocket() {
            return this == SRM || this == NRM;
        }

        public List<Fuel> getAvailableFuels() {
            if (isRocket()) {
                return ROCKET_FUELS;
            }
            return COMBUSTION_FUELS;
        }

        public Fuel getDefaultFuel() {
            return isRocket() ? Fuel.ROCKET_FUEL : Fuel.CETANE_DIESEL;
        }

        public boolean isValidFuel(Fuel fuel) {
            return fuel != null && getAvailableFuels().contains(fuel);
        }

        public Fuel getNextFuel(Fuel current) {
            List<Fuel> fuels = getAvailableFuels();
            int idx = fuels.indexOf(current);
            if (idx < 0) return getDefaultFuel();
            return fuels.get((idx + 1) % fuels.size());
        }

        public Fuel getPreviousFuel(Fuel current) {
            List<Fuel> fuels = getAvailableFuels();
            int idx = fuels.indexOf(current);
            if (idx < 0) return getDefaultFuel();
            return fuels.get((idx - 1 + fuels.size()) % fuels.size());
        }

        private static final List<Fuel> COMBUSTION_FUELS = List.of(
                Fuel.CETANE_DIESEL,
                Fuel.HIGH_OCTANE_GASOLINE,
                Fuel.GASOLINE,
                Fuel.DIESEL,
                Fuel.BIO_DIESEL
        );

        private static final List<Fuel> ROCKET_FUELS = List.of(
                Fuel.ROCKET_FUEL,
                Fuel.RP_1,
                Fuel.MONOMETHYLHYDRAZINE,
                Fuel.SORBITOL_HYPERGOLIC_FUEL
        );

        public static ModuleType fromNameOrDefault(String name) {
            if (name == null || name.isBlank()) return UCM;
            for (ModuleType t : values()) {
                if (t.name().equalsIgnoreCase(name) || t.displayName.equalsIgnoreCase(name)) {
                    return t;
                }
            }
            return UCM;
        }
    }

    /**
     * Manages 1 to 8 docked module slot configurations for Modular Combustion Frame.
     */
    public static class SlotConfig {

        public static final int MAX_SLOTS = 8;
        private final Slot[] slots = new Slot[MAX_SLOTS];

        public SlotConfig() {
            for (int i = 0; i < MAX_SLOTS; i++) {
                slots[i] = new Slot(i);
            }
        }

        public Slot getSlot(int index) {
            if (index < 0 || index >= MAX_SLOTS) {
                throw new IndexOutOfBoundsException("Slot index must be 0.." + (MAX_SLOTS - 1));
            }
            return slots[index];
        }

        public int getActiveSlotCount() {
            int count = 0;
            for (Slot slot : slots) {
                if (slot.isEnabled()) count++;
            }
            return count;
        }

        public List<Slot> getActiveSlots() {
            List<Slot> list = new ArrayList<>();
            for (Slot slot : slots) {
                if (slot.isEnabled()) {
                    list.add(slot);
                }
            }
            return Collections.unmodifiableList(list);
        }

        public void applyPreset8xUCM() {
            for (int i = 0; i < MAX_SLOTS; i++) {
                slots[i].setEnabled(true);
                slots[i].setModuleType(ModuleType.UCM);
                slots[i].setFuel(Fuel.CETANE_DIESEL);
                slots[i].setOxidizerBoosted(true);
            }
        }

        public void applyPreset8xSCM() {
            for (int i = 0; i < MAX_SLOTS; i++) {
                slots[i].setEnabled(true);
                slots[i].setModuleType(ModuleType.SCM);
                slots[i].setFuel(Fuel.CETANE_DIESEL);
                slots[i].setOxidizerBoosted(true);
            }
        }

        public void clearAll() {
            for (int i = 0; i < MAX_SLOTS; i++) {
                slots[i].setEnabled(false);
            }
        }

        public JsonArray toJsonArray() {
            JsonArray array = new JsonArray();
            for (Slot slot : slots) {
                array.add(slot.toJson());
            }
            return array;
        }

        public static SlotConfig fromJsonArray(JsonArray array) {
            SlotConfig config = new SlotConfig();
            if (array == null) return config;

            for (JsonElement elem : array) {
                if (elem != null && elem.isJsonObject()) {
                    Slot slot = Slot.fromJson(elem.getAsJsonObject());
                    int idx = slot.getSlotIndex();
                    if (idx >= 0 && idx < MAX_SLOTS) {
                        config.slots[idx] = slot;
                    }
                }
            }
            return config;
        }

        public String serialize() {
            return toJsonArray().toString();
        }

        public static SlotConfig deserialize(String jsonStr) {
            if (jsonStr == null || jsonStr.isBlank() || "[]".equals(jsonStr.trim())) {
                return new SlotConfig();
            }
            try {
                JsonElement elem = JsonParser.parseString(jsonStr);
                if (elem != null && elem.isJsonArray()) {
                    return fromJsonArray(elem.getAsJsonArray());
                }
            } catch (Exception ignored) {}
            return new SlotConfig();
        }

        public static SlotConfig readFromNode(CoreModelNode node) {
            if (node == null) return new SlotConfig();
            String raw = node.getProperties().get(CompatGregtech.Properties.MCF_SLOTS_DATA);
            return deserialize(raw);
        }

        public void saveToNode(CoreModelNode node) {
            if (node == null) return;
            node.getProperties().set(CompatGregtech.Properties.MCF_SLOTS_DATA, serialize());
        }

        public SlotConfig copy() {
            SlotConfig cp = new SlotConfig();
            for (int i = 0; i < MAX_SLOTS; i++) {
                cp.slots[i] = this.slots[i].copy();
            }
            return cp;
        }
    }
}
