package com.gtceu.calcboard;

import java.util.Objects;
import java.util.UUID;

public final class CoreModelPorts {
    private CoreModelPorts() {}

    public abstract static class BoundaryPin extends CoreModelNode {

        public enum PinDirection {
            INPUT,
            OUTPUT
        }

        public BoundaryPin(String id, String name, PinDirection direction) {
            super(id, name, 20.0, 0.0, CoreModelTypes.Voltage.LV);
            CoreModelRoles.BoundaryPin pinRole = new CoreModelRoles.BoundaryPin(direction, name != null ? name : "", 0, null);
            setRole(pinRole);
            this.setCardWidth(32);
            this.setCardHeight(32);
        }

        @Override
        public int getCardWidth() {
            return 32;
        }

        @Override
        public int getCardHeight() {
            return 32;
        }

        public PinDirection getDirection() {
            return asBoundaryPin().getDirection();
        }

        public void setDirection(PinDirection direction) {
            asBoundaryPin().setDirection(direction);
        }

        @Override
        public void setName(String name) {
            super.setName(name);
            if (isBoundaryPin() && !Objects.equals(asBoundaryPin().getPinLabel(), name)) {
                asBoundaryPin().setPinLabel(name != null ? name : "");
            }
        }

        public String getPinLabel() {
            return asBoundaryPin().getPinLabel();
        }

        public void setPinLabel(String pinLabel) {
            asBoundaryPin().setPinLabel(pinLabel);
        }

        public CoreModelRecipe.Stack getBoundIngredient() {
            return asBoundaryPin().getBoundIngredient();
        }

        public void setBoundIngredient(CoreModelRecipe.Stack boundIngredient) {
            asBoundaryPin().setBoundIngredient(boundIngredient);
        }

        public int getTargetPortIndex() {
            return asBoundaryPin().getTargetPortIndex();
        }

        public void setTargetPortIndex(int targetPortIndex) {
            asBoundaryPin().setTargetPortIndex(targetPortIndex);
        }

        @Override
        public boolean isBoundaryPin() {
            return true;
        }

        @Override
        public boolean isOperational(CoreModelGraph graph) {
            return true;
        }
    }

    /**
     * Represents an input boundary pin inside a compound module sub-page.
     * Supplies ingredients entering the module to downstream internal nodes.
     */
    public static class ModuleInput extends BoundaryPin {

        public ModuleInput(String id, String name, CoreModelRecipe.Stack ingredient) {
            super(id != null ? id : UUID.randomUUID().toString(), name != null ? name : "Input Pin", PinDirection.INPUT);
            setBoundIngredient(ingredient);
            if (ingredient != null) {
                addOutput(ingredient.copy());
            }
        }
    }

    /**
     * Represents an output boundary pin inside a compound module sub-page.
     * Collects ingredients produced inside the module to be exposed to outer parent pages.
     */
    public static class ModuleOutput extends BoundaryPin {

        public ModuleOutput(String id, String name, CoreModelRecipe.Stack ingredient) {
            super(id != null ? id : UUID.randomUUID().toString(), name != null ? name : "Output Pin", PinDirection.OUTPUT);
            setBoundIngredient(ingredient);
            if (ingredient != null) {
                addInput(ingredient.copy());
            }
        }
    }

    /**
     * Projected port descriptor synthesized dynamically from a base recipe and current hardware configuration.
     */
    public record Projected(
            CoreModelRecipe.Stack stack,
            Role role,
            int coreIndex,
            String sourceAddonId
    ) {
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
            return role == Role.AUXILIARY_INPUT || role == Role.AUXILIARY_OUTPUT;
        }
    }

    /**
     * Immutable record specifying a cross-page flow export target for a junction node.
     * Defines target page identifier, allocation priority, and optional flow cap.
     */
    public record CrossPageTarget(
        String targetPageId,
        int priority,
        double fixedLimit
    ) {
        public CrossPageTarget {
            if (targetPageId == null || targetPageId.isBlank()) {
                throw new IllegalArgumentException("targetPageId cannot be blank");
            }
            priority = Math.max(0, Math.min(99, priority));
            fixedLimit = Double.isFinite(fixedLimit) ? Math.max(0.0, fixedLimit) : 0.0;
        }

        public CrossPageTarget(String targetPageId) {
            this(targetPageId, 0, 0.0);
        }

        public CrossPageTarget(String targetPageId, int priority) {
            this(targetPageId, priority, 0.0);
        }

        public boolean hasFixedLimit() {
            return fixedLimit > 0.0001;
        }

        public boolean hasLimit() {
            return hasFixedLimit();
        }

        public CrossPageTarget withPriority(int newPriority) {
            return new CrossPageTarget(targetPageId, newPriority, fixedLimit);
        }

        public CrossPageTarget withFixedLimit(double newLimit) {
            return new CrossPageTarget(targetPageId, priority, newLimit);
        }
    }

    /**
     * Functional classification of a projected port.
     * Distinguishes core recipe inputs/outputs from dynamic hardware-injected sidecar ports.
     */
    public enum Role {
        /**
         * Core ingredient defined by the base recipe specification.
         * Guaranteed to maintain stable 0-based ordering and indices.
         */
        CORE_RECIPE,

        /**
         * Auxiliary input injected by hardware configuration (e.g., steam, coolant, lubricant, oxidizer).
         */
        AUXILIARY_INPUT,

        /**
         * Auxiliary byproduct output injected by hardware configuration (e.g., condensate, ash).
         */
        AUXILIARY_OUTPUT
    }
}
