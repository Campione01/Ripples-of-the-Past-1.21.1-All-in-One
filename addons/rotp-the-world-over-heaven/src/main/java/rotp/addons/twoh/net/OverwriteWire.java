package rotp.addons.twoh.net;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Facts;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.worldrules.WorldRuleViews.PricingSettings;
import rotp.addons.twoh.worldrules.WorldRuleViews.WorldEffect;
import rotp.addons.twoh.worldrules.WorldRuleViews.ZoneRestore;
import rotp.core.api.overwrite.WriteRequest;

/** Shared values for the overwrite page, controls and effects. */
public final class OverwriteWire {
    public static final int MAX_MARKS = 256;
    public static final int MAX_BATCH_MARKS = 32;
    public static final int MAX_DEAD_ROWS = 4 * 256;
    public static final int MAX_ASSIGNMENTS = MAX_MARKS + MAX_DEAD_ROWS + 6;
    public static final int PRESET_SLOTS = 8;
    public static final int MAX_WORLD_RULES = 512;

    private OverwriteWire() {}

    public record SessionNonce(long high, long low) {
        public static SessionNonce from(UUID nonce) {
            return new SessionNonce(nonce.getMostSignificantBits(), nonce.getLeastSignificantBits());
        }

        public UUID value() {
            return new UUID(high, low);
        }
    }

    public enum HoldDomain { OPERATION, RULE }

    public record HoldKey(HoldDomain domain, ResourceLocation id) {
        public HoldKey {
            Objects.requireNonNull(domain);
            Objects.requireNonNull(id);
        }
    }

    /** {@code CELL}: one cell, or all cells, of a chest, a body or a bag; its row is one state of it and is never used again. */
    public enum TargetKind { NONE, MARK, DEAD, CROSSHAIR, CROSSHAIR_FRONT, SELF, HELD_MAIN, HELD_OFF, WORLD, STAND, CELL }
    public enum TargetMode { SELF, CROSSHAIR, CROSSHAIR_FRONT, HELD_MAIN, HELD_OFF, WORLD, LATEST_DEAD }
    public enum FormKind { BLOCK, ITEM, ENTITY }
    public enum CrosshairKind { BLOCK, FLUID, ENTITY }
    public enum DeadCategory { GENERAL, FOLLOWER, PLAYER }
    public enum RegistrationState { ALIVE, FALLEN, ERASED }
    public enum ChargePhase { START, UPDATE, END }
    public enum FxKind { CHARGE_START, CHARGE_END, SUCCESS, INTERRUPTED, COUNTERED, STOP_INTRUDED, CONTACT_NEGATED, RECORDS_ZEROED }
    public enum RuleScope { REALM, RADIUS, DIMENSION, UNIVERSE }
    public enum RuleForm { INSCRIBED, MAINTAINED }
    public enum InputKind { NONE, CHOICE, BOOLEAN, INTEGER }
    public enum ResultCode {
        SUCCESS, CANCELLED, INTERRUPTED, NO_SOULS, TARGET_LOST, OUT_OF_REACH, REFUSED_PROTECTED, COUNTERED,
        REFUSED, OFFLINE, ALREADY_EXISTS, SPECIAL, NOT_OWNED, TOO_RARE, FORM_FORBIDDEN,
        CORPSE_PART_REQUIRED, CORPSE_SPINE_AND_THREE_REQUIRED, CORPSE_ALL_NINE_REQUIRED,
        POSITION_UNSAFE, POSITION_RETURN_LOCKED, POSITION_HISTORY_UNAVAILABLE, POSITION_RETURN_POINT_UNAVAILABLE,
        NOT_EDIBLE,
        // written, held to the limit the Saint's Corpse allows (ADDENDUM-53); its number is the value written
        CLAMPED, ASCENSION_REQUIRED, AREA_EMPTY, FORM_DECIDES,
        // refusals the client words by the state code of the same name
        WRONG_TARGET, DISABLED, PVP_OFF, PROTECTED, IMMUNE, NO_PERMISSION, LIMIT_REACHED, TRACE, PART_OF_WHOLE, BEING_INSIDE,
        NO_ROOM,
        // nothing written: the price is no longer the one shown; its number is the price now
        PRICE_CHANGED,
        // nothing written yet and nothing paid: the undo is noted and is done as soon as its thing can be reached
        WAITS,
        // written as far as the target's own body let it, whatever the writer's limit; its number is the health it has now
        CLAMPED_BY_TARGET,
        // nothing written: the page was renewed while he pressed, and nothing else is against it
        TRY_AGAIN,
        // nothing paid: the undo is noted and is done as soon as its place is free
        OCCUPIED,
        // nothing paid: the undo is under way and goes on with the next ticks
        RUNNING;

