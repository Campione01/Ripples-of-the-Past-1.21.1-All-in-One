package rotp.addons.twoh.client.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.hud.TimeImmunityNotice.Line;
import rotp.addons.twoh.net.TimeImmunityPayload.Effect;
import rotp.addons.twoh.net.TimeImmunityPayload.Kind;

/**
 * Other users' time powers the holder is immune to (batch 4, c7c8\twoh-batch4-port\HANDOFF-CLIENT.md). They no longer
 * sit on the soul row (P-17): when a snapshot brings one that was not there, one line in the action bar's place says
 * whose power he shrugged off, for 1.5 s ({@link TimeImmunityNotice}). The server's snapshot replaces the entries; an
 * empty one clears them, and they belong to the level they came in.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class TimeImmunityHud {
    /** The level the entries came in (a ClientLevel; any object in the checks). */
    @Nullable
    private static Object level;
    private static List<Line> lines = List.of();
    @Nullable
    private static Component notice;
    private static long noticeAt;

    private TimeImmunityHud() {}

    public static void accept(List<Effect> effects) {
        if (effects.isEmpty()) {
            reset();
            return;
        }
        Object current = Minecraft.getInstance().level;
        if (current == null) {
            reset();
            return;
        }
        List<Line> before = level == current ? lines : List.of();
        level = current;
        lines = lines(effects);
        List<Line> fresh = TimeImmunityNotice.fresh(before, lines);
        if (!fresh.isEmpty()) {
            Component first = text(fresh.get(0));
            notice = fresh.size() == 1 ? first
                    : Component.translatable("hud.rotp_twoh.time_immunity.more", first, fresh.size() - 1);
            noticeAt = System.currentTimeMillis();
        }
    }

    /** The entries of a snapshot, in its order. */
    static List<Line> lines(List<Effect> effects) {
        List<Line> out = new ArrayList<>(effects.size());
        for (Effect effect : effects) {
            out.add(line(effect));
        }
        return List.copyOf(out);
    }

    static Line line(Effect effect) {
        String glyph = switch (effect.kind()) {
            case TIME_STOP -> "Ⅱ";
            case TIME_ERASE -> "∅";
            case TIME_ACCELERATION -> "»";
            case SLOW -> "‹";
            case REWIND -> "↶";
        };
        String key = "hud.rotp_twoh.time_immunity." + effect.kind().name().toLowerCase(Locale.ROOT);
        String rate = effect.kind() == Kind.TIME_ACCELERATION ? rate(effect.sharedRate()) : null;
        return new Line(glyph, key, rate, effect.ownerName());
    }

    static String rate(float value) {
        String rate = Float.toString(value);
        return rate.endsWith(".0") ? rate.substring(0, rate.length() - 2) : rate;
    }

    static Component text(Line line) {
        Component what = line.rate() != null ? Component.translatable(line.key(), line.rate())
                : Component.translatable(line.key());
        return Component.translatable("hud.rotp_twoh.time_immunity.shrugged", line.owner(), what);
    }

    /**
     * The notice, centred one line above the vanilla action bar (Gui.renderOverlayMessage's place) so the two never
     * cover each other; white with the game's shadow, no box.
     */
    public static void renderNotice(GuiGraphics g, Font font) {
        if (notice == null) {
            return;
        }
        int alpha = TimeImmunityNotice.alpha(System.currentTimeMillis() - noticeAt);
        if (alpha == 0) {
            notice = null;
            return;
        }
        int y = g.guiHeight() - 68 - 4 - font.lineHeight - 3;
        g.drawString(font, notice, (g.guiWidth() - font.width(notice)) / 2, y, (alpha << 24) | 0xFFFFFF, true);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() == level) {
            reset();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    private static void reset() {
        level = null;
        lines = List.of();
        notice = null;
    }
}
