package rotp.addons.oasis.ability;

import javax.annotation.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.entity.StoneSpikeEntity;
import rotp.addons.oasis.entity.Volley;
import rotp.addons.oasis.ground.SoftGround;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.HitResultUtil;

/** A great bite of the ground, spat at the sky, comes down as spikes where he looked. */
public final class SpikeRainAbility extends ChargedOasisAbility {
    /** The core's own words for it. */
    private static final String TOO_FAR = "jojo_ripples.order.refused.too_far";
    /** An even spread needs no luck: each spike a golden angle on from the last. */
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));
    private static final double GAP_BLOCKS = 0.1;

    public SpikeRainAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, Rain::new, OasisSpec.CHARGE_TICKS, 1, OasisSpec.SPIKES_RECOVERY_TICKS,
                OasisSpec.SPIKES_STAMINA, OasisSpec.SPIKES_COOLDOWN_TICKS);
    }

    @Override
    protected ConditionCheck checkWearer(OasisControllerEntity stand, LivingEntity wearer) {
        if (SoftGround.underFoot(wearer.level(), wearer, pos -> false) == null) {
            return ConditionCheck.NEGATIVE;
        }
        return aim(wearer) != null ? ConditionCheck.POSITIVE : ConditionCheck.createNegative(Component.translatable(TOO_FAR));
    }

    @Nullable
    private static Vec3 aim(LivingEntity wearer) {
        Vec3 eyes = wearer.getEyePosition();
        Vec3 way = wearer.getLookAngle().scale(OasisSpec.SPIKES_AIM_BLOCKS);
        // ends before land that is not there yet
        BlockHitResult block = HitResultUtil.clipBlocks(new ClipContext(eyes, eyes.add(way),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, wearer), wearer.level());
        EntityHitResult body = ProjectileUtil.getEntityHitResult(wearer.level(), wearer, eyes, block.getLocation(),
                wearer.getBoundingBox().expandTowards(way).inflate(1),
                entity -> entity instanceof LivingEntity && !(entity instanceof StandEntity) && entity.isPickable(), 0.3F);
        if (body != null) {
            return body.getEntity().position();
        }
        if (block.getType() == HitResult.Type.MISS || block.getDirection() == Direction.UP) {
            return block.getType() == HitResult.Type.MISS ? null : block.getLocation();
        }
        // A wall or a ceiling means the floor below it.
        Vec3 before = block.getLocation().add(Vec3.atLowerCornerOf(block.getDirection().getNormal()).scale(GAP_BLOCKS));
        return clear(wearer.level(), before, before.subtract(0, OasisSpec.SPIKES_AIM_BLOCKS, 0));
    }

    /** How far one gets from one place towards another before a block, whoever may walk through it. */
    private static Vec3 clear(Level level, Vec3 from, Vec3 to) {
        return HitResultUtil.clipBlocks(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty()), level).getLocation();
    }

    /** Where the spikes gather: high in the sky, or under the ceiling over the aim if he himself has one over him. */
    private static Vec3 gathering(LivingEntity wearer, Vec3 middle) {
        Vec3 up = new Vec3(0, OasisSpec.SPIKES_HIGH_BLOCKS, 0);
        Vec3 eyes = wearer.getEyePosition();
        if (clear(wearer.level(), eyes, eyes.add(up)).y >= eyes.y + up.y - GAP_BLOCKS) {
            return middle.add(up);
        }
        Vec3 ceiling = clear(wearer.level(), middle.add(0, GAP_BLOCKS / 2, 0), middle.add(up));
        return ceiling.subtract(0, Math.min(GAP_BLOCKS, (ceiling.y - middle.y) / 2), 0);
    }

    private static final class Rain extends Charged {
        Rain(EntityActionType ability) {
            super(ability);
        }

        @Override
        protected void goOff(OasisControllerEntity stand, LivingEntity wearer) {
            Level level = level();
            Vec3 middle = aim(wearer);
            BlockState ground = SoftGround.underFoot(level, wearer, pos -> false);
            if (middle == null || ground == null) {
                return;
            }
            Vec3 gathering = gathering(wearer, middle);
            // As long in the air from a low ceiling as from the sky.
            double blocksPerTick = (gathering.y - middle.y) / OasisSpec.SPIKES_FALL_TICKS;
            Volley volley = new Volley(OasisSpec.SPIKES_FOR_EACH);
            for (int i = 0; i < OasisSpec.SPIKES; i++) {
                // Closest together where he looked, or what stands there would be missed by all of them.
                double out = OasisSpec.SPIKES_RADIUS_BLOCKS * i / (OasisSpec.SPIKES - 1);
                double angle = i * GOLDEN_ANGLE;
                Vec3 aside = new Vec3(Math.cos(angle), 0, Math.sin(angle));
                // None on the other side of a wall.
                double free = clear(level, gathering, gathering.add(aside.scale(out + GAP_BLOCKS))).distanceTo(gathering) - GAP_BLOCKS;
                StoneSpikeEntity spike = new StoneSpikeEntity(wearer, level, ground, volley, OasisSpec.SPIKES_WAIT_TICKS, blocksPerTick);
                spike.setPos(gathering.add(aside.scale(Math.max(0, free))));
                level.addFreshEntity(spike);
            }
            level.playSound(null, wearer.getX(), wearer.getEyeY(), wearer.getZ(), OasisAddon.GULP.get(), stand.getSoundSource(), 1, 1);
        }
    }
}
