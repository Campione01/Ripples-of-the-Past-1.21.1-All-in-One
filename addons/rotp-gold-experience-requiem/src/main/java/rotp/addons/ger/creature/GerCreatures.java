package rotp.addons.ger.creature;

import javax.annotation.Nullable;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.damage.GerDamageTypes;
import rotp.addons.ger.damage.GerUnavoidableDamage;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.FollowerRules;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformReflection;
import rotp.core.api.creature.LifeformSourceConversions;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.creature.OrderGroup;
import rotp.core.api.creature.OrderLimits;
import rotp.core.api.creature.OrderParamKind;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.goldexperience.GoldExperienceBirthOrders;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandSpecials;
import rotp.core.powersystem.standpower.StandSpecials.Special;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Requiem's lifeforms on the core's creature layer (the owner: better than Gold Experience's in kind and in numbers):
 * its orders under a profile of its own (longer, cheaper, 32 at once, Recall brings the far ones at once, Zero Guard),
 * its tier (90 lifeform points, humanoid creation, no leash, half the stamina and time to form, half again the life,
 * defence over 32 blocks, stronger venom and frenzy, orders three times as long), hits on its counting lifeforms
 * turned back as Requiem's damage that nothing stops, and his and his friends' hits spared. Its numbers are on the Stands page.
 */
public final class GerCreatures {
    public static final ResourceLocation PROFILE = GoldExperienceRequiemAddon.id("requiem");
    public static final ResourceLocation STAND = GoldExperienceRequiemAddon.id("ger_stand");
    /** Past this many blocks from him, in his dimension, Recall brings a lifeform to his side at once. */
    public static final double RECALL_TELEPORT = 16.0D;
    public static final float TIE_STAMINA_FACTOR = 0.5F;
    public static final float CREATION_TIME_FACTOR = 0.5F;
    public static final int EFFECT_BOOST = 1;
    public static final float EFFECT_TIME_FACTOR = 1.5F;

    public static final Special ORDER_TIME_SCALE = StandSpecials.registerDecimal(STAND, "orderTimeScale", 3.0D, 0.1D, 20.0D);
    public static final Special ORDER_COOLDOWN_SCALE = StandSpecials.registerDecimal(STAND, "orderCooldownScale", 0.5D, 0.0D, 10.0D);
    public static final Special ORDER_STAMINA_SCALE = StandSpecials.registerDecimal(STAND, "orderStaminaScale", 0.5D, 0.0D, 10.0D);
    public static final Special ORDERS_PER_ISSUE = StandSpecials.registerInteger(STAND, "ordersPerIssue", 32, 1, 64);
    public static final Special LIFEFORM_POINTS =
            StandSpecials.registerInteger(STAND, "lifeformPoints", 90, 1, LifeformTier.MAX_POINT_CAP);
    public static final Special GENE_LIBRARY = StandSpecials.registerInteger(STAND, "geneLibrary", 32, 1, 32);
    public static final Special BOSS_COPY_HEALTH = StandSpecials.registerDecimal(STAND, "bossCopyHealth", 0.25D, 0.01D, 1.0D);
    public static final Special BOSS_COPY_ATTACK = StandSpecials.registerDecimal(STAND, "bossCopyAttack", 0.5D, 0.0D, 1.0D);
    public static final Special BOSS_TIME_FACTOR = StandSpecials.registerDecimal(STAND, "bossTimeFactor", 0.5D, 0.01D, 1.0D);
    public static final Special BOSS_FORMATION_MAX_TICKS =
            StandSpecials.registerInteger(STAND, "bossFormationMaxTicks", 600, 1, Integer.MAX_VALUE);
    public static final Special BIRTH_HEALTH = StandSpecials.registerDecimal(STAND, "lifeformBirthHealth", 1.5D, 0.1D, 10.0D);
    public static final Special DEFENCE_RADIUS = StandSpecials.registerDecimal(STAND, "lifeformDefenceRadius", 32.0D, 0.0D, 64.0D);

    public static final DeferredRegister<CreatureOrderType> ORDERS =
            DeferredRegister.create(JojoRegistries.CREATURE_ORDERS_REG_KEY, GoldExperienceRequiemAddon.MOD_ID);
    /** 歸零護衛: keeps by its ward and takes the hits meant for him. */
    public static final DeferredHolder<CreatureOrderType, CreatureOrderType> ZERO_GUARD = ORDERS.register("zero_guard",
            () -> CreatureOrderType.builder(OrderGroup.MOVEMENT, new ZeroGuardOrder())
                    .param(OrderParamKind.OPTIONAL_ENTITY).build());

    private GerCreatures() {}

    /** In the add-on's constructor, on both sides. */
    public static void register(IEventBus modEventBus) {
        ORDERS.register(modEventBus);
        CreaturePanels.registerCommandingStand(STAND);
        LifeformTier.register(STAND, GerCreatures::tier);
        LifeformCopies.registerProfile(STAND, power -> new LifeformCopies.Profile(true, GENE_LIBRARY.getInt(power),
                StandSpecials.GE_GENE_COPY_BASE_SECONDS.defaultValue(), 1.0D, 1.0D, 1.0D,
                BOSS_COPY_HEALTH.get(power), BOSS_COPY_ATTACK.get(power), BOSS_TIME_FACTOR.get(power)));
        LifeformSourceConversions.register(STAND, GerLifeformConversions::current, BOSS_FORMATION_MAX_TICKS::getInt);
        NeoForge.EVENT_BUS.addListener(GerLifeformConversions::addReloadListener);
        GoldExperienceBirthOrders.registerProfile(STAND, PROFILE);
        LifeformReflection.spareCreatorAndFriends(STAND);
        LifeformReflection.registerReflector(STAND, GerCreatures::reflect);
        CreatureOrders.registerProfile(profile());
    }

    public static LifeformTier tier(@Nullable StandPower power) {
        return new LifeformTier(LIFEFORM_POINTS.getInt(power), LifeformTier.NO_LEASH,
                TIE_STAMINA_FACTOR, CREATION_TIME_FACTOR, (float) BIRTH_HEALTH.get(power), DEFENCE_RADIUS.get(power),
                EFFECT_BOOST, EFFECT_TIME_FACTOR, (float) ORDER_TIME_SCALE.get(power), true);
    }

    // a hit on his counting lifeform goes back to the attacker as Requiem's damage, which nothing stops
    private static boolean reflect(StandPower creator, LivingEntity lifeform, LivingEntity attacker, DamageSource source,
            float amount) {
        DamageSource requiem = new DamageSource(DamageUtil.type(attacker.level(), GerDamageTypes.REQUIEM_TRUE), lifeform,
                creator.getUser());
        return GerUnavoidableDamage.deal(attacker, requiem, amount);
    }

    public static boolean isRequiem(@Nullable StandPower power) {
        return power != null && power.hasPower() && power.getPowerType() != null
                && STAND.equals(power.getPowerType().getId());
    }

    /**
     * Gold Experience's orders at Requiem's numbers (its times by the order time scale, its cooldowns and stamina by
     * their scales), and Zero Guard. Gold Experience's numbers are read for a Requiem user, so they are its defaults.
     */
    static CommanderProfile profile() {
        CommanderProfile ge = CreatureOrders.profile(GoldExperienceOrders.PROFILE);
        CommanderProfile.Builder builder = CommanderProfile.builder(PROFILE)
                .issuer(GoldExperienceOrders::isCreatorOf)
                .appliesTo(player -> isRequiem(StandPower.get(player)))
                .maxCreaturesPerOrder(player -> ORDERS_PER_ISSUE.getInt(StandPower.get(player)))
                .birthOrderSlots(2)
                .followerRules(FollowerRules.NONE)
                .recallTeleport(RECALL_TELEPORT)
                .stamina(CommanderProfile.StaminaPayer.STAND);
        if (ge != null) {
            for (ResourceLocation id : ge.orderIds()) {
                builder.order(id, player -> scaled(ge.limits(id, player), StandPower.get(player)));
            }
        }
        // Requiem's own order: its numbers are its own, not scaled from Gold Experience's
        builder.order(ZERO_GUARD.getId(), OrderLimits.seconds(ZeroGuardOrder.SECONDS, ZeroGuardOrder.COOLDOWN_SECONDS,
                ZeroGuardOrder.STAMINA));
        return builder.build();
    }

    static OrderLimits scaled(@Nullable OrderLimits ge, @Nullable StandPower power) {
        if (ge == null) {
            return OrderLimits.unlimited(0.0D, 0.0F);
        }
        int ticks = ge.isUnlimited() ? OrderLimits.UNLIMITED : Math.max(1, (int) Math.round(ge.maxTicks() * ORDER_TIME_SCALE.get(power)));
        return OrderLimits.of(ticks, (int) Math.round(ge.cooldownTicks() * ORDER_COOLDOWN_SCALE.get(power)),
                (float) (ge.stamina() * ORDER_STAMINA_SCALE.get(power)));
    }

    /** The Requiem user's own numbers of an order of its profile, for a panel or a test. */
    @Nullable
    public static OrderLimits limits(ResourceLocation orderId, ServerPlayer player) {
        CommanderProfile profile = CreatureOrders.profile(PROFILE);
        return profile != null ? profile.limits(orderId, player) : null;
    }
}
