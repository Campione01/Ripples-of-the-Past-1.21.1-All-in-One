package rotp.addons.twoh;

import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.common.Tags;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.stand.BlinkLanding;
import rotp.core.api.world.FinishedChunks;
import rotp.core.impl.stands._entitybase.StandEntityGrabAbility;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.powersystem.standpower.StandUtil;

public class TwohGrabBlinkAbility extends StandEntityGrabAbility {
    private static final int GRIP_TICKS = 4;
    private static final double MAX_GRIP_FLOOR_LIFT = 0.5;
    private static final ResourceLocation LEGS =
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_legs");
    private static Supplier<Settings> settings = () -> Settings.DEFAULTS;

    public record Settings(double grabBlinkRange, int grabBlinkOutTicks, int grabBlinkBackTicks,
            int grabBlinkExtraCooldownTicks, double grabBlinkLegsRange) {
        public static final Settings DEFAULTS = new Settings(15, 2, 2, 60, 25);
    }

    public TwohGrabBlinkAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
        createActionObj = BlinkGrabAction::new;
        standAutoSummonMode(AutoSummonMode.DISABLED);
    }

    public static void configure(Supplier<Settings> preferences) {
        settings = Objects.requireNonNull(preferences);
    }

    @Override
    public boolean noAdheringToUserOffset(StandPower power, StandEntity stand) {
        return blinkPerforming(stand);
    }

    @Override
    public boolean noAdheringToUserOffsetClientFallback(StandEntity stand) {
        return blinkPerforming(stand);
    }

    private static boolean blinkPerforming(StandEntity stand) {
        return stand.getCurStandAction() instanceof BlinkGrabAction action
                && action.remote && action.getPhase() == ActionPhase.PERFORM;
    }

    static double range(LivingEntity user, Settings values) {
        return TwohConfig.value(TwohConfig.CORPSE_EMPOWERMENT) && CorpsePower.partIds(user).contains(LEGS)
                ? values.grabBlinkLegsRange() : values.grabBlinkRange();
    }

    static Predicate<Entity> nativeGripFilter(StandEntity stand, LivingEntity user) {
        return candidate -> !candidate.is(user) && StandEntityPunchAbility.canStandHit(stand, candidate)
                && !(candidate instanceof LivingEntity living && (LivingComponentGrab.getEntityGrabbedBy(living) != null
                        || LivingComponentGrab.getEntityGrabbing(living) != null));
    }

    @Nullable
    static LivingEntity distantTarget(ServerLevel level, LivingEntity user, StandEntity stand, Settings values) {
        Predicate<Entity> nativeFilter = nativeGripFilter(stand, user);
        if (HitResultUtil.clipEntityLook(stand, nativeFilter, 0).getMainEntity() instanceof LivingEntity) {
            return null;
        }
        LivingEntity viewer = stand.aimsWithoutUser() ? stand : user;
        Vec3 eyes = viewer.getEyePosition();
        Vec3 end = eyes.add(viewer.getLookAngle().scale(range(user, values)));
        var block = TwohRaycast.loadedBlocks(level).clip(
                new ClipContext(eyes, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer));
        if (block.getType() == HitResult.Type.BLOCK) {
            end = block.getLocation();
        }
        var aim = TwohRaycast.clipEntities(level, viewer, eyes, end,
                entity -> entity instanceof LivingEntity && entity != user && entity != stand && entity.isPickable(),
                0.0);
        if (aim == null || !(aim.getEntity() instanceof LivingEntity target) || !nativeFilter.test(target)
                || target.getType().is(Tags.EntityTypes.BOSSES)
                || PerceptionBlockers.isBlocked(viewer, target, PerceptionBlockers.Sight.AIM)) {
            return null;
        }
        return beyondNativeGrip(user, stand, target) ? target : null;
    }

    private static boolean beyondNativeGrip(LivingEntity user, StandEntity stand, LivingEntity target) {
        AABB box = target.getBoundingBox();
        double reach = stand.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
        Vec3 eyes = stand.getEyePosition();
        if (box.distanceToSqr(eyes) <= reach * reach) {
            return false;
        }
        if (stand.isFollowingUser()) {
            Vec3 nativeBase = stand.offsetFromUser.getPosition(user);
            if (!stand.isArmsOnlyMode()) {
                nativeBase = stand.collideNextPos(nativeBase);
            }
            eyes = eyes.add(nativeBase.subtract(stand.position()));
        }
        return box.distanceToSqr(eyes) > reach * reach;
    }

    static boolean safePosition(ServerLevel level, LivingEntity entity, Vec3 position) {
        AABB box = entity.getBoundingBox().move(position.subtract(entity.position()));
        if (box.minY < level.getMinBuildHeight() || box.maxY > level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(box)) {
            return false;
        }
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX - 1.0E-7, box.maxY - 1.0E-7, box.maxZ - 1.0E-7);
        if (!FinishedChunks.areReady(level, min, max) || !level.noCollision(entity, box)
                || BlinkLanding.refusesLanding(level, entity, position)) {
            return false;
        }
        for (BlockPos occupied : BlockPos.betweenClosed(min, max)) {
            if (level.getFluidState(occupied).is(FluidTags.LAVA)) {
                return false;
            }
        }
        return true;
    }

    public static Vec3 clearGripFloor(LivingEntity target, Vec3 position) {
        Level level = target.level();
        AABB box = target.getBoundingBox().move(position.subtract(target.position()));
        AABB raised = box.move(0, MAX_GRIP_FLOOR_LIFT, 0);
        if (!level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                    BlockPos.containing(box.maxX - 1.0E-7, raised.maxY - 1.0E-7, box.maxZ - 1.0E-7))
                || !level.getBlockCollisions(target, box).iterator().hasNext()
                || level.getBlockCollisions(target, raised).iterator().hasNext()) {
            return position;
        }

        // Lower a clear copy of the box to the first collision face at its feet.
        double down = Shapes.collide(Direction.Axis.Y, raised,
                level.getBlockCollisions(target, raised.expandTowards(0, -MAX_GRIP_FLOOR_LIFT, 0)),
                -MAX_GRIP_FLOOR_LIFT);
        return position.add(0, MAX_GRIP_FLOOR_LIFT + down, 0);
    }

    static boolean safeReturn(ServerLevel level, LivingEntity target, Vec3 position) {
        if (!safePosition(level, target, position)) {
            return false;
        }
        Vec3 down = position.subtract(0, 3, 0);
        var floor = TwohRaycast.loadedBlocks(level).clip(
                new ClipContext(position.add(0, 1.0E-5, 0), down, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, target));
        return floor.getType() == HitResult.Type.BLOCK
                && !level.getFluidState(floor.getBlockPos().above()).is(FluidTags.LAVA);
    }

    static final class BlinkGrabAction extends StandEntityGrab {
        @Nullable private LivingEntity target;
        @Nullable private Vec3 originalStandPos;
        private Settings castSettings = Settings.DEFAULTS;
        private boolean remote;
        private boolean away;

        BlinkGrabAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(EntityActionInstance previous) {
            super.onActionSet(previous);
            LivingEntity user = getPowerUser();
            if (!(level() instanceof ServerLevel server) || user == null || !TwohConfig.enabled()
                    || isRestoringInputLifecycle() || !(getPerformer() instanceof StandEntity stand)) {
                return;
            }
            TwohVoice.trigger(user, TwohVoice.Trigger.GRAB);
            castSettings = settings.get();
            target = distantTarget(server, user, stand, castSettings);
            if (target != null) {
                remote = true;
                originalStandPos = stand.position();
                phasesLength.put(ActionPhase.WINDUP, castSettings.grabBlinkOutTicks());
                phasesLength.put(ActionPhase.PERFORM, GRIP_TICKS + castSettings.grabBlinkBackTicks());
                if (getPhase() == ActionPhase.WINDUP) {
                    curPhaseLength = castSettings.grabBlinkOutTicks();
                }
            }
        }

        @Override
        public void actionPerformStart() {
            if (!remote || !(level() instanceof ServerLevel level)) {
                super.actionPerformStart();
                return;
            }
            LivingEntity user = getPowerUser();
            if (!(getPerformer() instanceof StandEntity stand) || target == null || user == null
                    || target != distantTarget(level, user, stand, castSettings)) {
                forceStop();
                return;
            }
            Vec3 arrival = BlinkLanding.entityPos(stand, target, false);
            if (!safePosition(level, stand, arrival)) {
                forceStop();
                return;
            }
            away = true;
            blinkStand(stand, arrival);
            Vec3 aim = target.getBoundingBox().getCenter();
            stand.lookAt(Anchor.EYES, aim);
            stand.setYBodyRot(stand.getYRot());
            if (HitResultUtil.clipEntityLook(stand, nativeGripFilter(stand, user), 0).getMainEntity() == target) {
                super.actionPerformStart();
            }
            if (LivingComponentGrab.getEntityGrabbedBy(stand) != target) {
                blinkStand(stand, originalStandPos);
                away = false;
                forceStop();
                return;
            }
            target.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabbedPos();
        }

        @Override
        public void actionPerformEnd() {
            finishBlink();
            super.actionPerformEnd();
        }

        @Override
        public void onActionCleared(@Nullable EntityActionInstance next) {
            finishBlink();
            super.onActionCleared(next);
        }

        private void finishBlink() {
            if (!away || !(level() instanceof ServerLevel level) || !(getPerformer() instanceof StandEntity stand)) {
                return;
            }
            away = false;
            LivingEntity user = getPowerUser();
            if (user == null || !stand.isAlive() || stand.level() != user.level()) {
                return;
            }
            Vec3 front = user.position().add(Vec3.directionFromRotation(0, user.getYHeadRot()).scale(2));
            boolean frontAvailable = safePosition(level, stand, front);
            Vec3 returnPos = frontAvailable ? front : originalStandPos;
            if (LivingComponentGrab.getEntityGrabbedBy(stand) == target && target != null) {
                var grip = target.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
                grip.setGrabbedPos();
                Vec3 targetLanding = target.position().add(returnPos.subtract(stand.position()));
                if (frontAvailable) {
                    targetLanding = clearGripFloor(target, targetLanding);
                }
                if (frontAvailable && safeReturn(level, target, targetLanding)) {
                    TwohGrabBlinkSync.snap(target, targetLanding);
                    blinkStand(stand, returnPos);
                    grip.setGrabbedPos();
                } else {
                    TwohGrabBlinkSync.anchor(target, stand, target.position());
                    blinkStand(stand, returnPos);
                }
                StandPower power = StandPower.get(user);
                String name = ((StandEntityGrabAbility) ability).name();
                power.restoreAbilityCooldownWithServerTail(name, power.getAbilityCooldown(name),
                        castSettings.grabBlinkExtraCooldownTicks());
            } else {
                blinkStand(stand, returnPos);
            }
        }

        private static void blinkStand(StandEntity stand, Vec3 position) {
            TwohGrabBlinkSync.snap(stand, position);
            StandUtil.playStandEntitySound(stand, ModSoundEvents.THE_WORLD_TIME_STOP_BLINK, 1, 1);
        }

        @Override
        public void toBuf(FriendlyByteBuf buf) {
            super.toBuf(buf);
            buf.writeBoolean(remote);
        }

        @Override
        public void fromBuf(FriendlyByteBuf buf) {
            super.fromBuf(buf);
            remote = buf.readBoolean();
        }
    }
}