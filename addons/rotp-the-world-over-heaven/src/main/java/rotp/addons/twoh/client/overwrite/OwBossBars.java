package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.client.TwohClientState;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.OwCodes.OvertimeKind;
import rotp.addons.twoh.client.overwrite.OwModel.Overtime;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;

/**
 * The overtime lines as vanilla boss bars (owner, 2026-11-26: progress and channel bars in the vanilla way, the
 * coordinator adopted the boss bar's slot): one bar per running kind, dearer first, under any real boss bar, with the
 * title in the game's font and its shadow. A stepped kind (time-stop or realm overtime, whose price rises by one step
 * at a time) empties toward its next step with no segments; a flat one (the black hole) toward its cap. Nothing of
 * ours covers the core's time-stop timer, and the bars step under the status effect icons when those reach into their
 * span (final acceptance G6-D10).
 */
public final class OwBossBars {
    private static final int TIME_STOP_PERIOD = 5;
    private static final int TITLE_COLOUR = 0xFFFFFF;
    private static final int FIRST_Y = 12;

    /** Where the next bar goes after vanilla's this frame (from its own customise event). */
    private static int vanillaNextY = FIRST_Y;

    private OwBossBars() {}

    /** A new frame: no vanilla bar seen yet. */
    public static void frameStarted() {
        vanillaNextY = FIRST_Y;
    }

    /** Vanilla drew a boss bar at {@code y}; the next one goes {@code increment} lower. */
    public static void vanillaBar(int y, int increment) {
        vanillaNextY = Math.max(vanillaNextY, y + increment);
    }

    /** The overtime lines the server sent; without them, the time stop's drain the soul payload carries. */
    public static List<Overtime> lines(long ticks) {
        List<Overtime> sent = OwState.overtime();
        if (!sent.isEmpty()) {
            return sent;
        }
        long drain = TwohClientState.drainPerSecond();
        if (drain <= 0) {
            return List.of();
        }
        int seconds = OwText.secondsFromTicks(TwohClientState.ticksToDoubling());
        List<Overtime> derived = new ArrayList<>(1);
        derived.add(new Overtime(OvertimeKind.TIME_STOP, drain, 0, seconds >= 0 ? TIME_STOP_PERIOD : 0,
                Math.max(0, seconds), -1, false, ticks));
        return derived;
    }

    public static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null || minecraft.level == null
                || !TwohStands.isTwoh(minecraft.player) || OwState.twohDisabled()) {
            return;
        }
        long now = minecraft.level.getGameTime();
        Font font = minecraft.font;
        int y = vanillaNextY;
        int x = g.guiWidth() / 2 - 91;
        int[] icons = effectIcons(minecraft.player);
        for (Overtime line : lines(now)) {
            int elapsed = BossBarMath.elapsed(line.receivedAt(), now);
            float progress;
            int notches;
            Component tail;
            if (line.doublingPeriod() > 0) {
                int left = BossBarMath.remaining(line.secondsToDoubling(), elapsed);
                progress = BossBarMath.doublingProgress(left, line.doublingPeriod());
                // the rate per second alone (P-17); the price rises in steps, so the bar has no segments to double by
                notches = 0;
                tail = null;
            }
            else {
                int left = BossBarMath.remaining(line.secondsLeft(), elapsed);
                progress = BossBarMath.flatProgress(left, line.secondsIn(), line.secondsLeft());
                notches = BossBarMath.notches(line.secondsIn() + line.secondsLeft());
                tail = line.secondsLeft() >= 0 ? Component.translatable("hud.rotp_twoh.overtime.left", left) : null;
            }
            Component title = title(line, tail);
            int titleX = g.guiWidth() / 2 - font.width(title) / 2;
            y = BossBarMath.belowIcons(y, Math.max(x + 182, titleX + font.width(title)), g.guiWidth(), icons[0],
                    icons[1]);
            if (!BossBarMath.fits(y, g.guiHeight())) {
                break;
            }
            bar(g, x, y, colour(line.kind()), notches, progress);
            g.drawString(font, title, titleX, y - BossBarMath.TITLE_ABOVE, TITLE_COLOUR, true);
            y += 19;
        }
    }

    /** The status effect icons the HUD shows at the top right, as Gui.renderEffects counts them: {beneficial, others}. */
    private static int[] effectIcons(LocalPlayer player) {
        int[] rows = new int[2];
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (effect.showIcon() && IClientMobEffectExtensions.of(effect).isVisibleInGui(effect)) {
                rows[effect.getEffect().value().isBeneficial() ? 0 : 1]++;
            }
        }
        return rows;
    }

    /** The reason, the rate now (with the realm tag) and the countdown, one line. */
    private static Component title(Overtime line, Component tail) {
        MutableComponent title = Component.empty().append(line.kind().label()).append(" · ")
                .append(Component.translatable(line.realmPrice() ? "hud.rotp_twoh.overtime.rate_realm"
                        : "hud.rotp_twoh.overtime.rate", OwText.souls(line.costNow())));
        if (tail != null) {
            title.append(" · ").append(tail);
        }
        return title;
    }

    /**
     * Vanilla's boss bar colours: the time stop in yellow, the realm in white, the black hole in purple, the erasing
     * fist in red.
     */
    static String colour(OvertimeKind kind) {
        return switch (kind) {
            case TIME_STOP -> "yellow";
            case REALM -> "white";
            case BLACK_HOLE -> "purple";
            case FIST_ERASE -> "red";
        };
    }

    /** BossHealthOverlay.drawBar: the background, the notches over it, then the progress and its notches. */
    private static void bar(GuiGraphics g, int x, int y, String colour, int notches, float progress) {
        ResourceLocation background = ResourceLocation.withDefaultNamespace("boss_bar/" + colour + "_background");
        ResourceLocation fill = ResourceLocation.withDefaultNamespace("boss_bar/" + colour + "_progress");
        g.blitSprite(background, 182, 5, 0, 0, x, y, 182, 5);
        if (notches > 0) {
            g.blitSprite(ResourceLocation.withDefaultNamespace("boss_bar/notched_" + notches + "_background"), 182, 5,
                    0, 0, x, y, 182, 5);
        }
        int width = BossBarMath.progressWidth(progress);
        if (width > 0) {
            g.blitSprite(fill, 182, 5, 0, 0, x, y, width, 5);
            if (notches > 0) {
                g.blitSprite(ResourceLocation.withDefaultNamespace("boss_bar/notched_" + notches + "_progress"), 182,
                        5, 0, 0, x, y, width, 5);
            }
        }
    }
}
