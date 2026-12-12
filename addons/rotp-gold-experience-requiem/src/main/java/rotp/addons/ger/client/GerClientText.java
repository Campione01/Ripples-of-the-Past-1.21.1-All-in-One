package rotp.addons.ger.client;

import rotp.addons.ger.client.GerRtzVfxSettings.Mode;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** What GER's client commands answer, in the player's language, free of client classes so it can be checked outside the game. */
public final class GerClientText {
    private static final String VFX = "geraddon.command.rtz_vfx.";
    private static final String PREVIEW = "geraddon.command.evolution_preview.";

    private GerClientText() {}

    /** A look by the name the settings screen gives it. */
    public static Component mode(Mode mode, boolean timeErase) {
        return Component.translatable("geraddon.configuration." + (timeErase ? "timeEraseLook." : "normalLook.") + mode.id());
    }

    public static Component vfxStatus(Mode normal, Mode timeErase) {
        return Component.translatable(VFX + "status", mode(normal, false), mode(timeErase, true))
                .withStyle(ChatFormatting.GRAY);
    }

    public static Component vfxUnknown(String typed) {
        return Component.translatable(VFX + "unknown", typed).withStyle(ChatFormatting.RED);
    }

    public static Component previewStarted(int fromTick, float speed) {
        return Component.translatable(PREVIEW + "started", fromTick, speed).withStyle(ChatFormatting.GRAY);
    }

    public static Component previewStopped(boolean stopped) {
        return Component.translatable(PREVIEW + (stopped ? "stopped" : "none")).withStyle(ChatFormatting.GRAY);
    }

    /** GerEvolutionClient.startPreview's refusals, which it gives in English. */
    public static Component previewRefused(String refusal) {
        String reason = switch (refusal) {
            case "no level" -> "no_level";
            case "your evolution is running" -> "running";
            case "summon Gold Experience first" -> "not_summoned";
            default -> null;
        };
        return (reason != null
                ? Component.translatable(PREVIEW + "refused." + reason)
                : Component.translatable(PREVIEW + "refused", refusal))
                .withStyle(ChatFormatting.RED);
    }
}
