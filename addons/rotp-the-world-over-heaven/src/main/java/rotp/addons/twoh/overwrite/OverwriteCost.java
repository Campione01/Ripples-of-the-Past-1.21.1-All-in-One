package rotp.addons.twoh.overwrite;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;

/** Computes prices from the same definitions and target facts on both sides of the connection. */
public final class OverwriteCost {
    public static final OverwriteCost DEFAULT = new OverwriteCost(OverwriteTuning.DEFAULT);
    public static final double DEFAULT_ITEM_CREATION_UNIT = 0.05;

    private final OverwriteTuning tuning;

    public OverwriteCost(OverwriteTuning tuning) {
        this.tuning = Objects.requireNonNull(tuning);
    }

    public enum LivingKind { BOSS, STAND_USER, PLAYER, HUMANOID, MONSTER, OTHER }

    public enum ItemRarity { COMMON, UNCOMMON, RARE, EPIC }

    public enum FormKind {
        VOID, MATTER, ITEM, OBJECT, LIFE;

        public boolean isEntity() {
            return this == OBJECT || this == LIFE;
        }
    }

    public enum IncomeKind { BOSS, STAND_USER, PLAYER, SINNER, CONSTRUCT, HUMANOID, MONSTER, OTHER }

    public record IncomeFloors(long monster, long player, long standUser, long boss) {}

    /** A price before the final ceiling, so a single multi-target operation rounds just once. */
    public record Price(double rawSouls, boolean positiveBase) {
        public static final Price FREE = new Price(0, false);

        public Price {
            if (!(rawSouls >= 0)) {
                throw new IllegalArgumentException("Invalid soul price: " + rawSouls);
            }
        }

        public long souls() {
            long whole = (long) Math.ceil(rawSouls - 1e-9);
            return positiveBase ? Math.max(1, whole) : whole;
        }

        public Price plus(Price other) {
            return new Price(rawSouls + other.rawSouls, positiveBase || other.positiveBase);
        }
    }

    /** The two parts of a form change, with any realm discount already applied to creation. */
    public record FormPrice(Price erase, Price creation) {
        public Price total() {
            return erase.plus(creation);
        }
    }

    public record HeldRulePrice(Price opening, double perSecond) {}

    public static LivingKind livingKind(boolean bossLike, boolean standUser, boolean player,
            boolean humanoidOrSinner, boolean monster) {
        if (bossLike) return LivingKind.BOSS;
        if (standUser) return LivingKind.STAND_USER;
        if (player) return LivingKind.PLAYER;
        if (humanoidOrSinner) return LivingKind.HUMANOID;
        if (monster) return LivingKind.MONSTER;
        return LivingKind.OTHER;
    }

    public double livingFactor(LivingKind kind, double maxHealth, boolean beneficial) {
        var living = tuning.living();
        double kindFactor = beneficial ? living.beneficial() : switch (kind) {
            case BOSS -> living.boss();
            case STAND_USER -> living.standUser();
            case PLAYER -> living.player();
            case HUMANOID -> living.humanoid();
            case MONSTER -> living.monster();
            case OTHER -> living.other();
        };
        double mass = Math.clamp(Math.sqrt(maxHealth / living.massReference()), living.massMin(), living.massMax());
        return kindFactor * mass;
    }

    public static double magnitudeFactor(double magnitude, double reference, double exponent) {
        return Math.pow(Math.abs(magnitude) / reference, exponent);
    }

    public double blockFactor(double destroySpeed) {
        var block = tuning.block();
        return Math.clamp(block.hardnessBase() + destroySpeed / block.hardnessDivisor(),
                block.hardnessMin(), block.hardnessMax());
    }

    public double itemFactor(ItemRarity rarity) {
        var item = tuning.item();
        return switch (rarity) {
            case COMMON -> item.common();
            case UNCOMMON -> item.uncommon();
            case RARE -> item.rare();
            case EPIC -> item.epic();
        };
    }

