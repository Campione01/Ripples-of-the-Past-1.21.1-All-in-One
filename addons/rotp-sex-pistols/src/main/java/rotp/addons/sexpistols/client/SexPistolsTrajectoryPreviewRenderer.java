package rotp.addons.sexpistols.client;

import static rotp.addons.sexpistols.client.SexPistolsTrajectoryPreviewRenderer.MAX_RENDER_SEGMENT_LENGTH;
import static rotp.addons.sexpistols.client.SexPistolsTrajectoryPreviewRenderer.MAX_SIMULATION_STEPS;
import static rotp.addons.sexpistols.client.SexPistolsTrajectoryPreviewRenderer.RICOCHET_MIN_SPEED_SQR;
import static rotp.addons.sexpistols.client.SexPistolsTrajectoryPreviewRenderer.RICOCHET_SURFACE_OFFSET;
import static rotp.addons.sexpistols.client.SexPistolsTrajectoryPreviewRenderer.RICOCHET_TRAVEL_BIAS;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.joml.Matrix4f;

import rotp.core.api.entity.TargetContacts;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.powersystem.standpower.StandPower;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.sexpistols.SexPistolsIds;
import rotp.addons.sexpistols.client.RevolverTrajectory.TrajectoryPath;
import rotp.addons.sexpistols.content.revolver.entity.RevolverBulletEntity;
import rotp.addons.sexpistols.content.revolver.item.RevolverItem;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsAim;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsCoordinator;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsEntity;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsTargetMode;
import rotp.addons.sexpistols.registry.SexPistolsEntities;
import rotp.addons.sexpistols.registry.SexPistolsAttachments;
import rotp.addons.sexpistols.registry.SexPistolsStands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(
        modid = SexPistolsIds.MOD_ID,
        value = Dist.CLIENT)
public final class SexPistolsTrajectoryPreviewRenderer {
    public static final int MAX_SIMULATION_STEPS = 120;
    public static final double MAX_RENDER_SEGMENT_LENGTH = 0.35D;
    public static final double LIVE_PROJECTILE_RANGE = 128.0D;
    public static final double RICOCHET_MIN_SPEED_SQR = 0.04D;
    public static final double RICOCHET_SURFACE_OFFSET = 0.18D;
    public static final double RICOCHET_TRAVEL_BIAS = 0.06D;

    private static final float HELD_LINE_WIDTH = 2.4F;
    private static final float LIVE_LINE_WIDTH = 1.8F;

    private SexPistolsTrajectoryPreviewRenderer() {}

    // AFTER_LEVEL has popped the camera turn. Both late passes supply camera-relative vertices.
    static PoseStack afterLevelPose(Matrix4f modelView) {
        PoseStack pose = new PoseStack();
        pose.mulPose(modelView);
        return pose;
    }

    @SubscribeEvent
    public static void renderTrajectory(
            RenderLevelStageEvent event) {
        if (event.getStage()
                != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null
                || level == null
                || !shouldRender(player)) {
            return;
        }

        SexPistolsCoordinator coordinator =
                SexPistolsAttachments.coordinator(player);
        SexPistolsClientConfigSnapshot.Snapshot previewConfig =
                SexPistolsClientConfigSnapshot.snapshot();
        List<SexPistolsEntity> members = RevolverTrajectory.members(
                level, player, coordinator);
        float partialTick = event.getPartialTick()
                .getGameTimeDeltaPartialTick(true);
        List<TrajectoryPath> paths = new ArrayList<>();
        RevolverTrajectory held = RevolverTrajectory.heldSpec(player, partialTick, previewConfig.maxRicochetCount());
        if (held != null) {
            addPath(paths, held.simulate(level, player, coordinator, members, previewConfig, HELD_LINE_WIDTH, 1.0F));
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof RevolverBulletEntity bullet
                    && bullet.isAlive()
                    && bullet.distanceToSqr(player)
                            <= LIVE_PROJECTILE_RANGE
                                    * LIVE_PROJECTILE_RANGE) {
                Vec3 motion = bullet.getDeltaMovement();
                if (motion.lengthSqr() < RevolverTrajectory.MIN_MOTION_SQR) {
                    continue;
                }
                var live = new RevolverTrajectory(bullet.position(), bullet.getPosition(ClientUtil.partialTick(bullet)),
                        motion, bullet.isNoGravity() ? 0 : bullet.ballisticGravity(), bullet.ballisticDrag(),
                        previewConfig.maxRicochetCount(), bullet.ricochetCount(), bullet);
                LivingEntity shooter = bullet.getOwner();
                var swarm = shooter == player ? coordinator
                        : shooter != null && shooter.hasData(SexPistolsAttachments.SEX_PISTOLS_COORDINATOR)
                                ? SexPistolsAttachments.coordinator(shooter) : null;
                var scouts = shooter == player ? members : swarm == null ? List.<SexPistolsEntity>of()
                        : RevolverTrajectory.members(level, shooter, swarm);
                addPath(paths, live.simulate(level, shooter, swarm, scouts, previewConfig, LIVE_LINE_WIDTH, 0.8F));
            }
        }
        if (paths.isEmpty()) {
            return;
        }

