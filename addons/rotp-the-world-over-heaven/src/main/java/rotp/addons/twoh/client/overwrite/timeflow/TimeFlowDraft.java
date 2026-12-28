package rotp.addons.twoh.client.overwrite.timeflow;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.RealmAnswer;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

import net.minecraft.resources.ResourceLocation;

/**
 * What the time-flow editor writes (ADDENDUM-62 A), apart from the screen so it can be checked outside the game: the
 * scope, the radius in chunks, the fixed rate, the thought toggle and the two exemption tables. It keeps what he chose
 * and shows it inside the limits the server sent last, so a limit that shrinks for a moment (the Stand put away, a
 * Heaven closed) does not lose his choice. A scope or rate he never chose follows the default as the limits move. A
 * table row is held only while it differs from what the row would be without it, so going back to the default removes
 * it and a table never carries a choice that changes nothing. Pure.
 */
public final class TimeFlowDraft {
    /** The fine step, the operation's own (overwrite_ops/time_flow.json). */
    public static final float STEP = 0.125F;
    /** The fixed stops; those outside the server's limits are not offered. "Still" (x0) is offered on its own. */
    public static final float[] STOPS = {0.125F, 0.25F, 0.5F, 2F, 4F, 8F};
    public static final ResourceLocation PLAYER = ResourceLocation.withDefaultNamespace("player");
    /** Before the server has said anything: nothing may be written, and no rate stops time. */
    public static final TwohTimeFlow.Limits NONE = new TwohTimeFlow.Limits(false, 0, false, false, false,
            TimeFlowSpec.FIRST_MOVING_RATE, TimeFlowSpec.MAX_MULTIPLIER, 0);

    public enum Change { CHANGED, UNCHANGED }

    /** Why a row is affected or exempt: its own choice, its kind's, or the default. */
    public enum Source { BEING, KIND, DEFAULT }

    public record Verdict(boolean affected, Source source) {}

    /** What keeps the draft from being sent; null when nothing does. */
    public enum Problem { UNAVAILABLE, NO_SCOPE, NO_CHANGE }

    /** His choices as they stand, to keep for another page (null: the default, which follows the limits). */
    public record Snapshot(@Nullable Scope scope, int radius, @Nullable Float multiplier, boolean thought,
            Map<UUID, Boolean> beings, Map<ResourceLocation, Boolean> kinds) {}

    private TwohTimeFlow.Limits limits = NONE;
    private float defaultRate = 2F;
    @Nullable
    private Scope chosenScope;
    private int chosenRadius = 1;
    @Nullable
    private Float chosenRate;
    private boolean thought = true;
    private RealmAnswer realm = new RealmAnswer();
    private final LinkedHashMap<UUID, Boolean> beings = new LinkedHashMap<>();
    private final LinkedHashMap<ResourceLocation, Boolean> kinds = new LinkedHashMap<>();

    // ---------------------------------------------------------------------------------------------- limits
    public TwohTimeFlow.Limits limits() {
        return limits;
    }

    /** The operation's default rate, read from the synced catalogue. */
    public void setDefaultRate(float rate) {
        if (Float.isFinite(rate) && rate > 0) {
            defaultRate = rate;
        }
    }

    /** New limits from the server: what he chose is kept and shown inside them. */
    public void applyLimits(TwohTimeFlow.Limits next) {
        limits = next;
    }

    public boolean allowed(Scope s) {
        return switch (s) {
            case AREA -> limits.areaRadiusChunks() > 0;
            case REALM -> limits.realm();
            case DIMENSION -> limits.dimension();
            case UNIVERSE -> limits.universe();
            case SERVER -> false;
        };
    }

    /** Inside his own Heaven its scope comes first (a tenth of the price, ADDENDUM-62 A8); else the area. */
    private Scope firstScope() {
        for (Scope s : new Scope[] {Scope.REALM, Scope.AREA, Scope.DIMENSION, Scope.UNIVERSE}) {
            if (allowed(s)) {
                return s;
            }
        }
        return Scope.AREA;
    }

    private int clampRadius(int value) {
        return Math.max(1, Math.min(Math.max(1, limits.areaRadiusChunks()), value));
    }