    public static double realmFactor(RealmPrice mode, boolean casterOwnSession, boolean targetInSession,
            boolean permanent, double factor) {
        if (!casterOwnSession || !targetInSession) return 1;
        return switch (mode) {
            case NONE -> 1;
            case EVENT -> factor;
            case BOUND -> permanent ? 1 : factor;
        };
    }

    /** Use one unit for a single target and a magnitude factor of one for a flat definition. */
    public Price price(double baseCost, double magnitudeFactor, double targetFactor, int units,
            boolean multiBlock, double realmFactor, double costMultiplier) {
        double shapeFactor = multiBlock ? tuning.block().multiBlockFactor() : 1;
        return scaled(baseCost, magnitudeFactor * targetFactor * units * shapeFactor, realmFactor, costMultiplier);
    }

    /** Sums prices for distinct assignments, which each have their own final ceiling. */
    public static long sumAssignmentSouls(long subtotal, long assignmentSouls) {
        return subtotal + Math.min(assignmentSouls, Long.MAX_VALUE - subtotal);
    }

    public int requiredTicks(long souls) {
        return chargeTicks(souls, tuning.charge());
    }

    public int overHeavenRequiredTicks() {
        return tuning.overHeavenChargeTicks();
    }

    public Price heal(double basePerHealth, double chosenAmount, double health, double maxHealth,
            double targetFactor, double realmFactor, double multiplier) {
        return scaled(basePerHealth, healAmount(chosenAmount, health, maxHealth) * targetFactor, realmFactor, multiplier);
    }

    public Price restoreFull(double basePerHealth, double chosenAmount, double health, double maxHealth,
            double targetFactor, double realmFactor, double multiplier) {
        double baseCost = basePerHealth * healAmount(chosenAmount, health, maxHealth) + tuning.vital().restoreFullExtra();
        return scaled(baseCost, targetFactor, realmFactor, multiplier);
    }

    public static double healAmount(double chosenAmount, double health, double maxHealth) {
        return Math.max(0, Math.min(chosenAmount, maxHealth - health));
    }

    public Price eraseLiving(LivingKind kind, double health, double maxHealth, double multiplier) {
        return eraseLiving(kind, health, maxHealth, 1, 1, multiplier);
    }

    public Price infuseLiving(LivingKind kind, double health, double maxHealth, double realmFactor, double multiplier) {
        return eraseLiving(kind, health, maxHealth, 0.5, realmFactor, multiplier);
    }

    private Price eraseLiving(LivingKind kind, double health, double maxHealth, double fraction, double realmFactor,
            double multiplier) {
        var erase = tuning.erase();
        double healthFraction = health / maxHealth;
        double healthFactor = erase.healthBase() + erase.healthScale() * healthFraction;
        double base = switch (kind) {
            case BOSS, STAND_USER, PLAYER -> erase.livingBase();
            default -> erase.ordinaryLivingBase();
        };
        return scaled(base, livingFactor(kind, maxHealth, false) * healthFactor * fraction, realmFactor, multiplier);
    }

    public Price eraseBlock(double destroySpeed, int units, boolean multiBlock, double multiplier) {
        return price(tuning.erase().blockBase(), 1, blockFactor(destroySpeed), units, multiBlock, 1, multiplier);
    }

    public Price eraseEntity(double multiplier) {
        return scaled(tuning.erase().entityBase(), 1, 1, multiplier);
    }

    public Price eraseItemStack(double multiplier) {
        return scaled(tuning.erase().itemBase(), 1, 1, multiplier);
    }

    public double formSpan(FormKind source, FormKind result) {
        var form = tuning.form();
        if (source == result) return form.sameKind();
        if (source == FormKind.LIFE || result == FormKind.LIFE) return form.lifeOther();
        if (source == FormKind.VOID || result == FormKind.VOID) return form.voidOther();
        if (source == FormKind.OBJECT || result == FormKind.OBJECT) return form.objectOther();
        return form.matterItem();
    }