        /** A refusal under its own name, which the client has the words for. */
        public static ResultCode refused(Code code) {
            for (ResultCode result : values()) {
                if (result.name().equals(code.name())) {
                    return result;
                }
            }
            return REFUSED;
        }
    }

    public record TargetRef(TargetKind kind, int row) {
        public static final TargetRef NONE = new TargetRef(TargetKind.NONE, -1);

        public TargetRef {
            Objects.requireNonNull(kind);
            boolean indexed = kind == TargetKind.MARK || kind == TargetKind.DEAD || kind == TargetKind.STAND
                    || kind == TargetKind.CELL;
            boolean invalid = kind == TargetKind.WORLD ? row < -1
                    : indexed ? row < 0 : row != -1;
            if (invalid) {
                throw new IllegalArgumentException("Invalid row index for " + kind);
            }
        }
    }

    public record FormResult(FormKind kind, int registryIndex, int count) {
        public FormResult {
            Objects.requireNonNull(kind);
            if (registryIndex < 0 || count < 1 || kind != FormKind.ITEM && count != 1) {
                throw new IllegalArgumentException("Invalid form result index or count");
            }
        }
    }

    /** What a change of form ends in, and what he asks of it beside that. */
    public record ResultRef(FormKind kind, int registryIndex, int count, FormAnswers answers) {
        public ResultRef(FormKind kind, int registryIndex) {
            this(kind, registryIndex, 1);
        }

        public ResultRef(FormKind kind, int registryIndex, int count) {
            this(kind, registryIndex, count, FormAnswers.NONE);
        }

        public ResultRef {
            Objects.requireNonNull(kind);
            Objects.requireNonNull(answers);
            if (registryIndex < 0 || count < 1 || kind != FormKind.ITEM && count != 1) {
                throw new IllegalArgumentException("Invalid form result index or count");
            }
        }

        public FormResult formResult() {
            return new FormResult(kind, registryIndex, count);
        }
    }

