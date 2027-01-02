package rotp.addons.thefool;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.thefool.entity.SandBulletEntity;
import rotp.addons.thefool.entity.SandCloneEntity;
import rotp.addons.thefool.entity.SandSpikeEntity;
import rotp.addons.thefool.sand.SandConstructs;
import rotp.addons.thefool.sand.SandManager;
import rotp.addons.thefool.sand.SandPrisons;
import rotp.addons.thefool.sand.SandUtil;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.world.FinishedChunks;
import rotp.core.api.world.StandingPlaces;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.HitResultUtil;

/** The Fool's sand attacks: Stand actions performed by the body, each paid in sand as it performs. */
public final class FoolSandAbility extends StandEntityAbility {
    public enum Move {
        SAND_BULLET("sand_bullet", 0, 25, 4, 1, 6),
        SAND_BULLET_BARRAGE("sand_bullet_barrage", 2, 90, 60, BARRAGE_FIRE_TICKS, 14),
        SAND_WALL("sand_wall", 1, 60, 40, 1, 10),
        SAND_PRISON("sand_prison", 2, 100, 300, 1, 10),
        SAND_SPIKE("sand_spike", 3, 60, 160, 1, 8),
        SAND_SPIKE_FIELD("sand_spike_field", 3, 120, 160, 1, 12),
        SAND_CLONE_ANIMAL("sand_clone_animal", 2, 60, 40, 1, 10),
        SAND_CLONE_ANIMAL_ATTACK("sand_clone_animal_attack", 2, 60, 40, 1, 10),
        SAND_CLONE_PLAYER("sand_clone_player", 3, 100, 60, 1, 10),
        SAND_CLONE_PLAYER_ATTACK("sand_clone_player_attack", 3, 100, 60, 1, 10);

        public final String id;
        public final int resolve;
        public final float stamina;
        public final int cooldown;
        final int perform;
        final int recovery;

        Move(String id, int resolve, float stamina, int cooldown, int perform, int recovery) {
            this.id = id;
            this.resolve = resolve;
            this.stamina = stamina;
            this.cooldown = cooldown;
            this.perform = perform;
            this.recovery = recovery;
        }

        boolean isClone() {
            return this == SAND_CLONE_ANIMAL || this == SAND_CLONE_ANIMAL_ATTACK || this == SAND_CLONE_PLAYER || this == SAND_CLONE_PLAYER_ATTACK;
        }

        boolean playerClone() {
            return this == SAND_CLONE_PLAYER || this == SAND_CLONE_PLAYER_ATTACK;
        }

        int cloneMode() {
            return this == SAND_CLONE_ANIMAL_ATTACK || this == SAND_CLONE_PLAYER_ATTACK
                    ? SandCloneEntity.MODE_ATTACK : SandCloneEntity.MODE_DECOY;
        }

        /** The entity a press must aim at, within this range (donor TargetRequirement.ENTITY); 0 for none. */
        double entityTargetRange() {
            return this == SAND_PRISON ? 15 : this == SAND_CLONE_ANIMAL || this == SAND_CLONE_ANIMAL_ATTACK ? 20 : 0;
        }
    }

    public static final int BARRAGE_FIRE_TICKS = 12;
    private final Move move;

    public FoolSandAbility(AbilityType<?> type, AbilityId id, Move move) {
        super(type, id, ability -> new Action((FoolSandAbility) ability));
        this.move = move;
        resolveLevelToUnlock(move.resolve);
        cooldown(move.cooldown);
        setDefaultPhaseLength(ActionPhase.PERFORM, move.perform);
        setDefaultPhaseLength(ActionPhase.RECOVERY, move.recovery);
    }

    public Move move() {
        return move;
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return move != Move.SAND_BULLET && move != Move.SAND_BULLET_BARRAGE && super.shouldSetCooldownOnKeyPress(inputMethod);
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return move.stamina;
    }

