package rotp.addons.twoh.client.overwrite;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel.EffectView;
import rotp.addons.twoh.client.overwrite.OwModel.Pending;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * What the server has told this client about items (canon brief 8 and 9): the two held stacks with their
 * properties, the effect editor's rules, what this player can create now with the counts that raise its price, and
 * the scarcity of every registry entry. Only the payload adapter fills it; the page, the picker and the editor read
 * it. Nothing here is decided on the client.
 */
public final class OwItems {
    /** One granted effect. */
    public record Effect(ResourceLocation effect, int level) {}

    /** A grant: its effects and its time in ticks (-1 permanent); for the aura also the ticks it has left. */
    public record Grant(List<Effect> effects, int ticks, int remainingTicks) {
        public boolean permanent() {
            return ticks < 0;
        }
    }

    /**
     * A stack's properties as the editor needs them: the grants, what the meal grant cost, the durability numbers,
     * the unbreakable quote, never consumed (whether it is, the uses it would cover, its base price and cooldown).
     */
    public record Props(@Nullable Grant aura, @Nullable Grant meal, long mealPaid, int originalMax, int extraDurability,
            boolean unbreakable, long unbreakablePrice, boolean neverConsumed, List<String> neverUses,
            long neverConsumedBase, int neverCooldownSeconds) {
        public static final Props NONE = new Props(null, null, 0, 0, 0, false, -1, false, List.of(), -1, 0);

        public boolean damageable() {
            return originalMax > 0;
        }
    }

    /** A held stack. */
    public record Held(Component name, ResourceLocation item, int count, int damage, int maxDamage, String rarity,
            List<EffectView> enchantments, double scarcity, @Nullable Pending pending, Props props) {}

    /** One effect the editor may offer for a mode. */
    public record Rule(ResourceLocation effect, int maxLevel, double weight) {}

    /** The editor's limits and the allowed effects per mode (backend 12.7's config at its defaults when unsent). */
    public record Rules(List<Rule> aura, List<Rule> meal, int maxSeconds, int maxPerItem, double permanentFactor,
            int durabilityFactor) {
        public static final Rules EMPTY = new Rules(List.of(), List.of(), 600, 3, 4, 10);
    }

    /**
     * An entry the server refused at arming: its target row, the reason, when (client game time), and what the Saint's
     * Corpse asks when that is the reason.
     */
    public record Refusal(OwCodes.TargetKind target, int row, OwCodes.StateCode code, long at,
            @Nullable CorpseCaps.Need need) {
        public Refusal(OwCodes.TargetKind target, int row, OwCodes.StateCode code, long at) {
            this(target, row, code, at, null);
        }

        public Component reason() {
            return CorpseCaps.reason(code, need);
        }
    }

    @Nullable
    private static Refusal refusal;
    @Nullable
    private static Held main;
    @Nullable
    private static Held off;
    private static Rules rules = Rules.EMPTY;
    private static final Map<Integer, Integer> CREATABLE = new HashMap<>();
    private static boolean creatableKnown;
    private static int windowMinutes = 20;
    private static double[] blocks = new double[0];
    private static double[] items = new double[0];
    private static double[] entities = new double[0];

    private OwItems() {}

    public static void acceptHeld(@Nullable Held mainHand, @Nullable Held offHand) {
        main = mainHand;
        off = offHand;
    }

    @Nullable
    public static Held held(boolean offHand) {
        return offHand ? off : main;
    }

    /** The refusals of the last arming; the newest one is kept. */
    public static void acceptRefusal(Refusal refused) {
        refusal = refused;
    }

    /** The server's last refusal for this target row since {@code since}, or null. */
    @Nullable
    public static Refusal refusal(OwCodes.TargetKind target, int row, long since) {
        Refusal r = refusal;
        return r != null && r.target() == target && r.row() == row && r.at() >= since ? r : null;
    }

    public static void acceptRules(Rules newRules) {
        rules = newRules;
    }

    public static Rules rules() {
        return rules;
    }

    public static void acceptCreatable(Map<Integer, Integer> createdInWindow, int minutes) {
        CREATABLE.clear();
        CREATABLE.putAll(createdInWindow);
        windowMinutes = minutes;
        creatableKnown = true;
    }

    /** Whether the server lets this player create the item now. */
    public static boolean creatable(int itemRawId) {
        return CREATABLE.containsKey(itemRawId);
    }

    /** How many of it he created in the window, which raises the next price; 0 when none. */
    public static int createdInWindow(int itemRawId) {
        return CREATABLE.getOrDefault(itemRawId, 0);
    }

    public static Iterable<Integer> creatableItems() {
        return CREATABLE.keySet();
    }

    public static boolean creatableKnown() {
        return creatableKnown;
    }

    public static int windowMinutes() {
        return windowMinutes;
    }

    public static void acceptScarcity(double[] blockValues, double[] itemValues, double[] entityValues) {
        blocks = blockValues;
        items = itemValues;
        entities = entityValues;
    }

    /** A registry entry's scarcity, or -1 when the server has not said. */
    public static double scarcity(OwCodes.FormKind kind, int rawId) {
        double[] values = switch (kind) {
            case BLOCK -> blocks;
            case ITEM -> items;
            case ENTITY -> entities;
        };
        return rawId >= 0 && rawId < values.length ? values[rawId] : -1;
    }

    /** The five tiers of brief 5.4: under 2, 2 to 10, 10 to 50, 50 to 250, 250 and above. */
    public static int tier(double scarcity) {
        return scarcity < 2 ? 0 : scarcity < 10 ? 1 : scarcity < 50 ? 2 : scarcity < 250 ? 3 : 4;
    }

    public static void reset() {
        refusal = null;
        main = null;
        off = null;
        rules = Rules.EMPTY;
        CREATABLE.clear();
        creatableKnown = false;
        windowMinutes = 20;
        blocks = new double[0];
        items = new double[0];
        entities = new double[0];
    }
}
