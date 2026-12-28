package rotp.addons.novemberrain.ability;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rotp.addons.novemberrain.NovemberRainStandEntity;
import rotp.addons.novemberrain.NovemberRainZones;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.ElementBlocks;
import rotp.core.api.interplay.Interplay;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Liquid contact is independent of the chosen drop weight; so is the one block damage ordinary rain does, a single slab
 * shattered where it falls (not while a follow order rains on its target). Server side only.
 */
final class RainWater {
    private static final int SAMPLE_INTERVAL = 5;
    private static final String NEXT_SAMPLE = "rotp_november_rain.next_water_sample";

    private RainWater() {}

    static void refresh(StandEntity stand, boolean directional) {
        Level level = stand.level();
        double radius = NovemberRainZones.radius(stand);
        double height = NovemberRainZones.height(stand);
        if (directional) {
            // The field is a cylinder: the shield's sector (120 degrees, radius R) is held by the circle on its chord,
            // R/2 ahead of the Stand with radius R*sqrt(3)/2, not by the whole circle around the Stand.
            double ahead = RainShieldAbility.RAIN_RADIUS * NovemberRainZones.size(stand) / 2.0D;
            double yaw = Math.toRadians(stand.getYRot());
            Vec3 center = stand.position().add(-Math.sin(yaw) * ahead, 0.0D, Math.cos(yaw) * ahead);
            Interplay.field(stand, center, ahead * Math.sqrt(3.0D), Element.WATER, 2, height);
        }
        else {
            Interplay.field(stand, stand.position(), radius, Element.WATER, 2, height);
        }

        // Keep the cadence on the emitter so changing modes cannot restart the block pass.
        long now = level.getGameTime();
        if (now < stand.getPersistentData().getLong(NEXT_SAMPLE)) {
            return;
        }
        stand.getPersistentData().putLong(NEXT_SAMPLE, now + SAMPLE_INTERVAL);
        // For a person-sized user at most 7 x 7 columns, six intersected cells including the floor, plus one seepage cell.
        int floor = Mth.floor(stand.getY()) - 1;
        boolean breakSlabs = level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                && !(stand instanceof NovemberRainStandEntity nr && nr.followedTarget() != null);
        for (int x = Mth.floor(stand.getX() - radius); x <= Mth.floor(stand.getX() + radius); x++) {
            for (int z = Mth.floor(stand.getZ() - radius); z <= Mth.floor(stand.getZ() + radius); z++) {
                Vec3 point = new Vec3(x + 0.5D, stand.getY(), z + 0.5D);
                if (point.subtract(stand.position()).horizontalDistanceSqr() > radius * radius
                        || directional && !RainShieldAbility.covers(stand, point)) {
                    continue;
                }
                int top = Mth.ceil(NovemberRainZones.top(stand, point.x, point.z)) - 1;
                wetColumn(stand, x, z, top, floor, breakSlabs);
            }
        }
    }

    private static void wetColumn(StandEntity stand, int x, int z, int top, int floor, boolean breakSlabs) {
        Level level = stand.level();
        for (int y = top; y >= floor; y--) {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            if (state.getFluidState().is(FluidTags.WATER)) {
                return;
            }
            ElementBlocks.applyWater(level, pos, stand);
            if (porous(state)) {
                BlockPos below = pos.below();
                if (!level.getFluidState(below).is(FluidTags.WATER)) {
                    ElementBlocks.applyWater(level, below, stand);
                    if (breakSlabs) {
                        RainBlocks.breakSlab(level, below, stand);
                    }
                }
                return;
            }
            if (!state.getCollisionShape(level, pos).isEmpty()) {
                if (breakSlabs) {
                    RainBlocks.breakSlab(level, pos, stand);
                }
                return;
            }
        }
    }

    static boolean porous(BlockState state) {
        return state.is(BlockTags.WOOL_CARPETS) || state.is(Blocks.MOSS_CARPET) || state.is(Blocks.SNOW)
                || state.is(BlockTags.WOOL) || state.is(BlockTags.LEAVES);
    }

    static void wetEntities(StandEntity stand, NovemberRainStandAbility rain) {
        LivingEntity protectedTarget = rain instanceof RainBarrierAbility && stand instanceof NovemberRainStandEntity nr
                ? nr.followedTarget() : null;
        if (protectedTarget != null) {
            protectedTarget.clearFire();
        }
        for (LivingEntity mob : stand.level().getEntitiesOfClass(LivingEntity.class, NovemberRainZones.bounds(stand),
                entity -> entity != protectedTarget && entity.isSensitiveToWater())) {
            if (NovemberRainZones.contains(stand, mob.position())
                    && (!(rain instanceof RainShieldAbility) || RainShieldAbility.covers(stand, mob.position()))) {
                // LivingEntity.aiStep uses this source and normal hurt immunity for vanilla rain.
                mob.hurt(mob.damageSources().drown(), 1.0F);
            }
        }
    }
}