    public int sandCost() {
        TheFoolConfig cfg = TheFoolConfig.COMMON;
        return switch (move) {
            case SAND_BULLET, SAND_BULLET_BARRAGE -> cfg.costBullet.get();
            case SAND_WALL -> cfg.costWall.get();
            case SAND_PRISON -> cfg.costPrison.get();
            case SAND_SPIKE -> cfg.costSpike.get();
            case SAND_SPIKE_FIELD -> cfg.costSpikeField.get();
            case SAND_CLONE_ANIMAL, SAND_CLONE_ANIMAL_ATTACK -> cfg.costAnimalClone.get();
            case SAND_CLONE_PLAYER, SAND_CLONE_PLAYER_ATTACK -> cfg.costPlayerClone.get();
        };
    }

    public static int bulletCount(StandPower power) {
        int level = power.getResolveLevel();
        TheFoolConfig cfg = TheFoolConfig.COMMON;
        return level >= 4 ? cfg.barrageBulletsLv5.get() : level >= 3 ? cfg.barrageBulletsLv4.get() : cfg.barrageBulletsLv3.get();
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck base = super.checkSpecificConditions(context);
        if (!base.isPositive() || !(context instanceof StandPower power) || power.getUser() == null) {
            return base;
        }
        LivingEntity user = power.getUser();
        if (move.isClone() && countClones(user) >= TheFoolConfig.COMMON.cloneMax.get()) {
            return ConditionCheck.createNegative(Component.translatable("rotp_the_fool.message.too_many_clones"));
        }
        ConditionCheck sand = SandUtil.requireBoth(this, power, sandCost(), move.stamina);
        if (!sand.isPositive()) {
            return sand;
        }
        boolean needsTarget = move.entityTargetRange() > 0 || move.playerClone() && !(user instanceof Player);
        if (needsTarget && user.level() instanceof ServerLevel level) {
            Entity target = pickTarget(user);
            if (target == null || !validTarget(user, target)) {
                return move.isClone() ? ConditionCheck.createNegative(Component.translatable("rotp_the_fool.message.clone_bad_target"))
                        : ConditionCheck.NEGATIVE;
            }
            if (move == Move.SAND_PRISON && SandPrisons.get(level).isImprisoned(TargetContacts.owner(target).getUUID())) {
                return ConditionCheck.NEGATIVE;
            }
        }
        return ConditionCheck.POSITIVE;
    }

    private boolean validTarget(LivingEntity user, Entity target) {
        if (move == Move.SAND_PRISON) {
            return TargetContacts.owner(target) instanceof LivingEntity body && body.isAlive() && body != user
                    && !isOwnStand(user, body)
                    && !(body instanceof Player player && (player.isCreative() || player.isSpectator()));
        }
        if (move.playerClone()) {
            return target instanceof Player || user instanceof Player;
        }
        return canCopy(target);
    }

    public static boolean canCopy(@Nullable Entity e) {
        return e instanceof LivingEntity && !(e instanceof SandCloneEntity) && !(e instanceof StandEntity);
    }

    public static int countClones(LivingEntity owner) {
        UUID id = owner.getUUID();
        if (owner.level() instanceof ServerLevel level) {
            return level.getEntities(TheFoolAddon.SAND_CLONE.get(), e -> e.isAlive() && id.equals(e.getOwnerId())).size();
        }
        return owner.level().getEntitiesOfClass(SandCloneEntity.class, owner.getBoundingBox().inflate(128.0),
                c -> id.equals(c.getOwnerId())).size();
    }

