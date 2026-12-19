package com.gtceu.calcboard.compat.create;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class CreateStressHelper {

    public record KineticStats(double capacityPerRpm, int rpm, double totalSu) {}

    private static final Method GET_CAPACITY_METHOD;
    private static final Method GET_IMPACT_METHOD;
    private static final Object RPM_REGISTRY;
    private static final Method REGISTRY_GET_METHOD;
    private static final Method RPM_VALUE_METHOD;

    /** Total stress units produced by one Create steam engine. */
    public static final double STEAM_ENGINE_TOTAL_SU = 2048.0;
    public static final int STEAM_ENGINE_RPM = 64;

    private static final List<Class<?>> STEAM_ENGINE_CLASSES;

    static {
        Method getCap = null;
        Method getImp = null;
        Object rpmReg = null;
        Method regGet = null;
        Method rpmVal = null;
        try {
            Class<?> bsvClass = Class.forName("com.simibubi.create.api.stress.BlockStressValues");
            getCap = bsvClass.getMethod("getCapacity", Block.class);
            getImp = bsvClass.getMethod("getImpact", Block.class);

            Field rpmField = bsvClass.getField("RPM");
            rpmReg = rpmField.get(null);

            Class<?> registryClass = Class.forName("com.simibubi.create.api.registry.SimpleRegistry");
            regGet = registryClass.getMethod("get", Object.class);

            Class<?> genRpmClass = Class.forName("com.simibubi.create.api.stress.BlockStressValues$GeneratedRpm");
            rpmVal = genRpmClass.getMethod("value");
        } catch (Throwable ignored) {
        }
        GET_CAPACITY_METHOD = getCap;
        GET_IMPACT_METHOD = getImp;
        RPM_REGISTRY = rpmReg;
        REGISTRY_GET_METHOD = regGet;
        RPM_VALUE_METHOD = rpmVal;

        List<Class<?>> steamClasses = new ArrayList<>();
        String[] classNames = {
                "com.simibubi.create.content.kinetics.steamEngine.SteamEngineBlock",
                "com.teammoeg.steampowered.content.engine.SteamEngineBlock",
                "com.teammoeg.steampowered.content.engine.SteamEngineFlywheelBlock"
        };
        for (String name : classNames) {
            try {
                steamClasses.add(Class.forName(name));
            } catch (Throwable ignored) {
            }
        }
        STEAM_ENGINE_CLASSES = Collections.unmodifiableList(steamClasses);
    }

    private CreateStressHelper() {}

    @SuppressWarnings("deprecation")
    public static Block findBlock(ResourceLocation id) {
        if (id == null) return null;
        try {
            if (BuiltInRegistries.BLOCK != null && BuiltInRegistries.BLOCK.containsKey(id)) {
                return BuiltInRegistries.BLOCK.get(id);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static double getCapacity(Block block, double fallback) {
        if (block == null || GET_CAPACITY_METHOD == null) return fallback;
        try {
            double cap = (double) GET_CAPACITY_METHOD.invoke(null, block);
            return cap > 0.0 ? cap : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public static double getImpact(Block block, double fallback) {
        if (block == null || GET_IMPACT_METHOD == null) return fallback;
        try {
            double impact = (double) GET_IMPACT_METHOD.invoke(null, block);
            return impact > 0.0 ? impact : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public static int getGeneratedRpm(Block block, int fallback) {
        if (block == null || RPM_REGISTRY == null || REGISTRY_GET_METHOD == null || RPM_VALUE_METHOD == null) {
            return fallback;
        }
        try {
            Object rpmObj = REGISTRY_GET_METHOD.invoke(RPM_REGISTRY, block);
            if (rpmObj != null) {
                return (int) RPM_VALUE_METHOD.invoke(rpmObj);
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    public static KineticStats deduceGeneratorStats(ResourceLocation itemId, double fallbackCapacityPerRpm, int fallbackRpm) {
        Block block = findBlock(itemId);
        if (isSteamEngine(block)) {
            return new KineticStats(STEAM_ENGINE_TOTAL_SU / STEAM_ENGINE_RPM, STEAM_ENGINE_RPM, STEAM_ENGINE_TOTAL_SU);
        }
        double cap = getCapacity(block, fallbackCapacityPerRpm);
        int rpm = getGeneratedRpm(block, fallbackRpm);
        double totalSu = cap * rpm;
        return new KineticStats(cap, rpm, totalSu);
    }

    public static boolean isSteamEngine(Block block) {
        if (block == null || STEAM_ENGINE_CLASSES.isEmpty()) return false;
        for (Class<?> cls : STEAM_ENGINE_CLASSES) {
            if (cls.isInstance(block)) return true;
        }
        return false;
    }

    public static KineticStats calculateWindmillStats(int sails) {
        int clampedSails = Math.max(8, Math.min(128, sails));
        int tier = Math.min(16, clampedSails / 8);
        int rpm = Math.max(1, tier);
        double totalSu = clampedSails * 64.0;
        double capPerRpm = totalSu / rpm;
        return new KineticStats(capPerRpm, rpm, totalSu);
    }
}