    public record Operation(int operationIndex, TargetMode targetMode, double magnitude, int shapeIndex,
            int optionIndex, boolean permanent, @Nullable ResultRef result, int recordIndex,
            @Nullable rotp.addons.twoh.overwrite.position.PositionInput positionInput, int secondMarkRow,
            Map<String, WriteRequest.Input> inputs, @Nullable UUID quoteId) {
        public Operation(int operationIndex, TargetMode targetMode, double magnitude, int shapeIndex,
                int optionIndex, boolean permanent, @Nullable ResultRef result, int recordIndex,
                @Nullable rotp.addons.twoh.overwrite.position.PositionInput positionInput, int secondMarkRow,
                Map<String, WriteRequest.Input> inputs) {
            this(operationIndex, targetMode, magnitude, shapeIndex, optionIndex, permanent, result, recordIndex,
                    positionInput, secondMarkRow, inputs, null);
        }

        public Operation(int operationIndex, TargetMode targetMode, double magnitude, int shapeIndex,
                int optionIndex, boolean permanent, @Nullable ResultRef result, int recordIndex,
                @Nullable rotp.addons.twoh.overwrite.position.PositionInput positionInput, int secondMarkRow) {
            this(operationIndex, targetMode, magnitude, shapeIndex, optionIndex, permanent, result, recordIndex,
                    positionInput, secondMarkRow, Map.of());
        }

        public Operation(int operationIndex, TargetMode targetMode, double magnitude, int shapeIndex,
                int optionIndex, boolean permanent, @Nullable ResultRef result, int recordIndex) {
            this(operationIndex, targetMode, magnitude, shapeIndex, optionIndex, permanent, result, recordIndex, null, -1);
        }

        public Operation {
            inputs = OverwriteInputCodecs.checkedInputs(inputs);
            if (secondMarkRow < -1) {
                throw new IllegalArgumentException("Invalid second mark row");
            }
            Objects.requireNonNull(targetMode);
            if (operationIndex < -1 || shapeIndex < -1 || optionIndex < -1 || recordIndex < -1
                    || !Double.isFinite(magnitude)) {
                throw new IllegalArgumentException("Invalid overwrite operation indices or magnitude");
            }
        }

        public Operation withQuoteId(@Nullable UUID id) {
            return new Operation(operationIndex, targetMode, magnitude, shapeIndex, optionIndex, permanent, result,
                    recordIndex, positionInput, secondMarkRow, inputs, id);
        }
    }

    /**
     * @param insideOwnRealm what he writes on this living target ends with his own Dark Dimension, at a part of the price,
     *                       unless he orders it to last; false for everything that is not alive
     */
    public record TargetFacts(Facts availability, boolean player, boolean humanoid, boolean monster,
            double kindMassFactor, boolean insideOwnRealm) {
        public TargetFacts(Facts availability) {
            this(availability, false, false, false, 1.0, false);
        }

        TargetFacts refusing(Code why) {
            return new TargetFacts(availability.refusing(why), player, humanoid, monster, kindMassFactor, insideOwnRealm);
        }
    }

    public record Effect(ResourceLocation id, int amplifier) {}

    /** @param name empty for one who cannot be found any more */
    public record Somebody(UUID id, Component name) {}

    /**
     * Whose a being is and whom it is after now.
     *
     * @param master null when it is nobody's
     * @param foe null when it is after nobody
     * @param canFight whether the server offers a hostility line even with no current foe
     */
    public record Relations(@Nullable Somebody master, @Nullable Somebody foe, boolean canFight) {}

    /**
     * @param relations  null for a player and for what is no living being any more
     * @param absorption health points it has on top of its own, which the game tells a client only of players
     */
    public record LivingSnapshot(Component name, ResourceLocation type, double health, double maxHealth, double armor,
            double attack, double speed, List<Effect> effects, @Nullable String standName, @Nullable String ownerName,
            List<StateRow> states, long soulValue, @Nullable ResourceLocation standTypeId,
            List<ResourceLocation> sealableAbilities, @Nullable Relations relations, double absorption) {
        public LivingSnapshot(Component name, ResourceLocation type, double health, double maxHealth, double armor,
                double attack, double speed, List<Effect> effects, @Nullable String standName,
                @Nullable String ownerName, List<StateRow> states, long soulValue, @Nullable ResourceLocation standTypeId) {
            this(name, type, health, maxHealth, armor, attack, speed, effects, standName, ownerName, states, soulValue,
                    standTypeId, List.of(), null, 0);
        }
        public LivingSnapshot {
            effects = List.copyOf(effects);
            states = List.copyOf(states);
            sealableAbilities = List.copyOf(sealableAbilities);
        }

        public LivingSnapshot(Component name, ResourceLocation type, double health, double maxHealth, double armor,
                double attack, double speed, List<Effect> effects, @Nullable String standName,
                @Nullable String ownerName, List<StateRow> states, long soulValue) {
            this(name, type, health, maxHealth, armor, attack, speed, effects, standName, ownerName, states, soulValue, null);
        }
    }

