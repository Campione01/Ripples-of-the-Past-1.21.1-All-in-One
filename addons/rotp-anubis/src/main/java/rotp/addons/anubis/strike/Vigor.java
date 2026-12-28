package rotp.addons.anubis.strike;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.WieldProfile;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.ledger.SpiritRecord;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;

/**
 * How strong the blade makes the body that has it: what the steel gives (for a Stand {@link LentBlade} says it), more with every
 * step of this fight (momentum), and more for good with every fight it has learnt from (growth). It lies on the body as passing
 * attribute modifiers, so the blows of a foreign sword and of a Stand's own moves have it as well as our strokes. Nobody else adds
 * to a body on the sword's account. Server thread only.
 */
final class Vigor {
    /** Shares at full momentum. */
    private static final double DAMAGE_OF_MOMENTUM = 0.4;
    private static final double SPEED_OF_MOMENTUM = 0.45;
    private static final double WALK_OF_MOMENTUM = 0.2;
    /** Shares at full growth. */
    private static final double DAMAGE_OF_GROWTH = 0.25;
    private static final double SPEED_OF_GROWTH = 0.1;
    /** How much of those a Stand gets: it is strong and fast by itself, and all its moves have it. */
    private static final double SHARE_OF_A_STAND = 0.5;

    private static final double REACH_OF_A_HAND_BLOCKS = 0.5;

    /** What a body has that does not know the attribute. */
    private static final double DAMAGE_OF_A_FIST = 1;
    private static final double SPEED_OF_A_FIST = 4;
    private static final double REACH_OF_AN_ARM_BLOCKS = 3;

    private static final int FADES_AFTER_TICKS = 110;
    private static final int FADES_EVERY_TICKS = 10;
    /** Blows that land faster than this carry it on, but no higher. */
    private static final int BLOWS_COUNT_EVERY_TICKS = 10;

    private static final ResourceLocation OF_THE_SPIRIT = AnubisAddon.id("vigor");
    private static final ResourceLocation OF_THE_STEEL = AnubisAddon.id("steel");
    private static final Set<Holder<Attribute>> TOUCHED = Set.of(Attributes.ATTACK_DAMAGE, Attributes.ATTACK_SPEED,
            Attributes.MOVEMENT_SPEED, Attributes.ENTITY_INTERACTION_RANGE);
    /** Which bodies have it on them now, with the holder each has it from. */
    private static final Map<LivingEntity, LivingEntity> BODIES = new IdentityHashMap<>();

    private Vigor() {}

    /** How the fight goes, kept in the grip. */
    private static final class Pace {
        private int quietTicks;
        private int sinceBlowCountedTicks = BLOWS_COUNT_EVERY_TICKS;
        private boolean hasTicked;
    }

    private static Pace pace(Wielder wielder) {
        return pace(wielder.grip());
    }

    private static Pace pace(Grip grip) {
        return grip.state(Pace.class, Pace::new);
    }

    /** Whether it has come out of its scabbard in this very tick. */
    static boolean hasJustBeenDrawn(Grip grip) {
        return !pace(grip).hasTicked;
    }

    // -- Momentum -----------------------------------------------------------------------------------------------------------

    static void carryOn(Wielder wielder, int steps) {
        wielder.grip().setMomentum(wielder.grip().momentum() + steps);
        pace(wielder).quietTicks = 0;
    }

    /** A blow with the blade has landed. */
    static void landed(Wielder wielder) {
        Pace pace = pace(wielder);
        boolean counts = pace.sinceBlowCountedTicks >= BLOWS_COUNT_EVERY_TICKS;
        if (counts) {
            pace.sinceBlowCountedTicks = 0;
        }
        carryOn(wielder, counts ? 1 : 0);
    }

    static void tick(Wielder wielder) {
        Pace pace = pace(wielder);
        pace.hasTicked = true;
        pace.sinceBlowCountedTicks = Math.min(pace.sinceBlowCountedTicks + 1, BLOWS_COUNT_EVERY_TICKS);
        pace.quietTicks++;
        if (pace.quietTicks > FADES_AFTER_TICKS && (pace.quietTicks - FADES_AFTER_TICKS) % FADES_EVERY_TICKS == 1) {
            wielder.grip().setMomentum(wielder.grip().momentum() - 1);
        }
        BODIES.put(wielder.body(), wielder.holder());
        given(wielder).forEach((attribute, modifiers) -> {
            AttributeInstance instance = wielder.body().getAttribute(attribute);
            if (instance != null) {
                modifiers.forEach(modifier -> {
                    if (!modifier.equals(instance.getModifier(modifier.id()))) {
                        instance.addOrUpdateTransientModifier(modifier);
                    }
                });
            }
        });
    }

