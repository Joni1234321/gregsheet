package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientGui.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.network.chat.Component;

import java.util.*;

/**
 * Recipe preview card shown when hovering a search result: EMI's own recipe layout when EMI is present,
 * otherwise a simple card. EMI classes are only touched inside {@link EmiPreviewRendererImpl}, so the game
 * does not crash without EMI.
 */
public class ClientSearchPreview {

    /** One ingredient slot of the simple card, with the amount text drawn next to it. */
    private record Slot(CoreModelRecipe.Stack stack, int x, int y, String text, int textX, int textW, int color) {
        boolean hovered(int mouseX, int mouseY) {
            return mouseX >= x && mouseX <= x + 16 && mouseY >= y && mouseY <= y + 16;
        }
    }

    private static boolean isEmi(Object recipe) {
        return CoreUtil.ModCompat.isEmiLoaded() && EmiPreviewRendererImpl.isEmiRecipe(recipe);
    }

    /** The recipe as a board machine, for recipes that are not EMI ones. */
    private static CoreModelNode nodeOf(Object recipe) {
        if (recipe instanceof CoreModelNode node) return node;
        if (recipe instanceof ViewerJei.Wrapper<?> wrapper) return ViewerJeiConverter.convert(wrapper);
        return null;
    }

    public static int[] calculatePreviewBounds(CoreModelRecipe.Searchable sr, int dialogX, int dialogY, int dialogW, int dialogH,
                                               int hoveredRowY, int screenW, int screenH) {
        if (sr == null || sr.recipe() == null) return null;

        int contentW = 140;
        int contentH = 80;
        if (isEmi(sr.recipe())) {
            int[] dim = EmiPreviewRendererImpl.getEmiRecipeDimensions(sr.recipe());
            if (dim != null) {
                contentW = dim[0];
                contentH = dim[1];
            }
        } else {
            CoreModelNode rn = nodeOf(sr.recipe());
            if (rn != null) {
                int inCount = rn.inputs.size();
                int outCount = rn.outputs.size();
                contentW = inCount == 0 || outCount == 0 ? 140 : 190;
                contentH = Math.max(1, Math.max(inCount, outCount)) * 18 + 4;
            }
        }

        int cardW = Math.max(140, contentW + 16);
        int cardH = contentH + 34 + (sr.isSupported() ? 0 : 24);

        int rightSpace = screenW - (dialogX + dialogW + 6);
        int leftSpace = dialogX - 6;
        int cardX;
        if (rightSpace >= cardW) {
            cardX = dialogX + dialogW + 6;
        } else if (leftSpace >= cardW) {
            cardX = dialogX - cardW - 6;
        } else if (rightSpace >= leftSpace) {
            cardX = Math.min(screenW - cardW - 4, dialogX + dialogW + 6);
        } else {
            cardX = Math.max(4, dialogX - cardW - 6);
        }

        int cardY = Math.max(4, Math.min(hoveredRowY - 10, screenH - cardH - 4));
        return new int[]{cardX, cardY, cardW, cardH};
    }

    public static Object getHoveredIngredient(CoreModelRecipe.Searchable sr, int dialogX, int dialogY, int dialogW, int dialogH,
                                              int hoveredRowY, int mouseX, int mouseY, int screenW, int screenH) {
        if (sr == null || sr.recipe() == null) return null;
        int[] bounds = calculatePreviewBounds(sr, dialogX, dialogY, dialogW, dialogH, hoveredRowY, screenW, screenH);
        if (isEmi(sr.recipe())) {
            return EmiPreviewRendererImpl.hoveredIngredient(sr.recipe(), bounds[0] + 8, bounds[1] + 22, mouseX, mouseY);
        }
        CoreModelNode rn = nodeOf(sr.recipe());
        if (rn == null) return null;
        for (Slot slot : slots(rn, bounds)) {
            if (slot.hovered(mouseX, mouseY)) return slot.stack();
        }
        return null;
    }