    /**
     * @param expiresGameTime an absolute server game time, or zero for a state with no fixed deadline
     * @param thing           what it was written on, where that is not the target but something in one of its cells; null for
     *                        the target itself
     * @param former          what the target was before a write that made another thing of it; null for every other write, and
     *                        for a thing made out of nothing
     */
    public record StateRow(int index, ResourceLocation operation, Operation parameters, String authorName,
            long restorePrice, boolean realmBound, long expiresGameTime, @Nullable Component thing, @Nullable Component former) {
        public StateRow(int index, ResourceLocation operation, Operation parameters, String authorName,
                long restorePrice, boolean realmBound, long expiresGameTime, @Nullable Component thing) {
            this(index, operation, parameters, authorName, restorePrice, realmBound, expiresGameTime, thing, null);
        }

        public StateRow(int index, ResourceLocation operation, Operation parameters, String authorName,
                long restorePrice, boolean realmBound, long expiresGameTime) {
            this(index, operation, parameters, authorName, restorePrice, realmBound, expiresGameTime, null);
        }

        public StateRow(int index, ResourceLocation operation, Operation parameters, String authorName,
                long restorePrice, boolean realmBound) {
            this(index, operation, parameters, authorName, restorePrice, realmBound, 0);
        }
    }

    /** @param held the mark has run out and the page still stands at him: he is in none of its lists, all the rest goes on */
    public record MarkRow(int row, int entityId, double distance, Vec3 direction, TargetFacts facts,
            LivingSnapshot snapshot, @Nullable Operation pending, boolean favorite,
            Optional<ResourceLocation> traceDimension, int traceSeconds, long summonPrice,
            boolean erased, Code restoreStatus, boolean held) {
        public MarkRow {
            Objects.requireNonNull(traceDimension, "trace dimension");
            Objects.requireNonNull(restoreStatus, "restore status");
            if (traceSeconds < 0 || summonPrice < -1) throw new IllegalArgumentException("Invalid trace row");
            if (erased && (entityId >= 0 || traceDimension.isPresent())) {
                throw new IllegalArgumentException("An erased mark has no body or trace");
            }
        }

        public MarkRow(int row, int entityId, double distance, Vec3 direction, TargetFacts facts,
                LivingSnapshot snapshot, @Nullable Operation pending, boolean favorite,
                Optional<ResourceLocation> traceDimension, int traceSeconds, long summonPrice,
                boolean erased, Code restoreStatus) {
            this(row, entityId, distance, direction, facts, snapshot, pending, favorite, traceDimension, traceSeconds,
                    summonPrice, erased, restoreStatus, false);
        }

        public MarkRow(int row, int entityId, double distance, Vec3 direction, TargetFacts facts,
                LivingSnapshot snapshot, @Nullable Operation pending, boolean favorite,
                Optional<ResourceLocation> traceDimension, int traceSeconds, long summonPrice) {
            this(row, entityId, distance, direction, facts, snapshot, pending, favorite, traceDimension, traceSeconds,
                    summonPrice, false, Code.WRONG_TARGET);
        }

        public MarkRow(int row, int entityId, double distance, Vec3 direction, TargetFacts facts,
                LivingSnapshot snapshot, @Nullable Operation pending, boolean favorite) {
            this(row, entityId, distance, direction, facts, snapshot, pending, favorite, Optional.empty(), 0, -1);
        }

        public MarkRow(int row, int entityId, double distance, Vec3 direction, TargetFacts facts,
                LivingSnapshot snapshot, @Nullable Operation pending) {
            this(row, entityId, distance, direction, facts, snapshot, pending, false);
        }

        public String kind() {
            return erased ? "ERASED" : traceDimension.isPresent() ? "TRACE" : "LIVING";
        }

        /** This living row as {@link #held}. {@code reach}: OK, or what keeps every write off him now. */
        public MarkRow stillHeld(Code reach) {
            return new MarkRow(row, entityId, distance, direction, reach == Code.OK ? facts : facts.refusing(reach), snapshot,
                    pending, favorite, traceDimension, traceSeconds, summonPrice, erased, restoreStatus, true);
        }
    }

