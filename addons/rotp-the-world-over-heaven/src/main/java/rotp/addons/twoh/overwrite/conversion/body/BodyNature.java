package rotp.addons.twoh.overwrite.conversion.body;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.MobDespawnEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.conversion.ConversionSettling;
import rotp.addons.twoh.overwrite.conversion.ConversionWalkers;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForms;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility.StandEntityPunch;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** What a being that walks about as a block withstands and what breaks it: the block it is answers for it. Portals among them. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class BodyNature {
    // The rays of Explosion.explode: how far they go at a time, what each step costs, and the strongest they set out with.
    private static final float RAY_STEP_BLOCKS = 0.3F;
    private static final float RAY_STEP_LOSS = 0.22500001F;
    private static final float STRONGEST_RAY = 1.3F;
    /** A small end portal reaches one and a half blocks from its bearer, a nether portal three up. */
    private static final double LARGEST_REACH_BLOCKS = 3;

    private BodyNature() {}

    /** Whether this hit does nothing to this being: a block has no wounds. It is mined, blown up, burnt or washed away. Both sides. */
    public static boolean withstands(LivingEntity being, DamageSource source) {
        return WalkingForms.of(being) != null && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    /**
     * A Stand's blow on a walking block breaks it if it would break that block in the world, and else only sounds on it.
     *
     * @return whether it has broken it. Server side
     */
    public static boolean isBrokenBy(StandEntity stand, WalkingBody body, DamageSource source) {
        if (!(body.being.level() instanceof ServerLevel level) || !body.isThere()) return false;
        BlockPos cell = body.cell();
        BlockState block = body.block();
        if (!StandEntityPunch.canStandBreakBlock(level, cell, block, stand)) return false;
        if (!StandEntityPunch.canStandBreakBlockByStrength(stand, block, level, cell)) {
            StandEntityPunch.playBlockHitSound(level, cell, block, stand);
            return false;
        }
        Runnable blow = () -> {
            boolean drops = true;
            if (stand.getUser() instanceof Player player) {
                block.getBlock().playerWillDestroy(level, cell, block, player);
                drops = !player.getAbilities().instabuild;
            }
            if (level.destroyBlock(cell, drops, stand)) block.getBlock().destroy(level, cell, block);
        };
        if (body.isInWorld()) blow.run();
        else BodyCell.act(body, cell, source, blow);
        return !body.isThere();
    }

    /** The middle of each cell it fills. */
    private static List<Vec3> cells(LivingEntity being) {
        PortalForm portal = PortalForms.of(being);
        return portal != null ? portal.cells(being.position(), being.getYRot()) : List.of(being.position().add(0, 0.5, 0));
    }

    private static boolean isIn(LivingEntity being, AABB cell) {
        PortalForm portal = PortalForms.of(being);
        return portal != null ? portal.space().touches(being.position(), being.getYRot(), cell) : being.getBoundingBox().intersects(cell);
    }

    /** A blast throws no block and hurts it only as far as it breaks it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlast(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        List<LivingEntity> bearers = new ArrayList<>();
        event.getAffectedEntities().removeIf(hit -> hit instanceof LivingEntity being && WalkingForms.of(being) != null && bearers.add(being));
        Explosion blast = event.getExplosion();
        for (LivingEntity bearer : bearers) {
            WalkingBody body = Walkers.bodyOf(bearer);
            // The blast finds the block of a settled one by itself.
            if (!bearer.isAlive() || body != null && body.isInWorld() || !breaks(blast, level, bearer)) continue;
            if (body == null) {
                ConversionWalkers.broken(bearer, blast.damageSource);
                continue;
            }
            BlockPos cell = body.cell();
            BodyCell.act(body, cell, blast.damageSource, () -> body.parts().forEach(part -> part.state().onExplosionHit(level, cell, blast,
                    (drop, at) -> Block.popResource(level, at, drop))));
        }
    }

    private static boolean breaks(Explosion blast, ServerLevel level, LivingEntity bearer) {
        if (blast.getBlockInteraction() != Explosion.BlockInteraction.DESTROY
                && blast.getBlockInteraction() != Explosion.BlockInteraction.DESTROY_WITH_DECAY) return false;
        BlockState block = WalkingForms.of(bearer).block();
        return cells(bearer).stream().anyMatch(cell -> reaches(blast, level, cell, block));
    }

    /** Whether a ray of this blast still has the strength to break the block when it gets there. */
    private static boolean reaches(Explosion blast, ServerLevel level, Vec3 cell, BlockState block) {
        Vec3 way = cell.subtract(blast.center());
        int steps = (int) Math.ceil(way.length() / RAY_STEP_BLOCKS);
        float power = blast.radius() * STRONGEST_RAY;
        for (int step = 0; step < steps && power > 0; step++) {
            BlockPos pos = BlockPos.containing(blast.center().add(way.scale((double) step / steps)));
            power -= cost(blast, level, pos, level.getBlockState(pos), level.getFluidState(pos)) + RAY_STEP_LOSS;
        }
        BlockPos pos = BlockPos.containing(cell);
        power -= cost(blast, level, pos, block, Fluids.EMPTY.defaultFluidState());
        return power > 0 && blast.damageCalculator.shouldBlockExplode(blast, level, pos, block, power);
    }

    private static float cost(Explosion blast, ServerLevel level, BlockPos pos, BlockState block, FluidState fluid) {
        return blast.damageCalculator.getBlockExplosionResistance(blast, level, pos, block, fluid)
                .map(resistance -> (resistance + RAY_STEP_BLOCKS) * RAY_STEP_BLOCKS).orElse(0F);
    }

    /**
     * What a piston cannot push stops it, and what it crushes is broken. Everything else it pushes like any body. One that has
     * stopped extends again when something beside it changes, as in the game.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPiston(PistonEvent.Pre event) {
        if (!event.getPistonMoveType().isExtend || !(event.getLevel() instanceof ServerLevel level)) return;
        var push = event.getStructureHelper();
        if (push == null || !push.resolve()) return;
        Direction direction = event.getDirection();
        List<BlockPos> filled = new ArrayList<>(List.of(event.getFaceOffsetPos()));
        push.getToPush().forEach(pushed -> filled.add(pushed.relative(direction)));
        List<LivingEntity> crushed = new ArrayList<>();
        for (BlockPos pos : filled) {
            AABB cell = new AABB(pos);
            for (LivingEntity bearer : level.getEntitiesOfClass(LivingEntity.class, cell.inflate(LARGEST_REACH_BLOCKS),
                    being -> being.isAlive() && WalkingForms.of(being) != null && isIn(being, cell))) {
                BlockState block = WalkingForms.of(bearer).block();
                if (!PistonBaseBlock.isPushable(block, level, pos, direction, true, direction)) {
                    event.setCanceled(true);
                    return;
                }
                if (block.getPistonPushReaction() == PushReaction.DESTROY && !crushed.contains(bearer)) crushed.add(bearer);
            }
        }
        for (LivingEntity bearer : crushed) {
            WalkingBody body = Walkers.bodyOf(bearer);
            if (body != null) BodyCell.act(body, body.cell(), (Entity) null, () -> level.destroyBlock(body.cell(), true));
        }
    }

    @SubscribeEvent
    public static void onBreathe(LivingBreatheEvent event) {
        if (WalkingForms.of(event.getEntity()) != null) event.setCanBreathe(true);
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (WalkingForms.of(event.getEntity()) != null) event.setCanceled(true);
    }

    /** No zombie drowns into another and no lightning makes a witch while they are a block. */
    @SubscribeEvent
    public static void onTurnInto(LivingConversionEvent.Pre event) {
        if (WalkingForms.of(event.getEntity()) != null) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onDespawn(MobDespawnEvent event) {
        if (WalkingForms.of(event.getEntity()) != null) event.setResult(MobDespawnEvent.Result.DENY);
    }

    /** A block sits in no boat, and whoever sits on one stands on it. */
    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (event.isMounting() && (isBody(event.getEntityMounting()) || isBody(event.getEntityBeingMounted()))) event.setCanceled(true);
    }

    private static boolean isBody(Entity entity) {
        WalkingForm form = WalkingForms.of(entity);
        return form != null && !form.isPortal();
    }

    /** The block is seen and heard breaking, and a fire going out. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity bearer = event.getEntity();
        WalkingForm form = WalkingForms.of(bearer);
        if (form == null || !(bearer.level() instanceof ServerLevel level)) return;
        ConversionSettling.liftOff(bearer);
        BodyContents.empty(bearer);
        WalkingBody body = Walkers.bodyOf(bearer);
        if (body != null && body.brokenAloud) return;
        BlockPos cell = body == null ? bearer.blockPosition() : body.cell();
        if (form.block().getBlock() instanceof BaseFireBlock) level.levelEvent(LevelEvent.SOUND_EXTINGUISH_FIRE, cell, 0);
        else level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, cell, Block.getId(form.block()));
    }
}
