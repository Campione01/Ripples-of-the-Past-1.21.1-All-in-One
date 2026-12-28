package squeek.appleskin.api.event;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/** Compile-only subset of AppleSkin 3.0.9; the real type comes from AppleSkin at run time. */
public class HUDOverlayEvent extends Event implements ICancellableEvent {
    public int x;
    public int y;
    public GuiGraphics guiGraphics;

    private HUDOverlayEvent(int x, int y, GuiGraphics guiGraphics) {
        this.x = x;
        this.y = y;
        this.guiGraphics = guiGraphics;
    }

    public static class Saturation extends HUDOverlayEvent {
        public final float saturationLevel;

        public Saturation(float saturationLevel, int x, int y, GuiGraphics guiGraphics) {
            super(x, y, guiGraphics);
            this.saturationLevel = saturationLevel;
        }
    }

    public static class HungerRestored extends HUDOverlayEvent {
        public final FoodProperties foodProperties;
        public final ItemStack itemStack;
        public final int currentFoodLevel;

        public HungerRestored(int currentFoodLevel, ItemStack itemStack, FoodProperties foodProperties,
                int x, int y, GuiGraphics guiGraphics) {
            super(x, y, guiGraphics);
            this.currentFoodLevel = currentFoodLevel;
            this.itemStack = itemStack;
            this.foodProperties = foodProperties;
        }
    }
}