    /**
     * @param markExpiresAt the game time at which his mark on it runs out; -1 without a mark
     * @param held          the mark has run out and the page still stands at this Stand: it can be written on as before
     */
    public record StandRow(int row, int standEntityId, ResourceLocation standId, Component standName, Component userName,
            int resolveLevel, int maxResolveLevel, boolean summoned, @Nullable Operation assignment,
            List<StateRow> states, long markExpiresAt, boolean held) {
        public StandRow(int row, int standEntityId, ResourceLocation standId, Component standName, Component userName,
                int resolveLevel, int maxResolveLevel, boolean summoned, @Nullable Operation assignment, List<StateRow> states,
                long markExpiresAt) {
            this(row, standEntityId, standId, standName, userName, resolveLevel, maxResolveLevel, summoned, assignment, states,
                    markExpiresAt, false);
        }

        public StandRow(int row, int standEntityId, ResourceLocation standId, Component standName, Component userName,
                int resolveLevel, int maxResolveLevel, boolean summoned, @Nullable Operation assignment, List<StateRow> states) {
            this(row, standEntityId, standId, standName, userName, resolveLevel, maxResolveLevel, summoned, assignment, states, -1);
        }

        public StandRow {
            states = List.copyOf(states);
        }

        public StandRow stillHeld() {
            return new StandRow(row, standEntityId, standId, standName, userName, resolveLevel, maxResolveLevel, summoned,
                    assignment, states, markExpiresAt, true);
        }
    }

    public record DeadSnapshot(double health, double maxHealth, List<Effect> effects, @Nullable String ownerName,
            @Nullable String standName) {
        public DeadSnapshot {
            effects = List.copyOf(effects);
        }
    }

    /** A registered death. The row is the session's Revive target. */
    public record DeadRow(int row, Component name, ResourceLocation type, DeadCategory category, long secondsAgo,
            long deathGameTime, ResourceLocation deathDimension, BlockPos deathPosition, DeadSnapshot snapshot,
            long revivePrice, Code status, @Nullable Operation pending) {}

    /** The registration keeps its own row across deaths. Only deadRow can be sent back for Revive. */
    public record RegisteredRow(int row, Component name, ResourceLocation type, RegistrationState state,
            boolean revivable, int deadRow) {
        public RegisteredRow {
            Objects.requireNonNull(state);
            if (row < 0 || deadRow < -1 || state != RegistrationState.FALLEN && deadRow != -1) {
                throw new IllegalArgumentException("Invalid registration row");
            }
        }

        public RegisteredRow(int row, Component name, ResourceLocation type, RegistrationState state, boolean revivable) {
            this(row, name, type, state, revivable, -1);
        }
    }

    /** Active FORM vessels share the session's opaque record indices with deaths, but only allow Restore Truth. */
    public record RestorableRow(int row, Component name, ResourceLocation type, ResourceLocation dimension,
            BlockPos position, long restorePrice, Code status) {
        public RestorableRow {
            Objects.requireNonNull(status);
            if (row < 0) throw new IllegalArgumentException("Invalid vessel row");
        }

        public TargetRef target() {
            return new TargetRef(TargetKind.DEAD, row);
        }
    }

    public record SelfRow(TargetFacts facts, LivingSnapshot snapshot, @Nullable Operation pending, boolean ascended) {
        public SelfRow(TargetFacts facts, LivingSnapshot snapshot, @Nullable Operation pending) {
            this(facts, snapshot, pending, false);
        }
    }

    public record Enchantment(ResourceLocation id, int level) {}

    public record EffectChoice(ResourceLocation effect, int level) {
        public EffectChoice {
            Objects.requireNonNull(effect);
            if (level < 1 || level > 255) {
                throw new IllegalArgumentException("Invalid item effect level");
            }
        }
    }