        PoseStack poseStack = afterLevelPose(event.getModelViewMatrix());
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers =
                minecraft.renderBuffers().bufferSource();
        int segmentCount = 0;
        int ricochets = 0;
        int redirects = 0;
        for (TrajectoryPath path : paths) {
            segmentCount += Math.max(0, path.points().size() - 1);
            ricochets += path.ricochets();
            redirects += path.memberRedirects();
            renderPath(poseStack, buffers, path, camera);
        }
        SexPistolsPresentationDiagnostics.recordTrajectory(
                paths.size(), segmentCount, ricochets, redirects);
    }

    private static boolean shouldRender(LocalPlayer player) {
        StandPower standPower = StandPower.get(player);
        return standPower != null
                && standPower.getPowerType()
                        == SexPistolsStands.SEX_PISTOLS.get()
                && player.hasData(
                        SexPistolsAttachments
                                .SEX_PISTOLS_COORDINATOR)
                && SexPistolsAttachments.coordinator(player)
                        .trajectoryVision();
    }

    private static void addPath(
            List<TrajectoryPath> paths, TrajectoryPath path) {
        if (path.points().size() > 1) {
            paths.add(path);
        }
    }

    private static void renderPath(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            TrajectoryPath path,
            Vec3 camera) {
        rotp.core.client.postfx.SceneDepth.restoreMainDepth();
        RenderType renderType = RenderType.debugLineStrip(
                path.lineWidth());
        VertexConsumer vertices = buffers.getBuffer(renderType);
        PoseStack.Pose pose = poseStack.last();
        int last = path.points().size() - 1;
        for (int index = 0; index <= last; index++) {
            Vec3 point = path.points().get(index);
            Vec3 normal = index < last
                    ? path.points().get(index + 1).subtract(point)
                    : point.subtract(path.points().get(index - 1));
            if (normal.lengthSqr() < 1.0E-7D) {
                normal = new Vec3(0.0D, 1.0D, 0.0D);
            }
            else {
                normal = normal.normalize();
            }
            float progress = last > 0
                    ? (float) index / last
                    : 0.0F;
            int alpha = Math.max(
                    12,
                    (int) (107.0F
                            * (1.0F - progress * 0.7F)
                            * path.alphaScale()));
            vertices.addVertex(
                            pose,
                            (float) (point.x - camera.x),
                            (float) (point.y - camera.y),
                            (float) (point.z - camera.z))
                    .setColor(232, 145, 250, alpha)
                    .setNormal(
                            pose,
                            (float) normal.x,
                            (float) normal.y,
                            (float) normal.z);
        }
        buffers.endBatch(renderType);
    }
}

