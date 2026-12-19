package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Verifies RFC-002: Headless Server SPI isolation and dedicated server compatibility.
 * Ensures ApiMods.Adapter and its domain implementations contain NO references to net.minecraft.client classes.
 */
public class HeadlessServerIsolationTest {

    private static final List<Class<?>> ADAPTER_CLASSES = List.of(
            ApiMods.Adapter.class,
            CompatGregtech.class,
            CompatCreate.class,
            CompatNewAge.class,
            CompatSteam.class,
            CompatThermal.class,
            CompatVanilla.class
    );

    @Test
    @DisplayName("RFC-002: Verify ApiMods.Adapter classes contain NO net.minecraft.client references in signatures")
    void testModAdaptersHaveNoClientDependencies() {
        for (Class<?> clazz : ADAPTER_CLASSES) {
            for (Method method : clazz.getDeclaredMethods()) {
                // Check return type
                String returnTypeName = method.getReturnType().getName();
                Assertions.assertFalse(returnTypeName.startsWith("net.minecraft.client."),
                        String.format("Method %s#%s has client return type: %s", clazz.getSimpleName(), method.getName(), returnTypeName));

                // Check parameter types
                for (Class<?> paramType : method.getParameterTypes()) {
                    String paramTypeName = paramType.getName();
                    Assertions.assertFalse(paramTypeName.startsWith("net.minecraft.client."),
                            String.format("Method %s#%s has client parameter type: %s", clazz.getSimpleName(), method.getName(), paramTypeName));
                }
            }

            for (Field field : clazz.getDeclaredFields()) {
                String fieldTypeName = field.getType().getName();
                Assertions.assertFalse(fieldTypeName.startsWith("net.minecraft.client."),
                        String.format("Field %s#%s has client type: %s", clazz.getSimpleName(), field.getName(), fieldTypeName));
            }
        }
    }

    @Test
    @DisplayName("RFC-002: Verify CompatGui lookups and fallbacks")
    void testModGuiHandlerRegistryFallbackAndLookup() {
        // Known handlers
        CompatGui.Handler gtceuHandler = CompatGui.getHandler("gtceu");
        Assertions.assertInstanceOf(CompatGregtechGui.class, gtceuHandler);

        CompatGui.Handler createHandler = CompatGui.getHandler("create");
        Assertions.assertInstanceOf(CompatCreateGui.class, createHandler);

        CompatGui.Handler newAgeHandler = CompatGui.getHandler("create_new_age");
        Assertions.assertInstanceOf(CompatNewAgeGui.class, newAgeHandler);

        CompatGui.Handler systeamsHandler = CompatGui.getHandler("systeams");
        Assertions.assertInstanceOf(CompatSteamGui.class, systeamsHandler);

        CompatGui.Handler thermalHandler = CompatGui.getHandler("thermal");
        Assertions.assertInstanceOf(CompatThermalGui.class, thermalHandler);

        CompatGui.Handler vanillaHandler = CompatGui.getHandler("minecraft");
        Assertions.assertInstanceOf(CompatGui.Vanilla.class, vanillaHandler);

        // Unknown / Fallback handlers
        CompatGui.Handler fallbackHandler = CompatGui.getHandler("unknown_mod_123");
        Assertions.assertInstanceOf(CompatGui.Generic.class, fallbackHandler);

        CompatGui.Handler nullModHandler = CompatGui.getHandler(null);
        Assertions.assertInstanceOf(CompatGui.Generic.class, nullModHandler);

        // Lookup by Node
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:electric_blast_furnace"), "EBF", 100, 120, null);
        CompatGui.Handler nodeHandler = CompatGui.getHandlerForNode(node);
        Assertions.assertInstanceOf(CompatGregtechGui.class, nodeHandler);

        CompatGui.Handler nullNodeHandler = CompatGui.getHandlerForNode(null);
        Assertions.assertInstanceOf(CompatGui.Generic.class, nullNodeHandler);
    }
}