    private float clampRate(float value) {
        return RateRange.clamp(limits.available(), limits.minimum(), limits.maximum(), value);
    }

    /** The default rate inside the limits; a server whose top rate is 1x cannot speed time up, so it starts slowing. */
    private float startRate() {
        float start = clampRate(defaultRate);
        return start == 1F && limits.maximum() <= 1F ? clampRate(0.5F) : start;
    }

    /** Every choice back to the default: the first scope that fits, one chunk, the default rate, thought on, no rows. */
    public void reset() {
        chosenScope = null;
        chosenRadius = 1;
        chosenRate = null;
        thought = true;
        forgetRealmAnswer();
        beings.clear();
        kinds.clear();
    }

    /** Nothing chosen differs from the default. */
    public boolean isDefault() {
        return chosenScope == null && chosenRadius == 1 && chosenRate == null && thought && beings.isEmpty()
                && kinds.isEmpty();
    }

    public Snapshot snapshot() {
        return new Snapshot(chosenScope, chosenRadius, chosenRate, thought,
                Collections.unmodifiableMap(new LinkedHashMap<>(beings)),
                Collections.unmodifiableMap(new LinkedHashMap<>(kinds)));
    }

    public void restore(Snapshot s) {
        chosenScope = s.scope() == Scope.SERVER ? null : s.scope();
        chosenRadius = Math.max(1, s.radius());
        chosenRate = s.multiplier();
        thought = s.thought();
        forgetRealmAnswer();
        beings.clear();
        kinds.clear();
        beings.putAll(s.beings());
        kinds.putAll(s.kinds());
    }

    // ---------------------------------------------------------------------------------------------- choices
    /** The scope he chose while it is allowed, else the first that is. */
    public Scope scope() {
        return chosenScope != null && allowed(chosenScope) ? chosenScope : firstScope();
    }

    public boolean setScope(Scope next) {
        if (next == scope() || !allowed(next)) {
            return false;
        }
        chosenScope = next;
        return true;
    }

    /** The radius he chose, inside the present limit. */
    public int radius() {
        return clampRadius(chosenRadius);
    }

    public int maxRadius() {
        return Math.max(1, limits.areaRadiusChunks());
    }

    public boolean setRadius(int next) {
        int clamped = clampRadius(next);
        if (clamped == radius()) {
            return false;
        }
        chosenRadius = clamped;
        return true;
    }

    /** The rate he chose (or the default), inside the present limits. */
    public float multiplier() {
        return chosenRate != null ? clampRate(chosenRate) : startRate();
    }

    /** A rate on the operation's grid of eighths, inside the server's limits. */
    public boolean setMultiplier(float next) {
        if (!Float.isFinite(next)) {
            return false;
        }
        float snapped = clampRate(Math.round(next / STEP) * STEP);
        if (snapped == multiplier()) {
            return false;
        }
        chosenRate = snapped;
        return true;
    }

    /** One fine step up or down. */
    public boolean step(int direction) {
        return setMultiplier(multiplier() + Integer.signum(direction) * STEP);
    }

    /** Whether a stop is offered: inside the server's limits. */
    public boolean offers(float stop) {
        return RateRange.offers(limits.available(), limits.minimum(), limits.maximum(), stop);
    }

    /** "Still" (x0) is offered only when the server says its lowest rate is 0. */
    public boolean offersStill() {
        return RateRange.offersStill(limits.available(), limits.minimum());
    }

    /** The lowest rate the fine step reaches: x0 only where still is offered. */
    public float lowest() {
        return RateRange.lowest(limits.available(), limits.minimum());
    }

    public boolean speedsUp() {
        return multiplier() > 1F;
    }

    /** The thought toggle exists only while time runs faster (owner, 2026-11-27 23:2x). */
    public boolean thoughtVisible() {
        return speedsUp();
    }

    public boolean thought() {
        return thought;
    }

    public void setThought(boolean on) {
        thought = on;
    }

    /** For a place in his own Dark Dimension whether it is for that only, on until he turns it off; empty for any other. */
    public List<Switch> realmSwitches() {
        return limits.realm() && (scope() == Scope.REALM || scope() == Scope.AREA) ? realm.switches() : List.of();
    }

