package rotp.addons.twoh.net;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Facts;
import rotp.addons.twoh.worldrules.WorldRuleViews.PricingSettings;
import rotp.addons.twoh.worldrules.WorldRuleViews.WorldEffect;
import rotp.addons.twoh.worldrules.WorldRuleViews.ZoneRestore;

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

    public enum TargetKind { NONE, MARK, DEAD, CROSSHAIR, CROSSHAIR_FRONT, SELF, HELD_MAIN, HELD_OFF, WORLD, STAND }
    public enum TargetMode { SELF, CROSSHAIR, CROSSHAIR_FRONT, HELD_MAIN, HELD_OFF, WORLD, LATEST_DEAD }
    public enum FormKind { BLOCK, ITEM, ENTITY }
    public enum CrosshairKind { BLOCK, FLUID, ENTITY }
    public enum DeadCategory { GENERAL, FOLLOWER, PLAYER, ERASED }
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
        CLAMPED
    }

    public record TargetRef(TargetKind kind, int row) {
        public static final TargetRef NONE = new TargetRef(TargetKind.NONE, -1);

        public TargetRef {
            Objects.requireNonNull(kind);
            boolean indexed = kind == TargetKind.MARK || kind == TargetKind.DEAD || kind == TargetKind.STAND;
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

    public record ResultRef(FormKind kind, int registryIndex, int count) {
        public ResultRef(FormKind kind, int registryIndex) {
            this(kind, registryIndex, 1);
        }

        public ResultRef {
            Objects.requireNonNull(kind);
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
            @Nullable rotp.addons.twoh.overwrite.position.PositionInput positionInput, int secondMarkRow) {
        public Operation(int operationIndex, TargetMode targetMode, double magnitude, int shapeIndex,
                int optionIndex, boolean permanent, @Nullable ResultRef result, int recordIndex) {
            this(operationIndex, targetMode, magnitude, shapeIndex, optionIndex, permanent, result, recordIndex, null, -1);
        }

        public Operation {
            if (secondMarkRow < -1) {
                throw new IllegalArgumentException("Invalid second mark row");
            }
            Objects.requireNonNull(targetMode);
            if (operationIndex < -1 || shapeIndex < -1 || optionIndex < -1 || recordIndex < -1
                    || !Double.isFinite(magnitude)) {
                throw new IllegalArgumentException("Invalid overwrite operation indices or magnitude");
            }
        }
    }

    public record TargetFacts(Facts availability, boolean player, boolean humanoid, boolean monster,
            double kindMassFactor, boolean insideOwnRealm) {
        public TargetFacts(Facts availability) {
            this(availability, false, false, false, 1.0, false);
        }
    }

    public record Effect(ResourceLocation id, int amplifier) {}

    public record LivingSnapshot(Component name, ResourceLocation type, double health, double maxHealth, double armor,
            double attack, double speed, List<Effect> effects, @Nullable String standName, @Nullable String ownerName,
            List<StateRow> states, long soulValue, @Nullable ResourceLocation standTypeId,
            List<ResourceLocation> sealableAbilities) {
        public LivingSnapshot(Component name, ResourceLocation type, double health, double maxHealth, double armor,
                double attack, double speed, List<Effect> effects, @Nullable String standName,
                @Nullable String ownerName, List<StateRow> states, long soulValue, @Nullable ResourceLocation standTypeId) {
            this(name, type, health, maxHealth, armor, attack, speed, effects, standName, ownerName, states, soulValue,
                    standTypeId, List.of());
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

    /** An absolute server game time, or zero for a state with no fixed deadline. */
    public record StateRow(int index, ResourceLocation operation, Operation parameters, String authorName,
            long restorePrice, boolean realmBound, long expiresGameTime) {
        public StateRow(int index, ResourceLocation operation, Operation parameters, String authorName,
                long restorePrice, boolean realmBound) {
            this(index, operation, parameters, authorName, restorePrice, realmBound, 0);
        }
    }

    public record MarkRow(int row, int entityId, double distance, Vec3 direction, TargetFacts facts,
            LivingSnapshot snapshot, @Nullable Operation pending, boolean favorite,
            Optional<ResourceLocation> traceDimension, int traceSeconds, long summonPrice) {
        public MarkRow {
            Objects.requireNonNull(traceDimension, "trace dimension");
            if (traceSeconds < 0 || summonPrice < -1) throw new IllegalArgumentException("Invalid trace row");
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
            return traceDimension.isPresent() ? "TRACE" : "LIVING";
        }
    }

    public record StandRow(int row, int standEntityId, ResourceLocation standId, Component standName, Component userName,
            int resolveLevel, int maxResolveLevel, boolean summoned, @Nullable Operation assignment,
            List<StateRow> states) {
        public StandRow {
            states = List.copyOf(states);
        }
    }

    public record DeadSnapshot(double health, double maxHealth, List<Effect> effects, @Nullable String ownerName,
            @Nullable String standName) {
        public DeadSnapshot {
            effects = List.copyOf(effects);
        }
    }

    /** For an ERASED row, the time and location refer to erasure, and the price is for restore truth. */
    public record DeadRow(int row, Component name, ResourceLocation type, DeadCategory category, long secondsAgo,
            long deathGameTime, ResourceLocation deathDimension, BlockPos deathPosition, DeadSnapshot snapshot,
            long revivePrice, Code status, @Nullable Operation pending) {}

    public record SelfRow(TargetFacts facts, LivingSnapshot snapshot, @Nullable Operation pending) {}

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
            List<String> neverUses, long neverConsumedBase, int neverCooldownSeconds) {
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
            @Nullable ItemProps props) {
        public ItemSnapshot(Component name, ResourceLocation type, int count, int damage, int maxDamage,
                String rarity, List<Enchantment> enchantments, double scarcity, @Nullable Operation pending) {
            this(name, type, count, damage, maxDamage, rarity, enchantments, scarcity, pending, null);
        }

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

    public record CrosshairRow(CrosshairKind kind, Component name, @Nullable BlockPos position, double distance,
            double reachLimit, boolean present, TargetFacts facts, ObjectSnapshot snapshot, @Nullable Operation pending) {
        public CrosshairRow {
            if ((kind == CrosshairKind.ENTITY) != (position == null)) {
                throw new IllegalArgumentException("Only block and fluid rows have a position");
            }
        }
    }

    public record CrosshairStatus(double distance, boolean present, @Nullable Operation pending) {
        public CrosshairStatus(double distance, boolean present) {
            this(distance, present, null);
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

    public record Preset(int slot, Operation operation, @Nullable WorldOrder worldRule, @Nullable ItemEdit itemEdit) {
        public Preset(int slot, Operation operation) {
            this(slot, operation, null, null);
        }
    }

    /** A pending assignment; {@code worldRule} is the world rule it writes, when it is one (H1-D14). */
    public record Assignment(TargetDescriptor target, Operation operation, long cost, @Nullable WorldOrder worldRule) {
        public Assignment(TargetDescriptor target, Operation operation, long cost) {
            this(target, operation, cost, null);
        }
    }

    public record ChargeEntry(int operationIndex, long cost, TargetDescriptor target) {}

    public record ChargeSkip(TargetDescriptor target, Code code, @Nullable Double number) {}

    public record ArmSkip(TargetRef target, Code code) {}

    public record ChargeResult(TargetDescriptor target, ResultCode code, @Nullable Double number) {}

    public record AuthoredState(long id, ResourceLocation operation, TargetDescriptor target) {}

    public record StateOnSelf(ResourceLocation operation, String authorName) {}

    public record Process(long id, ResourceLocation kind, long costPerSecond, int elapsedSeconds) {
        public Process(long id, ResourceLocation kind, long costPerSecond) {
            this(id, kind, costPerSecond, 0);
        }

        public Process {
            if (elapsedSeconds < 0) throw new IllegalArgumentException("Negative process duration");
        }
    }

    public record WorldZone(long id, int ruleIndex, int optionIndex, RuleScope scope, @Nullable BlockPos center,
            int radius, String ownerName, RuleForm form, @Nullable Integer integerValue) {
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
            List<Component> effectNames, long catalogRevision) {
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
            Objects.requireNonNull(pricing);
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

    public record ForbiddenForms(List<ResourceLocation> blocks, List<ResourceLocation> items, List<ResourceLocation> entities) {
        public ForbiddenForms {
            blocks = List.copyOf(blocks);
            items = List.copyOf(items);
            entities = List.copyOf(entities);
        }
    }
}