    /**
     * The entity the user aims at within this move's range: the core's aim target when it is close enough, else a ray from the
     * user's eyes that walls stop.
     */
    @Nullable
    Entity pickTarget(LivingEntity user) {
        double range = (move.entityTargetRange() > 0 ? move.entityTargetRange() : 20)
                * StandUserSize.stand(user).rangeScale();
        LivingEntity looker = ActionTargetRange.standLooker(user);
        ActionTarget aim = LivingComponentAction.getAimTarget(user);
        if (aim != null) {
            Entity aimed = aim.copy().resolveEntityId(user.level()).getEntity();
            if (aimed != null && aimed.isAlive() && !isOwnStand(user, aimed) && aimed.distanceToSqr(looker) <= range * range) {
                return aimed;
            }
        }
        Vec3 eye = looker.getEyePosition();
        Vec3 end = eye.add(looker.getLookAngle().scale(range));
        // ends at a wall, or before land that is not there yet
        end = HitResultUtil.clipBlocks(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user), user.level())
                .getLocation();
        AABB box = looker.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(user, eye, end, box,
                e -> !e.isSpectator() && e.isAlive() && e != user && !isOwnStand(user, e), eye.distanceToSqr(end));
        return hit != null ? hit.getEntity() : null;
    }

    private static boolean isOwnStand(LivingEntity user, Entity e) {
        return e instanceof StandEntity stand && stand.getUser() == user;
    }

    static final class Action extends EntityActionInstance {
        private final FoolSandAbility sandAbility;
        @Nullable private Entity pressTarget;
        private int performTicks;
        private int fired;

        Action(FoolSandAbility ability) {
            super(ability);
            this.sandAbility = ability;
        }

        @Override
        public void onActionSet(@Nullable EntityActionInstance previous) {
            super.onActionSet(previous);
            LivingEntity user = getPowerUser();
            if (!isRestoringInputLifecycle() && user != null && !user.level().isClientSide()
                    && (sandAbility.move.entityTargetRange() > 0 || sandAbility.move.playerClone())) {
                pressTarget = sandAbility.pickTarget(user);
            }
        }

        @Override
        public boolean refusesOwnAbilityPressedAgain() {
            return true;
        }

        @Override
        public void actionPerformStart() {
            if (!(getPerformer() instanceof StandEntity stand) || stand.level().isClientSide()) {
                return;
            }
            LivingEntity user = getPowerUser();
            StandPower power = user != null ? StandPower.get(user) : null;
            if (user == null || power == null) {
                return;
            }
            Level level = stand.level();
            switch (sandAbility.move) {
                case SAND_BULLET -> {
                    if (payFirstShot(user, power)) {
                        SandBulletEntity bullet = new SandBulletEntity(user, level);
                        bullet.setShootingPosOf(stand);
                        bullet.shootFromRotation(stand, SandBulletEntity.SPEED, 0.5F);
                        level.addFreshEntity(bullet);
                        StandUtil.playStandEntitySound(stand, ModSoundEvents.STAND_PUNCH_LIGHT, 1.0F, 1.0F);
                    }
                }
                case SAND_BULLET_BARRAGE -> {
                    // actionTick already handled the first volley this tick.
                }
                case SAND_WALL -> payStaminaIf(power, wall((ServerLevel) level, user));
                case SAND_PRISON -> payStaminaIf(power, prison((ServerLevel) level, user));
                case SAND_SPIKE, SAND_SPIKE_FIELD -> {
                    payStamina(power);
                    spikes(level, user);
                }
                default -> payStaminaIf(power, clone((ServerLevel) level, user));
            }
        }

        private boolean payFirstShot(LivingEntity user, StandPower power) {
            ConditionCheck stamina = SandUtil.requireStamina(sandAbility, power, sandAbility.move.stamina);
            if (!stamina.isPositive()) {
                ConditionCheck.sendActionFailedMessage(sandAbility, stamina, user);
            }
            else if (!SandManager.consume(user, sandAbility.sandCost())) {
                TheFoolStandType.notifyNoSand(user);
            }
            else {
                payStamina(power);
                sandAbility.setCooldownOnUse(power);
                return true;
            }
            forceStop();
            return false;
        }

        private void payStamina(StandPower power) {
            StandAbilityStamina.consume(ability, power, sandAbility.move.stamina, false);
        }

        private void payStaminaIf(StandPower power, boolean succeeded) {
            if (succeeded) {
                payStamina(power);
            }
        }

        @Override
        public void actionTick() {
            super.actionTick();
            if (sandAbility.move != Move.SAND_BULLET_BARRAGE || getPhase() != ActionPhase.PERFORM
                    || !(getPerformer() instanceof StandEntity stand) || stand.level().isClientSide()) {
                return;
            }
            LivingEntity user = getPowerUser();
            StandPower power = user != null ? StandPower.get(user) : null;
            if (user == null || power == null) {
                return;
            }
            int total = bulletCount(power);
            int shouldHaveFired = Math.min(total, (int) Math.ceil((double) (performTicks + 1) * total / BARRAGE_FIRE_TICKS));
            performTicks++;
            Level level = stand.level();
            for (; fired < shouldHaveFired; fired++) {
                if (fired == 0) {
                    if (!payFirstShot(user, power)) return;
                }
                else if (!SandManager.consume(user, sandAbility.sandCost())) {
                    forceStop();
                    return;
                }
                SandBulletEntity bullet = new SandBulletEntity(user, level);
                bullet.setShootingPosOf(stand);
                bullet.shootFromRotation(stand, stand.getXRot() + (level.random.nextFloat() - 0.5F) * 8.0F,
                        stand.getYRot() + (level.random.nextFloat() - 0.5F) * 14.0F, 0.0F, SandBulletEntity.SPEED, 1.0F);
                level.addFreshEntity(bullet);
            }
        }

        private boolean wall(ServerLevel level, LivingEntity user) {
            TheFoolConfig cfg = TheFoolConfig.COMMON;
            SandConstructs constructs = SandConstructs.get(level);
            if (constructs.size() >= cfg.maxConstructBlocksPerWorld.get()) {
                return false;
            }
            Direction facing = ActionTargetRange.standLooker(user).getDirection();
            Direction side = facing.getClockWise();
            float size = StandUserSize.moveSizeScale(user);
            int width = Math.max(1, Math.round(cfg.wallWidth.get() * size));
            int height = Math.max(1, Math.round(cfg.wallHeight.get() * size));
            BlockPos base = user.blockPosition().relative(facing, Math.max(1, Math.round(3 * size)));
            List<BlockPos> targets = new ArrayList<>();
            for (int w = 0; w < width; w++) {
                int off = w - width / 2;
                for (int h = 0; h < height; h++) {
                    BlockPos pos = base.relative(side, off).above(h);
                    if (pos.getY() > level.getMinBuildHeight() && pos.getY() < level.getMaxBuildHeight() - 1
                            && FinishedChunks.isReadyWithNeighbours(level, pos) && level.isEmptyBlock(pos) && SandUtil.mayBuild(user, pos)) {
                        targets.add(pos);
                    }
                }
            }
            if (targets.isEmpty()) {
                return false;
            }
            UUID group = UUID.randomUUID();
            int duration = cfg.wallDurationTicks.get();
            boolean built = SandManager.consumeIf(user, sandAbility.sandCost(), () -> {
                boolean placed = false;
                for (BlockPos pos : targets) {
                    placed |= constructs.placeWall(level, pos, duration, group, user.getUUID());
                }
                return placed;
            });
            if (built) {
                SandUtil.crumbleSound(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
            }
            return built;
        }

        private boolean prison(ServerLevel level, LivingEntity user) {
            Entity e = pressTarget;
            if (e == null || !e.isAlive() || e.level() != level || !sandAbility.validTarget(user, e)
                    || !(TargetContacts.owner(e) instanceof LivingEntity target) || target.level() != level
                    || e != target && TargetContacts.byId(level, e.getId()) != e) {
                return false;
            }
            SandPrisons prisons = SandPrisons.get(level);
            TheFoolConfig cfg = TheFoolConfig.COMMON;
            if (prisons.isImprisoned(target.getUUID()) || SandConstructs.get(level).size() >= cfg.maxConstructBlocksPerWorld.get()) {
                return false;
            }
            return SandManager.consumeIf(user, sandAbility.sandCost(),
                    () -> prisons.imprison(level, user, target, cfg.prisonDurationTicks.get()));
        }

        private void spikes(Level level, LivingEntity user) {
            TheFoolConfig cfg = TheFoolConfig.COMMON;
            LivingEntity looker = ActionTargetRange.standLooker(user);
            Vec3 eye = looker.getEyePosition();
            Vec3 end = eye.add(looker.getLookAngle().scale(cfg.spikeRange.get() * StandUserSize.stand(user).rangeScale()));
            BlockHitResult hit = HitResultUtil.clipBlocks(
                    new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, user), level);
            Vec3 at;
            if (hit.getType() == HitResult.Type.BLOCK) {
                BlockPos p = hit.getBlockPos();
                at = new Vec3(p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5);
            }
            else {
                at = hit.getLocation();
                BlockPos below = BlockPos.containing(at);
                for (int i = 0; i < 6 && FinishedChunks.isReady(level, below) && level.isEmptyBlock(below)
                        && below.getY() > level.getMinBuildHeight() + 1; i++) {
                    below = below.below();
                }
                at = new Vec3(at.x, below.getY() + 1, at.z);
            }
            if (!SandManager.consume(user, sandAbility.sandCost())) {
                return;
            }
            float damage = cfg.spikeDamage.get().floatValue();
            if (sandAbility.move == Move.SAND_SPIKE) {
                level.addFreshEntity(new SandSpikeEntity(level, user, at.x, at.y, at.z, damage, null));
                return;
            }
            float size = StandUserSize.moveSizeScale(user);
            double radius = cfg.spikeFieldRadius.get() * size;
            Set<Integer> sharedHits = new HashSet<>();
            double step = 1.4 * size;
            for (double dx = -radius; dx <= radius; dx += step) {
                for (double dz = -radius; dz <= radius; dz += step) {
                    if (dx * dx + dz * dz > radius * radius) {
                        continue;
                    }
                    BlockPos col = BlockPos.containing(at.x + dx, at.y, at.z + dz);
                    // Nobody is there, and a spike put there would only strike once the land is made.
                    if (!FinishedChunks.isReady(level, col)) {
                        continue;
                    }
                    double y = at.y;
                    for (int k = 2; k >= -2; k--) {
                        BlockPos c = col.above(k);
                        if (!level.isEmptyBlock(c.below()) && level.isEmptyBlock(c)) {
                            y = c.getY();
                            break;
                        }
                    }
                    level.addFreshEntity(new SandSpikeEntity(level, user, at.x + dx, y, at.z + dz, damage, sharedHits));
                }
            }
        }

        private boolean clone(ServerLevel level, LivingEntity user) {
            Move move = sandAbility.move;
            if (countClones(user) >= TheFoolConfig.COMMON.cloneMax.get()) {
                return false;
            }
            Entity target = pressTarget != null && pressTarget.isAlive() && pressTarget.level() == level ? pressTarget : null;
            Player skinSource = target instanceof Player player ? player
                    : move.playerClone() && user instanceof Player player ? player : null;
            if (skinSource == null && (move.playerClone() || !canCopy(target))) {
                return false;
            }
            String type = skinSource != null ? SandCloneEntity.PLAYER_TYPE : BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).toString();
            UUID skinOwner = skinSource != null ? skinSource.getUUID() : null;
            String skinName = skinSource != null ? skinSource.getGameProfile().getName() : "";
            return SandManager.consumeIf(user, sandAbility.sandCost(), () -> {
                SandCloneEntity clone = SandCloneEntity.create(level, user, type, skinOwner, skinName, move.cloneMode());
                double angle = Math.toRadians(user.getYRot() + 90.0F + level.random.nextInt(120) - 60.0F);
                Vec3 feet = user.position().add(Math.cos(angle) * 1.8, 0, Math.sin(angle) * 1.8);
                EntityDimensions size = clone.getDimensions(clone.getPose());
                if (!StandingPlaces.canStand(level, clone, size, feet, user.getY())) {
                    Vec3 inside = StandingPlaces.find(level, clone, size, user.position(), user.getY(), 1, 0, 0);
                    if (inside != null) {
                        feet = inside;
                    }
                }
                clone.moveTo(feet.x, feet.y, feet.z, user.getYRot(), 0.0F);
                if (!level.addFreshEntity(clone)) {
                    return false;
                }
                SandUtil.sandBurst(level, clone.getX(), clone.getY() + 0.9, clone.getZ(), 25, 0.35, 0.05);
                SandUtil.crumbleSound(level, clone.getX(), clone.getY(), clone.getZ());
                return true;
            });
        }
    }
}