    public record ItemEdit(String mode, List<EffectChoice> effects, int ticks, boolean permanent,
            boolean removeGrant, int extraDurability, boolean unbreakable, boolean neverConsumed) {
        public ItemEdit {
            Objects.requireNonNull(mode);
            effects = List.copyOf(effects);
        }
    }

    public record Grant(List<EffectChoice> effects, int ticks, int remainingTicks) {
        public Grant {
            effects = List.copyOf(effects);
        }
    }

    public record ItemProps(@Nullable Grant aura, @Nullable Grant meal, long mealPaid, int originalMax,
            int extraDurability, boolean unbreakable, long unbreakablePrice, boolean neverConsumed,
            List<String> neverUses, long neverConsumedBase) {
        public ItemProps {
            neverUses = List.copyOf(neverUses);
        }
    }

    public record EffectRule(ResourceLocation effect, int maxLevel, double weight) {}

    public record ItemRules(List<EffectRule> aura, List<EffectRule> meal, int maxSeconds, int maxPerItem,
            double permanentFactor, int durabilityFactor) {
        public ItemRules {
            aura = List.copyOf(aura);
            meal = List.copyOf(meal);
        }
    }

    public record ItemSnapshot(Component name, ResourceLocation type, int count, int damage, int maxDamage,
            String rarity, List<Enchantment> enchantments, double scarcity, @Nullable Operation pending,
            @Nullable ItemProps props, ItemPicture picture) {
        public ItemSnapshot {
            enchantments = List.copyOf(enchantments);
        }
    }

    public record ObjectSnapshot(ResourceLocation type, double destroySpeed, double explosionResistance,
            double scarcity, boolean hasBlockEntity, List<StateRow> states, @Nullable ItemSnapshot item) {
        public ObjectSnapshot {
            states = List.copyOf(states);
        }
    }

    /** {@code entityId} is the id of the locked thing in its level; -1 for a block, a fluid and one that is gone. */
    public record CrosshairRow(CrosshairKind kind, Component name, @Nullable BlockPos position, int entityId,
            double distance, double reachLimit, boolean present, TargetFacts facts, ObjectSnapshot snapshot,
            @Nullable Operation pending) {
        public CrosshairRow {
            if ((kind == CrosshairKind.ENTITY) != (position == null)) {
                throw new IllegalArgumentException("Only block and fluid rows have a position");
            }
        }
    }

    public record CrosshairStatus(double distance, boolean present, @Nullable Operation pending, List<StateRow> states) {
        public CrosshairStatus {
            states = List.copyOf(states);
        }
    }

    public record TargetDescriptor(TargetRef target, int entityId, Component name, @Nullable BlockPos position) {}

    /** Boolean options use indices zero and one. Integer inputs use index minus one and a signed value. */
    public record WorldOrder(int ruleIndex, int optionIndex, RuleScope scope, RuleForm form, int radius,
            @Nullable Integer integerValue) {
        public WorldOrder(int ruleIndex, int optionIndex, RuleScope scope, RuleForm form, int radius) {
            this(ruleIndex, optionIndex, scope, form, radius, null);
        }

        public WorldOrder {
            Objects.requireNonNull(scope);
            Objects.requireNonNull(form);
            if (ruleIndex < 0 || optionIndex < -1 || integerValue != null && optionIndex != -1
                    || radius < 0 || scope != RuleScope.RADIUS && radius != 0) {
                throw new IllegalArgumentException("Invalid world rule choice");
            }
        }
    }

    public record Preset(int slot, Operation operation, @Nullable WorldOrder worldRule, @Nullable ItemEdit itemEdit,
            int holdSeconds) {
        public Preset(int slot, Operation operation, @Nullable WorldOrder worldRule, @Nullable ItemEdit itemEdit) {
            this(slot, operation, worldRule, itemEdit, 0);
        }

        public Preset(int slot, Operation operation) {
            this(slot, operation, null, null);
        }
    }

