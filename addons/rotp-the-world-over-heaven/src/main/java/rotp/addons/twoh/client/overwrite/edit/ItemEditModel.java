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
 * grant. Every price comes from the shared price code ({@link Prices}); this class only adds the parts and says what
 * the request will carry. Pure, so the rules can be checked outside the game.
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

    /** What confirming sends: never a price. */
    public record Request(Mode mode, List<Effect> effects, int ticks, boolean permanent, boolean removeGrant,
            int extraDurability, boolean unbreakable, boolean neverConsumed) {}

    /** One line of the price's breakdown: a key and its arguments, as numbers the shared code used. */
    public record Line(String key, Object... args) {}

    private final OwItems.Held held;
    private final Rules rules;
    private final Prices prices;
    private Mode mode;
    private final List<Row> rows = new ArrayList<>();
    private int seconds;
    private boolean permanent;
    private int extra;
    private boolean unbreakable;
    private boolean never;
    private final int[] steps;

    public ItemEditModel(OwItems.Held held, Rules rules, Prices prices) {
        this.held = held;
        this.rules = rules;
        this.prices = prices;
        this.steps = timeSteps(rules.maxSeconds());
        Props p = held.props();
        Grant grant = p.aura() != null && heldAllowed() ? p.aura() : p.meal();
        mode = p.aura() != null && heldAllowed() ? Mode.HELD : p.meal() != null || !heldAllowed() ? Mode.EATEN
                : Mode.HELD;
        seconds = Math.min(rules.maxSeconds(), 60);
        if (grant != null) {
            for (Effect e : grant.effects()) {
                rows.add(new Row(e.effect(), e.level()));
            }
            permanent = grant.permanent();
            if (!permanent) {
                seconds = snap(grant.ticks() / 20);
            }
        }
        extra = p.extraDurability();
        unbreakable = p.unbreakable();
        never = p.neverConsumed();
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
        for (Row r : rows) {
            r.level = Math.min(r.level, cap(r.effect));
        }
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

    /** An effect's level cap: its own, never above the server's. */
    public int cap(ResourceLocation effect) {
        Rule r = rule(effect);
        return r == null ? 1 : Math.max(1, r.maxLevel());
    }

    // ---------------------------------------------------------------------------------------------- effects
    public List<Row> rows() {
        return rows;
    }

    public boolean canAdd() {
        return rows.size() < rules.maxPerItem();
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
            rows.get(at).level = Math.min(rows.get(at).level, cap(effect));
            return true;
        }
        if (!canAdd() || has(effect)) {
            return false;
        }
        rows.add(new Row(effect, 1));
        return true;
    }

    public void remove(int at) {
        if (at >= 0 && at < rows.size()) {
            rows.remove(at);
        }
    }

    public void step(int at, int by) {
        if (at >= 0 && at < rows.size()) {
            Row r = rows.get(at);
            r.level = Math.max(1, Math.min(cap(r.effect), r.level + by));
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

    /** The nearest step to a number of seconds. */
    public int snap(int wanted) {
        int best = steps[0];
        for (int s : steps) {
            if (Math.abs(s - wanted) < Math.abs(best - wanted)) {
                best = s;
            }
        }
        return best;
    }

    public int[] steps() {
        return steps;
    }

    public int seconds() {
        return seconds;
    }

    public void setStep(int index) {
        seconds = steps[Math.max(0, Math.min(steps.length - 1, index))];
    }

    public int stepIndex() {
        for (int i = 0; i < steps.length; i++) {
            if (steps[i] == seconds) {
                return i;
            }
        }
        return 0;
    }

    public boolean permanent() {
        return permanent;
    }

    public void setPermanent(boolean on) {
        permanent = on;
    }

    // ---------------------------------------------------------------------------------------------- durability
    public boolean damageable() {
        return held.props().damageable();
    }

    public int maxExtra() {
        return held.props().originalMax() * Math.max(1, rules.durabilityFactor());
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
    /** The effects as they stand differ from the stack's grant of this mode (so the grant is written anew). */
    public boolean effectsChanged() {
        Grant now = mode == Mode.HELD ? held.props().aura() : held.props().meal();
        if (now == null) {
            return !rows.isEmpty();
        }
        if (now.permanent() != permanent || !permanent && now.ticks() != seconds * 20
                || now.effects().size() != rows.size()) {
            return true;
        }
        for (int i = 0; i < rows.size(); i++) {
            Effect e = now.effects().get(i);
            if (!e.effect().equals(rows.get(i).effect) || e.level() != rows.get(i).level) {
                return true;
            }
        }
        return false;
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
        return prices.effects(weights, levels, asPermanent ? -1 : seconds * 20, count(), rules.maxSeconds(),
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
                permanent || eatenAsPermanent() ? -1 : seconds * 20, count(), rules.maxSeconds(), rules.permanentFactor());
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

    public long total() {
        return grantPrice() + durabilityPrice() + unbreakablePrice() + neverPrice();
    }

    /** Something would be written. */
    public boolean changed() {
        Props p = held.props();
        return effectsChanged() && !rows.isEmpty() || extra != p.extraDurability() && !unbreakable
                || unbreakable != p.unbreakable() || never != p.neverConsumed();
    }

    public boolean canConfirm(long souls) {
        return changed() && total() <= souls;
    }

    /** The stack has a grant of this mode that "remove" would take off. */
    public boolean hasGrant() {
        return (mode == Mode.HELD ? held.props().aura() : held.props().meal()) != null;
    }

    public Request request() {
        List<Effect> effects = new ArrayList<>();
        for (Row r : rows) {
            effects.add(new Effect(r.effect, r.level));
        }
        return new Request(mode, effectsChanged() ? effects : List.of(), permanent ? -1 : seconds * 20, permanent,
                false, unbreakable ? held.props().extraDurability() : extra, unbreakable, never);
    }

    /** Taking the grant of this mode off, for 1 soul. */
    public Request removal() {
        Props p = held.props();
        return new Request(mode, List.of(), 0, false, true, p.extraDurability(), p.unbreakable(), p.neverConsumed());
    }

    /** The lines of the price's breakdown, in the order the shared code adds them. */
    public List<Line> breakdown() {
        List<Line> out = new ArrayList<>();
        if (effectsChanged() && !rows.isEmpty()) {
            boolean asPermanent = permanent || eatenAsPermanent();
            double minutes = asPermanent ? rules.maxSeconds() / 60.0 * rules.permanentFactor()
                    : Math.max(0.25, seconds / 60.0);
            for (Row r : rows) {
                Rule rule = rule(r.effect);
                double weight = rule != null ? rule.weight() : 12;
                // the level once: the line writes it twice (level x level), the game font's superscript is tiny
                out.add(new Line("gui.rotp_twoh.item_edit.breakdown.effect", r.effect, r.level, trim(weight), r.level,
                        trim(minutes), trim(weight * r.level * r.level * minutes)));
            }
            if (rows.size() > 1) {
                out.add(new Line("gui.rotp_twoh.item_edit.breakdown.factor", rows.size(),
                        trim(1 + 0.25 * (rows.size() - 1))));
            }
            if (count() > 1) {
                out.add(new Line("gui.rotp_twoh.item_edit.breakdown.count", count(), count()));
            }
            if (asPermanent) {
                out.add(new Line("gui.rotp_twoh.item_edit.breakdown.permanent", trim(minutes)));
            }
        }
        if (durabilityPrice() > 0) {
            out.add(new Line("gui.rotp_twoh.item_edit.breakdown.durability", durabilityPrice()));
        }
        if (unbreakablePrice() > 0) {
            out.add(new Line("gui.rotp_twoh.item_edit.breakdown.unbreakable", unbreakablePrice()));
        }
        if (neverPrice() > 0) {
            out.add(new Line("gui.rotp_twoh.item_edit.breakdown.never", neverPrice()));
        }
        return out;
    }

    /** "10", "0.5", "1.25": no trailing zeros. */
    static String trim(double v) {
        if (v == Math.rint(v)) {
            return Long.toString((long) v);
        }
        String s = String.format(java.util.Locale.ROOT, "%.2f", v);
        return s.replaceAll("0+$", "");
    }

    public OwItems.Held held() {
        return held;
    }

    @Override
    public String toString() {
        return Objects.toString(mode) + rows.size();
    }
}
