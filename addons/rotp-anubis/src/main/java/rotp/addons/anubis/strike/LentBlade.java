package rotp.addons.anubis.strike;

import java.util.Set;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;

/**
 * The blade in the hand of its holder's Stand. The Stand cuts with it as its holder would themself: their potions, their gear, all
 * else that lies on them as attributes and the enchantments of the edge count like the steel, on top of the Stand's own power and
 * speed. Left out is what the core carries over to the Stand by itself, and what lies in the holder's own hand now. Made anew for
 * each question. Server thread only.
 */
final class LentBlade {
    /** What each point of the steel's damage adds to the power of a Stand; with our sword four points. */
    private static final double POWER_OF_STEEL_POINT = 2.0 / 3;
    /** A stroke of ours is the blade's alone, so this share of the steel's damage comes on top of the Stand's light blow. */
    private static final double STEEL_IN_A_STROKE = 0.5;
    /** How much farther a Stand reaches with it; less with a blade that is shorter than others, but never less than its own arm. */
    private static final double REACH_BLOCKS = 0.7;
    private static final double MOST_REACH_OF_ITS_HOLDER_BLOCKS = 3;
    /** Weakness, fatigue and the like leave at least this much of what the sword gives. */
    private static final double LEAST_SHARE = 0.5;
    /** With this speed a Stand's light blow takes its one tick. Nothing that makes its holder fast drives it farther. */
    private static final double FASTEST_STAND_SPEED = 24;

