package rotp.addons.twoh.client.overwrite.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.OwItems.Effect;
import rotp.addons.twoh.client.overwrite.OwItems.Grant;
import rotp.addons.twoh.client.overwrite.OwItems.Props;
import rotp.addons.twoh.client.overwrite.OwItems.Rule;
import rotp.addons.twoh.client.overwrite.OwItems.Rules;

import net.minecraft.resources.ResourceLocation;

/**
 * The effect editor's state (canon brief 9): the mode, up to the server's cap of effects with their levels, one time
 * for all of them or permanent, extra durability, unbreakable and never consumed, filled in from the stack's own
 * grant. What the player has not changed follows the stack ({@link #rebase}); what he has changed goes in one request,
 * for the server's one price. The prices of the single parts come from the shared price code ({@link Prices}). Pure, so
 * the rules can be checked outside the game.
 */
public final class ItemEditModel {
    public enum Mode { HELD, EATEN }

    /** The shared price code's two item formulas (OverwriteCost); a test passes its own. */
    public interface Prices {
        long effects(double[] weights, int[] levels, int ticks, int count, int maxSeconds, double permanentFactor);

        long durability(long unbreakablePrice, int extra, int originalMax, int factor);
    }

    /** One row: an effect and its level. */
    public static final class Row {
        ResourceLocation effect;
        int level;

        Row(ResourceLocation effect, int level) {
            this.effect = effect;
            this.level = level;
        }

        public ResourceLocation effect() {
            return effect;
        }

        public int level() {
            return level;
        }
    }

    /** What confirming sends. */
    public record Request(Mode mode, List<Effect> effects, int ticks, boolean permanent, boolean removeGrant,
            int extraDurability, boolean unbreakable, boolean neverConsumed) {}

    /** What the Saint's Corpse allows now, beside the server's own rules: a write past it would be held to it. */
    public record Limits(int effects, int level, double bonusPercent) {
        public static final Limits NONE = new Limits(Integer.MAX_VALUE, Integer.MAX_VALUE, Double.MAX_VALUE);
    }

    /** Everything the player can set, as it stood at one moment. */
    private record Choices(Mode mode, List<Effect> effects, int ticks, boolean permanent, int extra,
            boolean unbreakable, boolean never) {
        boolean sameGrant(Choices other) {
            return mode == other.mode && effects.equals(other.effects) && permanent == other.permanent
                    && (permanent || ticks == other.ticks);
        }
    }

    private OwItems.Held held;
    private final Rules rules;
    private final Prices prices;
    private Limits limits = Limits.NONE;
    private Mode mode;
    private final List<Row> rows = new ArrayList<>();
    /** The time of effects that are not permanent: a grant's own to the tick, one of {@link #steps} once chosen. */
    private int ticks;
    private boolean permanent;
    private int extra;
    private boolean unbreakable;
    private boolean never;
    private final int[] steps;
    @Nullable
    private Choices pressed;
    @Nullable
    private Choices written;

    public ItemEditModel(OwItems.Held held, Rules rules, Prices prices) {
        this.rules = rules;
        this.prices = prices;
        this.steps = timeSteps(rules.maxSeconds());
        open(held);
    }

    private void open(OwItems.Held stack) {
        held = stack;
        pressed = null;
        written = null;
        Props p = held.props();
        mode = p.aura() != null && heldAllowed() ? Mode.HELD : p.meal() != null || !heldAllowed() ? Mode.EATEN
                : Mode.HELD;
        ticks = Math.min(rules.maxSeconds(), 60) * 20;
        permanent = false;
        takeGrant();
        extra = p.extraDurability();
        unbreakable = p.unbreakable();
        never = p.neverConsumed();
    }

    /** The rows and the time of the stack's own grant of this mode; no rows without one. */
    private void takeGrant() {
        rows.clear();
        Grant grant = grant();
        if (grant == null) {
            return;
        }
        for (Effect e : grant.effects()) {
            rows.add(new Row(e.effect(), e.level()));
        }
        permanent = grant.permanent();
        if (!permanent) {
            ticks = grant.ticks();
        }
    }

    @Nullable
    private Grant grant() {
        return mode == Mode.HELD ? held.props().aura() : held.props().meal();
    }