    public record ChargeEntry(int operationIndex, long cost, TargetDescriptor target) {}

    public record ChargeSkip(TargetDescriptor target, Code code, @Nullable Double number) {}

    public record ArmSkip(TargetRef target, Code code) {}

    public record ChargeResult(TargetDescriptor target, ResultCode code, @Nullable Double number) {}

    /**
     * One overwrite of his that he can undo; its list runs from the newest to the oldest. {@code place} is null for
     * what he carries. {@code waiting}: taken back already, and undone as soon as its target appears.
     */
    public record AuthoredState(long id, ResourceLocation operation, Component target, @Nullable GlobalPos place,
            boolean waiting) {
        public AuthoredState withoutPlace() {
            return new AuthoredState(id, operation, target, null, waiting);
        }
    }

    /** {@code option}: what the operation was written with, as its catalogue entry names it; empty for one without. */
    public record StateOnSelf(ResourceLocation operation, String option, String authorName) {}

    /** {@code remainingTicks}: what is left of the time he set; -1 when it runs until stopped. */
    public record Process(long id, ResourceLocation kind, long costPerSecond, int elapsedSeconds, long remainingTicks) {
        public Process(long id, ResourceLocation kind, long costPerSecond, int elapsedSeconds) {
            this(id, kind, costPerSecond, elapsedSeconds, -1);
        }

        public Process(long id, ResourceLocation kind, long costPerSecond) {
            this(id, kind, costPerSecond, 0);
        }

        public Process {
            if (elapsedSeconds < 0) throw new IllegalArgumentException("Negative process duration");
            if (remainingTicks < -1) throw new IllegalArgumentException("Invalid remaining process ticks");
        }
    }

    public record WorldZone(long id, int ruleIndex, int optionIndex, RuleScope scope, @Nullable BlockPos center,
            int radius, String ownerName, RuleForm form, @Nullable Integer integerValue, long holdEndsAt, boolean owned) {
        public WorldZone(long id, int ruleIndex, int optionIndex, RuleScope scope, @Nullable BlockPos center,
                int radius, String ownerName, RuleForm form, @Nullable Integer integerValue) {
            this(id, ruleIndex, optionIndex, scope, center, radius, ownerName, form, integerValue, 0, false);
        }

        public WorldZone(long id, int ruleIndex, int optionIndex, RuleScope scope, @Nullable BlockPos center,
                int radius, String ownerName, RuleForm form) {
            this(id, ruleIndex, optionIndex, scope, center, radius, ownerName, form, null);
        }
    }

    /** A current Boolean value uses zero for false and one for true. */
    public record WorldRuleAvailability(int ruleIndex, RuleScope scope, RuleForm form, Code status,
            @Nullable Integer currentValue) {
        public WorldRuleAvailability(int ruleIndex, RuleScope scope, RuleForm form, Code status) {
            this(ruleIndex, scope, form, status, null);
        }
    }

