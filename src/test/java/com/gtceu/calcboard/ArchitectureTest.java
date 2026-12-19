package com.gtceu.calcboard;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Layer rules. All code is in one package, so the layers are told apart by the start of the
 * file name: Api*, Client*, Compat*, Integration*. Nested classes ($...) belong to their file.
 */
@AnalyzeClasses(
    packages = "com.gtceu.calcboard",
    importOptions = {ImportOption.DoNotIncludeTests.class}
)
public class ArchitectureTest {

    private static String files(String prefixes) {
        return "com\\.gtceu\\.calcboard\\.(" + prefixes + ")\\w*(\\$.*)?";
    }

    private static final String CLIENT = files("Client");
    private static final String CLIENT_OR_MOD_SCREENS = "com\\.gtceu\\.calcboard\\.(Client\\w*|Compat\\w*Gui\\w*)(\\$.*)?";

    /** The graph, the rate math and the parts list must not use screen code. */
    @ArchTest
    public static final ArchRule pure_domain_should_not_depend_on_client =
        noClasses().that().haveNameMatching(files("ApiModel|ApiSolver|ApiCatalogParts"))
        .should().dependOnClassesThat().haveNameMatching(CLIENT)
        .because("The graph and the solvers must run without the game client.");

    /** The graph, the solvers and undo must reach mods only through ApiMods. */
    @ArchTest
    public static final ArchRule domain_models_should_not_depend_on_concrete_compat =
        noClasses().that().haveNameMatching(files("ApiModel|ApiSolver|ApiHistory"))
        .should().dependOnClassesThat().haveNameMatching(files("CompatGregtech|CompatCreate|CompatNewAge|CompatThermal|CompatSteam|CompatKinetic"))
        .because("ApiModelNode and ApiModelGraph must delegate mod-specific physics via ApiMods.");

    /** GregTech power and multiblock math must not use screen code. */
    @ArchTest
    public static final ArchRule compat_physics_should_not_depend_on_client_gui =
        noClasses().that().haveNameMatching(files("CompatGregtechPower|CompatGregtechTurbines|CompatGregtechMultiblocks"))
        .should().dependOnClassesThat().haveNameMatching(CLIENT_OR_MOD_SCREENS)
        .because("Physics and multiblock math must run on both a dedicated server and the client.");
}