    /** Uses the default server unit for the shared frontend preview. */
    public static long itemCreationPrice(double scarcity, String rarity, int before, int count) {
        return itemCreationPrice(DEFAULT_ITEM_CREATION_UNIT, scarcity, rarity, before, count);
    }

    /** The marginal cost of the result items or blocks, with no form span or realm discount. */
    public static long itemCreationPrice(double unit, double scarcity, String rarity, int before, int count) {
        return itemCreationPrice(unit, scarcity, rarity, before, count, RoundingMode.HALF_UP);
    }

    /** Round up an unpacked equivalent so successive packed casts cannot win on marginal rounding. */
    public static long unpackedItemCreationPrice(double unit, double scarcity, String rarity, int before, int count) {
        return itemCreationPrice(unit, scarcity, rarity, before, count, RoundingMode.CEILING);
    }

    private static long itemCreationPrice(double unit, double scarcity, String rarity, int before, int count,
            RoundingMode rounding) {

        if (!Double.isFinite(unit) || unit < 0 || !Double.isFinite(scarcity) || scarcity < 0
                || before < 0 || count < 1) {
            throw new IllegalArgumentException("Invalid item creation price input");
        }
        int rarityFactor = switch (ItemRarity.valueOf(rarity)) {
            case COMMON -> 1;
            case UNCOMMON -> 2;
            case RARE -> 4;
            case EPIC -> throw new IllegalArgumentException("Epic items cannot be created");
        };
        BigDecimal marginal = BigDecimal.valueOf(unit).multiply(BigDecimal.valueOf(scarcity))
                .multiply(BigDecimal.valueOf((long) rarityFactor * count))
                .multiply(BigDecimal.valueOf(63L + 2L * before + count))
                .divide(BigDecimal.valueOf(64), 0, rounding);
        return Math.max(1, marginal.min(BigDecimal.valueOf(Long.MAX_VALUE)).longValueExact());
    }

    /** Pass an erase quote using the form multiplier for a living source, and {@link Price#FREE} otherwise. */
    public FormPrice form(FormKind source, FormKind result, double scarcity, int units, double resultLivingFactor,
            boolean multiBlock, Price sourceErase, double realmFactor, double multiplier) {
        double resultFactor = result == FormKind.LIFE ? Math.max(tuning.form().minResultFactor(), resultLivingFactor) : 1;
        double creationRealmFactor = result.isEntity() ? realmFactor : 1;
        Price creation = price(tuning.form().base(), formSpan(source, result) * scarcity, resultFactor, units,
                multiBlock, creationRealmFactor, multiplier);
        return new FormPrice(source == FormKind.LIFE ? sourceErase : Price.FREE, creation);
    }

    public Price revive(LivingKind kind, double snapshotMaxHealth, boolean ownFollower, double multiplier) {
        LivingKind pricedKind = ownFollower && kind != LivingKind.BOSS ? LivingKind.OTHER : kind;
        return scaled(tuning.vital().reviveBase(), livingFactor(pricedKind, snapshotMaxHealth, false), 1, multiplier);
    }

    public Price restoreTruth(long originalSouls) {
        return restoreTruth(originalSouls, 1.0, 1.0);
    }

    public Price restoreTruth(long originalSouls, double realmFactor, double multiplier) {
        return restoreTruth(originalSouls, tuning.restore().ownFactor(), realmFactor, multiplier);
    }

    public Price restoreTruth(long originalSouls, double restoreFactor, double realmFactor, double multiplier) {
        double baseCost = Math.max(tuning.restore().ownMinimum(), originalSouls * restoreFactor);
        return scaled(baseCost, 1, realmFactor, multiplier);
    }

