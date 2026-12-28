package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;

import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.util.functions.JojoModUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import static rotp.addons.twoh.TwohTuning.*;

import net.minecraft.world.phys.AABB;

public final class TwohKnifeAttack extends TwohAttacks.CastAbility {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<List<Long>>> KNIFE_RECHARGE_TIMES =
            ATTACHMENTS.register("knife_recharge_times", () -> AttachmentType.<List<Long>>builder(() -> List.of())
                    .serialize(Codec.LONG.listOf(0, KNIFE_CHARGES)).copyOnDeath().build());

    private final boolean volley;

    TwohKnifeAttack(AbilityType<?> type, AbilityId id, boolean volley) {
        super(type, id, ability -> new KnifeAction(ability, volley), volley ? "knife_volley" : "knife_throw",
                StandPart.ARMS, KNIFE_WINDUP,
                volley ? (KNIFE_CHARGES - 1) * KNIFE_VOLLEY_INTERVAL + 1 : 1,
                KNIFE_RECOVERY, volley ? VOLLEY_COOLDOWN : 0);
        this.volley = volley;
    }

    static void register(IEventBus bus) {
        ATTACHMENTS.register(bus);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        if (!check.isPositive() || volley) {
            return check;
        }
        LivingEntity user = context.getUser();
        return ConditionCheck.noMessage(user.level().isClientSide() || coolingKnives(user) < KNIFE_CHARGES);
    }

    private static int coolingKnives(LivingEntity user) {
        long now = user.level().getGameTime();
        int count = 0;
        for (long readyAt : user.getData(KNIFE_RECHARGE_TIMES)) {
            if (readyAt > now) {
                ++count;
            }
        }
        return count;
    }

    private static void beginKnifeRecharge(LivingEntity user) {
        long now = user.level().getGameTime();
        List<Long> pending = new ArrayList<>(KNIFE_CHARGES);
        for (long readyAt : user.getData(KNIFE_RECHARGE_TIMES)) {
            if (readyAt > now) {
                pending.add(readyAt);
            }
        }
        pending.add(now + KNIFE_RECHARGE);
        user.setData(KNIFE_RECHARGE_TIMES, List.copyOf(pending));
        if (pending.size() == KNIFE_CHARGES) {
            int ticksUntilReady = pending.stream().mapToInt(readyAt -> (int) (readyAt - now)).min().orElse(KNIFE_RECHARGE);
            StandPower.get(user).setAbilityCooldown("knife_attack", ticksUntilReady);
        }
    }

    private static final class KnifeAction extends EntityActionInstance {
        private final boolean volley;
        private boolean started;

        private KnifeAction(EntityActionType ability, boolean volley) {
            super(ability);
            this.volley = volley;
        }

        @Override
        public void actionPerformStart() {
            LivingEntity user = getPowerUser();
            if (!(level() instanceof ServerLevel server) || !(getPerformer() instanceof StandEntity stand)
                    || !TwohAttacks.activeStand(user, stand)) {
                return;
            }
            if (!volley && coolingKnives(user) >= KNIFE_CHARGES) {
                startRecovery();
                return;
            }
            started = throwKnife(server, user, stand);
            if (started) {
                if (!volley) {
                    beginKnifeRecharge(user);
                }
                TwohVoice.trigger(user, TwohVoice.Trigger.KNIVES);
            }
        }

        @Override
        public void actionTick() {
            int phaseTick = (int) getPhaseTick();
            LivingEntity user = getPowerUser();
            if (volley && started && getPhase() == ActionPhase.PERFORM && phaseTick > 0
                    && phaseTick % KNIFE_VOLLEY_INTERVAL == 0 && level() instanceof ServerLevel server
                    && getPerformer() instanceof StandEntity stand && TwohAttacks.activeStand(user, stand)) {
                throwKnife(server, user, stand);
            }
        }

