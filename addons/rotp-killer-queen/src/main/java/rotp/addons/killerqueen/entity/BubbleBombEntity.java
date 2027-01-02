package rotp.addons.killerqueen.entity;

import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.client.ClientProxy;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.util.functions.JojoModUtil;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.KillerQueenConfig;
import rotp.addons.killerqueen.network.BubbleBombPathBreakPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class BubbleBombEntity
        extends KillerQueenBombProjectile {
    /** How far ahead of the bubble, along the user's crosshair line, it is drawn to (owner: the user steers it). */
    public static final double LEAD_BLOCKS = 3.0D;
    /** The most it turns in a tick: it drifts round, as air does, and never snaps onto the crosshair. */
    public static final double MAX_TURN_DEGREES = 4.0D;

    // the press that launched it, while its key is held; not saved: after a reload it only drifts
    @Nullable
    private HeldInput steering;
    private boolean clientRevealed;

    public BubbleBombEntity(
            EntityType<? extends BubbleBombEntity> type,
            Level level) {
        super(type, level);
    }

    public BubbleBombEntity(
            ServerPlayer owner,
            StandEntity stand,
            Level level) {
        super(
                KillerQueenAddon.BUBBLE_BOMB_ENTITY.get(),
                owner,
                stand,
                level);
    }

    /** The user steers it with his crosshair for as long as he holds the key that launched it. */
    public void steerWhileHeld(HeldInput press) {
        steering = press;
    }

    public boolean isSteered() {
        return steering != null;
    }

    public boolean visibleTo(@Nullable Player viewer) {
        return viewer != null && BubbleBombVisibility.visibleTo(isOwnedBy(viewer.getUUID()), standVisibleTo(viewer),
                BubbleBombSettings.visibleToOthers(), clientRevealed);
    }

    public void setClientRevealed(boolean revealed) {
        clientRevealed = revealed;
        prevRevealFade = revealFade;
        revealFade = BubbleBombVisibility.nextRevealFade(revealFade, revealed);
    }

    // client only: how far a bubble seen only while revealed has faded in, so a reveal that flickers (rain) does not blink
    private float revealFade;
    private float prevRevealFade;

    /** The alpha this viewer draws the bubble at: whole when he always sees it, else its reveal fade. */
    public float viewerAlpha(@Nullable Player viewer, float partialTick) {
        if (viewer == null) {
            return 0.0F;
        }
        boolean seesStands = standVisibleTo(viewer);
        return BubbleBombVisibility.viewerAlpha(
                BubbleBombVisibility.visibleTo(isOwnedBy(viewer.getUUID()), seesStands, BubbleBombSettings.visibleToOthers(), false),
                seesStands, Mth.lerp(partialTick, prevRevealFade, revealFade));
    }

    @Override
    public boolean isPickable() {
        return super.isPickable() && (!level().isClientSide() || visibleTo(ClientProxy.getClientPlayer()));
    }

    @Override
    public boolean isCurrentlyGlowing() {
        return false;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    protected void doWaterSplashEffect() {
        // A crossing can reveal the bubble through the fluid itself without a splash or an entry sound.
    }

    @Override
    public void tick() {
        if (steering != null && level() instanceof ServerLevel && !isRemoved()) {
            if (getOwner() instanceof ServerPlayer user && AbilityInput.isHeldByKey(user, steering)) {
                LivingEntity looker = ActionTargetRange.standLooker(user);
                Vec3 turned = steer(getDeltaMovement(), position(), looker.getEyePosition(), looker.getLookAngle());
                if (!turned.equals(getDeltaMovement())) {
                    setDeltaMovement(turned);
                    hasImpulse = true;
                }
            }
            else {
                // let go: it drifts on the way it was going, and is not taken up again
                steering = null;
            }
        }
        super.tick();
    }

    @Override
    protected void checkHit() {
        if (!(level() instanceof ServerLevel level) || !(getOwner() instanceof ServerPlayer owner)
                || !KillerQueenConfig.bubblePathBreaksBlocks()) {
            super.checkHit();
            return;
        }
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        Set<BlockPos> attempted = hit instanceof BlockHitResult && hit.getType() != HitResult.Type.MISS
                ? new HashSet<>() : Set.of();
        while (!isRemoved() && hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
            if (!(hit instanceof BlockHitResult blockHit) || !attempted.add(blockHit.getBlockPos())
                    || !breakPathBlock(level, owner, blockHit)) {
                onHit(hit);
                return;
            }
            // Test the same sweep again with this block gone, so a later block or entity still gets its turn.
            hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        }
    }

    private boolean breakPathBlock(ServerLevel level, ServerPlayer owner, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0F) {
            return false;
        }
        Explosion.BlockInteraction interaction = level.getGameRules().getBoolean(GameRules.RULE_TNT_EXPLOSION_DROP_DECAY)
                ? Explosion.BlockInteraction.DESTROY_WITH_DECAY : Explosion.BlockInteraction.DESTROY;
        Vec3 at = hit.getLocation();
        Explosion blast = new Explosion(level, this, at.x, at.y, at.z, KillerQueenConfig.BUBBLE_PATH_TNT_POWER, false, interaction);
        if (!(state.getExplosionResistance(level, pos, blast) <= KillerQueenConfig.bubblePathMaxBlastResistance())
                || !JojoModUtil.canEntityDestroy(level, pos, state, owner)
                || NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, owner)).isCanceled()
                || level.getBlockState(pos) != state
                || !StandBlockBreaking.hit(level, pos, owner)) {
            return false;
        }
        // Run the block's explosion loot and removal, without detonating or damaging entities.
        state.onExplosionHit(level, pos, blast, (stack, dropPos) -> Block.popResource(level, dropPos, stack));
        if (level.getBlockState(pos).is(state.getBlock())) {
            return false;
        }
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty() && level.getBlockState(pos).isAir()) {
            level.setBlock(pos, fluid.createLegacyBlock(), Block.UPDATE_ALL);
        }
        Vec3 centre = Vec3.atCenterOf(pos);
        PacketDistributor.sendToPlayersNear(level, null, centre.x, centre.y, centre.z, 64.0D,
                new BubbleBombPathBreakPayload(getUUID(), pos, Block.getId(state)));
        return true;
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        if (level() instanceof ServerLevel && !isRemoved()) {
            setPos(hit.getLocation());
        }
        super.onHitBlock(hit);
    }

    @Override
    protected boolean destroyBlock(BlockHitResult hit) {
        // Only the checked sweep can break a block. A terminal impact never breaks it a second way.
        return false;
    }

    @Override
    protected void moveProjectile() {
        if (!isRemoved()) {
            super.moveProjectile();
        }
    }

    /**
     * The motion turned toward the user's crosshair line, at a point {@link #LEAD_BLOCKS} ahead of the bubble along it, by
     * at most {@link #MAX_TURN_DEGREES}; the speed is kept.
     */
    public static Vec3 steer(Vec3 motion, Vec3 at, Vec3 eyes, Vec3 look) {
        double speed = motion.length();
        if (speed < 1.0E-6D || look.lengthSqr() < 1.0E-6D) {
            return motion;
        }
        Vec3 line = look.normalize();
        double along = Math.max(at.subtract(eyes).dot(line), 0.0D) + LEAD_BLOCKS;
        Vec3 goal = eyes.add(line.scale(along)).subtract(at);
        if (goal.lengthSqr() < 1.0E-6D) {
            return motion;
        }
        Vec3 from = motion.normalize();
        Vec3 to = goal.normalize();
        double angle = Math.acos(Mth.clamp(from.dot(to), -1.0D, 1.0D));
        double max = Math.toRadians(MAX_TURN_DEGREES);
        if (angle <= max) {
            return to.scale(speed);
        }
        double sin = Math.sin(angle);
        Vec3 direction;
        if (sin < 1.0E-4D) {
            // straight behind: turn round over the side
            Vec3 side = from.cross(Math.abs(from.y) < 0.9D ? new Vec3(0.0D, 1.0D, 0.0D) : new Vec3(1.0D, 0.0D, 0.0D))
                    .normalize();
            direction = from.scale(Math.cos(max)).add(side.scale(Math.sin(max)));
        }
        else {
            direction = from.scale(Math.sin(angle - max) / sin).add(to.scale(Math.sin(max) / sin));
        }
        return direction.normalize().scale(speed);
    }
}
