package rotp.addons.twoh.client.overwrite.inplace;

import rotp.addons.twoh.client.overwrite.line.LineIcon;
import rotp.addons.twoh.client.overwrite.page.PageDraw;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;

/** Draws a {@link LineIcon}, 16 x 16 pixels. */
public final class LineIcons {
    static final int SIZE = 16;
    /** The game's effect icons are larger than an item. */
    private static final int EFFECT_SIZE = 18;

    private LineIcons() {}

    public static void draw(GuiGraphics g, LineIcon icon, int x, int y) {
        switch (icon) {
            case LineIcon.None none -> {}
            case LineIcon.Stack stack -> g.renderItem(stack.stack(), x, y);
            case LineIcon.Face face -> PageDraw.typeIcon(g, EntityType.getKey(EntityType.PLAYER), face.entityId(), x, y, false);
            case LineIcon.Being being -> {
                if (!CreatureIcon.draw(g, being.type(), x, y)) {
                    PageDraw.typeIcon(g, being.type(), -1, x, y, false);
                }
            }
            case LineIcon.Effect effect -> BuiltInRegistries.MOB_EFFECT.getHolder(effect.effect()).ifPresent(holder -> g.blit(
                    x - 1, y - 1, 0, EFFECT_SIZE, EFFECT_SIZE, Minecraft.getInstance().getMobEffectTextures().get(holder)));
            case LineIcon.Sprite sprite -> g.blitSprite(sprite.sprite(), x, y, SIZE, SIZE);
            case LineIcon.Picture picture -> g.blit(picture.texture(), x, y, 0, 0, SIZE, SIZE, SIZE, SIZE);
        }
    }
}
