package rotp.addons.twoh.client.overwrite;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.TwohStands;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * The black hole's action-bar lines for its caster (design 9A.5, server brief 12.10). Refusals cost nothing and say
 * why; DISABLED and DIMENSION_BLOCKED come as the core's action conditions instead, and ALREADY_OPEN says nothing
 * (that press ends the hole). Only one TWOH user exists, so every hole is his.
 */
public final class BlackHoleText {
    private BlackHoleText() {}

    /** The REFUSED phase: its code and the one number it carries (the missing souls for NO_SOULS). */
    public static void refused(String code, long number) {
        show(switch (code) {
            case "NO_SOULS" -> Component.translatable("message.rotp_twoh.black_hole.no_souls", OwText.souls(number));
            case "OUTSIDE_WORLD" -> Component.translatable("message.rotp_twoh.black_hole.outside_world");
            case "NOT_LOADED" -> Component.translatable("message.rotp_twoh.black_hole.not_loaded");
            case "PROTECTED" -> Component.translatable("message.rotp_twoh.black_hole.protected");
            case "DISABLED", "DIMENSION_BLOCKED", "ALREADY_OPEN" -> null;
            default -> Component.translatable("message.rotp_twoh.black_hole.refused");
        });
    }

    /** OPEN with {@code clamped}: the aim was beyond the range, so the hole formed at its farthest point. */
    public static void clamped() {
        show(Component.translatable("message.rotp_twoh.black_hole.clamped"));
    }

    /** END FIZZLE coded UNPAID: the next second could not be paid. Every other dissipation is silent. */
    public static void fizzled() {
        show(Component.translatable("message.rotp_twoh.black_hole.fizzle"));
    }

    private static void show(@Nullable Component line) {
        Minecraft minecraft = Minecraft.getInstance();
        if (line != null && minecraft.player != null && TwohStands.isTwoh(minecraft.player)) {
            minecraft.player.displayClientMessage(line, true);
        }
    }
}