        private boolean throwKnife(ServerLevel level, LivingEntity user, StandEntity stand) {
            LivingEntity aim = stand.aimsWithoutUser() ? stand : user;
            LivingEntity target = TwohAttacks.lookedAt(aim, stand, KNIFE_AIM_RANGE);
            Vec3 from = stand.getEyePosition().subtract(0, 0.3, 0);
            Vec3 point = target != null ? target.getBoundingBox().getCenter()
                    : aim.getEyePosition().add(aim.getLookAngle().scale(KNIFE_AIM_RANGE));
            Vec3 direction = point.subtract(from).normalize();
            SummonedKnife knife = new SummonedKnife(level, user, stand, target);
            knife.setPos(from);
            knife.shoot(direction.x, direction.y, direction.z, KNIFE_SPEED, 0);
            if (!level.addFreshEntity(knife)) {
                return false;
            }
            StandUtil.playStandEntitySound(stand, ModSoundEvents.KNIFE_THROW, 0.65F, 1.0F);
            return true;
        }
    }

    static void zeroInRegion(ServerLevel level, AABB region, LivingEntity requiem, Set<UUID> authors) {
        for (SummonedKnife knife : level.getEntitiesOfClass(SummonedKnife.class, region)) {
            if (!ZeroingContest.mayStop(requiem, knife.creatorId, () -> knife.isAimedAt(level, requiem))) continue;
            authors.add(knife.creatorId);
            knife.discard();
        }
    }

    static @Nullable Vec3 releaseMotion(KnifeEntity knife, LivingEntity user, StandEntity stand, Vec3 motion) {
        if (knife instanceof SummonedKnife summoned) {
            if (summoned.stand != stand || !summoned.creatorId.equals(user.getUUID())
                    || summoned.deferredEntityHit || summoned.temporarilyGrounded) {
                return null;
            }
            if (summoned.pausedFlight != null) {
                return summoned.pausedFlight;
            }
        }
        return motion;
    }

    static void release(KnifeEntity knife, boolean inOwnStop) {
        if (knife instanceof SummonedKnife summoned) {
            // Neither the first throw's homing nor the next natural thaw may override the new aim.
            summoned.targetId = null;
            summoned.pausedFlight = null;
        }
        if (inOwnStop) {
            knife.setTimeStopFlightTicks(KNIFE_TIME_STOP_FLIGHT_TICKS);
        }
    }

    private static final class SummonedKnife extends KnifeEntity {
        private final StandEntity stand;
        private final UUID creatorId;
        @Nullable private UUID targetId;
        private int flightTicks;
        private boolean tickingKnife;
        private boolean temporarilyGrounded;
        private boolean deferredEntityHit;
        @Nullable private Vec3 pausedFlight;

        private SummonedKnife(ServerLevel level, LivingEntity user, StandEntity stand, @Nullable LivingEntity target) {
            super(level, user, new ItemStack(ModItems.KNIFE.get()));
            this.stand = stand;
            this.creatorId = user.getUUID();
            this.targetId = target == null ? null : target.getUUID();
            this.pickup = Pickup.DISALLOWED;
            setBaseDamage(KNIFE_BASE_DAMAGE);
            setTimeStopFlightTicks(KNIFE_TIME_STOP_FLIGHT_TICKS);
        }

        @Override
        public boolean shouldBeSaved() {
            return false;
        }

        @Override
        public void tick() {
            if (flightTicks >= KNIFE_FLIGHT_TICKS || !TwohAttacks.activeStand(stand.getUser(), stand)) {
                discard();
                return;
            }

            // The owner's absolute stop keeps ticking this knife after its free flight. KnifeEntity
            // then zeros its velocity, but only saves motion for a deferred entity hit.
            if (level() instanceof ServerLevel server && !canMoveThisTick(server)) {
                if (!inGround && !deferredEntityHit && pausedFlight == null && inOwnersAbsoluteStop(server)) {
                    pausedFlight = getDeltaMovement();
                    hasImpulse = true;
                }
                super.tick();
                return;
            }
            ++flightTicks;
            deferredEntityHit = false;
            if (pausedFlight != null) {
                if (!inGround) {
                    setDeltaMovement(pausedFlight);
                    hasImpulse = true;
                }
                pausedFlight = null;
            }

            if (!inGround && targetId != null && level() instanceof ServerLevel server
                    && server.getEntity(targetId) instanceof LivingEntity target && TwohAttacks.canAffect(stand, target)
                    && target.distanceToSqr(this) <= KNIFE_AIM_RANGE * KNIFE_AIM_RANGE) {
                Vec3 velocity = getDeltaMovement();
                Vec3 seek = target.getBoundingBox().getCenter().subtract(position()).normalize();
                setDeltaMovement(velocity.normalize().lerp(seek, KNIFE_HOMING_WEIGHT).normalize().scale(velocity.length()));
            }

            tickingKnife = true;
            try {
                super.tick();
                if (temporarilyGrounded && !isRemoved() && level() instanceof ServerLevel server) {
                    BlockHitResult hit = server.clip(new ClipContext(position(), position().add(getDeltaMovement()),
                            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, this));
                    if (hit.getType() == HitResult.Type.BLOCK) {
                        cutSoftBlock(server, hit.getBlockPos(), server.getBlockState(hit.getBlockPos()));
                    }
                }
            }
            finally {
                tickingKnife = false;
                if (temporarilyGrounded) {
                    temporarilyGrounded = false;
                    inGround = false;
                }
            }
        }