    /** Whoever has the blade no longer is as they were before. Once a tick: whatever has ended the hold on them, this follows. */
    static void takeOffWhereItIsGone() {
        for (Iterator<Map.Entry<LivingEntity, LivingEntity>> all = BODIES.entrySet().iterator(); all.hasNext();) {
            Map.Entry<LivingEntity, LivingEntity> entry = all.next();
            LivingEntity body = entry.getKey();
            Wielder wielder = body.isRemoved() ? null : Wielders.of(entry.getValue());
            if (wielder == null || wielder.body() != body) {
                all.remove();
                takeOff(body);
            }
        }
    }

    private static void takeOff(LivingEntity body) {
        for (Holder<Attribute> attribute : TOUCHED) {
            AttributeInstance instance = body.getAttribute(attribute);
            if (instance != null) {
                instance.removeModifier(OF_THE_SPIRIT);
                instance.removeModifier(OF_THE_STEEL);
            }
        }
    }

    static void forgetAll() {
        BODIES.clear();
    }

    // -- What it gives -----------------------------------------------------------------------------------------------------

    static WieldProfile profile(Wielder wielder) {
        Map<Holder<Attribute>, List<AttributeModifier>> given = given(wielder);
        double damage = value(wielder, Attributes.ATTACK_DAMAGE, DAMAGE_OF_A_FIST, given);
        double speed = value(wielder, Attributes.ATTACK_SPEED, SPEED_OF_A_FIST, given);
        double reach = value(wielder, Attributes.ENTITY_INTERACTION_RANGE, REACH_OF_AN_ARM_BLOCKS, given);
        if (wielder.body() instanceof StandEntity stand) {
            damage = LentBlade.of(wielder).strokePoints();
            speed = strokesPerSecond(withStandGain(stand, Attributes.ATTACK_SPEED, speed, stand.getAttackSpeed()));
        } else {
            reach += REACH_OF_A_HAND_BLOCKS;
        }
        boolean paysWithStamina = Exertion.staminaOf(wielder.holder()).isPresent();
        return new WieldProfile(reach, (float) damage, (float) speed, paysWithStamina ? Move.SLASH.staminaPoints() : 0);
    }

    /** A Stand's speed counts otherwise than a hand's: by it the core says how long a light blow takes. */
    private static double strokesPerSecond(double standSpeed) {
        double ticks = StandStatFormulas.getLightAttackWindupMean(standSpeed, 0, 0, false)
                + StandStatFormulas.getLightAttackRecovery(standSpeed, 0);
        return 20 / Math.max(ticks, 1);
    }

    /** The power, as the core asks for it, of the Stand that has the blade when the steel gives it so many points. */
    static double powerOfTheStand(Wielder wielder, double steelPowerPoints) {
        StandEntity stand = (StandEntity) wielder.body();
        double power = value(wielder, Attributes.ATTACK_DAMAGE, DAMAGE_OF_A_FIST,
                Map.of(Attributes.ATTACK_DAMAGE, List.of(share(Shares.of(wielder).damage()), points(steelPowerPoints))));
        return withStandGain(stand, Attributes.ATTACK_DAMAGE, power, stand.getAttackDamage());
    }

    // Both live values include the same equipped modifiers. Only the Stand's own gain goes on the rebuilt value.
    private static double withStandGain(StandEntity stand, Holder<Attribute> attribute, double rebuilt, double live) {
        double efficiency = stand.getStandEfficiency();
        double gain = live - stand.getAttributeValue(attribute) * efficiency;
        return rebuilt * efficiency + Math.max(0, gain);
    }

    /** What this fight and all it has learnt add to what the body has. */
    private record Shares(double damage, double speed, double walk) {
        static Shares of(Wielder wielder) {
            double fight = (double) wielder.grip().momentum() / Grip.MAX_MOMENTUM;
            double grown = (double) wielder.record().growth() / SpiritRecord.MAX_GROWTH;
            double damage = (1 + DAMAGE_OF_MOMENTUM * fight) * (1 + DAMAGE_OF_GROWTH * grown) - 1;
            double speed = (1 + SPEED_OF_MOMENTUM * fight) * (1 + SPEED_OF_GROWTH * grown) - 1;
            return wielder.lent() ? new Shares(damage * SHARE_OF_A_STAND, speed * SHARE_OF_A_STAND, 0)
                    : new Shares(damage, speed, WALK_OF_MOMENTUM * fight);
        }
    }

