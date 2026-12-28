package rotp.addons.sbrextras.client.plate;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.client.ExtrasClient;
import rotp.addons.sbrextras.plate.NumberPlate;
import rotp.addons.sbrextras.plate.PlateFeature;
import rotp.addons.sbrextras.plate.RaceTransfer;

/**
 * A registered plate on the anvil that asks for a number the last roster showed as someone's says so where vanilla
 * prints the cost. The server's output stays the only decision.
 */
@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT)
public final class PlateAnvilHints {
    @Nullable private static RaceTransfer.View lastView;

    private PlateAnvilHints() {}

    @SubscribeEvent
    public static void onRoster(RaceTransfer.Received event) {
        lastView = event.view;
    }

    @SubscribeEvent
    public static void render(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof AnvilScreen screen)) return;
        var menu = screen.getMenu();
        ItemStack input = menu.getSlot(0).getItem();
        if (!input.is(PlateFeature.ITEM.get()) || !menu.getSlot(1).getItem().isEmpty()) return;
        EditBox name = null;
        for (var child : screen.children()) {
            if (child instanceof EditBox box) {
                name = box;
                break;
            }
        }
        if (name == null) return;
        var font = Minecraft.getInstance().font;
        var graphics = event.getGuiGraphics();
        String typed = name.getValue().trim();
        if (menu.getSlot(2).getItem().isEmpty() && taken(input, typed)) {
            Component line = Component.translatable("gui.rotp_sbr_extras.plate.taken", typed);
            int right = screen.getGuiLeft() + 176 - 8;
            int width = Math.min(font.width(line), 160);
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 200.0F);
            graphics.fill(right - width - 2, screen.getGuiTop() + 67, right + 2, screen.getGuiTop() + 79, 0x4F000000);
            graphics.drawString(font, font.substrByWidth(line, width).getString(), right - width, screen.getGuiTop() + 69, 0xFF6060);
            graphics.pose().popPose();
        }
    }

    // Only an entered plate needs a free number; a spare may print any number.
    private static boolean taken(ItemStack input, String typed) {
        FeatureState state = ExtrasClient.current();
        NumberPlate plate = NumberPlate.get(input);
        if (lastView == null || state == null || !state.uniqueNumbers() || !NumberPlate.valid(typed)
                || plate.registration().isEmpty() || typed.equals(plate.number())) {
            return false;
        }
        return lastView.rows().stream().anyMatch(row -> row.number().equals(typed));
    }
}
