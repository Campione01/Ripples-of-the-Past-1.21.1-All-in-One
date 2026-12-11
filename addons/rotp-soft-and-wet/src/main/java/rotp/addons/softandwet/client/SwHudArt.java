package rotp.addons.softandwet.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.plunder.PlunderKind;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;

/** Small pixel marks for the HUD and the wheel, drawn one GUI pixel at a time (hard pixel edges). */
final class SwHudArt {
    static final int STAR = 0xFFFBE87F;
    static final int STAR_SHADE = 0xFFD8BE4E;
    static final int STAR_EDGE = 0xFF7A5F12;
    private static final String[] STAR_ROWS = {
            "..e..",
            ".eYe.",
            "eYYYe",
            ".YYs.",
            ".s.s."};

    private SwHudArt() {}

    /** The skin to take Soft and Wet's icons from: the viewer's own when it is a Soft and Wet skin, else the default. */
    static StandSkin softAndWetSkin() {
        StandSkin current = StandSkinsLoader.getCurSkin();
        if (current != null && SoftAndWetAddon.SOFT_AND_WET.getId().equals(current.standTypeId)) {
            return current;
        }
        return StandSkinsLoader.getInstance().getDefaultSkin(SoftAndWetAddon.SOFT_AND_WET.getId());
    }

    static TextureAtlasSprite kindIcon(PlunderKind kind) {
        return StandSkinsLoader.getInstance().abilityIcons.getAbilityIcon(
                SoftAndWetAddon.id(PlunderWheelLayout.iconName(kind)), softAndWetSkin());
    }

    /** A 5x5 yellow star with its top-left corner at (x, y). */
    static void smallStar(GuiGraphics g, int x, int y) {
        for (int j = 0; j < STAR_ROWS.length; j++) {
            for (int i = 0; i < STAR_ROWS[j].length(); i++) {
                int colour = switch (STAR_ROWS[j].charAt(i)) {
                    case 'Y' -> STAR;
                    case 's' -> STAR_SHADE;
                    case 'e' -> STAR_EDGE;
                    default -> 0;
                };
                if (colour != 0) {
                    g.fill(x + i, y + j, x + i + 1, y + j + 1, colour);
                }
            }
        }
    }

    static int lerpColour(int from, int to, float t) {
        t = Math.max(0, Math.min(1, t));
        int a = (int) (((from >>> 24) & 255) + (((to >>> 24) & 255) - ((from >>> 24) & 255)) * t);
        int r = (int) (((from >> 16) & 255) + (((to >> 16) & 255) - ((from >> 16) & 255)) * t);
        int gg = (int) (((from >> 8) & 255) + (((to >> 8) & 255) - ((from >> 8) & 255)) * t);
        int b = (int) ((from & 255) + ((to & 255) - (from & 255)) * t);
        return a << 24 | r << 16 | gg << 8 | b;
    }
}
