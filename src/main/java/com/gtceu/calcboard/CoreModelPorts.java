package com.gtceu.calcboard;

import java.util.Objects;

public final class CoreModelPorts {
    private CoreModelPorts() {}

    /** A module's boundary pin node; its pin role is fixed-size (32x32) and always operational. */
    public abstract static class BoundaryPin extends CoreModelNode {

        public enum PinDirection {
            INPUT,
            OUTPUT
        }

        BoundaryPin(String id, String name, PinDirection direction, CoreModelRecipe.Stack ingredient) {
            super(id, name, 20.0, 0.0, CoreModelTypes.Voltage.LV);
            setRole(new CoreModelRoles.BoundaryPin(direction, name, 0, ingredient));
        }

        public PinDirection getDirection() {
            return asBoundaryPin().getDirection();
        }

        @Override
        public void setName(String name) {
            super.setName(name);
            if (!Objects.equals(asBoundaryPin().getPinLabel(), name)) {
                asBoundaryPin().setPinLabel(name != null ? name : "");
            }
        }

        public String getPinLabel() {
            return asBoundaryPin().getPinLabel();
        }

        public CoreModelRecipe.Stack getBoundIngredient() {
            return asBoundaryPin().getBoundIngredient();
        }

        public void setTargetPortIndex(int targetPortIndex) {
            asBoundaryPin().setTargetPortIndex(targetPortIndex);
        }

        @Override
        public boolean isBoundaryPin() {
            return true;
        }
    }

    /** Input pin inside a module page: supplies what enters the module to the nodes inside. */
    public static class ModuleInput extends BoundaryPin {
        public ModuleInput(String id, String name, CoreModelRecipe.Stack ingredient) {
            super(id, name != null ? name : "Input Pin", PinDirection.INPUT, ingredient);
            if (ingredient != null) addOutput(ingredient.copy());
        }
    }

    /** Output pin inside a module page: collects what the module hands to the parent page. */
    public static class ModuleOutput extends BoundaryPin {
        public ModuleOutput(String id, String name, CoreModelRecipe.Stack ingredient) {
            super(id, name != null ? name : "Output Pin", PinDirection.OUTPUT, ingredient);
            if (ingredient != null) addInput(ingredient.copy());
        }
    }

    /** A slot as shown on the card: a base-recipe slot or one added by hardware (steam, coolant...). */
    public record Projected(CoreModelRecipe.Stack stack, Role role, int coreIndex, String sourceAddonId) {
        public Projected {
            Objects.requireNonNull(stack, "stack cannot be null");
            if (role == null) role = Role.CORE_RECIPE;
        }

        public static Projected ofCore(CoreModelRecipe.Stack stack, int coreIndex) {
            return new Projected(stack, Role.CORE_RECIPE, coreIndex, null);
        }

        public static Projected ofAuxInput(CoreModelRecipe.Stack stack, String sourceAddonId) {
            return new Projected(stack, Role.AUXILIARY_INPUT, -1, sourceAddonId);
        }

        public boolean isCore() {
            return role == Role.CORE_RECIPE;
        }

        public boolean isAuxiliary() {
            return role != Role.CORE_RECIPE;
        }
    }

    /** Where a junction exports to on another page, with a priority (0-99) and an optional flow cap. */
    public record CrossPageTarget(String targetPageId, int priority, double fixedLimit) {
        public CrossPageTarget {
            if (targetPageId == null || targetPageId.isBlank()) {
                throw new IllegalArgumentException("targetPageId cannot be blank");
            }
            priority = Math.max(0, Math.min(99, priority));
            fixedLimit = Double.isFinite(fixedLimit) ? Math.max(0.0, fixedLimit) : 0.0;
        }

        public boolean hasFixedLimit() {
            return fixedLimit > 0.0001;
        }

        public boolean hasLimit() {
            return hasFixedLimit();
        }
    }

    /** Base-recipe slots keep stable 0-based indices; auxiliary ones are added by hardware settings. */
    public enum Role {
        CORE_RECIPE,
        AUXILIARY_INPUT,
        AUXILIARY_OUTPUT
    }
}
