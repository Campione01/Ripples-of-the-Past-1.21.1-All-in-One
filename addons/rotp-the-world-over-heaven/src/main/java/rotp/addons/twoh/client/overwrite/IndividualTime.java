package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.client.overwrite.CorpseCaps.Need;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.timeflow.TimeFlowText;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Tier;

/**
 * The individual time speed on the Truth Page (round 38, limits\individual-time\HANDOFF-CLIENT.md): the rate a target
 * may get by whom it is (he himself, another player, anything else) and the parts he holds, the slider on the rate's
 * logarithm with x1 in its middle and the time-flow page's steps, "still" (x0) as a choice of its own that he himself
 * never gets, and the window's lines: the limit now and what each step of the Saint's Corpse ahead allows. Pure.
 */
public final class IndividualTime {
    // not TheWorldOverHeavenAddon.id: its class registers content, which the page's checks cannot load
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "individual_time");
    /** The fine step, the time-flow page's (TimeFlowDraft.STEP). */
    public static final double STEP = 0.125;
    /** The time-flow page's fixed stops (TimeFlowDraft.STOPS); x1 is the neutral middle, x0 the separate "still". */
    public static final float[] STOPS = {0.125F, 0.25F, 0.5F, 2F, 4F, 8F};
    /** How near (as a share of the track) a drag snaps onto a stop or x1. */
    public static final double SNAP = 0.02;

    /** Whose time it is: the limits differ for him, another player and anything else. */
    public enum Who { SELF, PLAYER, ENTITY }

    /**
     * What may be written on one target now: the positive rates from {@code min} to {@code max}, how long a positive
     * rate lasts ({@code seconds}, -1 until it is restored), and how long "still" lasts (0: not offered).
     */
    public record Range(double min, double max, int seconds, int freezeSeconds) {
        public boolean freeze() {
            return freezeSeconds > 0;
        }
    }

    private IndividualTime() {}

    public static boolean is(@Nullable ResourceLocation id) {
        return ID.equals(id);
    }

    public static boolean is(@Nullable OpDef op) {
        return op != null && is(op.id());
    }

    public static Who who(TargetKind kind, boolean player) {
        return kind == TargetKind.SELF ? Who.SELF : player ? Who.PLAYER : Who.ENTITY;
    }

    /** The range from the server's resolved limits; null until they have come (nothing may be chosen before). */
    @Nullable
    public static Range range(@Nullable Map<String, Double> values, Who who) {
        if (values == null) {
            return null;
        }
        Double lo = values.get("rate_min");
        Double hi = values.get("rate_max");
        if (lo == null || hi == null || !Double.isFinite(lo) || !Double.isFinite(hi) || hi <= 0) {
            return null;
        }
        double min = Math.max(STEP, Math.ceil(lo / STEP - 1e-9) * STEP);
        double max = Math.max(min, Math.floor(hi / STEP + 1e-9) * STEP);
        String prefix = who == Who.PLAYER ? "player_" : "entity_";
        int seconds = who == Who.SELF ? -1 : seconds(values.get(prefix + "duration_seconds"));
        int freeze = who == Who.SELF ? 0 : seconds(values.get(prefix + "freeze_seconds"));
        return new Range(min, max, seconds, freeze);
    }

    private static int seconds(@Nullable Double v) {
        return v == null || !Double.isFinite(v) || v <= 0 ? 0 : (int) Math.min(Integer.MAX_VALUE, Math.round(v));
    }

    /** A rate held to the range on the fine step; "still" stays only where it is offered, else the slowest rate. */
    public static double snap(Range r, double v) {
        if (!(v >= STEP / 2)) {
            return r.freeze() ? 0 : r.min();
        }
        double stepped = Math.round(v / STEP) * STEP;
        return Math.max(r.min(), Math.min(r.max(), stepped));
    }

    /** The slider runs from 1/2^span to 2^span: x1 in the middle, a half and a double as far from it. */
    static double span(Range r) {
        return Math.max(1, Math.max(Math.abs(log2(r.min())), Math.abs(log2(r.max()))));
    }

    /** Where a rate sits on the slider (0..1); "still" at its left end. */
    public static double frac(Range r, double v) {
        if (v <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(1, 0.5 + log2(v) / (2 * span(r))));
    }

    /** The rate at a place on the slider: a stop or x1 when near one, else the fine step; never "still". */
    public static double at(Range r, double frac) {
        double f = Math.max(0, Math.min(1, frac));
        double best = Double.NaN;
        double nearest = SNAP;
        for (double mark : marks(r)) {
            double d = Math.abs(frac(r, mark) - f);
            if (d <= nearest) {
                nearest = d;
                best = mark;
            }
        }
        if (!Double.isNaN(best)) {
            return best;
        }
        return snap(r, Math.max(r.min(), Math.pow(2, (f - 0.5) * 2 * span(r))));
    }

    /** The stops inside the range, and x1, in order: the slider's marks. */
    public static List<Double> marks(Range r) {
        List<Double> out = new ArrayList<>();
        if (r.min() <= 1 && r.max() >= 1) {
            out.add(1.0);
        }
        for (float s : STOPS) {
            if (s >= r.min() && s <= r.max()) {
                out.add((double) s);
            }
        }
        out.sort(null);
        return out;
    }

    /** "×1/2", "×4", or "still". */
    public static Component rate(double v) {
        return v <= 0 ? Component.translatable("gui.rotp_twoh.individual_time.freeze")
                : Component.literal(TimeFlowText.rate((float) v));
    }

    /** A written state's row: its name and its rate. */
    public static Component stateLabel(Component name, double rate) {
        return Component.translatable("gui.rotp_twoh.individual_time.state", name, rate(rate));
    }

    // ---------------------------------------------------------------------------------------------- the window
    /** "×1/2–2": the rates from the slowest to the fastest. */
    public static Component rates(Range r) {
        return Component.translatable("gui.rotp_twoh.individual_time.range", bare(r.min()), bare(r.max()));
    }

    private static String bare(double v) {
        return TimeFlowText.rate((float) v).substring(1);
    }

    /**
     * The rates and how long they last for one target in a line ("×1/2–2, 60 s, stop 60 s"); against {@code prev}
     * (the step before) only what changes. Stop is named only where it is offered.
     */
    public static Component phrase(Range r, Who who, @Nullable Range prev) {
        List<Component> parts = new ArrayList<>();
        if (prev == null || prev.min() != r.min() || prev.max() != r.max()) {
            parts.add(rates(r));
        }
        if (prev == null || prev.seconds() != r.seconds()) {
            parts.add(r.seconds() < 0 ? Component.translatable("gui.rotp_twoh.individual_time.until_restored")
                    : Component.translatable("gui.rotp_twoh.individual_time.lasts", r.seconds()));
        }
        if (who != Who.SELF && r.freeze() && (prev == null || prev.freezeSeconds() != r.freezeSeconds())) {
            parts.add(Component.translatable("gui.rotp_twoh.individual_time.freeze_lasts", r.freezeSeconds()));
        }
        return join(parts);
    }

    private static Component join(List<Component> parts) {
        Component out = parts.isEmpty() ? Component.empty() : parts.get(0);
        for (int i = 1; i < parts.size(); i++) {
            out = Component.translatable("gui.rotp_twoh.cap.and", out, parts.get(i));
        }
        return out;
    }

    /** The line under the slider: what this target may get now, and that it cannot be stopped when it cannot. */
    public static Component allowed(Range r, Who who) {
        Component what = phrase(r, who, null);
        if (who != Who.SELF && !r.freeze()) {
            what = Component.translatable("gui.rotp_twoh.cap.and", what, Component.translatable(
                    "gui.rotp_twoh.individual_time.no_freeze"));
        }
        return Component.translatable("gui.rotp_twoh.individual_time.allowed", what);
    }

    /** One step of the Saint's Corpse: what it takes and the values it sets. */
    public record Rung(Need need, Map<String, Double> values) {}

    /**
     * The server's limits as the window reads them: the values now, each part's own step (on top of now alone), and
     * the tiers and all ten in order (each on top of the ones before).
     */
    public record Ladder(Map<String, Double> now, List<Rung> parts, List<Rung> rungs) {}

    /** The ladder of the limits the server sent; null before they have come. */
    @Nullable
    public static Ladder ladder(@Nullable Limits limits) {
        if (limits == null) {
            return null;
        }
        List<Rung> parts = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Map<String, Double>> e : CorpseLimitText.partSteps(limits)) {
            parts.add(new Rung(Need.of(rotp.addons.twoh.client.hud.CorpsePart.maskOf(e.getKey()), 0, false),
                    e.getValue()));
        }
        List<Rung> rungs = new ArrayList<>();
        for (Tier t : limits.tiers()) {
            rungs.add(new Rung(CorpseLimitText.need(t.requirement()), t.values()));
        }
        if (!limits.peak().isEmpty()) {
            rungs.add(new Rung(Need.ALL, limits.peak()));
        }
        return new Ladder(limits.values(), parts, rungs);
    }

    /**
     * The window's lines for one target: the limit now, then each step of the Saint's Corpse he lacks that changes it
     * ("3 parts: ×1/4–4, 120 s"), only what it changes; himself never gets "stop". Without the server's limits, that
     * they have not come.
     */
    public static List<Component> window(@Nullable Ladder ladder, Who who, int mask) {
        List<Component> out = new ArrayList<>();
        Range now = ladder != null ? range(ladder.now(), who) : null;
        if (now == null) {
            out.add(Component.translatable("gui.rotp_twoh.individual_time.waiting"));
            return out;
        }
        out.add(Component.translatable("gui.rotp_twoh.cap.limit", phrase(now, who, null)));
        Range prev = now;
        for (Step s : steps(ladder, who, mask)) {
            out.add(Component.translatable("gui.rotp_twoh.cap.raise", s.need().who(), phrase(s.range(), who, prev)));
            prev = s.range();
        }
        return out;
    }

    /** A step ahead: what it takes and what it allows. */
    public record Step(Need need, Range range) {}

    /** The steps he lacks that change this target's range, weakest first. */
    public static List<Step> steps(Ladder ladder, Who who, int mask) {
        List<Step> out = new ArrayList<>();
        Range shown = range(ladder.now(), who);
        for (Rung part : ladder.parts()) {
            Range r = range(over(ladder.now(), part.values()), who);
            if (!part.need().met(mask) && r != null && !r.equals(shown)) {
                out.add(new Step(part.need(), r));
            }
        }
        Map<String, Double> running = new HashMap<>(ladder.now());
        for (Rung rung : ladder.rungs()) {
            running = over(running, rung.values());
            if (rung.need().met(mask)) {
                continue;
            }
            Range r = range(running, who);
            if (r != null && !r.equals(shown)) {
                out.add(new Step(rung.need(), r));
                shown = r;
            }
        }
        return out;
    }

    private static Map<String, Double> over(Map<String, Double> now, Map<String, Double> step) {
        Map<String, Double> merged = new HashMap<>(now);
        merged.putAll(step);
        return merged;
    }

    /** Whole seconds left of a state that ends at {@code expiresAt} (server game time); -1 when it has no end. */
    public static int secondsLeft(long expiresAt, long gameTime) {
        return expiresAt <= 0 ? -1 : (int) Math.max(0, Math.min(Integer.MAX_VALUE, (expiresAt - gameTime + 19) / 20));
    }

    private static double log2(double v) {
        return Math.log(Math.max(v, 1e-9)) / Math.log(2);
    }
}
