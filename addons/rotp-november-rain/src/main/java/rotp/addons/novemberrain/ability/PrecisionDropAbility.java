package rotp.addons.novemberrain.ability;

import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.JojoModUtil;

import rotp.addons.novemberrain.NovemberRainAddon;
import rotp.addons.novemberrain.NovemberRainZones;
import rotp.addons.novemberrain.rainfx.RainColumnBounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The remake's precision_drop (PrecisionDrop): staminaCost(50), resolveLevelToUnlock(2), cooldown(50), aimed at an entity
 * or a block (TargetRequirement.ANY), the idle pose. One drop falls on a living target within 5 blocks of the Stand,
 * or on whoever stands under the block the Stand looks at within 5 blocks, if the space below it is air (and the block
 * breaks when it hits someone, where the server lets the Stand break it: the core's block-breaking game rule and
 * JojoModUtil.canEntityDestroy, which the remake did not ask): 15 anvil-type damage and Cut Eyelid for 5 seconds. The
 * remake registered it on no hotbar and left its igniteTNT helper unused.
 */
public final class PrecisionDropAbility extends NovemberRainStandAbility {
    public static final float DAMAGE = 15.0F;
    public static final double RANGE = 5.0D;
    public static final float STAMINA_COST = 50.0F;
    public static final int COOLDOWN = 50;
    public static final int RESOLVE_LEVEL = 2;
    public static final int CUT_EYELID_TICKS = 100;

    public PrecisionDropAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, new Spec()
                .staminaCost(STAMINA_COST)
                .resolveLevelToUnlock(RESOLVE_LEVEL)
                .cooldown(COOLDOWN)
                .targetRequirement(TargetRequirement.ANY));
    }

    /** The drop's reach from the Stand, by its user's size. */
    static double reach(LivingEntity user) {
        return RANGE * StandUserSize.stand(user).reachScale();
    }

    // 1.16 preTaskInit; its particles were the presser's own client's, here the server sends them to all near
    @Override
    protected boolean standPerform(NovemberRainAction action, Level level, StandEntity stand, LivingEntity user) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        ActionTarget target = action.getPressedTarget();
        Entity entity = target.getType() == ActionTarget.TargetType.ENTITY ? target.getEntity() : null;
        if (entity != null && TargetContacts.owner(entity) instanceof LivingEntity targetEntity) {
            if (entity != targetEntity && TargetContacts.byId(level, entity.getId()) != entity) {
                return false;
            }
            if (targetEntity.isAlive() && stand.distanceToSqr(entity) <= Mth.square(reach(user)) && exposed(stand, entity)) {
                double top = RainColumnBounds.top(stand, entity.getX(), entity.getZ());
                // as the zone's rain (NovemberRainZones.canStrike), nothing falls on a target standing above its start
                if (entity.getY() <= top) {
                    column(serverLevel, entity.getX(), top, entity.getZ(),
                            Math.min(entity.getBoundingBox().maxY, top));
                    hitWithDrop(level, stand, user, entity, targetEntity);
                }
            }
            return true; // A present target costs stamina even if the blow misses or is refused.
        }
        // An entity lost after the press must not turn into a drop on a block behind it.
        if (target.getType() != ActionTarget.TargetType.BLOCK) {
            return false;
        }
        dropOnBlock(serverLevel, stand, user);
        return true;
    }

    private static void dropOnBlock(ServerLevel level, StandEntity stand, LivingEntity user) {
        Vec3 start = stand.getEyePosition(1.0F);
        Vec3 direction = stand.getLookAngle();
        double reach = reach(user);
        Vec3 end = start.add(direction.x * reach, direction.y * reach, direction.z * reach);
        BlockHitResult rayTrace = level.clip(
                new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, stand));
        if (rayTrace.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockPos blockPos = rayTrace.getBlockPos();
        if (!level.getBlockState(blockPos.below()).isAir()) {
            return;
        }
        double cx = blockPos.getX() + 0.5D;
        double cz = blockPos.getZ() + 0.5D;
        RainColumnBounds.Landing ground = RainColumnBounds.floor(level, cx, cz, blockPos.getY() - 1.0E-3D, stand.getY());
        column(level, cx, blockPos.getY(), cz, ground == null ? blockPos.getY() - 1.0D : ground.y());
        AABB area = new AABB(blockPos.getX(), blockPos.getY() - 1.0D, blockPos.getZ(),
                blockPos.getX() + 1.0D, blockPos.getY(), blockPos.getZ() + 1.0D);
        var entities = TargetContacts.partContacts(level, area, new Vec3(cx, blockPos.getY(), cz),
                (contact, body) -> body instanceof LivingEntity
                        && stand.distanceToSqr(contact) <= reach * reach && exposed(stand, contact));
        for (var hit : entities) {
            hitWithDrop(level, stand, user, hit.contact(), (LivingEntity) hit.owner());
        }
        BlockState blockState = level.getBlockState(blockPos);
        if (!entities.isEmpty() && JojoModUtil.canEntityDestroy(level, blockPos, blockState, stand)
                && StandBlockBreaking.hit(level, blockPos, stand)) {
            level.destroyBlock(blockPos, false);
        }
    }

    /**
     * The drop's column, from {@code top} down to {@code bottom}, sent to every player in the level whatever their
     * particle setting (the column is zone rain on the client, not a particle).
     */
    private static void column(ServerLevel level, double x, double top, double z, double bottom) {
        for (ServerPlayer player : level.players()) {
            level.sendParticles(player, NovemberRainAddon.RAIN_COLUMN.get(), true, x, top, z, 0, 0.0D, bottom - top, 0.0D, 1.0D);
        }
    }

    private static boolean exposed(StandEntity stand, Entity target) {
        double top = Math.max(target.getBoundingBox().maxY, NovemberRainZones.top(stand, target.getX(), target.getZ()));
        double surface = NovemberRainZones.waterSurface(stand.level(), target.position(), top);
        return target.getBoundingBox().maxY >= surface
                || NovemberRainZones.carriesThroughSurface(stand, target.position(), target.getBoundingBox().maxY, surface);
    }

    // the Stand's blow, credited to its user as Light Rain's is (the server's PvP rule applies); no cut without the blow
    private static void hitWithDrop(Level level, StandEntity stand, LivingEntity user, Entity contact, LivingEntity target) {
        if (contact.hurt(level.damageSources().source(DamageTypes.FALLING_ANVIL, stand, user), DAMAGE)) {
            target.addEffect(new MobEffectInstance(NovemberRainAddon.CUT_EYELID, CUT_EYELID_TICKS, 0));
        }
    }
}