    public static void renderPreview(GuiGraphics graphics, CoreModelRecipe.Searchable sr, int dialogX, int dialogY, int dialogW, int dialogH,
                                     int hoveredRowY, int mouseX, int mouseY, float partialTick, int screenW, int screenH) {
        if (sr == null || sr.recipe() == null) return;
        Font font = Minecraft.getInstance().font;
        int[] bounds = calculatePreviewBounds(sr, dialogX, dialogY, dialogW, dialogH, hoveredRowY, screenW, screenH);
        if (isEmi(sr.recipe())) {
            EmiPreviewRendererImpl.renderCard(graphics, font, sr.recipe(), bounds, title(sr, sr.displayName()), !sr.isSupported(),
                    mouseX, mouseY, partialTick, screenW, screenH);
            return;
        }
        CoreModelNode rn = nodeOf(sr.recipe());
        if (rn != null) renderRecipeNodePreview(graphics, font, sr, rn, bounds, mouseX, mouseY, screenW, screenH);
    }

    public static int[] calculateEmiPreviewBounds(Object emiRecipeObj, int anchorX, int anchorY, int screenW, int screenH) {
        if (!CoreUtil.ModCompat.isEmiLoaded() || emiRecipeObj == null) return null;
        return EmiPreviewRendererImpl.calculateEmiPreviewBounds(emiRecipeObj, anchorX, anchorY, screenW, screenH);
    }

    public static Object getEmiHoveredIngredient(Object emiRecipeObj, int anchorX, int anchorY, int mouseX, int mouseY, int screenW, int screenH) {
        int[] bounds = calculateEmiPreviewBounds(emiRecipeObj, anchorX, anchorY, screenW, screenH);
        if (bounds == null) return null;
        return EmiPreviewRendererImpl.hoveredIngredient(emiRecipeObj, bounds[0] + 8, bounds[1] + 22, mouseX, mouseY);
    }

    public static void renderEmiPreviewDirect(GuiGraphics graphics, Object emiRecipeObj, int anchorX, int anchorY,
                                              int mouseX, int mouseY, float partialTick, int screenW, int screenH) {
        int[] bounds = calculateEmiPreviewBounds(emiRecipeObj, anchorX, anchorY, screenW, screenH);
        if (bounds == null) return;
        EmiPreviewRendererImpl.renderCard(graphics, Minecraft.getInstance().font, emiRecipeObj, bounds,
                EmiPreviewRendererImpl.title(emiRecipeObj), false, mouseX, mouseY, partialTick, screenW, screenH);
    }

    private static String title(CoreModelRecipe.Searchable sr, String name) {
        String catName = !sr.categoryName().isEmpty() ? sr.categoryName() : sr.categoryId();
        return title(catName, name);
    }

    private static String title(String catName, String name) {
        return (catName.isEmpty() ? "" : "[" + catName + "] ") + name;
    }

