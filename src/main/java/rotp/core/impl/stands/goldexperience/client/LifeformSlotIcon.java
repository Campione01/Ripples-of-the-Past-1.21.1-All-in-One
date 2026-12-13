package rotp.core.impl.stands.goldexperience.client;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

/**
 * A creature in a slot of Choose Lifeform, vanilla or modded alike: its model as the lifeform menu draws it; where the
 * model cannot be drawn, its mod's entity_icon; then its spawn egg; then a plain silhouette.
 */
public final class LifeformSlotIcon {
    /** The well of a Hamon slot: 20 square, 3 in from its corner. */
    public static final int WELL = 20;
    public static final int WELL_OFFSET = 3;
    public static final ResourceLocation SILHOUETTE = JojoMod.resLoc("textures/gui/hamon_kit/silhouette.png");

    public enum Source {
        MODEL, ICON, EGG, SILHOUETTE
    }

    private LifeformSlotIcon() {}

    /** What stands for a creature: the first of its model, its icon and its egg that it has, else the silhouette. */
    public static Source source(boolean model, boolean icon, boolean egg) {
        return model ? Source.MODEL : icon ? Source.ICON : egg ? Source.EGG : Source.SILHOUETTE;
    }

    /**
     * Draws a kind (or {@code creature}, one of its variants) in the well of the slot at {@code slotX}, {@code slotY};
     * returns what stood for it.
     */
    public static Source render(GuiGraphics graphics, @Nullable EntitySubtype<?> kind, @Nullable Entity creature,
            int slotX, int slotY) {
        int x = slotX + WELL_OFFSET;
        int y = slotY + WELL_OFFSET;
        boolean model = creature != null ? LifeformPortrait.renderModel(graphics, creature, x, y, WELL)
                : kind != null && LifeformPortrait.renderModel(graphics, kind, x, y, WELL);
        ResourceLocation icon = !model && kind != null ? EntityTypeIcon.icon(kind) : null;
        SpawnEggItem egg = !model && icon == null && kind != null ? SpawnEggItem.byId(kind.vanillaType) : null;
        Source source = source(model, icon != null, egg != null);
        int itemX = x + (WELL - 16) / 2;
        int itemY = y + (WELL - 16) / 2;
        switch (source) {
            case ICON -> {
                RenderSystem.enableBlend();
                graphics.blit(icon, itemX, itemY, 0F, 0F, 16, 16, 16, 16);
            }
            case EGG -> graphics.renderItem(new ItemStack(egg), itemX, itemY);
            case SILHOUETTE -> {
                RenderSystem.enableBlend();
                graphics.blit(SILHOUETTE, itemX, itemY, 0F, 0F, 16, 16, 16, 16);
            }
            case MODEL -> {
            }
        }
        return source;
    }
}