    public void turnRealmAnswer() {
        realm.turn();
    }

    /** Unlike the other choices it does not outlast a page: the next one starts with the lower price. */
    public void forgetRealmAnswer() {
        realm = new RealmAnswer();
    }

    // ---------------------------------------------------------------------------------------------- who is affected
    /** The default with no row: speeding up spares players, slowing down spares the caster himself. */
    public boolean byDefault(UUID who, boolean player, UUID caster) {
        return speedsUp() ? !player : !caster.equals(who);
    }

    /** A kind's default: speeding up spares the player kind; slowing down spares no kind (the caster is a being). */
    public boolean kindByDefault(ResourceLocation type) {
        return !speedsUp() || !PLAYER.equals(type);
    }

    /** As the server decides (TimeFlowSpec.affects): the being's own row, then its kind's, then the default. */
    public Verdict verdict(UUID who, ResourceLocation type, boolean player, UUID caster) {
        Boolean own = beings.get(who);
        if (own != null) {
            return new Verdict(own, Source.BEING);
        }
        return withoutBeing(type, who, player, caster);
    }

    private Verdict withoutBeing(ResourceLocation type, UUID who, boolean player, UUID caster) {
        Boolean kind = kinds.get(type);
        if (kind != null) {
            return new Verdict(kind, Source.KIND);
        }
        return new Verdict(byDefault(who, player, caster), Source.DEFAULT);
    }

    public Verdict kindVerdict(ResourceLocation type) {
        Boolean kind = kinds.get(type);
        return kind != null ? new Verdict(kind, Source.KIND) : new Verdict(kindByDefault(type), Source.DEFAULT);
    }

    /** One being affected or not; a choice equal to what its kind or the default already gives removes its row. */
    public Change setBeing(UUID who, boolean affected, ResourceLocation type, boolean player, UUID caster) {
        return put(beings, who, affected, withoutBeing(type, who, player, caster).affected());
    }

    public Change setKind(ResourceLocation type, boolean affected) {
        return put(kinds, type, affected, kindByDefault(type));
    }

    public boolean clearBeing(UUID who) {
        return beings.remove(who) != null;
    }

    public boolean clearKind(ResourceLocation type) {
        return kinds.remove(type) != null;
    }

    private static <K> Change put(Map<K, Boolean> table, K key, boolean affected, boolean without) {
        Boolean held = table.get(key);
        if (affected == without) {
            return held != null && table.remove(key) != null ? Change.CHANGED : Change.UNCHANGED;
        }
        if (held != null) {
            if (held == affected) {
                return Change.UNCHANGED;
            }
            table.put(key, affected);
            return Change.CHANGED;
        }
        table.put(key, affected);
        return Change.CHANGED;
    }

    public Map<UUID, Boolean> beings() {
        return Collections.unmodifiableMap(beings);
    }

    public Map<ResourceLocation, Boolean> kinds() {
        return Collections.unmodifiableMap(kinds);
    }

    // ---------------------------------------------------------------------------------------------- the request
    @Nullable
    public Problem problem() {
        if (!limits.available()) {
            return Problem.UNAVAILABLE;
        }
        if (!allowed(scope())) {
            return Problem.NO_SCOPE;
        }
        return multiplier() == 1F ? Problem.NO_CHANGE : null;
    }

    /**
     * The spec as the wire carries it: a radius only for an area; at 1x or below the thought is the default (the
     * server refuses it switched on there), above it on is the default and off is DISABLED.
     */
    public TimeFlowSpec spec() {
        TimeFlowSpec.Thought t = speedsUp() && !thought ? TimeFlowSpec.Thought.DISABLED : TimeFlowSpec.Thought.DEFAULT;
        Scope s = scope();
        var choices = new LinkedHashMap<>(kinds);
        choices.keySet().removeAll(OwState.excludedEntityKinds());
        return new TimeFlowSpec(s, s == Scope.AREA ? radius() : 0, multiplier(), t, beings, choices,
                !realmSwitches().isEmpty() && realm.lasts());
    }
}