    private static Map<Holder<Attribute>, List<AttributeModifier>> given(Wielder wielder) {
        Shares shares = Shares.of(wielder);
        AttributeModifier faster = share(shares.speed());
        if (!wielder.lent()) {
            return Map.of(
                    Attributes.ATTACK_DAMAGE, List.of(share(shares.damage())),
                    Attributes.ATTACK_SPEED, List.of(faster),
                    Attributes.MOVEMENT_SPEED, List.of(share(shares.walk())));
        }
        LentBlade blade = LentBlade.of(wielder);
        double withoutTheHolder = value(wielder, Attributes.ATTACK_SPEED, SPEED_OF_A_FIST,
                Map.of(Attributes.ATTACK_SPEED, List.of(faster)));
        return Map.of(
                Attributes.ATTACK_DAMAGE, List.of(share(shares.damage()), points(blade.powerPoints())),
                Attributes.ATTACK_SPEED, List.of(faster,
                        new AttributeModifier(OF_THE_STEEL, blade.speedScale(withoutTheHolder) - 1, Operation.ADD_MULTIPLIED_TOTAL)),
                Attributes.ENTITY_INTERACTION_RANGE, List.of(points(blade.reachBlocks())));
    }

    private static AttributeModifier share(double more) {
        return new AttributeModifier(OF_THE_SPIRIT, more, Operation.ADD_MULTIPLIED_TOTAL);
    }

    private static AttributeModifier points(double more) {
        return new AttributeModifier(OF_THE_STEEL, more, Operation.ADD_VALUE);
    }

    /** Whether a modifier with this id comes from the sword. */
    static boolean isOurs(ResourceLocation id) {
        return id.equals(OF_THE_SPIRIT) || id.equals(OF_THE_STEEL);
    }

    /**
     * What the attribute is for this body with this sword in the hand it strikes with, whatever lies in its main hand: the sword may
     * be in the other one, and right after the draw the game has not counted its steel yet.
     *
     * @param given what the sword gives now, in place of what still lies on the body from the last tick
     */
    private static double value(Wielder wielder, Holder<Attribute> attribute, double withoutTheAttribute,
            Map<Holder<Attribute>, List<AttributeModifier>> given) {
        AttributeInstance own = wielder.body().getAttribute(attribute);
        AttributeInstance with = detached(attribute, own == null ? withoutTheAttribute : own.getBaseValue());
        if (own != null) {
            Set<ResourceLocation> ofTheHand = wielder.lent() ? Set.of() : idsOf(wielder.body().getMainHandItem(), attribute);
            own.getModifiers().stream().filter(modifier -> !ofTheHand.contains(modifier.id()) && !isOurs(modifier.id()))
                    .forEach(with::addOrUpdateTransientModifier);
        }
        if (!wielder.lent()) {
            addOf(wielder.sword(), with);
        }
        given.getOrDefault(attribute, List.of()).forEach(with::addOrUpdateTransientModifier);
        return with.getValue();
    }

    // -- Counting beside the body --------------------------------------------------------------------------------------------

    static AttributeInstance detached(Holder<Attribute> attribute, double base) {
        AttributeInstance instance = new AttributeInstance(attribute, changed -> {});
        instance.setBaseValue(base);
        return instance;
    }

    static void addOf(ItemStack stack, AttributeInstance to) {
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.equals(to.getAttribute())) {
                to.addOrUpdateTransientModifier(modifier);
            }
        });
    }

    /** The two every weapon has are always among them: the one that was in the hand a moment ago may still lie on the body. */
    static Set<ResourceLocation> idsOf(ItemStack stack, Holder<Attribute> attribute) {
        Set<ResourceLocation> ids = new HashSet<>(Set.of(Item.BASE_ATTACK_DAMAGE_ID, Item.BASE_ATTACK_SPEED_ID));
        stack.forEachModifier(EquipmentSlot.MAINHAND, (which, modifier) -> {
            if (which.equals(attribute)) {
                ids.add(modifier.id());
            }
        });
        return ids;
    }
}