    /** The core makes a Stand as small or big as its user, and gives no Stand the long reach of a creative hand. */
    private static final Set<ResourceLocation> NOT_FOR_THE_STAND = Set.of(
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "body_scale_base"),
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "body_scale_attack_speed"),
            ResourceLocation.withDefaultNamespace("creative_mode_entity_range"));

    /**
     * One attribute of whoever has this sword in their own hand.
     *
     * @param fist what anybody of the holder's kind has without a sword
     * @param plain what the same has with it
     * @param theirs what its holder has with it
     */
    private record InHand(double fist, double plain, double theirs) {}

    private final Wielder wielder;
    private final ItemStack blade;
    private final InHand damage;

    private LentBlade(Wielder wielder) {
        this.wielder = wielder;
        blade = Dwellings.bladeOf(wielder.sword());
        damage = inHand(Attributes.ATTACK_DAMAGE);
    }

    /** @param wielder one whose Stand has it ({@link Wielder#lent}) */
    static LentBlade of(Wielder wielder) {
        return new LentBlade(wielder);
    }

    // -- What it gives the Stand --------------------------------------------------------------------------------------------

    /** Points of power for all blows of the Stand. */
    double powerPoints() {
        return powerPoints(0);
    }

    /** How many times as fast the Stand is with it that has this speed otherwise. */
    double speedScale(double standSpeed) {
        InHand speed = inHand(Attributes.ATTACK_SPEED);
        double theirs = speed.plain() > 0 ? Math.max(speed.theirs() / speed.plain(), LEAST_SHARE) : 1;
        return Math.min(theirs, Math.max(FASTEST_STAND_SPEED / standSpeed, 1));
    }

    /** How much farther than its arm the Stand strikes with it. */
    double reachBlocks() {
        InHand reach = inHand(Attributes.ENTITY_INTERACTION_RANGE);
        return Math.max(REACH_BLOCKS + Math.min(reach.plain() - reach.fist(), 0), 0)
                + Mth.clamp(reach.theirs() - reach.plain(), 0, MOST_REACH_OF_ITS_HOLDER_BLOCKS);
    }

    /** Health points of a stroke of ours, before the stroke itself and whoever is struck add to it. */
    double strokePoints() {
        return strokePoints(0);
    }

    // -- What it does to one being -------------------------------------------------------------------------------------------

    /** What the enchantments of the edge add to a stroke of ours against this one, in health points. */
    float edgeInAStroke(ServerLevel level, Entity struck, DamageSource stroke) {
        double edge = edgePoints(level, struck, stroke);
        return edge == 0 ? 0 : (float) (strokePoints(edge) - strokePoints(0));
    }

    /** How many times as much a blow of the Stand's own hurts this one with those enchantments. */
    float edgeInABlow(ServerLevel level, Entity struck, DamageSource blow) {
        double edge = edgePoints(level, struck, blow);
        if (edge == 0) {
            return 1;
        }
        double without = blowPoints(blow, 0);
        return without > 0 ? (float) (blowPoints(blow, edge) / without) : 1;
    }

    /** Steps of knockback as the enchantment counts them: what the holder has, and what the edge adds against this one. */
    float knockbackSteps(ServerLevel level, Entity struck, DamageSource blow) {
        InHand knockback = inHand(Attributes.ATTACK_KNOCKBACK);
        return EnchantmentHelper.modifyKnockback(level, blade, struck, blow,
                (float) Math.max(knockback.theirs() - knockback.fist(), 0));
    }

    /** In points of the steel. */
    private double edgePoints(ServerLevel level, Entity struck, DamageSource source) {
        float whole = (float) damage.theirs();
        return EnchantmentHelper.modifyDamage(level, blade, struck, source, whole) - whole;
    }

    // -- How it is counted ---------------------------------------------------------------------------------------------------

    /** What the holder's blow with this sword has more than anybody's bare fist, in points of damage. */
    private double steelPoints() {
        return Math.max(Math.max(damage.theirs() - damage.fist(), (damage.plain() - damage.fist()) * LEAST_SHARE), 0);
    }

    private double powerPoints(double edgePoints) {
        return (steelPoints() + edgePoints) * POWER_OF_STEEL_POINT;
    }

    private double strokePoints(double edgePoints) {
        return StandStatFormulas.getLightAttackDamage(Vigor.powerOfTheStand(wielder, powerPoints(edgePoints)))
                + (steelPoints() + edgePoints) * STEEL_IN_A_STROKE;
    }

    /** What the core makes of the Stand's power in a blow like this one; only of use beside another of the same kind. */
    private double blowPoints(DamageSource blow, double edgePoints) {
        double power = Vigor.powerOfTheStand(wielder, powerPoints(edgePoints));
        return ((DamageSourceModified) blow).jojo_ripples$barrageHitsCount() > 0
                ? StandStatFormulas.getBarrageHitDamage(power) : power;
    }

    private InHand inHand(Holder<Attribute> attribute) {
        LivingEntity holder = wielder.holder();
        double fist = usual(holder, attribute);
        AttributeInstance plain = Vigor.detached(attribute, fist);
        Vigor.addOf(blade, plain);
        AttributeInstance lying = holder.getAttribute(attribute);
        if (lying == null) {
            return new InHand(fist, plain.getValue(), plain.getValue());
        }
        AttributeInstance theirs = Vigor.detached(attribute, lying.getBaseValue());
        AttributeInstance onTheStand = wielder.body().getAttribute(attribute);
        Set<ResourceLocation> ofTheirHandNow = Vigor.idsOf(holder.getMainHandItem(), attribute);
        lying.getModifiers().stream()
                .filter(modifier -> !ofTheirHandNow.contains(modifier.id()) && !NOT_FOR_THE_STAND.contains(modifier.id())
                        && !Vigor.isOurs(modifier.id()) && (onTheStand == null || !onTheStand.hasModifier(modifier.id())))
                .forEach(theirs::addOrUpdateTransientModifier);
        Vigor.addOf(blade, theirs);
        return new InHand(fist, plain.getValue(), theirs.getValue());
    }

    @SuppressWarnings("unchecked")
    private static double usual(LivingEntity being, Holder<Attribute> attribute) {
        AttributeSupplier ofTheirKind = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) being.getType());
        return ofTheirKind != null && ofTheirKind.hasAttribute(attribute) ? ofTheirKind.getBaseValue(attribute)
                : attribute.value().getDefaultValue();
    }
}
