package rotp.addons.tusk.compat;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.slf4j.Logger;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.Act4Nails;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.Act4AutoTargets;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.StandUserSize;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class TuskLoveTrain {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String D4C_ID = "rotp_d4c";
    private static final ResourceKey<MobEffect> LOVE_TRAIN = ResourceKey.create(
            Registries.MOB_EFFECT, ResourceLocation.fromNamespaceAndPath(D4C_ID, "love_train"));
    private static final ResourceKey<MobEffect> LIGHT_WALL = ResourceKey.create(
            Registries.MOB_EFFECT, ResourceLocation.fromNamespaceAndPath(D4C_ID, "love_train_light_wall"));
    private static final ResourceLocation D4C_STAND = ResourceLocation.fromNamespaceAndPath(D4C_ID, "d4c");
    private static final int WALL_RANGE = 40;

    @Nullable private static Holder<MobEffect> loveTrain;
    @Nullable private static Holder<MobEffect> lightWall;
    @Nullable private static Method openBreach;

    private TuskLoveTrain() {}

    public static void initialize() {
        if (!ModList.get().isLoaded(D4C_ID)) {
            return;
        }

        loveTrain = BuiltInRegistries.MOB_EFFECT.getHolder(LOVE_TRAIN).orElse(null);
        if (loveTrain == null) {
            LOGGER.warn("Tusk's Love Train breach is unavailable because {} is missing.", LOVE_TRAIN.location());
            return;
        }
        lightWall = BuiltInRegistries.MOB_EFFECT.getHolder(LIGHT_WALL).orElse(null);
        if (lightWall == null) {
            LOGGER.warn("Tusk will skip light-wall contact because {} is missing.", LIGHT_WALL.location());
        }
        if (!JojoRegistries.DEFAULT_STANDS_REG.containsKey(D4C_STAND)) {
            LOGGER.warn("Tusk will skip D4C stand contact because {} is missing.", D4C_STAND);
        }

        try {
            Class<?> bridge = Class.forName("rotp.addons.d4c.D4CLoveTrainBreach", false,
                    TuskLoveTrain.class.getClassLoader());
            openBreach = bridge.getMethod("breach", ServerLevel.class, LivingEntity.class, Entity.class);
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.warn("Tusk's Love Train breach could not resolve the D4C opening.", error);
            return;
        }

        AbilityRefusals.register(TuskAddon.id("love_train_breach"),
                (ability, power, user) -> user instanceof Player player && staged(player)
                        ? ConditionCheck.NEGATIVE : null);
    }

    public static boolean available() {
        return loveTrain != null && openBreach != null;
    }

    public static boolean active(LivingEntity entity) {
        return loveTrain != null && entity.hasEffect(loveTrain);
    }

    public static boolean open(ServerLevel level, Player victim, TuskEntity stand) {
        if (openBreach == null) {
            return false;
        }
        try {
            openBreach.invoke(null, level, victim, stand);
            return true;
        } catch (ReflectiveOperationException error) {
            LOGGER.error("Tusk could not open D4C's Love Train wall.", error);
            return false;
        }
    }

    public static void end(Player victim) {
        if (active(victim)) {
            victim.removeEffect(loveTrain);
        }
    }

    @Nullable
    private static StandPower d4cPower(Player player) {
        StandPower power = StandPower.get(player);
        StandType type = power == null ? null : power.getPowerType();
        return type != null && D4C_STAND.equals(type.getId()) ? power : null;
    }

    @Nullable
    public static StandEntity defender(Player player) {
        StandPower power = d4cPower(player);
        StandEntity defender = power == null ? null : power.getSummonedStandEntity();
        return defender != null && !defender.isRemoved() ? defender : null;
    }

    public static void summonDefender(Player player) {
        StandPower power = d4cPower(player);
        if (power == null) {
            return;
        }

        StandEntity defender = defender(player);
        if (defender == null) {
            power.getPowerType().summon(player, power);
            defender = defender(player);
        }
        if (defender != null) {
            defender.getStandActionComponent().setAction(null, SyncType.TRACKING_AND_SELF);
            defender.stopRetraction();
            defender.fullSummonFromArms();
            defender.summonLockTicks = 0;
            defender.endPerformPose();
        }
    }

    public static boolean staged(LivingEntity entity) {
        return stagedStand(entity) != null;
    }

    @Nullable
    public static TuskEntity stagedStand(LivingEntity entity) {
        LivingEntity victim = entity instanceof StandEntity stand ? stand.getUser() : entity;
        if (!available() || victim == null) {
            return null;
        }
        return victim.level().getEntitiesOfClass(TuskEntity.class, victim.getBoundingBox().inflate(96.0),
                stand -> stand.isLoveTrainBreach() && stand.getNailEntityId() == victim.getId())
                .stream().findFirst().orElse(null);
    }

    public static boolean inputLocked(Player player) {
        return available() && !player.level().getEntitiesOfClass(TuskEntity.class, player.getBoundingBox().inflate(96.0),
                stand -> stand.getNailEntityId() == player.getId()
                        && (stand.isLoveTrainBreach() || followupLocksInput(stand))).isEmpty();
    }

    private static boolean followupLocksInput(TuskEntity stand) {
        if (stand.isBreachExecution()) {
            int stage = stand.getExecutionCombatStage();
            return stage < 6 || stage == 6 && stand.getNailTicks() < 11;
        }
        return stand.isBreachFollowup();
    }

    private static boolean cavalry(Entity carrier) {
        return carrier instanceof NailEntity nail && nail.getAct() == TuskAddon.ACT_4 && nail.isInfiniteNail()
                || carrier instanceof NailHoleEntity hole && hole.getAct() == TuskAddon.ACT_4 && hole.isInfiniteHole();
    }

    public static boolean intercept(Entity carrier) {
        if (!available() || carrier.level().isClientSide() || carrier.isRemoved() || !cavalry(carrier)) {
            return false;
        }

        LivingEntity user = carrier instanceof NailEntity nail ? nail.getOwner() : ((NailHoleEntity) carrier).getUser();
        TuskEntity stand = Act4Nails.stand(user);
        if (stand == null || !stand.carriesNail(carrier)) {
            return false;
        }

        Vec3 from = carrier.position();
        Vec3 to = from;
        if (carrier instanceof NailEntity) {
            to = from.add(carrier.getDeltaMovement());
            BlockHitResult block = carrier.level().clip(
                    new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, carrier));
            if (block.getType() == HitResult.Type.BLOCK) {
                to = block.getLocation();
            }
        }

        Player nearest = null;
        double first = Double.POSITIVE_INFINITY;
        for (Player player : carrier.level().players()) {
            if (player == user || !player.isAlive() || player.isSpectator() || !active(player) || staged(player)
                    || Act4AutoTargets.protectedTeam(user, player)) {
                continue;
            }
            // D4C's wall and its near defence follow the size of the body that holds them.
            StandUserSize.Snapshot size = StandUserSize.stand(player);
            double near = 3.0 * size.moveSizeScale();
            int wall = lightWall != null && player.hasEffect(lightWall) ? Math.round(WALL_RANGE * size.rangeScale()) : 0;
            double t = contact(from, to, player.position(), player.getYRot(), near, wall);
            t = Math.min(t, boxContact(player.getBoundingBox().inflate(near), from, to));
            StandEntity defender = defender(player);
            if (defender != null && active(defender)) {
                t = Math.min(t, boxContact(defender.getBoundingBox().inflate(near), from, to));
            }
            if (t < first) {
                first = t;
                nearest = player;
            }
        }

        if (nearest == null || !stand.beginLoveTrainBreach(carrier, nearest)) {
            return false;
        }
        carrier.discard();
        return true;
    }

    /** @param wall how far the light wall runs before and behind the player, 0 for none */
    public static double contact(Vec3 from, Vec3 to, Vec3 player, float yaw, double near, int wall) {
        double first = Double.POSITIVE_INFINITY;
        Vec3 motion = to.subtract(from);
        Vec3 offset = from.subtract(player.add(0.0, 1.0, 0.0));
        double a = motion.lengthSqr();
        double b = offset.dot(motion);
        double c = offset.lengthSqr() - near * near;

        if (c <= 0.0) {
            first = 0.0;
        } else if (a > 1.0E-12 && b < 0.0) {
            double discriminant = b * b - a * c;
            if (discriminant >= 0.0) {
                double t = (-b - Math.sqrt(discriminant)) / a;
                if (t >= 0.0 && t <= 1.0) {
                    first = t;
                }
            }
        }

        if (wall > 0) {
            AABB box = new AABB(-1.0, -5.0, -wall - 1.0, 1.0, 25.0, wall + 1.0);
            Vec3 forward = Vec3.directionFromRotation(0.0F, yaw);
            Vec3 side = forward.cross(new Vec3(0.0, 1.0, 0.0));
            Vec3 p = from.subtract(player);
            Vec3 q = to.subtract(player);
            Vec3 localFrom = new Vec3(p.dot(side), p.y, p.dot(forward));
            Vec3 localTo = new Vec3(q.dot(side), q.y, q.dot(forward));
            Vec3 hit = box.contains(localFrom) ? localFrom : box.clip(localFrom, localTo).orElse(null);
            if (hit != null) {
                first = Math.min(first, a < 1.0E-12 ? 0.0 : Math.sqrt(hit.distanceToSqr(localFrom) / a));
            }
        }

        return first;
    }

    private static double boxContact(AABB box, Vec3 from, Vec3 to) {
        if (box.contains(from)) {
            return 0.0;
        }
        Vec3 hit = box.clip(from, to).orElse(null);
        return hit == null ? Double.POSITIVE_INFINITY : from.distanceTo(hit) / Math.max(1.0E-12, from.distanceTo(to));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        if (available() && !player.level().isClientSide() && active(player)) {
            for (Entity carrier : player.level().getEntities(player, player.getBoundingBox().inflate(48.0, 26.0, 48.0),
                    TuskLoveTrain::cavalry)) {
                intercept(carrier);
            }
        }
    }
}