    /**
     * The stack as the server shows it now: what the player has not changed, or what his last press has written, follows
     * it; what he has changed since stays his. Another item starts over.
     */
    public void rebase(OwItems.Held now) {
        if (!now.item().equals(held.item())) {
            open(now);
            return;
        }
        Choices mine = choices();
        Props old = held.props();
        boolean effects = written != null ? !written.sameGrant(mine) : effectsChanged();
        boolean durability = extra != (written != null ? written.extra() : old.extraDurability());
        boolean solid = unbreakable != (written != null ? written.unbreakable() : old.unbreakable());
        boolean kept = never != (written != null ? written.never() : old.neverConsumed());
        held = now;
        written = null;
        if (mode == Mode.HELD && !heldAllowed()) {
            setMode(Mode.EATEN);
        }
        Props p = held.props();
        if (!effects) {
            takeGrant();
        }
        if (!durability) {
            extra = p.extraDurability();
        }
        if (!solid) {
            unbreakable = p.unbreakable();
        }
        if (!kept || never && !neverOffered()) {
            never = p.neverConsumed();
        }
    }

    private Choices choices() {
        return new Choices(mode, effects(), ticks, permanent, extra, unbreakable, never);
    }

    /** The limits now; a choice past them comes down to them, the stack's own stays as it is. */
    public void limit(Limits now) {
        limits = now;
        touched();
        if (extra != held.props().extraDurability()) {
            extra = Math.min(extra, maxExtra());
        }
    }

    private void fit() {
        for (Row r : rows) {
            r.level = Math.min(r.level, cap(r.effect));
        }
    }

    /** Effects that differ from the stack's own are written anew, within the caps of now. */
    private void touched() {
        if (effectsChanged()) {
            fit();
        }
    }

    // ---------------------------------------------------------------------------------------------- the mode
    /** "While held" asks for a single item (the aura component carries its own identity). */
    public boolean heldAllowed() {
        return held.count() == 1;
    }

    public Mode mode() {
        return mode;
    }

    /** Switching mode keeps the effects the new mode allows, at their levels within its caps. */
    public void setMode(Mode next) {
        if (next == mode || next == Mode.HELD && !heldAllowed()) {
            return;
        }
        mode = next;
        rows.removeIf(r -> rule(r.effect) == null);
        fit();
    }

    /** The effects the server allows for the mode now (an instantaneous one never for "while held"). */
    public List<Rule> allowed() {
        return mode == Mode.HELD ? rules.aura() : rules.meal();
    }

    @Nullable
    private Rule rule(ResourceLocation effect) {
        for (Rule r : allowed()) {
            if (r.effect().equals(effect)) {
                return r;
            }
        }
        return null;
    }

    /** An effect's level cap: its own, never above the server's or what the Saint's Corpse allows. */
    public int cap(ResourceLocation effect) {
        Rule r = rule(effect);
        return r == null ? 1 : cap(r);
    }

    public int cap(Rule rule) {
        return Math.max(1, Math.min(rule.maxLevel(), limits.level()));
    }

    /** The server would take a higher level; the Saint's Corpse holds it here. */
    public boolean levelHeldBack(ResourceLocation effect) {
        Rule r = rule(effect);
        return r != null && cap(r) < r.maxLevel();
    }

    /** How many effects one item takes now. */
    public int maxEffects() {
        return Math.min(rules.maxPerItem(), limits.effects());
    }

    /** The server would take another effect; the Saint's Corpse holds it here. */
    public boolean effectsHeldBack() {
        return !canAdd() && rows.size() < rules.maxPerItem();
    }

    // ---------------------------------------------------------------------------------------------- effects
    public List<Row> rows() {
        return rows;
    }

    public boolean canAdd() {
        return rows.size() < maxEffects();
    }

    public boolean has(ResourceLocation effect) {
        return rows.stream().anyMatch(r -> r.effect.equals(effect));
    }

    /** Adds an allowed effect at level 1, or puts it in row {@code at} instead of what was there. */
    public boolean choose(int at, ResourceLocation effect) {
        if (rule(effect) == null) {
            return false;
        }
        if (at >= 0 && at < rows.size()) {
            if (has(effect) && !rows.get(at).effect.equals(effect)) {
                return false;
            }
            rows.get(at).effect = effect;
            touched();
            return true;
        }
        if (!canAdd() || has(effect)) {
            return false;
        }
        rows.add(new Row(effect, 1));
        touched();
        return true;
    }