    public Price repairItem(ItemRarity rarity, int missingDurability, double multiplier) {
        var item = tuning.item();
        double baseCost = item.repairBase() + item.repairPerDurability() * missingDurability;
        return scaled(baseCost, itemFactor(rarity), 1, multiplier);
    }

    public Price unbreakableItem(ItemRarity rarity, double multiplier) {
        return scaled(tuning.item().unbreakable(), itemFactor(rarity), 1, multiplier);
    }

    public static long itemEffectsPrice(double[] weights, int[] levels, int ticks, int count, int maxSeconds,
            double permanentFactor) {
        return ItemGrantPricing.itemEffectsPrice(weights, levels, ticks, count, maxSeconds, permanentFactor);
    }

    /** Once a meal grant exists, subtract the server-recorded price that its author already paid. */
    public static long itemNeverConsumedPrice(String rarity, double scarcity, long effectsAsPermanent, long mealPaid) {
        if (!Double.isFinite(scarcity) || scarcity < 0 || effectsAsPermanent < 0 || mealPaid < 0) {
            throw new IllegalArgumentException("Invalid never-consumed price input");
        }
        int rarityFactor = switch (ItemRarity.valueOf(rarity)) {
            case COMMON -> 1;
            case UNCOMMON -> 2;
            case RARE -> 4;
            case EPIC -> 8;
        };
        var base = BigDecimal.valueOf(600L * rarityFactor)
                .add(BigDecimal.valueOf(scarcity).multiply(BigDecimal.valueOf(2)));
        return base.add(BigDecimal.valueOf(effectsAsPermanent)).subtract(BigDecimal.valueOf(mealPaid))
                .max(BigDecimal.ONE).min(BigDecimal.valueOf(Long.MAX_VALUE))
                .setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    public static long itemMealOnNeverConsumedPrice(long permanentWithGrant, long permanentWithoutGrant) {
        if (permanentWithGrant < 0 || permanentWithoutGrant < 0) {
            throw new IllegalArgumentException("Invalid meal price input");
        }
        return Math.max(1, permanentWithGrant - permanentWithoutGrant);
    }

    public static long durabilityPrice(long unbreakablePrice, int extra, int originalMax, int maxFactor) {
        if (unbreakablePrice < 0 || extra < 0 || originalMax <= 0 || maxFactor < 1) {
            throw new IllegalArgumentException("Invalid extra durability price input");
        }
        double ratio = (double) extra / originalMax;
        return new Price(unbreakablePrice * 0.8 * ratio / maxFactor, true).souls();
    }

    public Price uncurseItem(ItemRarity rarity, double multiplier) {
        return scaled(tuning.item().uncurse(), itemFactor(rarity), 1, multiplier);
    }

    public Price enchantItem(ItemRarity rarity, double enchantScarcity, int level, double multiplier) {
        var item = tuning.item();
        double baseCost = level == 0 ? item.enchantRemove()
                : item.enchantBase() * enchantScarcity * Math.pow(level, item.enchantExponent());
        return scaled(baseCost, itemFactor(rarity), 1, multiplier);
    }

    public Price negateField(double radius, double realmFactor, double multiplier) {
        var negation = tuning.negation();
        double magnitude = magnitudeFactor(radius, negation.fieldRadiusReference(), negation.fieldExponent());
        return scaled(negation.fieldBase(), magnitude, realmFactor, multiplier);
    }

    public Price negateSelf(double realmFactor, double multiplier) {
        return scaled(tuning.negation().self(), 1, realmFactor, multiplier);
    }

    /** Returns the unrounded debt for a process so its owner can carry the fraction across charges. */
    public static double processCharge(double base, double realmFactor, double multiplier) {
        return scaled(base, 1, realmFactor, multiplier).rawSouls();
    }

    public double negateAttacksOpening(double realmFactor, double multiplier) {
        return processCharge(tuning.negation().attacksOpening(), realmFactor, multiplier);
    }

    public double negateAttacksPerSecond(double realmFactor, double multiplier) {
        return processCharge(tuning.negation().attacksPerSecond(), realmFactor, multiplier);
    }

    public double negateAttacksHit(double damage, boolean standAttacker, double realmFactor, double multiplier) {
        var negation = tuning.negation();
        double base = negation.attackBase() + negation.attackPerDamage() * damage;
        return processCharge(base * (standAttacker ? negation.standAttackerFactor() : 1), realmFactor, multiplier);
    }

    public double areaScopeFactor(int radius) {
        var world = tuning.world();
        return switch (radius) {
            case 16 -> world.radius16();
            case 32 -> world.radius32();
            case 64 -> world.radius64();
            case 128 -> world.radius128();
            default -> throw new IllegalArgumentException("Unknown world rule radius: " + radius);
        };
    }

    public double dimensionScopeFactor() {
        return tuning.world().dimension();
    }

    public double universeScopeFactor(int dimensions) {
        return dimensionScopeFactor() * dimensions / tuning.world().universeDivisor();
    }

    public Price worldInscribed(double base, double scopeFactor, double multiplier) {
        return scaled(base, scopeFactor * tuning.world().inscribed(), 1, multiplier);
    }

    public HeldRulePrice worldHeld(double base, double scopeFactor, double multiplier) {
        var world = tuning.world();
        Price opening = scaled(base, scopeFactor * world.opening(), 1, multiplier);
        double perSecond = scaled(base, scopeFactor / world.secondsDivisor(), 1, multiplier).rawSouls();
        return new HeldRulePrice(opening, perSecond);
    }

    public Price worldRealm(double base, double realmFactor, double multiplier) {
        return scaled(base, 1, realmFactor, multiplier);
    }

    public int worldRequiredTicks(long souls, boolean realmScope) {
        return realmScope ? tuning.world().realmChargeTicks() : chargeTicks(souls, tuning.worldCharge());
    }

    public double oreScarcity(double expectedPerChunk) {
        var scarcity = tuning.scarcity();
        return Math.clamp(scarcity.oreConstant() / expectedPerChunk, scarcity.oreMin(), scarcity.oreMax());
    }

    public double lootScarcity(double bestChance, double exclusiveBossFactor) {
        var scarcity = tuning.scarcity();
        double value = Math.clamp(scarcity.lootConstant() / bestChance, scarcity.lootMin(), scarcity.lootMax());
        return boundedScarcity(value * exclusiveBossFactor);
    }

    public double intrinsicScarcity(ItemRarity rarity, double destroySpeed, boolean block, boolean obtainable) {
        var scarcity = tuning.scarcity();
        double rarityFactor = switch (rarity) {
            case COMMON -> scarcity.intrinsicCommon();
            case UNCOMMON -> scarcity.intrinsicUncommon();
            case RARE -> scarcity.intrinsicRare();
            case EPIC -> scarcity.intrinsicEpic();
        };
        double hardnessFactor = 1;
        if (block) {
            hardnessFactor = destroySpeed == -1 ? scarcity.unbreakableHardnessFactor()
                    : Math.min(1 + destroySpeed / scarcity.hardnessDivisor(), scarcity.hardnessMax());
        }
        return boundedScarcity(rarityFactor * hardnessFactor * (obtainable ? 1 : scarcity.unobtainableFactor()));
    }

    public double blockWithoutItemScarcity() {
        return tuning.scarcity().missingItemValue();
    }

    public double objectScarcity() {
        return tuning.scarcity().objectValue();
    }

    public double entityScarcity(double maxHealth, boolean naturallySpawned, boolean bossLike) {
        var scarcity = tuning.scarcity();
        double spawnFactor = naturallySpawned ? 1 : scarcity.nonNaturalSpawnFactor();
        double bossFactor = bossLike ? scarcity.entityBossFactor() : 1;
        return boundedScarcity(Math.sqrt(1 + maxHealth / scarcity.entityHealthReference()) * spawnFactor * bossFactor);
    }

    public double enchantmentScarcity(int weight, boolean treasure, boolean curse) {
        var scarcity = tuning.scarcity();
        double treasureFactor = treasure ? scarcity.enchantTreasureFactor() : 1;
        double curseFactor = curse ? scarcity.enchantCurseFactor() : 1;
        return scarcity.enchantWeightReference() / weight * treasureFactor * curseFactor;
    }

    public double boundedScarcity(double scarcity) {
        return Math.clamp(scarcity, tuning.scarcity().minimum(), tuning.scarcity().maximum());
    }

    public static IncomeKind incomeKind(boolean bossLike, boolean standUser, boolean player, boolean sinner,
            boolean construct, boolean humanoid, boolean monster) {
        if (bossLike) return IncomeKind.BOSS;
        if (standUser) return IncomeKind.STAND_USER;
        if (player) return IncomeKind.PLAYER;
        if (sinner) return IncomeKind.SINNER;
        if (construct) return IncomeKind.CONSTRUCT;
        if (humanoid) return IncomeKind.HUMANOID;
        if (monster) return IncomeKind.MONSTER;
        return IncomeKind.OTHER;
    }

    public long soulIncome(IncomeKind kind, double maxHealth, double armor, double attackDamage,
            boolean hasStand, double standPower, int resolveLevel, IncomeFloors floors) {
        var income = tuning.income();
        long floor = switch (kind) {
            case BOSS -> floors.boss();
            case STAND_USER -> floors.standUser();
            case PLAYER -> floors.player();
            case SINNER -> income.sinnerFloor();
            case CONSTRUCT -> income.constructFloor();
            case HUMANOID -> income.humanoidFloor();
            case MONSTER -> floors.monster();
            case OTHER -> income.otherFloor();
        };
        if (floor == 0) return 0;
        double strength = Math.sqrt(maxHealth / income.healthReference()) * (1 + armor / income.armorDivisor())
                * (1 + attackDamage / income.attackDivisor());
        double standFactor = hasStand ? (1 + standPower / income.standPowerDivisor())
                * (1 + income.resolvePerLevel() * resolveLevel) : 1;
        if (strength <= 1 && standFactor == 1) return floor;
        return Math.round(floor * Math.max(1, strength) * standFactor);
    }

    public long creditedIncome(long base, boolean overwriteKill, boolean reducedSource, boolean realmBound,
            double multiplier) {
        if (realmBound || base == 0 || multiplier == 0) return 0;
        if (!overwriteKill && !reducedSource && multiplier == 1) return base;
        var income = tuning.income();
        BigDecimal credited = BigDecimal.valueOf(base);
        if (overwriteKill) credited = scaleIncome(credited, income.overwriteFactor(), RoundingMode.HALF_UP);
        if (reducedSource) credited = scaleIncome(credited, income.reducedFactor(), RoundingMode.FLOOR);
        if (multiplier != 1) credited = scaleIncome(credited, multiplier, RoundingMode.HALF_UP);
        return credited.min(BigDecimal.valueOf(Long.MAX_VALUE)).longValueExact();
    }

    private static BigDecimal scaleIncome(BigDecimal amount, double factor, RoundingMode rounding) {
        return amount.multiply(BigDecimal.valueOf(factor)).setScale(0, rounding);
    }

    private static Price scaled(double base, double factor, double realmFactor, double multiplier) {
        if (base == 0) return Price.FREE;
        double raw = factor == 0 || realmFactor == 0 || multiplier == 0 ? 0 : base * factor * realmFactor * multiplier;
        return new Price(raw, base > 0);
    }

    private static int chargeTicks(long souls, OverwriteTuning.Charge charge) {
        long ticks = Math.round(charge.baseTicks() + charge.sqrtFactor() * Math.sqrt(souls));
        return Math.clamp(ticks, charge.minTicks(), charge.maxTicks());
    }
}