    /**
     * Pushes the pose, then draws the card background and a title bar with the recipe type muted before the name.
     * The type is left out when the title does not fit. The caller pops the pose.
     */
    private static void drawCard(GuiGraphics graphics, Font font, int[] b, String title) {
        int cardX = b[0], cardY = b[1], cardW = b[2], cardH = b[3];
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300);
        graphics.fill(cardX, cardY, cardX + cardW, cardY + cardH, Theme.PANEL);
        graphics.renderOutline(cardX, cardY, cardW, cardH, Theme.LINE);
        graphics.fill(cardX + 1, cardY + 1, cardX + cardW - 1, cardY + 18, Theme.BAR);
        int typeEnd = title.indexOf("] ");
        String type = typeEnd < 0 || font.width(title) > cardW - 12 ? "" : title.substring(0, typeEnd + 2);
        String name = typeEnd < 0 ? title : title.substring(typeEnd + 2);
        graphics.drawString(font, type, cardX + 6, cardY + 5, Theme.MUTED, false);
        graphics.drawString(font, font.plainSubstrByWidth(name, cardW - 12), cardX + 6 + font.width(type), cardY + 5, Theme.TEXT, false);
    }

    private static void drawUnsupportedWarning(GuiGraphics graphics, Font font, int[] b) {
        int cardX = b[0], cardW = b[2], bottom = b[1] + b[3];
        int warnY = bottom - 24;
        graphics.fill(cardX + 2, warnY, cardX + cardW - 2, bottom - 2, Theme.CARD);
        graphics.renderOutline(cardX + 2, warnY, cardW - 4, 22, Theme.SELECTED);
        String wTitle = "⚠ " + Component.translatable("gui.gtcalcboard.search.preview.unsupported_title").getString();
        String wDesc = Component.translatable("gui.gtcalcboard.search.preview.unsupported_desc").getString();
        graphics.drawString(font, font.plainSubstrByWidth(wTitle, cardW - 12), cardX + 6, warnY + 3, Theme.SELECTED, false);
        graphics.drawString(font, font.plainSubstrByWidth(wDesc, cardW - 12), cardX + 6, warnY + 12, Theme.MUTED, false);
    }

    private static boolean twoColumns(CoreModelNode rn) {
        int in = rn.inputs.size(), out = rn.outputs.size();
        return !(in == 0 && out > 0) && !(out == 0 && in > 0);
    }

    private static String amount(CoreModelRecipe.Stack stack, boolean withChance) {
        String text = String.format(Locale.ROOT, stack.isFluid() ? "%.0f mB" : "%.0f", stack.amount);
        if (withChance && stack.chance < 0.999) text += String.format(Locale.ROOT, " (%.0f%%)", stack.chance * 100.0);
        return text;
    }

    /**
     * Where each ingredient goes: one column when the recipe has only inputs or only outputs,
     * otherwise inputs on the left and outputs right of the arrow.
     */
    private static List<Slot> slots(CoreModelNode rn, int[] b) {
        int cardX = b[0], cardW = b[2], contentY = b[1] + 22;
        List<CoreModelRecipe.Stack> ins = rn.inputs, outs = rn.outputs;
        List<Slot> slots = new ArrayList<>();
        if (!twoColumns(rn)) {
            boolean outputs = ins.isEmpty();
            List<CoreModelRecipe.Stack> list = outputs ? outs : ins;
            String side = Component.translatable(outputs ? "gui.gtcalcboard.output" : "gui.gtcalcboard.input").getString();
            for (int i = 0; i < list.size(); i++) {
                String text = amount(list.get(i), outputs) + "  " + side;
                slots.add(new Slot(list.get(i), cardX + 10, contentY + i * 18, text, cardX + 30, cardW - 36, outputs ? Theme.OUTPUT : Theme.INPUT));
            }
            return slots;
        }
        int outX = cardX + cardW / 2 - 4 + 12;
        for (int i = 0; i < Math.max(ins.size(), outs.size()); i++) {
            int rowY = contentY + i * 18;
            if (i < ins.size()) slots.add(new Slot(ins.get(i), cardX + 8, rowY, amount(ins.get(i), false), cardX + 26, 60, Theme.TEXT));
            if (i < outs.size()) slots.add(new Slot(outs.get(i), outX, rowY, amount(outs.get(i), true), outX + 18, cardW - (outX + 18) - 4, Theme.TEXT));
        }
        return slots;
    }

    private static void renderRecipeNodePreview(GuiGraphics graphics, Font font, CoreModelRecipe.Searchable sr, CoreModelNode rn, int[] b,
                                                int mouseX, int mouseY, int screenW, int screenH) {
        int cardX = b[0], cardY = b[1], cardW = b[2], cardH = b[3];
        drawCard(graphics, font, b, title(sr, rn.name));

        CoreModelRecipe.Stack hoveredIngredient = null;
        if (twoColumns(rn)) {
            int rows = Math.max(1, Math.max(rn.inputs.size(), rn.outputs.size()));
            for (int i = 0; i < rows; i++) {
                graphics.drawString(font, "➔", cardX + cardW / 2 - 4, cardY + 22 + i * 18 + 5, Theme.FAINT, false);
            }
        }
        for (Slot slot : slots(rn, b)) {
            ClientRender.Ingredients.render(graphics, slot.stack(), slot.x(), slot.y());
            if (slot.hovered(mouseX, mouseY)) {
                graphics.fill(slot.x(), slot.y(), slot.x() + 16, slot.y() + 16, Theme.alpha(Theme.TEXT, 80));
                hoveredIngredient = slot.stack();
            }
            graphics.drawString(font, font.plainSubstrByWidth(slot.text(), slot.textW()), slot.textX(), slot.y() + 5, slot.color(), false);
        }

        // Footer: "20.00 s · 30 EU/t"
        int footerY = cardY + cardH - 16 - (sr.isSupported() ? 0 : 24);
        graphics.fill(cardX, footerY - 2, cardX + cardW, footerY - 1, Theme.LINE);
        String energy = ChatFormatting.stripFormatting(CoreMods.getAdapterForNode(rn).formatEnergyStats(rn, CoreStorage.getInstance().getPowerDisplayMode()));
        String stats = String.format(Locale.ROOT, "%.2f s", rn.getBaseDurationTicks() / 20.0) + (energy.isEmpty() ? "" : " · " + energy);
        graphics.drawString(font, font.plainSubstrByWidth(stats, cardW - 8), cardX + 6, footerY + 2, Theme.MUTED, false);

        if (!sr.isSupported()) drawUnsupportedWarning(graphics, font, b);
        graphics.pose().popPose();

        if (hoveredIngredient != null) renderIngredientTooltip(graphics, font, hoveredIngredient, mouseX, mouseY, screenW, screenH);
    }

    private static void renderIngredientTooltip(GuiGraphics graphics, Font font, CoreModelRecipe.Stack stack, int mouseX, int mouseY, int screenW, int screenH) {
        if (stack.id == null) return;
        Minecraft mc = Minecraft.getInstance();
        List<Component> lines = new ArrayList<>();
        String amountLabel = Component.translatable("gui.gtcalcboard.amount").getString();

        if (stack.isFluid()) {
            var fluid = net.minecraftforge.registries.ForgeRegistries.FLUIDS.getValue(stack.id);
            lines.add(fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY
                    ? new net.minecraftforge.fluids.FluidStack(fluid, 1000).getDisplayName()
                    : Component.literal(stack.getDisplayName()));
            lines.add(muted(String.format(Locale.ROOT, "%s %.0f mB", amountLabel, stack.amount)));
        } else {
            var item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(stack.id);
            if (item != null && item != net.minecraft.world.item.Items.AIR) {
                var flag = mc.options.advancedItemTooltips
                        ? net.minecraft.world.item.TooltipFlag.Default.ADVANCED
                        : net.minecraft.world.item.TooltipFlag.Default.NORMAL;
                lines.addAll(new net.minecraft.world.item.ItemStack(item).getTooltipLines(mc.player, flag));
            } else {
                lines.add(Component.literal(stack.getDisplayName()));
            }
            if (stack.amount > 0) {
                lines.add(muted(String.format(Locale.ROOT, "%s %.0f", amountLabel, stack.amount)));
            }
        }
        if (stack.chance < 0.999) {
            lines.add(muted(Component.translatable("gui.gtcalcboard.chance", String.format(Locale.ROOT, "%.1f", stack.chance * 100.0)).getString()));
        }
        if (mc.options.advancedItemTooltips && stack.isFluid()) {
            lines.add(Component.literal(stack.id.toString()).withStyle(s -> s.withColor(Theme.FAINT)));
        }
        lines.add(Component.translatable("gui.gtcalcboard.tooltip.recipes_uses").withStyle(s -> s.withColor(Theme.FAINT)));
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY, screenW, screenH);
    }

    private static Component muted(String text) {
        return Component.literal(text).withStyle(s -> s.withColor(Theme.MUTED));
    }

    /** Only loaded when EMI is present. */
    private static class EmiPreviewRendererImpl {

        private static final int MAX_CACHE_SIZE = 40;

        private static final Map<Object, ViewerEmi.PreviewWidget> WIDGET_CACHE =
                new LinkedHashMap<>(MAX_CACHE_SIZE, 0.75f, true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<Object, ViewerEmi.PreviewWidget> eldest) {
                        return size() > MAX_CACHE_SIZE;
                    }
                };

        private static boolean isEmiRecipe(Object recipe) {
            return recipe instanceof dev.emi.emi.api.recipe.EmiRecipe;
        }

        private static int[] getEmiRecipeDimensions(Object recipe) {
            if (!(recipe instanceof dev.emi.emi.api.recipe.EmiRecipe er)) return null;
            var holder = getOrCreateHolder(er);
            return new int[]{holder.getWidth(), holder.getHeight()};
        }

        private static ViewerEmi.PreviewWidget getOrCreateHolder(dev.emi.emi.api.recipe.EmiRecipe er) {
            return WIDGET_CACHE.computeIfAbsent(er, r -> {
                try {
                    ViewerEmi.PreviewWidget h = new ViewerEmi.PreviewWidget(er.getDisplayWidth(), er.getDisplayHeight());
                    er.addWidgets(h);
                    return h;
                } catch (Throwable t) {
                    return new ViewerEmi.PreviewWidget(Math.max(120, er.getDisplayWidth()), Math.max(40, er.getDisplayHeight()));
                }
            });
        }

        private static Object hoveredIngredient(Object recipe, int originX, int originY, int mouseX, int mouseY) {
            var holder = recipe instanceof dev.emi.emi.api.recipe.EmiRecipe er ? WIDGET_CACHE.get(er) : null;
            return holder != null ? holder.getHoveredIngredient(originX, originY, mouseX, mouseY) : null;
        }

        private static int[] calculateEmiPreviewBounds(Object emiRecipeObj, int anchorX, int anchorY, int screenW, int screenH) {
            if (!(emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe er)) return null;
            var holder = getOrCreateHolder(er);
            int cardW = holder.getWidth() + 16;
            int cardH = holder.getHeight() + 28;
            int cardX = anchorX + 16;
            if (cardX + cardW > screenW - 4) cardX = anchorX - cardW - 6;
            if (cardX < 4) cardX = 4;
            int cardY = Math.max(4, Math.min(anchorY - 10, screenH - cardH - 4));
            return new int[]{cardX, cardY, cardW, cardH};
        }

        private static void renderCard(GuiGraphics graphics, Font font, Object emiRecipeObj, int[] b, String title, boolean unsupported,
                                       int mouseX, int mouseY, float partialTick, int screenW, int screenH) {
            if (!(emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe er)) return;
            drawCard(graphics, font, b, title);
            int originX = b[0] + 8;
            int originY = b[1] + 22;
            var holder = getOrCreateHolder(er);
            holder.render(graphics, originX, originY, mouseX, mouseY, partialTick);
            if (unsupported) drawUnsupportedWarning(graphics, font, b);
            graphics.pose().popPose();
            holder.renderTooltips(graphics, font, originX, originY, mouseX, mouseY, screenW, screenH);
        }

        /** Title for a favourite: category and the first output's name, else the recipe id's last part. */
        private static String title(Object emiRecipeObj) {
            dev.emi.emi.api.recipe.EmiRecipe recipe = (dev.emi.emi.api.recipe.EmiRecipe) emiRecipeObj;
            dev.emi.emi.api.recipe.EmiRecipeCategory cat = recipe.getCategory();
            String catName = cat != null && cat.getName() != null ? cat.getName().getString() : "";
            String name = "Recipe";
            var stacks = recipe.getOutputs().isEmpty() ? null : recipe.getOutputs().get(0).getEmiStacks();
            if (stacks != null && !stacks.isEmpty()) {
                name = stacks.get(0).getName().getString();
            } else if (recipe.getId() != null) {
                name = recipe.getId().getPath();
                if (name.contains("/")) name = name.substring(name.lastIndexOf('/') + 1);
            }
            return ClientSearchPreview.title(catName, name);
        }
    }
}
