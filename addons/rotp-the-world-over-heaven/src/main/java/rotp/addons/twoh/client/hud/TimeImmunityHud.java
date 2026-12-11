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
import rotp.addons.twoh.net.TimeImmunityPayload.Effect;
import rotp.addons.twoh.net.TimeImmunityPayload.Kind;

/**
 * Other users' time powers the holder is immune to (batch 4, c7c8\twoh-batch4-port\HANDOFF-CLIENT.md), read out on the
 * soul row after its other parts: one entry per effect, its glyph, what it is in words and whose it is; only an
 * acceleration shows the rate he shares. The server's snapshot replaces the entries; an empty one clears them, and they
 * belong to the level they came in (another dimension shows nothing until the server speaks again). At most three
 * entries are drawn, then "+N".
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class TimeImmunityHud {
    private static final int COLOUR = 0xFF6FF2E6;
    static final int MAX_SHOWN = 3;
    /** The level the entries came in (a ClientLevel; any object in the checks). */
    @Nullable
    private static Object level;
    private static List<Line> lines = List.of();

    /** One entry: its glyph, its words' key, the shared rate (acceleration only, else null) and the owner's name. */
    record Line(String glyph, String key, @Nullable String rate, String owner) {}

    private TimeImmunityHud() {}

    public static void accept(List<Effect> effects) {
        if (effects.isEmpty()) {
            reset();
            return;
        }
        accept(effects, Minecraft.getInstance().level);
    }

    static void accept(List<Effect> effects, @Nullable Object currentLevel) {
        if (effects.isEmpty() || currentLevel == null) {
            reset();
            return;
        }
        level = currentLevel;
        lines = lines(effects);
    }

    /** What would be drawn in {@code currentLevel}: the entries of that level only. */
    static List<Line> shownIn(@Nullable Object currentLevel) {
        return level != null && level == currentLevel ? lines : List.of();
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
        return Component.translatable("hud.rotp_twoh.time_immunity.entry", line.glyph(), what, line.owner());
    }

    /** Whether some entry shows in the level this client is in. */
    static boolean anyShown() {
        return !shownIn(Minecraft.getInstance().level).isEmpty();
    }

    /** The width {@link #render} takes for the entries shown now. */
    static int width(Font font) {
        List<Line> shown = shownIn(Minecraft.getInstance().level);
        int w = 0;
        for (int i = 0; i < shown.size(); i++) {
            if (i == MAX_SHOWN) {
                return w + font.width("+" + (shown.size() - MAX_SHOWN)) + 5;
            }
            w += font.width(text(shown.get(i))) + 6;
        }
        return w;
    }

    static int render(GuiGraphics graphics, Font font, int x, int y) {
        List<Line> shown = shownIn(Minecraft.getInstance().level);
        for (int i = 0; i < shown.size(); i++) {
            if (i == MAX_SHOWN) {
                String more = "+" + (shown.size() - MAX_SHOWN);
                graphics.drawString(font, more, x, y + 1, COLOUR, true);
                return x + font.width(more) + 5;
            }
            Component label = text(shown.get(i));
            graphics.drawString(font, label, x, y + 1, COLOUR, true);
            x += font.width(label) + 6;
        }
        return x;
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
    }
}