// Keep the flight calculation independent of the camera and the render thread.
record RevolverTrajectory(Vec3 start, Vec3 visualStart, Vec3 motion, double gravity,
        double drag, int maxRicochets, int initialRicochets, RevolverBulletEntity bullet) {
    static final double MIN_MOTION_SQR = 1.0E-4D;

    static RevolverTrajectory heldSpec(
            Player player,
            float partialTick,
            int maxRicochetCount) {
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof RevolverItem)) {
            stack = player.getOffhandItem();
        }
        if (!(stack.getItem() instanceof RevolverItem)) {
            return null;
        }
        Vec3 direction = Vec3.directionFromRotation(player.getXRot(), player.getYRot()).normalize();
        Vec3 start = player.getEyePosition().add(player.getLookAngle().scale(0.45D));
        Vec3 visualStart = RevolverMuzzle.of(player, direction, RevolverItem.state(stack).aiming(), partialTick).position();
        return new RevolverTrajectory(
                start, visualStart,
                direction.scale(((RevolverItem) stack.getItem())
                        .stats().bulletSpeed()),
                0.0D,
                RevolverBulletEntity.DRAG,
                maxRicochetCount,
                0, null);
    }

    static List<SexPistolsEntity> members(
            Level level,
            LivingEntity owner,
            SexPistolsCoordinator coordinator) {
        List<SexPistolsEntity> members = new ArrayList<>();
        for (int number : SexPistolsIds.SEX_PISTOLS_NUMBERS) {
            Entity entity = level.getEntity(
                    coordinator.childEntityId(number));
            if (entity instanceof SexPistolsEntity member
                    && member.getMemberNumber() == number && coordinator.owns(number, member.getUUID())
                    && member.getSwarmOwner() == owner) {
                members.add(member);
            }
        }
        return members;
    }

    TrajectoryPath simulate(
            Level level,
            LivingEntity owner,
            SexPistolsCoordinator coordinator,
            List<SexPistolsEntity> members,
            SexPistolsClientConfigSnapshot.Snapshot previewConfig,
            float lineWidth,
            float alphaScale) {
        List<Vec3> points = new ArrayList<>();
        Vec3 position = start;
        Vec3 motion = this.motion;
        double gravity = this.gravity;
        Entity context = bullet != null ? bullet : owner;
        int used = 0;
        UUID previous = null;
        LivingEntity locked = coordinator != null && coordinator.targetMode() == SexPistolsTargetMode.AIM
                ? SexPistolsAim.findAimTarget(owner) : null;
        int ricochets = initialRicochets;
        int memberRedirects = 0;
        points.add(visualStart);
        for (int step = 0; step < MAX_SIMULATION_STEPS && motion.lengthSqr() >= MIN_MOTION_SQR;) {
            Vec3 next = position.add(motion);
            BlockHitResult blockHit = level.clip(new ClipContext(
                    position, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, context));
            int mask = used;
            boolean deflected = mask != 0 || ricochets > 0 || bullet != null && bullet.canHitOwner();
            var hit = TargetContacts.projectileRay(level, bullet, position, blockHit.getLocation(),
                    new AABB(position, next).inflate(1.0D), 0.3F * (bullet == null ? 1 : bullet.getSizeScale()),
                    (contact, body) -> eligible(owner, members, mask, deflected, contact, body)).orElse(null);
            if (hit != null) {
                if (!(hit.contact() instanceof SexPistolsEntity member)) {
                    appendSegment(points, hit.hitPoint());
                    break;
                }
                // Ordinary projectile hits report the entity position to the kick, not the box entry.
                Vec3 bend = member.position();
                appendSegment(points, bend);
                used |= 1 << SexPistolsEntities.slotForNumber(member.getMemberNumber());
                var kick = RevolverBulletEntity.Kick.choose(level, owner, coordinator, context, member, bend,
                        motion, used, previous, locked, members, previewConfig.targetSearchRange(),
                        previewConfig.transferAssistRange(), false);
                locked = kick.target();
                previous = member.getUUID();
                motion = kick.movement();
                position = kick.exit();
                appendSegment(points, position);
                memberRedirects++;
                continue;
            }
            if (blockHit.getType() != HitResult.Type.MISS) {
                appendSegment(points, blockHit.getLocation());
                RicochetResult ricochet = ricochets < maxRicochets && motion.lengthSqr() >= RICOCHET_MIN_SPEED_SQR
                        ? tryRicochet(
                                level,
                                context,
                                motion,
                                blockHit,
                                previewConfig.bulletDestroysBlocks())
                        : null;
                if (ricochet == null) {
                    break;
                }
                ricochets++;
                appendSegment(points, ricochet.position);
                position = ricochet.position;
                motion = ricochet.motion;
                gravity = RevolverBulletEntity.EFFECTIVE_GRAVITY;
                next = position.add(motion);
            }
            step++;
            // The first straight leg joins the visible muzzle to the first physical hit.
            if (points.size() > 1 || gravity != 0) {
                appendSegment(points, next);
            }
            position = next;
            motion = motion.subtract(0.0D, gravity, 0.0D).scale(drag);
        }
        if (points.size() == 1) {
            appendSegment(points, position);
        }
        return new TrajectoryPath(
                points,
                lineWidth,
                alphaScale,
                Math.max(0, ricochets - initialRicochets),
                memberRedirects);
    }

    private static boolean eligible(LivingEntity owner, List<SexPistolsEntity> members, int used,
            boolean deflected, Entity contact, Entity body) {
        if (contact instanceof SexPistolsEntity member) {
            int slot = SexPistolsEntities.slotForNumber(member.getMemberNumber());
            return slot >= 0 && (used & 1 << slot) == 0 && members.contains(member) && member.canRedirectBullet();
        }
        if (!contact.canBeHitByProjectile() || !body.isAlive() || body.isSpectator()) return false;
        if (owner == null) return true;
        if (body == owner) return deflected;
        if (contact instanceof Projectile shot && shot.getOwner() == owner) return false;
        return !(body instanceof LivingEntity living) || JojoModUtil.canAttackAsIn116(owner, living);
    }

    private static RicochetResult tryRicochet(
            Level level,
            Entity context,
            Vec3 motion,
            BlockHitResult hit,
            boolean bulletDestroysBlocks) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        float hardness = state.getDestroySpeed(level, pos);
        ImpactTier tier = classifyImpact(
                level, context, pos, state, hardness);
        if (!bulletDestroysBlocks
                && (tier == ImpactTier.FRAGILE_BREAK
                        || tier == ImpactTier.SOFT_BREAK)) {
            tier = ImpactTier.HARD_SURFACE;
        }
        if (tier == ImpactTier.FORCED_RICOCHET) {
            return ricochetFrom(hit, motion, 0.88D);
        }
        if (tier == ImpactTier.HARD_SURFACE
                && shouldRicochetOnHardSurface(
                        level, context, pos, state, motion,
                        hit.getDirection())) {
            return ricochetFrom(hit, motion, 0.72D);
        }
        return null;
    }

    private static RicochetResult ricochetFrom(
            BlockHitResult hit,
            Vec3 motion,
            double speedScale) {
        Vec3 normal = directionVector(hit.getDirection());
        Vec3 reflected = motion.subtract(
                normal.scale(2.0D * motion.dot(normal)));
        if (reflected.lengthSqr() < 1.0E-7D) {
            return null;
        }
        Vec3 bounced = reflected.normalize().scale(
                Math.max(
                        Math.sqrt(RICOCHET_MIN_SPEED_SQR),
                        motion.length() * speedScale));
        if (bounced.lengthSqr() < RICOCHET_MIN_SPEED_SQR) {
            return null;
        }
        Vec3 position = hit.getLocation()
                .add(normal.scale(RICOCHET_SURFACE_OFFSET))
                .add(bounced.normalize().scale(
                        RICOCHET_TRAVEL_BIAS));
        return new RicochetResult(position, bounced);
    }

    private static ImpactTier classifyImpact(
            Level level,
            Entity context,
            BlockPos pos,
            BlockState state,
            float hardness) {
        if (hardness < 0.0F || isAlwaysRicochetBlock(state)) {
            return ImpactTier.FORCED_RICOCHET;
        }
        SoundType sound = state.getSoundType(level, pos, context);
        boolean hard = sound == SoundType.METAL
                || sound == SoundType.STONE;
        if (sound == SoundType.GLASS
                || state.is(BlockTags.LEAVES)
                || !hard && hardness <= 0.35F) {
            return ImpactTier.FRAGILE_BREAK;
        }
        if (hard) {
            return ImpactTier.HARD_SURFACE;
        }
        if (hardness <= 1.2F
                || hardness <= 2.4F
                        && state.getFluidState().isEmpty()) {
            return ImpactTier.SOFT_BREAK;
        }
        return ImpactTier.HARD_SURFACE;
    }

    private static boolean shouldRicochetOnHardSurface(
            Level level,
            Entity context,
            BlockPos pos,
            BlockState state,
            Vec3 motion,
            Direction face) {
        if (motion.lengthSqr() < 1.0E-6D) {
            return false;
        }
        double incidence = Math.abs(
                motion.normalize().dot(directionVector(face)));
        SoundType sound = state.getSoundType(level, pos, context);
        double threshold = sound == SoundType.METAL
                ? 0.42D
                : 0.36D;
        return incidence < threshold;
    }

    private static boolean isAlwaysRicochetBlock(BlockState state) {
        return state.is(Blocks.BEDROCK)
                || state.is(Blocks.OBSIDIAN)
                || state.is(Blocks.CRYING_OBSIDIAN)
                || state.is(Blocks.ANVIL)
                || state.is(Blocks.CHIPPED_ANVIL)
                || state.is(Blocks.DAMAGED_ANVIL);
    }

    private static Vec3 directionVector(Direction direction) {
        return new Vec3(
                direction.getStepX(),
                direction.getStepY(),
                direction.getStepZ());
    }

    private static void appendSegment(List<Vec3> points, Vec3 end) {
        Vec3 start = points.getLast();
        Vec3 segment = end.subtract(start);
        double length = segment.length();
        if (length < 1.0E-6D) {
            return;
        }
        int subdivisions = Math.max(
                1,
                (int) Math.ceil(
                        length / MAX_RENDER_SEGMENT_LENGTH));
        for (int index = 1; index < subdivisions; index++) {
            points.add(start.add(segment.scale(
                    (double) index / subdivisions)));
        }
        points.add(end);
    }

    record TrajectoryPath(
            List<Vec3> points,
            float lineWidth,
            float alphaScale,
            int ricochets,
            int memberRedirects) {}

    private record RicochetResult(Vec3 position, Vec3 motion) {}

    private enum ImpactTier {
        FRAGILE_BREAK,
        SOFT_BREAK,
        HARD_SURFACE,
        FORCED_RICOCHET
    }
}
