package rotp.core.impl.stands.goldexperience;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.impl.stands.goldexperience.GETransformationEntity.FollowTargetMode;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.creature.CommanderState;
import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * The orders a Gold Experience lifeform is born with: the automatic one its way of being made gives (the thrower's
 * Follow, the Homing of a tooth or a held item, an Attack on whom its user hurt last, the addressee's Follow; the
 * owner sees them as automatic and may cancel them, and each has a time limit where 1.16 had none), then the birth
 * orders its creator picked before (創生後指令, one slot for Gold Experience).
 */
public final class GoldExperienceBirthOrders {
    private static final Map<ResourceLocation, ResourceLocation> PROFILES = new ConcurrentHashMap<>();

    private GoldExperienceBirthOrders() {}

    /** Selects the birth preset profile for a Stand that uses Create Lifeform. Register on both sides. */
    public static void registerProfile(ResourceLocation stand, ResourceLocation profile) {
        PROFILES.put(Objects.requireNonNull(stand), Objects.requireNonNull(profile));
    }

    public static ResourceLocation profileIdOf(@Nullable StandPower power) {
        return power != null && power.hasPower() && power.getPowerType() != null
                ? PROFILES.getOrDefault(power.getPowerType().getId(), GoldExperienceOrders.PROFILE)
                : GoldExperienceOrders.PROFILE;
    }

    public static boolean isLifeformProfile(ResourceLocation profile) {
        return GoldExperienceOrders.PROFILE.equals(profile) || PROFILES.containsValue(profile);
    }

    /** The creator's birth orders for his next lifeform: those he saved for the profile his Stand gives orders under. */
    public static List<BirthOrder> presetOf(LivingEntity user) {
        if (!(user instanceof ServerPlayer player)) {
            return List.of();
        }
        return CommanderState.get(player).presets(profileIdOf(StandPower.get(player)));
    }

    /** How long the object waits before it turns, from a Delayed birth among the orders (0 without one). */
    public static int delayTicks(List<BirthOrder> orders, @Nullable StandPower power) {
        for (BirthOrder order : orders) {
            if (order.orderId().equals(GoldExperienceOrders.DELAYED_BIRTH.getId()) && order.param().shape() == OrderParam.Shape.TICKS) {
                return Math.max(0, Math.min(order.param().ticks(),
                        GoldExperienceOrders.maxTicks(GoldExperienceOrders.DELAYED_BIRTH.getId(), power)));
            }
        }
        return 0;
    }

    static void give(Mob creature, LivingEntity user, @Nullable StandPower power, @Nullable UUID followTarget,
            @Nullable FollowTargetMode mode, List<BirthOrder> birthOrders) {
        UUID issuer = user.getUUID();
        ResourceLocation profile = profileIdOf(power);
        if (followTarget != null && mode != null) {
            OrderParam param = OrderParam.entity(followTarget);
            switch (mode) {
                case TRACK, DELIVERY -> impose(creature, CoreOrders.FOLLOW.get(), param, issuer, profile,
                        GoldExperienceOrders.maxTicks(CoreOrders.FOLLOW.getId(), power), false, true);
                case AGGRO_TRACK -> impose(creature, GoldExperienceOrders.HOMING.get(), param, issuer, profile,
                        GoldExperienceOrders.maxTicks(GoldExperienceOrders.HOMING.getId(), power), false, true);
                case AGGRO_FORGETFUL -> impose(creature, CoreOrders.ATTACK.get(), param, issuer, profile,
                        GoldExperienceOrders.IMPLICIT_ATTACK_TICKS, false, true);
            }
        }
        // the origin of its source: who threw it, held it, or lost the tooth
        UUID origin = mode == FollowTargetMode.TRACK || mode == FollowTargetMode.AGGRO_TRACK ? followTarget : null;
        long traits = MobControlState.get(creature).traits();
        for (BirthOrder birth : birthOrders) {
            CreatureOrderType type = CreatureOrders.type(birth.orderId());
            if (type == null || type == GoldExperienceOrders.DELAYED_BIRTH.get() || !type.fits(traits)) {
                continue;
            }
            OrderParam param = birth.param();
            if (type == GoldExperienceOrders.HOMING.get()) {
                if (origin == null) {
                    continue;
                }
                param = OrderParam.entity(origin);
            }
            int max = GoldExperienceOrders.maxTicks(type.id(), power);
            // a time saved under a longer limit than the server's now is cut to it
            int ticks = param.shape() == OrderParam.Shape.TICKS ? Math.min(param.ticks(), max) : max;
            impose(creature, type, param, issuer, profile, ticks, true, false);
        }
    }

    private static void impose(Mob creature, CreatureOrderType type, OrderParam param, UUID issuer, ResourceLocation profile,
            int ticks, boolean birth, boolean implicit) {
        if (ticks > 0) {
            CreatureOrders.impose(creature, type, param, issuer, profile, ticks, birth, implicit);
        }
    }
}