    public record WorldView(List<WorldZone> zones, List<WorldRuleAvailability> rules, int dimensionCount,
            List<ZoneRestore> restores, List<WorldEffect> effects, int ownRules, PricingSettings pricing,
            List<Component> effectNames, long catalogRevision, long operationRevision, List<Integer> zoneRows,
            List<Integer> effectRows) {
        /** Rows by place in the lists, for a view that never changes while it is open. */
        public WorldView(List<WorldZone> zones, List<WorldRuleAvailability> rules, int dimensionCount,
                List<ZoneRestore> restores, List<WorldEffect> effects, int ownRules, PricingSettings pricing,
                List<Component> effectNames, long catalogRevision, long operationRevision) {
            this(zones, rules, dimensionCount, restores, effects, ownRules, pricing, effectNames, catalogRevision,
                    operationRevision, List.of(), List.of());
        }

        public WorldView(List<WorldZone> zones, List<WorldRuleAvailability> rules, int dimensionCount,
                List<ZoneRestore> restores, List<WorldEffect> effects, int ownRules, PricingSettings pricing,
                List<Component> effectNames, long catalogRevision) {
            this(zones, rules, dimensionCount, restores, effects, ownRules, pricing, effectNames, catalogRevision,
                    OverwriteDefinitions.revision());
        }

        public WorldView(List<WorldZone> zones, List<WorldRuleAvailability> rules, int dimensionCount,
                List<ZoneRestore> restores, List<WorldEffect> effects, int ownRules, PricingSettings pricing,
                List<Component> effectNames) {
            this(zones, rules, dimensionCount, restores, effects, ownRules, pricing, effectNames, 0);
        }

        public WorldView(List<WorldZone> zones, List<WorldRuleAvailability> rules, int dimensionCount,
                List<ZoneRestore> restores, List<WorldEffect> effects, int ownRules, PricingSettings pricing) {
            this(zones, rules, dimensionCount, restores, effects, ownRules, pricing, List.of());
        }

        public WorldView(List<WorldZone> zones, List<WorldRuleAvailability> rules, int dimensionCount) {
            this(zones, rules, dimensionCount, List.of(), List.of(), 0, new PricingSettings(0.1, 1.0));
        }

        public WorldView {
            zones = List.copyOf(zones);
            rules = List.copyOf(rules);
            restores = List.copyOf(restores);
            effects = List.copyOf(effects);
            effectNames = List.copyOf(effectNames);
            if (!effectNames.isEmpty() && effectNames.size() != effects.size()) {
                throw new IllegalArgumentException("World effect names must match the displayed rows");
            }
            zoneRows = rows(zoneRows, zones.size());
            effectRows = rows(effectRows, effects.size());
            Objects.requireNonNull(pricing);
        }

        /** The row a restore names for each zone: the page's own, or the zone's place when none was issued. */
        public int zoneRow(int index) {
            return zoneRows.isEmpty() ? index : zoneRows.get(index);
        }

        /** The row a cancel or alter names for each effect: the page's own, or the effect's place. */
        public int effectRow(int index) {
            return effectRows.isEmpty() ? index : effectRows.get(index);
        }

        private static List<Integer> rows(List<Integer> rows, int shown) {
            rows = List.copyOf(rows);
            if (!rows.isEmpty() && (rows.size() != shown || rows.stream().anyMatch(row -> row < 0)
                    || rows.stream().distinct().count() != rows.size())) {
                throw new IllegalArgumentException("World rows must name each displayed row once");
            }
            return rows;
        }
    }

    public record IntegerBounds(int min, int max) {
        public IntegerBounds {
            if (min > max) throw new IllegalArgumentException("Inverted world rule integer bounds");
        }
    }

    public record WorldRuleDefinition(ResourceLocation id, String group, List<String> options, List<RuleScope> scopes,
            List<RuleForm> forms, double baseCost, String nameKey, String descriptionKey, String groupKey,
            @Nullable String sourceModId, @Nullable String sourceDisplayName, @Nullable String rawGameRuleKey,
            InputKind inputKind, @Nullable IntegerBounds integerBounds, @Nullable Integer defaultValue) {
        public WorldRuleDefinition(ResourceLocation id, String group, List<String> options, List<RuleScope> scopes,
                List<RuleForm> forms, double baseCost) {
            this(id, group, options, scopes, forms, baseCost, id.toLanguageKey("overwrite.rotp_twoh.rule"),
                    id.toLanguageKey("overwrite.rotp_twoh.rule", "desc"), "overwrite.rotp_twoh.group." + group,
                    null, null, null, options.isEmpty() ? InputKind.NONE : InputKind.CHOICE, null, null);
        }

        public WorldRuleDefinition {
            options = List.copyOf(options);
            scopes = List.copyOf(scopes);
            forms = List.copyOf(forms);
            Objects.requireNonNull(inputKind);
        }
    }
}