    public void remove(int at) {
        if (at >= 0 && at < rows.size()) {
            rows.remove(at);
            touched();
        }
    }

    public void step(int at, int by) {
        if (at >= 0 && at < rows.size()) {
            Row r = rows.get(at);
            r.level = Math.max(1, r.level + by);
            touched();
        }
    }

    // ---------------------------------------------------------------------------------------------- time
    /** One second to the server's maximum: every second under a minute, then whole minutes, then the maximum. */
    public static int[] timeSteps(int maxSeconds) {
        List<Integer> out = new ArrayList<>();
        int max = Math.max(1, maxSeconds);
        for (int s = 1; s < 60 && s <= max; s++) {
            out.add(s);
        }
        for (int m = 1; m * 60 <= max; m++) {
            out.add(m * 60);
        }
        if (out.get(out.size() - 1) != max) {
            out.add(max);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    public int[] steps() {
        return steps;
    }

    public int seconds() {
        return ticks / 20;
    }

    public void setStep(int index) {
        ticks = steps[Math.max(0, Math.min(steps.length - 1, index))] * 20;
        touched();
    }

    /** The step nearest to the time; a grant's own can lie between two. */
    public int stepIndex() {
        int best = 0;
        for (int i = 1; i < steps.length; i++) {
            if (Math.abs(steps[i] * 20L - ticks) < Math.abs(steps[best] * 20L - ticks)) {
                best = i;
            }
        }
        return best;
    }

    public boolean permanent() {
        return permanent;
    }

    public void setPermanent(boolean on) {
        permanent = on;
        touched();
    }

    // ---------------------------------------------------------------------------------------------- durability
    public boolean damageable() {
        return held.props().damageable();
    }

    public int maxExtra() {
        long original = held.props().originalMax();
        double percent = Math.min(100.0 * Math.max(1, rules.durabilityFactor()), limits.bonusPercent());
        return (int) Math.min(Integer.MAX_VALUE - original, original * percent / 100);
    }

    /** The server would take more durability; the Saint's Corpse holds it here. */
    public boolean extraHeldBack() {
        return limits.bonusPercent() < 100.0 * Math.max(1, rules.durabilityFactor());
    }

    public int extra() {
        return extra;
    }

    /** Extra durability in steps of a tenth of the original maximum (0 removes it). */
    public void setExtra(int value) {
        extra = Math.max(0, Math.min(maxExtra(), value));
    }

    public int extraStep() {
        return Math.max(1, held.props().originalMax() / 10);
    }

    public boolean unbreakable() {
        return unbreakable;
    }

    public void setUnbreakable(boolean on) {
        unbreakable = on;
    }

    /** "Never consumed" is offered for a single item the server says qualifies for one of the four uses. */
    public boolean neverOffered() {
        return heldAllowed() && !held.props().neverUses().isEmpty();
    }

    public boolean never() {
        return never;
    }

    public void setNever(boolean on) {
        never = on && neverOffered();
    }

    // ---------------------------------------------------------------------------------------------- prices
    /** The effects as they stand differ from the stack's grant of this mode: it is written anew, or taken off. */
    public boolean effectsChanged() {
        Grant now = grant();
        if (now == null || rows.isEmpty()) {
            return now != null || !rows.isEmpty();
        }
        return now.permanent() != permanent || !permanent && now.ticks() != ticks || !now.effects().equals(effects());
    }

    private List<Effect> effects() {
        List<Effect> out = new ArrayList<>(rows.size());
        for (Row r : rows) {
            out.add(new Effect(r.effect, r.level));
        }
        return out;
    }

    /** Eaten effects on a never-consumed stack are priced as permanent (backend 12.7a). */
    private boolean eatenAsPermanent() {
        return mode == Mode.EATEN && (never || held.props().neverConsumed());
    }

    private int count() {
        return mode == Mode.EATEN ? held.count() : 1;
    }

    private long effectsPrice(boolean asPermanent) {
        double[] weights = new double[rows.size()];
        int[] levels = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            Rule r = rule(rows.get(i).effect);
            weights[i] = r != null ? r.weight() : 12;
            levels[i] = rows.get(i).level;
        }
        return prices.effects(weights, levels, asPermanent ? -1 : ticks, count(), rules.maxSeconds(),
                rules.permanentFactor());
    }

    /** The grant's part: written anew when it changed; nothing when it did not. */
    public long grantPrice() {
        if (!effectsChanged() || rows.isEmpty()) {
            return 0;
        }
        return effectsPrice(permanent || eatenAsPermanent());
    }

    /** How much more the same effects cost when permanent; 0 when they already are. */
    public long permanentSurcharge() {
        if (rows.isEmpty() || permanent || eatenAsPermanent()) {
            return 0;
        }
        return Math.max(0, effectsPrice(true) - effectsPrice(false));
    }

    /** One row's share of the grant's price, before the multi-effect factor. */
    public long share(int at) {
        Row r = rows.get(at);
        Rule rule = rule(r.effect);
        return prices.effects(new double[] {rule != null ? rule.weight() : 12}, new int[] {r.level},
                permanent || eatenAsPermanent() ? -1 : ticks, count(), rules.maxSeconds(), rules.permanentFactor());
    }

    public long durabilityPrice() {
        Props p = held.props();
        if (!damageable() || unbreakable || extra == p.extraDurability() || p.unbreakablePrice() < 0) {
            return 0;
        }
        return prices.durability(p.unbreakablePrice(), extra, p.originalMax(), rules.durabilityFactor());
    }

    public long unbreakablePrice() {
        Props p = held.props();
        return unbreakable && !p.unbreakable() ? Math.max(0, p.unbreakablePrice()) : 0;
    }

    /**
     * Never consumed, newly ticked: the server's base, and when the stack's own eaten grant stays as it is, that grant
     * again as permanent less what was paid for it (either order of writing gives the same total).
     */
    public long neverPrice() {
        Props p = held.props();
        if (!never || p.neverConsumed() || p.neverConsumedBase() < 0) {
            return 0;
        }
        long price = p.neverConsumedBase();
        if (mode == Mode.EATEN && p.meal() != null && !effectsChanged()) {
            price += Math.max(0, effectsPrice(true) - p.mealPaid());
        }
        return price;
    }

    /** The parts by the shared price code: the total only on a server that quotes nothing. */
    public long total() {
        return grantPrice() + durabilityPrice() + unbreakablePrice() + neverPrice();
    }

    /** Something would be written. */
    public boolean changed() {
        Props p = held.props();
        return effectsChanged() || extra != p.extraDurability() && !unbreakable || unbreakable != p.unbreakable()
                || never != p.neverConsumed();
    }

    /** The stack has a grant of this mode that "remove" would take off. */
    public boolean hasGrant() {
        return grant() != null;
    }

    /** Every change at once; the rest as the stack has it. No rows left takes the stack's own grant off. */
    public Request request() {
        return request(effectsChanged());
    }

    /** All that the stack is to have, also the grant that it has already. */
    public Request whole() {
        return request(effectsChanged() || !rows.isEmpty());
    }

    private Request request(boolean effects) {
        return new Request(mode, effects ? effects() : List.of(), permanent ? -1 : ticks, permanent,
                effects && rows.isEmpty(), unbreakable ? held.props().extraDurability() : extra, unbreakable, never);
    }

    /** Only the grant of this mode comes off, for free; what else is changed stays unwritten. */
    public Request removal() {
        Props p = held.props();
        return new Request(mode, List.of(), 0, false, true, p.extraDurability(), p.unbreakable(), p.neverConsumed());
    }

    /** Remembers what a press asks for, so that its answer settles just that ({@link #written}). */
    public void press(Request sent) {
        pressed = new Choices(mode, effects(), ticks, permanent, unbreakable && sent.unbreakable() ? extra
                : sent.extraDurability(), sent.unbreakable(), sent.neverConsumed());
    }

    /** The server wrote the press: at the next look at the stack ({@link #rebase}) its choices are the stack's. */
    public void written() {
        written = pressed;
        pressed = null;
    }

    public OwItems.Held held() {
        return held;
    }

    @Override
    public String toString() {
        return Objects.toString(mode) + rows.size();
    }
}
