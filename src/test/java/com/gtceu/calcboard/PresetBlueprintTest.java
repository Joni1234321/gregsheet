package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

public class PresetBlueprintTest {

    @Test
    public void generateAndVerifyPresetBlueprints() {
        // 1. Preset 1: Petrochemical Distillation & 16x Parallel Loop (GTCEu)
        ApiModelGraph petroGraph = new ApiModelGraph();
        
        ApiModelNode oilPump = ApiModelNode.create("Oil Drilling Rig", 20.0, 128.0, ApiModelTypes.Voltage.MV);
        oilPump.setPos(50, 100);
        oilPump.setCardWidth(180);
        oilPump.setCardHeight(130);
        oilPump.setMachineIcon(ResourceLocation.tryParse("gtceu:oil_drilling_rig"));
        oilPump.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oil"), "Oil", 1000.0, 1.0));
        petroGraph.addNode(oilPump);

        ApiModelNode distTower = ApiModelNode.create("Distillation Tower", 100.0, 1920.0, ApiModelTypes.Voltage.EV);
        distTower.setPos(320, 80);
        distTower.setCardWidth(200);
        distTower.setCardHeight(160);
        distTower.setMultiblock(true);
        distTower.setMachineIcon(ResourceLocation.tryParse("gtceu:distillation_tower"));
        distTower.setTargetTier(ApiModelTypes.Voltage.LuV);
        distTower.setParallel(16);
        distTower.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oil"), "Oil", 1000.0, 1.0));
        distTower.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:heavy_fuel"), "Heavy Fuel", 300.0, 1.0));
        distTower.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:light_fuel"), "Light Fuel", 400.0, 1.0));
        distTower.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:naphtha"), "Naphtha", 200.0, 1.0));
        distTower.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:refinery_gas"), "Refinery Gas", 100.0, 1.0));
        
        // Add 16x parallel hatch and LuV energy hatch
        distTower.getAddons().add(new CompatGregtechAddons.ParallelHatch("gtceu:ev_parallel_hatch", "Parallel Control Hatch (16x)", "16x Parallels", ResourceLocation.tryParse("gtceu:ev_parallel_hatch"), 16, false));
        distTower.getAddons().add(new CompatGregtechAddons.EnergyHatch("gtceu:luv_energy_hatch", "Energy Hatch (LuV 1A)", "LuV 1A Power", ResourceLocation.tryParse("gtceu:luv_energy_hatch"), ApiModelTypes.Voltage.LuV, 1, false, false, false));
        petroGraph.addNode(distTower);

        ApiModelNode cracker = ApiModelNode.create("Cracker", 60.0, 512.0, ApiModelTypes.Voltage.HV);
        cracker.setPos(600, 80);
        cracker.setCardWidth(190);
        cracker.setCardHeight(140);
        cracker.setMultiblock(true);
        cracker.setMachineIcon(ResourceLocation.tryParse("gtceu:cracker"));
        cracker.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:heavy_fuel"), "Heavy Fuel", 300.0, 1.0));
        cracker.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0, 1.0));
        cracker.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:cracked_heavy_fuel"), "Cracked Heavy Fuel", 300.0, 1.0));
        petroGraph.addNode(cracker);

        petroGraph.addConnection(oilPump.getId(), 0, distTower.getId(), 0);
        petroGraph.addConnection(distTower.getId(), 0, cracker.getId(), 0);

        ApiModelBox petroFrame = ApiModelBox.createFromNodes("Petrochemical Refining Unit", List.of(oilPump, distTower, cracker), ApiModelBox.COLOR_BLUE);
        petroFrame.setNote("16x Parallel Distillation Tower with LuV Energy Hatch powering EV recipes");
        petroGraph.addFrame(petroFrame);

        String petroCode = ApiStorageBlueprints.Codec.exportToString(petroGraph, 0, 0, 1.0);
        System.out.println("=== PRESET 1: PETROCHEMICAL ===");
        System.out.println(petroCode);
        Assertions.assertNotNull(ApiStorageBlueprints.Codec.importFromString(petroCode, null));

        // 2. Preset 2: Create Kinetics & Create New Age Power
        ApiModelGraph createGraph = new ApiModelGraph();

        ApiModelNode waterWheel = ApiModelNode.create("Large Water Wheel", 20.0, 512.0, ApiModelTypes.Voltage.LV);
        waterWheel.setPos(60, 100);
        waterWheel.setCardWidth(180);
        waterWheel.setCardHeight(120);
        waterWheel.setEnergyType(ApiModelTypes.Energy.KINETIC_SU);
        waterWheel.setGenerator(true);
        waterWheel.setMachineIcon(ResourceLocation.tryParse("create:large_water_wheel"));
        waterWheel.addOutput(ApiModelRecipe.Stack.stressUnit(512.0));
        createGraph.addNode(waterWheel);

        ApiModelNode genCoil = ApiModelNode.create("Generator Coil", 20.0, 512.0, ApiModelTypes.Voltage.ULV);
        genCoil.setPos(300, 100);
        genCoil.setCardWidth(180);
        genCoil.setCardHeight(130);
        genCoil.setEnergyType(ApiModelTypes.Energy.ELECTRIC_FE);
        genCoil.setGenerator(true);
        genCoil.setMachineIcon(ResourceLocation.tryParse("create_new_age:generator_coil"));
        genCoil.addInput(ApiModelRecipe.Stack.stressUnit(512.0));
        genCoil.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("forge:fe"), "FE", 256.0, 1.0));
        createGraph.addNode(genCoil);

        ApiModelNode motor = ApiModelNode.create("Advanced Motor", 20.0, 1024.0, ApiModelTypes.Voltage.LV);
        motor.setPos(540, 100);
        motor.setCardWidth(180);
        motor.setCardHeight(130);
        motor.setEnergyType(ApiModelTypes.Energy.ELECTRIC_FE);
        motor.setMachineIcon(ResourceLocation.tryParse("create_new_age:advanced_motor"));
        motor.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("forge:fe"), "FE", 256.0, 1.0));
        motor.addOutput(ApiModelRecipe.Stack.stressUnit(2048.0));
        createGraph.addNode(motor);

        createGraph.addConnection(waterWheel.getId(), 0, genCoil.getId(), 0);
        createGraph.addConnection(genCoil.getId(), 0, motor.getId(), 0);

        ApiModelBox createFrame = ApiModelBox.createFromNodes("Kinetic & Electricity System", List.of(waterWheel, genCoil, motor), ApiModelBox.COLOR_AMBER);
        createFrame.setNote("Water Wheel 512 SU -> Generator Coil -> FE -> Advanced Motor");
        createGraph.addFrame(createFrame);

        String createCode = ApiStorageBlueprints.Codec.exportToString(createGraph, 0, 0, 1.0);
        System.out.println("=== PRESET 2: CREATE & NEW AGE ===");
        System.out.println(createCode);
        Assertions.assertNotNull(ApiStorageBlueprints.Codec.importFromString(createCode, null));

        // 3. Preset 3: Multiblock Construction BOM & Compound Module (GTCEu)
        ApiModelGraph bomGraph = new ApiModelGraph();
        ApiModelNode ebf = ApiModelNode.create("Electric Blast Furnace", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        ebf.setPos(50, 100);
        ebf.setCardWidth(200);
        ebf.setCardHeight(150);
        ebf.setMultiblock(true);
        ebf.setMachineIcon(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
        ebf.getAddons().add(new CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "Energy Hatch (MV 1A)", "MV Power", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        ebf.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
        ebf.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:steel_ingot"), "Steel Ingot", 1.0));
        bomGraph.addNode(ebf);

        ApiModelNode lcr = ApiModelNode.create("Large Chemical Reactor", 120.0, 480.0, ApiModelTypes.Voltage.HV);
        lcr.setPos(320, 100);
        lcr.setCardWidth(200);
        lcr.setCardHeight(150);
        lcr.setMultiblock(true);
        lcr.setMachineIcon(ResourceLocation.tryParse("gtceu:large_chemical_reactor"));
        lcr.getAddons().add(new CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "Energy Hatch (HV 1A)", "HV Power", ResourceLocation.tryParse("gtceu:hv_energy_hatch"), ApiModelTypes.Voltage.HV, 1, false, false, false));
        lcr.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:steel_ingot"), "Steel Ingot", 1.0));
        lcr.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:stainless_steel_ingot"), "Stainless Steel Ingot", 1.0));
        bomGraph.addNode(lcr);

        bomGraph.addConnection(ebf.getId(), 0, lcr.getId(), 0);

        ApiModelBox bomFrame = ApiModelBox.createFromNodes("High-Tier Metallurgy Compound", List.of(ebf, lcr), ApiModelBox.COLOR_PURPLE);
        bomFrame.setNote("EBF + LCR Steel & Stainless Steel Production line for Multiblock BOM inspection");
        bomGraph.addFrame(bomFrame);

        String bomCode = ApiStorageBlueprints.Codec.exportToString(bomGraph, 0, 0, 1.0);
        System.out.println("=== PRESET 3: MULTIBLOCK BOM & COMPOUND ===");
        System.out.println(bomCode);
        Assertions.assertNotNull(ApiStorageBlueprints.Codec.importFromString(bomCode, null));

        // 4. Preset 4: Thermal & Systeams Boiler & Steam Dynamo
        ApiModelGraph thermalGraph = new ApiModelGraph();
        ApiModelNode boiler = ApiModelNode.create("Compression Boiler", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler.setPos(60, 100);
        boiler.setCardWidth(200);
        boiler.setCardHeight(150);
        boiler.setEnergyType(ApiModelTypes.Energy.HEAT_OR_SELF);
        boiler.setMachineIcon(ResourceLocation.tryParse("thermal:boiler_compression"));
        boiler.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0, 1.0));
        boiler.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 800.0, 1.0));
        thermalGraph.addNode(boiler);

        ApiModelNode dynamo = ApiModelNode.create("Steam Dynamo", 20.0, 40.0, ApiModelTypes.Voltage.LV);
        dynamo.setPos(320, 100);
        dynamo.setCardWidth(200);
        dynamo.setCardHeight(150);
        dynamo.setEnergyType(ApiModelTypes.Energy.ELECTRIC_FE);
        dynamo.setGenerator(true);
        dynamo.setMachineIcon(ResourceLocation.tryParse("thermal:dynamo_steam"));
        dynamo.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 800.0, 1.0));
        dynamo.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("forge:fe"), "FE", 800.0, 1.0));
        thermalGraph.addNode(dynamo);

        thermalGraph.addConnection(boiler.getId(), 0, dynamo.getId(), 0);

        ApiModelBox thermalFrame = ApiModelBox.createFromNodes("Thermal Steam Power Loop", List.of(boiler, dynamo), ApiModelBox.COLOR_ROSE);
        thermalFrame.setNote("Compression Boiler Water -> Steam -> Steam Dynamo FE Generator");
        thermalGraph.addFrame(thermalFrame);

        String thermalCode = ApiStorageBlueprints.Codec.exportToString(thermalGraph, 0, 0, 1.0);
        System.out.println("=== PRESET 4: THERMAL & SYSTEAMS ===");
        System.out.println(thermalCode);
        Assertions.assertNotNull(ApiStorageBlueprints.Codec.importFromString(thermalCode, null));
    }
}


