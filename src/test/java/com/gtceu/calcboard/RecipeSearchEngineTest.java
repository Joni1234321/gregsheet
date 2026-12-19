package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientSearch.ParsedQuery;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class RecipeSearchEngineTest {

    private ApiModelRecipe.Searchable createMockRecipe(
            String displayName,
            String modId,
            String categoryId,
            String categoryName,
            List<String> outputNames,
            List<String> inputNames,
            List<String> tags
    ) {
        StringBuilder outSb = new StringBuilder();
        outputNames.forEach(o -> outSb.append(o.toLowerCase()).append(" "));
        StringBuilder inSb = new StringBuilder();
        inputNames.forEach(i -> inSb.append(i.toLowerCase()).append(" "));
        tags.forEach(t -> outSb.append(t.toLowerCase()).append(" "));

        net.minecraft.resources.ResourceLocation[] outIds = outputNames.stream()
                .map(n -> net.minecraft.resources.ResourceLocation.tryParse(modId + ":" + n.toLowerCase().replace(' ', '_')))
                .toArray(net.minecraft.resources.ResourceLocation[]::new);
        net.minecraft.resources.ResourceLocation[] inIds = inputNames.stream()
                .map(n -> net.minecraft.resources.ResourceLocation.tryParse(modId + ":" + n.toLowerCase().replace(' ', '_')))
                .toArray(net.minecraft.resources.ResourceLocation[]::new);
        String[] outNamesArr = outputNames.toArray(new String[0]);
        String[] inNamesArr = inputNames.toArray(new String[0]);

        return new ApiModelRecipe.Searchable(
                null,
                displayName,
                modId.toLowerCase(),
                categoryId.toLowerCase(),
                categoryName.toLowerCase(),
                inSb.toString().trim(),
                outSb.toString().trim(),
                inIds,
                outIds,
                inNamesArr,
                outNamesArr
        );
    }

    @Test
    public void testMultiTokenAndSearch() {
        ApiModelRecipe.Searchable pyrolyseOil = createMockRecipe(
                "Heavy Oil from Logs",
                "gtceu",
                "pyrolyse_oven",
                "Pyrolyse Oven",
                List.of("Heavy Oil", "Charcoal"),
                List.of("Oak Log", "Nitrogen"),
                List.of("minecraft:logs")
        );

        ApiModelRecipe.Searchable blastFurnaceSteel = createMockRecipe(
                "Steel Ingot",
                "gtceu",
                "electric_blast_furnace",
                "Electric Blast Furnace",
                List.of("Steel Ingot", "Slag"),
                List.of("Iron Ingot", "Oxygen"),
                List.of("forge:ingots/iron")
        );

        ParsedQuery q1 = ClientSearch.parseQuery("pyrolyse oil");
        assertTrue(ClientSearch.matches(pyrolyseOil, q1));
        assertFalse(ClientSearch.matches(blastFurnaceSteel, q1));

        ParsedQuery q2 = ClientSearch.parseQuery("pyrolyse & charcoal");
        assertTrue(ClientSearch.matches(pyrolyseOil, q2));
        assertFalse(ClientSearch.matches(blastFurnaceSteel, q2));
    }

    @Test
    public void testOrCondition() {
        ApiModelRecipe.Searchable pyrolyseOil = createMockRecipe(
                "Heavy Oil", "gtceu", "pyrolyse_oven", "Pyrolyse Oven",
                List.of("Heavy Oil"), List.of("Oak Log"), List.of()
        );
        ApiModelRecipe.Searchable pyrolyseCreosote = createMockRecipe(
                "Creosote Oil", "gtceu", "pyrolyse_oven", "Pyrolyse Oven",
                List.of("Creosote Oil"), List.of("Oak Log"), List.of()
        );
        ApiModelRecipe.Searchable steel = createMockRecipe(
                "Steel Ingot", "gtceu", "electric_blast_furnace", "Electric Blast Furnace",
                List.of("Steel Ingot"), List.of("Iron Ingot"), List.of()
        );

        ParsedQuery q = ClientSearch.parseQuery("oil | creosote");
        assertTrue(ClientSearch.matches(pyrolyseOil, q));
        assertTrue(ClientSearch.matches(pyrolyseCreosote, q));
        assertFalse(ClientSearch.matches(steel, q));
    }

    @Test
    public void testNotCondition() {
        ApiModelRecipe.Searchable recipeWithCharcoal = createMockRecipe(
                "Heavy Oil from Logs", "gtceu", "pyrolyse_oven", "Pyrolyse Oven",
                List.of("Heavy Oil", "Charcoal"), List.of("Oak Log"), List.of()
        );
        ApiModelRecipe.Searchable recipeWithoutCharcoal = createMockRecipe(
                "Heavy Oil from Biomass", "gtceu", "distillery", "Distillery",
                List.of("Heavy Oil"), List.of("Biomass"), List.of()
        );

        ParsedQuery q = ClientSearch.parseQuery("oil !charcoal");
        assertFalse(ClientSearch.matches(recipeWithCharcoal, q));
        assertTrue(ClientSearch.matches(recipeWithoutCharcoal, q));
    }

    @Test
    public void testPrefixFilters() {
        ApiModelRecipe.Searchable gtceuRecipe = createMockRecipe(
                "Copper Ingot", "gtceu", "electric_blast_furnace", "Electric Blast Furnace",
                List.of("Copper Ingot"), List.of("Copper Dust"), List.of("forge:dusts/copper")
        );
        ApiModelRecipe.Searchable thermalRecipe = createMockRecipe(
                "Copper Ingot", "thermal", "furnace", "Induction Smelter",
                List.of("Copper Ingot"), List.of("Copper Ore"), List.of("forge:ores/copper")
        );

        // Mod ID filter
        ParsedQuery qMod = ClientSearch.parseQuery("@gtceu copper");
        assertTrue(ClientSearch.matches(gtceuRecipe, qMod));
        assertFalse(ClientSearch.matches(thermalRecipe, qMod));

        // Category filter
        ParsedQuery qCat = ClientSearch.parseQuery("[electric_blast_furnace]");
        assertTrue(ClientSearch.matches(gtceuRecipe, qCat));
        assertFalse(ClientSearch.matches(thermalRecipe, qCat));

        // Tag filter
        ParsedQuery qTag = ClientSearch.parseQuery("#forge:dusts/copper");
        assertTrue(ClientSearch.matches(gtceuRecipe, qTag));
        assertFalse(ClientSearch.matches(thermalRecipe, qTag));
    }

    @Test
    public void testQuotedPhrase() {
        ApiModelRecipe.Searchable r1 = createMockRecipe(
                "Heavy Fuel Processing", "gtceu", "chemical_reactor", "Chemical Reactor",
                List.of("Heavy Fuel"), List.of("Hydrogen"), List.of()
        );
        ApiModelRecipe.Searchable r2 = createMockRecipe(
                "Heavy Iron with Fuel", "gtceu", "chemical_reactor", "Chemical Reactor",
                List.of("Iron"), List.of("Heavy Block", "Fuel Pellets"), List.of()
        );

        ParsedQuery q = ClientSearch.parseQuery("\"Heavy Fuel\"");
        assertTrue(ClientSearch.matches(r1, q));
        // r2 has "Heavy" and "Fuel" but not contiguous "heavy fuel"
        assertFalse(ClientSearch.matches(r2, q));
    }

    @Test
    public void testLongComplexMultiTokenQuery() {
        ApiModelRecipe.Searchable advancedRecipe = createMockRecipe(
                "Superconducting Wire Processing",
                "gtceu",
                "wiremill",
                "Wiremill",
                List.of("Superconductor Wire", "Tiny Pile of Ash"),
                List.of("Superconducting Alloy Ingot", "Liquid Helium"),
                List.of("forge:wires/superconducting", "forge:ingots/alloy")
        );

        ApiModelRecipe.Searchable wrongModRecipe = createMockRecipe(
                "Superconductor Wire Processing",
                "create",
                "mechanical_press",
                "Mechanical Press",
                List.of("Superconductor Wire"),
                List.of("Superconducting Alloy Ingot"),
                List.of()
        );

        // 5+ token complex query with @mod, [cat], negation, tag, and keyword
        ParsedQuery longQuery = ClientSearch.parseQuery("@gtceu [wiremill] wire #forge:wires/superconducting !nitrogen");
        assertTrue(ClientSearch.matches(advancedRecipe, longQuery));
        assertFalse(ClientSearch.matches(wrongModRecipe, longQuery));

        // Negation fails when excluded term is present
        ParsedQuery negatedFailQuery = ClientSearch.parseQuery("@gtceu wire !ash");
        assertFalse(ClientSearch.matches(advancedRecipe, negatedFailQuery));
    }

    @Test
    public void testCalculateRankScoringAndShortCircuit() {
        ApiModelRecipe.Searchable ebfSteel = createMockRecipe(
                "Steel Ingot",
                "gtceu",
                "electric_blast_furnace",
                "Electric Blast Furnace",
                List.of("Steel Ingot", "Slag"),
                List.of("Iron Ingot", "Oxygen"),
                List.of()
        );

        // 1. Top score (3): matches directly in output or display name
        ParsedQuery qOutput = ClientSearch.parseQuery("Steel Ingot");
        assertEquals(3, ClientSearch.calculateRank(ebfSteel, qOutput));

        // 2. Medium score (2): matches in input or category
        ParsedQuery qInput = ClientSearch.parseQuery("Oxygen");
        assertEquals(2, ClientSearch.calculateRank(ebfSteel, qInput));

        ParsedQuery qCategory = ClientSearch.parseQuery("electric_blast_furnace");
        assertEquals(2, ClientSearch.calculateRank(ebfSteel, qCategory));

        // 3. General score (1): empty query or general index
        ParsedQuery qEmpty = ClientSearch.parseQuery("");
        assertEquals(1, ClientSearch.calculateRank(ebfSteel, qEmpty));
    }

    @Test
    public void testMalformedAndEdgeCaseQueries() {
        ApiModelRecipe.Searchable recipe = createMockRecipe(
                "Hydrofluoric Acid", "gtceu", "chemical_reactor", "Chemical Reactor",
                List.of("Hydrofluoric Acid"), List.of("Fluorite Dust", "Sulfuric Acid"), List.of()
        );

        // Unbalanced quotes
        ParsedQuery unclosedQuote = ClientSearch.parseQuery("\"Hydrofluoric Acid");
        assertTrue(ClientSearch.matches(recipe, unclosedQuote));

        // Multiple pipes and trailing spaces
        ParsedQuery multiPipes = ClientSearch.parseQuery("   ||| hydrofluoric |||   ");
        assertTrue(ClientSearch.matches(recipe, multiPipes));

        // Only special characters
        ParsedQuery specialChars = ClientSearch.parseQuery("! @ # [ ] & |");
        assertTrue(specialChars.isEmpty() || ClientSearch.matches(recipe, specialChars));

        // Null query
        ParsedQuery nullQuery = ClientSearch.parseQuery(null);
        assertTrue(nullQuery.isEmpty());
        assertTrue(ClientSearch.matches(recipe, nullQuery));
    }

    @Test
    public void testFormattingColorStripAndCaseInsensitivity() {
        String coloredName = "§6§lLV§r §bUpgrade§r §aKit§r";
        String stripped = ClientSearch.stripFormatting(coloredName);
        assertEquals("LV Upgrade Kit", stripped);

        // Null safe
        assertNull(ClientSearch.stripFormatting(null));
        assertEquals("Plain Text", ClientSearch.stripFormatting("Plain Text"));

        ApiModelRecipe.Searchable coloredRecipe = createMockRecipe(
                "§7LV§r Upgrade Kit", "kubejs", "assembler", "Assembler",
                List.of("§7LV§r Upgrade Kit"), List.of("LV Machine Hull"), List.of()
        );

        // Uppercase / lowercase case insensitivity
        ParsedQuery q1 = ClientSearch.parseQuery("UPGRADE KIT");
        assertTrue(ClientSearch.matches(coloredRecipe, q1));

        ParsedQuery q2 = ClientSearch.parseQuery("lv kit");
        assertTrue(ClientSearch.matches(coloredRecipe, q2));
    }

    @Test
    public void testCategoryBracketQueries() {
        ApiModelRecipe.Searchable smeltingRecipe = createMockRecipe(
                "Iron Ingot", "minecraft", "smelting", "Smelting",
                List.of("Iron Ingot"), List.of("Raw Iron"), List.of()
        );

        // [smelting] full bracket query
        ParsedQuery qBracket = ClientSearch.parseQuery("[smelting]");
        assertTrue(ClientSearch.matches(smeltingRecipe, qBracket));

        // [smelt open bracket query during typing
        ParsedQuery qOpenBracket = ClientSearch.parseQuery("[smelt");
        assertTrue(ClientSearch.matches(smeltingRecipe, qOpenBracket));

        // %smelting percent prefix query
        ParsedQuery qPercent = ClientSearch.parseQuery("%smelting");
        assertTrue(ClientSearch.matches(smeltingRecipe, qPercent));
    }

    @Test
    public void testContextualSearchFiltering() {
        ApiModelRecipe.Searchable tetrafluoroethyleneRecipe = createMockRecipe(
                "Tetrafluoroethylene", "gtceu", "chemical_reactor", "Chemical Reactor",
                List.of("Tetrafluoroethylene"), List.of("Chloroform", "Hydrofluoric Acid"), List.of("gtceu:tetrafluoroethylene")
        );

        ApiModelRecipe.Searchable ashesRecipe = createMockRecipe(
                "Ashes", "gtceu", "chemical_reactor", "Chemical Reactor",
                List.of("Ashes", "Carbon Monoxide"), List.of("Coal", "Oxygen"), List.of("gtceu:ashes")
        );

        // When looking for producers of Tetrafluoroethylene, ashes recipe does not have it in outputs
        assertTrue(tetrafluoroethyleneRecipe.hasOutput("Tetrafluoroethylene"));
        assertFalse(ashesRecipe.hasOutput("Tetrafluoroethylene"));

        // When searching "[chemical reactor]", both match category
        ParsedQuery qCategory = ClientSearch.parseQuery("[chemical reactor]");
        assertTrue(ClientSearch.matches(tetrafluoroethyleneRecipe, qCategory));
        assertTrue(ClientSearch.matches(ashesRecipe, qCategory));
    }

    @Test
    public void testInputAndOutputPrefixes() {
        ApiModelRecipe.Searchable steelRecipe = createMockRecipe(
                "Steel Ingot", "gtceu", "electric_blast_furnace", "Electric Blast Furnace",
                List.of("Steel Ingot", "Slag"), List.of("Iron Ingot", "Oxygen"), List.of("forge:ingots/steel")
        );

        ApiModelRecipe.Searchable ironRecipe = createMockRecipe(
                "Iron Ingot", "minecraft", "smelting", "Smelting",
                List.of("Iron Ingot"), List.of("Hematite Chunk"), List.of("forge:ingots/iron")
        );

        ApiModelRecipe.Searchable chemicalRecipe = createMockRecipe(
                "Heavy Fuel", "gtceu", "chemical_reactor", "Chemical Reactor",
                List.of("Heavy Fuel"), List.of("Heavy Oil", "Hydrogen"), List.of()
        );

        // 1. in: prefix
        ParsedQuery qIn = ClientSearch.parseQuery("in:iron");
        assertTrue(ClientSearch.matches(steelRecipe, qIn), "steelRecipe has Iron Ingot in inputs");
        assertFalse(ClientSearch.matches(ironRecipe, qIn), "ironRecipe has Iron Ingot in outputs, not inputs");

        // 2. input: prefix
        ParsedQuery qInput = ClientSearch.parseQuery("input:iron");
        assertTrue(ClientSearch.matches(steelRecipe, qInput));
        assertFalse(ClientSearch.matches(ironRecipe, qInput));

        // 3. > prefix (shortcut for input)
        ParsedQuery qArrowIn = ClientSearch.parseQuery(">iron");
        assertTrue(ClientSearch.matches(steelRecipe, qArrowIn));
        assertFalse(ClientSearch.matches(ironRecipe, qArrowIn));

        // 4. out: prefix
        ParsedQuery qOut = ClientSearch.parseQuery("out:steel");
        assertTrue(ClientSearch.matches(steelRecipe, qOut));
        assertFalse(ClientSearch.matches(ironRecipe, qOut));

        // 5. output: prefix
        ParsedQuery qOutput = ClientSearch.parseQuery("output:iron");
        assertTrue(ClientSearch.matches(ironRecipe, qOutput));
        assertFalse(ClientSearch.matches(steelRecipe, qOutput));

        // 6. < prefix (shortcut for output)
        ParsedQuery qArrowOut = ClientSearch.parseQuery("<iron");
        assertTrue(ClientSearch.matches(ironRecipe, qArrowOut));
        assertFalse(ClientSearch.matches(steelRecipe, qArrowOut));

        // 7. Combined in: and out:
        ParsedQuery qBoth = ClientSearch.parseQuery("in:iron out:steel");
        assertTrue(ClientSearch.matches(steelRecipe, qBoth));
        assertFalse(ClientSearch.matches(ironRecipe, qBoth));

        // 8. Negated in / out
        ParsedQuery qNegOut = ClientSearch.parseQuery("in:iron !out:slag");
        assertFalse(ClientSearch.matches(steelRecipe, qNegOut), "steelRecipe outputs slag, so should be excluded");

        // 9. Quoted phrases in input / output
        ParsedQuery qQuotedIn = ClientSearch.parseQuery("in:\"Heavy Oil\"");
        assertTrue(ClientSearch.matches(chemicalRecipe, qQuotedIn));
        assertFalse(ClientSearch.matches(steelRecipe, qQuotedIn));

        ParsedQuery qQuotedOut = ClientSearch.parseQuery("out:\"Heavy Fuel\"");
        assertTrue(ClientSearch.matches(chemicalRecipe, qQuotedOut));
        assertFalse(ClientSearch.matches(steelRecipe, qQuotedOut));
    }

    @Test
    public void testSteamProducerExactMatching() {
        net.minecraft.resources.ResourceLocation steamId = net.minecraft.resources.ResourceLocation.tryParse("gtceu:steam");
        net.minecraft.resources.ResourceLocation lavaId = net.minecraft.resources.ResourceLocation.tryParse("minecraft:lava");
        net.minecraft.resources.ResourceLocation steamPipeId = net.minecraft.resources.ResourceLocation.tryParse("gtceu:small_steam_pipe");
        net.minecraft.resources.ResourceLocation boilerBlockId = net.minecraft.resources.ResourceLocation.tryParse("gtceu:hp_steam_liquid_boiler");

        // 1. Steam Boiler (Lava) recipe: produces Steam fluid
        ApiModelRecipe.Searchable steamBoilerRecipe = new ApiModelRecipe.Searchable(
                null,
                "Steam Boiler (Lava)",
                "gtceu",
                "steam_boiler",
                "Steam Boiler",
                "minecraft:lava lava gtceu:steam_boiler steam_boiler",
                "gtceu:steam steam",
                new net.minecraft.resources.ResourceLocation[]{lavaId},
                new net.minecraft.resources.ResourceLocation[]{steamId},
                new String[]{"Lava"},
                new String[]{"Steam"}
        );

        // 2. Steam Pipe crafting recipe: produces Steam Pipe item (NOT steam fluid)
        ApiModelRecipe.Searchable steamPipeCrafting = new ApiModelRecipe.Searchable(
                null,
                "Steam Pipe",
                "gtceu",
                "crafting",
                "Crafting",
                "gtceu:bronze_ingot bronze_ingot",
                "gtceu:small_steam_pipe small_steam_pipe steam pipe",
                null,
                new net.minecraft.resources.ResourceLocation[]{steamPipeId},
                null,
                new String[]{"Small Steam Pipe"}
        );

        // 3. High Pressure Steam Liquid Boiler crafting recipe: produces Boiler block (NOT steam fluid)
        ApiModelRecipe.Searchable boilerBlockCrafting = new ApiModelRecipe.Searchable(
                null,
                "High Pressure Steam Liquid Boiler",
                "gtceu",
                "crafting",
                "Crafting",
                "gtceu:steel_plate steel_plate",
                "gtceu:hp_steam_liquid_boiler hp_steam_liquid_boiler high pressure steam liquid boiler",
                null,
                new net.minecraft.resources.ResourceLocation[]{boilerBlockId},
                null,
                new String[]{"High Pressure Steam Liquid Boiler"}
        );

        // Exact match verification for Producer search of Steam (gtceu:steam)
        assertTrue(steamBoilerRecipe.hasExactOutput(steamId));
        assertFalse(steamPipeCrafting.hasExactOutput(steamId));
        assertFalse(boilerBlockCrafting.hasExactOutput(steamId));

        // Exact path verification
        assertTrue(steamBoilerRecipe.hasOutputPath("steam"));
        assertFalse(steamPipeCrafting.hasOutputPath("steam"));
        assertFalse(boilerBlockCrafting.hasOutputPath("steam"));

        // Exact display name verification
        assertTrue(steamBoilerRecipe.hasExactOutputName("steam"));
        assertFalse(steamPipeCrafting.hasExactOutputName("steam"));
        assertFalse(boilerBlockCrafting.hasExactOutputName("steam"));
    }

    @Test
    public void testStressUnitsProducerConsumerMatch() {
        var stressId = net.minecraft.resources.ResourceLocation.tryParse("create:stress_units");
        var waterWheelId = net.minecraft.resources.ResourceLocation.tryParse("create:large_water_wheel");

        var node = com.gtceu.calcboard.CompatCreate.Recipes.createKineticGeneratorNode(waterWheelId, "Large Water Wheel");
        ApiModelRecipe.Searchable waterWheel = com.gtceu.calcboard.ApiCatalog.NativeSearch.createRecipe(
                node,
                waterWheelId,
                "gtcalcboard:kinetic_source",
                "Kinetic Source",
                () -> com.gtceu.calcboard.CompatCreate.Recipes.createKineticGeneratorNode(waterWheelId, "Large Water Wheel")
        );
        assertNotNull(waterWheel);

        // Verify water wheel produces Stress Units
        assertTrue(waterWheel.hasExactOutput(stressId));
        assertTrue(waterWheel.hasOutputPath("stress_units"));
        assertTrue(waterWheel.hasExactOutputName("stress units"));

        // Search query verification
        ParsedQuery qStress = ClientSearch.parseQuery("<su");
        assertTrue(ClientSearch.matches(waterWheel, qStress));

        ParsedQuery qStressName = ClientSearch.parseQuery("<\"Stress Units\"");
        assertTrue(ClientSearch.matches(waterWheel, qStressName));
    }

    @Test
    public void testFindMatchedOutputSecondaryPromotion() {
        ApiModelRecipe.Searchable pyrolyseOven = createMockRecipe(
                "Charcoal", "gtceu", "pyrolyse_oven", "Pyrolyse Oven",
                List.of("Charcoal", "Wood Tar", "Creosote Oil"),
                List.of("Oak Log", "Nitrogen"),
                List.of()
        );

        // 1. Search for secondary output "Wood Tar"
        ParsedQuery qWoodTar = ClientSearch.parseQuery("output:wood tar");
        ClientSearch.MatchedOutputResult res1 = ClientSearch.findMatchedOutput(pyrolyseOven, qWoodTar, null, null);
        assertNotNull(res1);
        assertEquals("Wood Tar", res1.name());
        assertEquals(1, res1.index());

        // 2. Search for third output "Creosote"
        ParsedQuery qCreosote = ClientSearch.parseQuery("creosote");
        ClientSearch.MatchedOutputResult res2 = ClientSearch.findMatchedOutput(pyrolyseOven, qCreosote, null, null);
        assertNotNull(res2);
        assertEquals("Creosote Oil", res2.name());
        assertEquals(2, res2.index());

        // 3. Search for primary output "Charcoal"
        ParsedQuery qCharcoal = ClientSearch.parseQuery("charcoal");
        ClientSearch.MatchedOutputResult res3 = ClientSearch.findMatchedOutput(pyrolyseOven, qCharcoal, null, null);
        assertNotNull(res3);
        assertEquals("Charcoal", res3.name());
        assertEquals(0, res3.index());

        // 4. Contextual target match
        var woodTarId = net.minecraft.resources.ResourceLocation.tryParse("gtceu:wood_tar");
        ClientSearch.MatchedOutputResult resCtx = ClientSearch.findMatchedOutput(pyrolyseOven, null, woodTarId, null);
        assertNotNull(resCtx);
        assertEquals(woodTarId, resCtx.id());
        assertEquals(1, resCtx.index());
    }

    @Test
    public void testUnsupportedRecipeSupportFlag() {
        ApiModelRecipe.Searchable supportedRecipe = new ApiModelRecipe.Searchable(
                null, "Electric Blast Furnace", "gtceu", "electric_blast_furnace",
                "Electric Blast Furnace", "in", "out", null, null, null, null, true
        );
        assertTrue(supportedRecipe.isSupported());

        ApiModelRecipe.Searchable unsupportedRecipe = new ApiModelRecipe.Searchable(
                null, "Mekanism Crusher", "mekanism", "crusher",
                "Crusher", "in", "out", null, null, null, null, false
        );
        assertFalse(unsupportedRecipe.isSupported());
    }

    @Test
    public void testKineticGenerationRecipeIndexingAndSearch() {
        var wheelId = ResourceLocation.tryParse("create:water_wheel");
        var node = com.gtceu.calcboard.CompatCreate.Recipes.createKineticGeneratorNode(wheelId, "Water Wheel");
        ApiModelRecipe.Searchable sr = com.gtceu.calcboard.ApiCatalog.NativeSearch.createRecipe(
                node,
                wheelId,
                "gtcalcboard:kinetic_source",
                "Kinetic Source",
                () -> com.gtceu.calcboard.CompatCreate.Recipes.createKineticGeneratorNode(wheelId, "Water Wheel")
        );

        assertNotNull(sr);
        assertTrue(sr.isSupported(), "Kinetic generation recipes must be natively supported");
        assertEquals("create", sr.modId());
        assertEquals("Water Wheel", sr.displayName());

        // Test search queries
        assertTrue(ClientSearch.matches(sr, ClientSearch.parseQuery("water wheel")));
        assertTrue(ClientSearch.matches(sr, ClientSearch.parseQuery("@create")));
        assertTrue(ClientSearch.matches(sr, ClientSearch.parseQuery("[kinetic_source]")));
        assertTrue(ClientSearch.matches(sr, ClientSearch.parseQuery("su")));
        assertTrue(ClientSearch.matches(sr, ClientSearch.parseQuery("kinetic")));
    }

    @Test
    public void testBracketedCategoryQueryParsing() {
        var query = ClientSearch.parseQuery("[gas turbine]");
        assertFalse(query.isEmpty());
        assertEquals(1, query.orGroups().size());
        var terms = query.orGroups().get(0).terms();
        assertEquals(1, terms.size());
        assertEquals("gas turbine", terms.get(0).text());
        assertEquals(ClientSearch.MatchType.CATEGORY, terms.get(0).type());
        assertFalse(terms.get(0).negated());

        var query2 = ClientSearch.parseQuery("[chemical reactor] nitrobenzene");
        assertFalse(query2.isEmpty());
        var terms2 = query2.orGroups().get(0).terms();
        assertEquals(2, terms2.size());
        assertEquals("chemical reactor", terms2.get(0).text());
        assertEquals(ClientSearch.MatchType.CATEGORY, terms2.get(0).type());
        assertEquals("nitrobenzene", terms2.get(1).text());
        assertEquals(ClientSearch.MatchType.GENERAL, terms2.get(1).type());
    }

    @Test
    public void testMachinePrefixQueryParsing() {
        var q1 = ClientSearch.parseQuery("m:large_macerator");
        assertFalse(q1.isEmpty());
        var t1 = q1.orGroups().get(0).terms().get(0);
        assertEquals("large_macerator", t1.text());
        assertEquals(ClientSearch.MatchType.MACHINE, t1.type());
        assertFalse(t1.negated());

        var q2 = ClientSearch.parseQuery("ws:macerator");
        assertFalse(q2.isEmpty());
        var t2 = q2.orGroups().get(0).terms().get(0);
        assertEquals("macerator", t2.text());
        assertEquals(ClientSearch.MatchType.MACHINE, t2.type());

        var q3 = ClientSearch.parseQuery("m:\"large macerator\"");
        assertFalse(q3.isEmpty());
        var t3 = q3.orGroups().get(0).terms().get(0);
        assertEquals("large macerator", t3.text());
        assertEquals(ClientSearch.MatchType.MACHINE, t3.type());

        var q4 = ClientSearch.parseQuery("!m:macerator");
        assertFalse(q4.isEmpty());
        var t4 = q4.orGroups().get(0).terms().get(0);
        assertEquals("macerator", t4.text());
        assertEquals(ClientSearch.MatchType.MACHINE, t4.type());
        assertTrue(t4.negated());
    }

    @Test
    public void testMachineWorkstationCrossCategorySearch() {
        String maceratorWs = "gtceu:large_macerator large_macerator large macerator gtceu:lv_macerator lv_macerator";
        String arcFurnaceWs = "gtceu:arc_furnace arc_furnace";

        ApiModelRecipe.Searchable oreGrinding = new ApiModelRecipe.Searchable(
                null, null, "Crushed Iron Ore", "gtceu", "ore_crushing", "Ore Grinding",
                "iron ore", "crushed iron ore", null, null, null, null, true, maceratorWs
        );
        ApiModelRecipe.Searchable partGrinding = new ApiModelRecipe.Searchable(
                null, null, "Iron Dust from Rod", "gtceu", "macerator_recycling", "Part Grinding",
                "iron rod", "iron dust", null, null, null, null, true, maceratorWs
        );
        ApiModelRecipe.Searchable generalMacerator = new ApiModelRecipe.Searchable(
                null, null, "Iron Dust from Ingot", "gtceu", "macerator", "Macerator",
                "iron ingot", "iron dust", null, null, null, null, true, maceratorWs
        );
        ApiModelRecipe.Searchable arcFurnace = new ApiModelRecipe.Searchable(
                null, null, "Annealed Copper Ingot", "gtceu", "arc_furnace", "Arc Furnace",
                "copper ingot", "annealed copper ingot", null, null, null, null, true, arcFurnaceWs
        );

        ParsedQuery qMachine = ClientSearch.parseQuery("m:large_macerator");
        assertTrue(ClientSearch.matches(oreGrinding, qMachine));
        assertTrue(ClientSearch.matches(partGrinding, qMachine));
        assertTrue(ClientSearch.matches(generalMacerator, qMachine));
        assertFalse(ClientSearch.matches(arcFurnace, qMachine));

        ParsedQuery qWs = ClientSearch.parseQuery("ws:macerator");
        assertTrue(ClientSearch.matches(oreGrinding, qWs));
        assertTrue(ClientSearch.matches(partGrinding, qWs));
        assertTrue(ClientSearch.matches(generalMacerator, qWs));
        assertFalse(ClientSearch.matches(arcFurnace, qWs));

        ParsedQuery qCombined = ClientSearch.parseQuery("m:large_macerator rod");
        assertFalse(ClientSearch.matches(oreGrinding, qCombined));
        assertTrue(ClientSearch.matches(partGrinding, qCombined));
        assertFalse(ClientSearch.matches(generalMacerator, qCombined));

        ParsedQuery qCategoryOnly = ClientSearch.parseQuery("[ore_crushing]");
        assertTrue(ClientSearch.matches(oreGrinding, qCategoryOnly));
        assertFalse(ClientSearch.matches(partGrinding, qCategoryOnly));
        assertFalse(ClientSearch.matches(generalMacerator, qCategoryOnly));
    }
}
