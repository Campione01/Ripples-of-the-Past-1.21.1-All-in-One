package rotp.addons.stand_bearing_creatures.util;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** The Debug Stand's colour of the second: one readable colour at a time, never scrambled letters. */
public final class RainbowTextUtil {
    private static final ChatFormatting[] RAINBOW_COLORS = {
            ChatFormatting.RED,
            ChatFormatting.GOLD,
            ChatFormatting.YELLOW,
            ChatFormatting.GREEN,
            ChatFormatting.AQUA,
            ChatFormatting.BLUE,
            ChatFormatting.LIGHT_PURPLE,
            ChatFormatting.DARK_RED,
            ChatFormatting.DARK_GREEN,
            ChatFormatting.DARK_AQUA,
            ChatFormatting.DARK_BLUE,
            ChatFormatting.DARK_PURPLE
    };

    /** The colour shown during the given second; every one of them is a colour. */
    public static ChatFormatting colorAt(long second) {
        return RAINBOW_COLORS[(int) Math.floorMod(second, (long) RAINBOW_COLORS.length)];
    }

    public static int colorCount() {
        return RAINBOW_COLORS.length;
    }

    private static ChatFormatting now() {
        return colorAt(System.currentTimeMillis() / 1000L);
    }

    public static MutableComponent rainbow(String text, boolean bold) {
        return rainbow(Component.literal(text), bold);
    }

    public static MutableComponent rainbow(Component text, boolean bold) {
        MutableComponent component = text.copy().withStyle(now());
        return bold
                ? component.withStyle(ChatFormatting.BOLD)
                : component;
    }

    public static int rainbowArgb() {
        Integer rgb = now().getColor();
        return 0xFF000000 | (rgb != null ? rgb : 0xFFFFFF);
    }

    private RainbowTextUtil() {}
}