        private boolean isAimedAt(ServerLevel level, LivingEntity being) {
            return !inGround && (targetId != null && ZeroingContest.isHimOrHisStand(being, level.getEntity(targetId))
                    || ZeroingContest.reaches(being, this::fliesInto));
        }

        private boolean fliesInto(AABB box) {
            Vec3 motion = pausedFlight != null ? pausedFlight : getDeltaMovement();
            AABB near = box.inflate(1);
            return near.contains(position())
                    || near.clip(position(), position().add(motion.scale(KNIFE_FLIGHT_TICKS - flightTicks))).isPresent();
        }

        private boolean canMoveThisTick(ServerLevel level) {
            return canMoveInStoppedTime()
                    || !level.getData(ModDataAttachmentTypes.TIME_STOP.get()).isTimeStopped(this);
        }

        private boolean inOwnersAbsoluteStop(ServerLevel level) {
            Entity owner = getOwner();
            return owner != null && level.getData(ModDataAttachmentTypes.TIME_STOP.get()).getInstances().stream()
                    .anyMatch(stop -> stop.absolute() && stop.isActive() && stop.userId() == owner.getId()
                            && stop.covers(chunkPosition()));
        }

        @Override
        protected void onHitEntity(EntityHitResult hit) {
            super.onHitEntity(hit);
            deferredEntityHit = level() instanceof ServerLevel server && !canMoveThisTick(server);
        }

        @Override
        protected boolean canHitEntity(Entity entity) {
            return super.canHitEntity(entity) && (!(entity instanceof LivingEntity living) || TwohAttacks.canAffect(stand, living));
        }

        @Override
        protected void doPostHurtEffects(LivingEntity target) {
            super.doPostHurtEffects(target);
            if (target.isAlive()) {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, KNIFE_SLOWNESS_TICKS, KNIFE_SLOWNESS_AMPLIFIER),
                        getOwner());
            }
        }

        @Override
        protected void onHitBlock(BlockHitResult hit) {
            BlockState block = level().getBlockState(hit.getBlockPos());
            if (level() instanceof ServerLevel server && isSoftBlock(block)) {
                if (!cutSoftBlock(server, hit.getBlockPos(), block)) {
                    discard();
                }
                return;
            }
            super.onHitBlock(hit);
        }

        @Override
        protected void checkInsideBlocks() {
            super.checkInsideBlocks();
            // Skip KnifeEntity's unconditional lookahead so our copy can honor protection checks.
            if (tickingKnife && !inGround) {
                inGround = true;
                temporarilyGrounded = true;
            }
        }

        private boolean cutSoftBlock(ServerLevel server, BlockPos pos, BlockState state) {
            if (!isSoftBlock(state) || !TwohAttacks.allowsBlockEffects(server, stand)
                    || !JojoModUtil.canEntityDestroy(server, pos, state, stand)) {
                return false;
            }
            if (!StandBlockBreaking.hit(server, pos, stand)) {
                // A partial cut in the lookahead consumes the knife before it can hit the same block again.
                discard();
                return true;
            }
            if (!server.destroyBlock(pos, true, getOwner())) {
                return false;
            }
            if (state.is(Blocks.COBWEB)) {
                setDeltaMovement(getDeltaMovement().scale(0.8));
            }
            return true;
        }

        private static boolean isSoftBlock(BlockState block) {
            return block.is(Blocks.COBWEB) || block.is(Blocks.TRIPWIRE);
        }
    }
}
