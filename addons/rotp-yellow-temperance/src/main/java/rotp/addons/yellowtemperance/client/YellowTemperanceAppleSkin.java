package rotp.addons.yellowtemperance.client;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.YellowTemperanceConfig;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import squeek.appleskin.api.event.HUDOverlayEvent;
import squeek.appleskin.helpers.FoodHelper;

/**
 * AppleSkin's saturation, and what the food in hand would restore, in Yellow Temperance's own icons while the Stand is
 * out: 1.16's {@code AppleSkinIntegration}. {@link YellowTemperanceClientEvents} registers it only where AppleSkin is
 * installed; without it this class must not be loaded. AppleSkin always names the place of the host game's row, so a
 * row the player has moved is followed through the HUD layout.
 */
public final class YellowTemperanceAppleSkin {
    private static final ResourceLocation SATURATION_TEXTURE =
            YellowTemperanceAddon.id("textures/appleskin/icons.png");
    private static final int ICON_SIZE = YellowTemperanceFoodHud.ICON_SIZE;
    private static final int MAX_FOOD = 20;
    private static final float FLASH_STEP_PER_TICK = 0.125F;
    private static final float FLASH_LOWEST = -0.5F;
    private static final float FLASH_HIGHEST = 1.5F;
    private static final float FLASH_MAX_ALPHA = 0.65F;

    private static float unclampedFlashAlpha;
    private static float flashAlpha;
    private static int flashDirection = 1;

    private YellowTemperanceAppleSkin() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (!holdsFoodToEat(player)) {
            unclampedFlashAlpha = 0.0F;
            flashAlpha = 0.0F;
            flashDirection = 1;
            return;
        }
        unclampedFlashAlpha += flashDirection * FLASH_STEP_PER_TICK;
        if (unclampedFlashAlpha >= FLASH_HIGHEST) {
            flashDirection = -1;
        }
        else if (unclampedFlashAlpha <= FLASH_LOWEST) {
            flashDirection = 1;
        }
        flashAlpha = Math.clamp(unclampedFlashAlpha, 0.0F, 1.0F) * FLASH_MAX_ALPHA;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onSaturation(HUDOverlayEvent.Saturation event) {
        if (!replaces(Minecraft.getInstance().player)) {
            return;
        }
        event.setCanceled(true);
        onFoodRow(event, () -> drawSaturation(event, event.saturationLevel, 0.0F, 1.0F));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onHungerRestored(HUDOverlayEvent.HungerRestored event) {
        Player player = Minecraft.getInstance().player;
        if (!replaces(player)) {
            return;
        }
        event.setCanceled(true);
        float saturation = player.getFoodData().getSaturationLevel();
        int hungerRestored = event.foodProperties.nutrition();
        int newFood = event.currentFoodLevel + hungerRestored;
        float saturationIncrement = event.foodProperties.saturation();
        float saturationGained = saturation + saturationIncrement > newFood
                ? newFood - saturation
                : saturationIncrement;
        onFoodRow(event, () -> {
            if (saturationGained > 0.0F) {
                drawSaturation(event, saturation, saturationGained, flashAlpha);
            }
            if (hungerRestored > 0) {
                drawHungerRestored(event, hungerRestored, flashAlpha);
            }
        });
    }

    private static boolean replaces(Player player) {
        return YellowTemperanceConfig.ENABLE_APPLE_SKIN_INTEGRATION.get()
                && YellowTemperanceAddon.controller(player) != null;
    }

    private static boolean holdsFoodToEat(Player player) {
        FoodHelper.QueriedFoodResult food = FoodHelper.query(player.getMainHandItem(), player);
        return food != null && FoodHelper.canConsume(player, food.modifiedFoodProperties);
    }

    private static void onFoodRow(HUDOverlayEvent event, Runnable icons) {
        if (!HudLayout.drawnThisFrame(YellowTemperanceFoodHud.FOOD_ROW)) {
            icons.run();
            return;
        }
        try (Placement p = HudLayout.place(event.guiGraphics, YellowTemperanceFoodHud.FOOD_ROW,
                YellowTemperanceFoodHud.rowBox(event.x, event.y))) {
            if (p.shown()) {
                icons.run();
            }
        }
    }

    private static void drawSaturation(HUDOverlayEvent event, float saturation, float gained, float alpha) {
        float shown = Math.clamp(saturation + gained, 0.0F, (float) MAX_FOOD);
        int firstSlot = gained > 0.0F ? (int) Math.max(saturation / 2.0F, 0.0F) : 0;
        int endSlot = (int) Math.ceil(shown / 2.0F);
        beginIcons(event.guiGraphics, alpha);
        for (int slot = firstSlot; slot < endSlot; slot++) {
            float inSlot = shown / 2.0F - slot;
            int icon = inSlot >= 1.0F ? 3 : inSlot > 0.5F ? 2 : inSlot > 0.25F ? 1 : 0;
            event.guiGraphics.blit(SATURATION_TEXTURE, YellowTemperanceFoodHud.slotX(event.x, slot), event.y,
                    icon * ICON_SIZE, 0, ICON_SIZE, ICON_SIZE, 256, 256);
        }
        endIcons(event.guiGraphics);
    }

    private static void drawHungerRestored(HUDOverlayEvent.HungerRestored event, int hungerRestored, float alpha) {
        int shown = Math.clamp(event.currentFoodLevel + hungerRestored, 0, MAX_FOOD);
        int firstSlot = Math.max(0, event.currentFoodLevel / 2);
        int endSlot = (int) Math.ceil(shown / 2.0F);
        int fullU = FoodHelper.isRotten(event.foodProperties)
                ? YellowTemperanceFoodHud.HUNGRY_FULL_U
                : YellowTemperanceFoodHud.NORMAL_FULL_U;
        beginIcons(event.guiGraphics, alpha);
        for (int slot = firstSlot; slot < endSlot; slot++) {
            int u = slot * 2 + 1 == shown ? fullU + ICON_SIZE : fullU;
            YellowTemperanceFoodHud.drawFood(event.guiGraphics,
                    YellowTemperanceFoodHud.slotX(event.x, slot), event.y, u);
        }
        endIcons(event.guiGraphics);
    }

    private static void beginIcons(GuiGraphics graphics, float alpha) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
    }

    private static void endIcons(GuiGraphics graphics) {
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }
}
