package rotp.addons.softandwet.shooting;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetPayloads;
import rotp.addons.softandwet.SoftAndWetTargets;
import rotp.addons.softandwet.entity.CombatBubbleEntity;
import rotp.addons.softandwet.entity.GoBeyondEntity;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.stand.StandDamageAuthorizers;
import rotp.core.powersystem.standpower.StandPower;

public final class Shooting {
    private static final Comparator<CombatBubbleEntity> OLDEST_FIRST =
            Comparator.comparingLong(CombatBubbleEntity::createdAt).thenComparingInt(Entity::getId);

    private Shooting() {}

    public static void registerDamage() {
        StandDamageAuthorizers.register(ShootingDamage.GO_BEYOND.location(),
                query -> ShootingDamage.isShootingDamage(query.source()));
    }

    public static boolean hasStand(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && power.getPowerType() == SoftAndWetAddon.SOFT_AND_WET.get();
    }

    private static boolean hasActiveStand(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return user.isAlive() && power != null && power.isSummoned()
                && power.getPowerType() == SoftAndWetAddon.SOFT_AND_WET.get();
    }

    @Nullable
    public static State state(LivingEntity user) {
        return user.getExistingDataOrNull(SoftAndWetAddon.SHOOTING);
    }

    public static boolean isOn(LivingEntity user) {
        State state = state(user);
        return state != null && state.shooting;
    }

    public static boolean canShoot(LivingEntity user) {
        State state = state(user);
        return state != null && state.shooting && !state.overheated && hasActiveStand(user);
    }

    public static boolean canFire(LivingEntity user) {
        return canShoot(user) && (long) user.tickCount - state(user).lastExplosiveShot >= EXPLOSIVE_BUBBLE_INTERVAL;
    }

    public static boolean canItemBubble(LivingEntity user) {
        ItemStack stack = user.getMainHandItem();
        return canShoot(user) && !stack.isEmpty() && !stack.is(SoftAndWetAddon.STAND_PROOF)
                && !(stack.getItem() instanceof BlockItem item && item.getBlock() instanceof ShulkerBoxBlock);
    }

    public static boolean toggle(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel) || !hasActiveStand(user)) {
            return false;
        }
        State state = user.getData(SoftAndWetAddon.SHOOTING);
        state.shooting = !state.shooting;
        sync(user);
        SoftAndWetPayloads.syncShootingPose(user, state.shooting);
        return true;
    }

    public static boolean fire(LivingEntity user, Vec3 origin) {
        if (!(user.level() instanceof ServerLevel level) || !canFire(user)) {
            return false;
        }
        State state = state(user);
        CombatBubbleEntity bubble = newBubble(level, user, SoftAndWetAddon.EXPLOSIVE_BUBBLE.get(), origin);
        shoot(bubble, user, state.spinTicks > 0 ? SPIN_BUBBLE_SPEED : EXPLOSIVE_BUBBLE_SPEED, 0);
        if (!level.addFreshEntity(bubble)) {
            return false;
        }
        List<CombatBubbleEntity> shots = bubbles(level, user.getUUID()).stream()
                .filter(CombatBubbleEntity::isExplosive)
                .sorted(OLDEST_FIRST)
                .toList();
        for (int i = 0; i < shots.size() - EXPLOSIVE_BUBBLE_CAP; i++) {
            shots.get(i).releaseInPlace();
        }
        state.lastExplosiveShot = user.tickCount;
        shot(level, user, state, EXPLOSIVE_BUBBLE_HEAT);
        return true;
    }

    public static boolean chargedBomb(LivingEntity user, Vec3 origin) {
        if (!(user.level() instanceof ServerLevel level) || !canShoot(user)) {
            return false;
        }
        CombatBubbleEntity bubble = newBubble(level, user, SoftAndWetAddon.CHARGED_BOMB_BUBBLE.get(), origin);
        float velocity = CHARGED_BOMB_MIN_SPEED + user.getRandom().nextFloat() * CHARGED_BOMB_SPEED_RANGE;
        shoot(bubble, user, velocity, CHARGED_BOMB_INACCURACY);
        if (!level.addFreshEntity(bubble)) {
            return false;
        }
        shot(level, user, state(user), CHARGED_BOMB_HEAT);
        return true;
    }

    public static boolean itemBubble(LivingEntity user, Vec3 origin) {
        if (!(user.level() instanceof ServerLevel level) || !canItemBubble(user)) {
            return false;
        }
        ItemStack held = user.getMainHandItem();
        CombatBubbleEntity bubble = newBubble(level, user, SoftAndWetAddon.ITEM_BUBBLE.get(), origin);
        bubble.contain(held.copyWithCount(1));
        shoot(bubble, user, ITEM_BUBBLE_SPEED, 0);
        if (!level.addFreshEntity(bubble)) {
            return false;
        }
        held.shrink(1);
        shot(level, user, state(user), ITEM_BUBBLE_HEAT);
        return true;
    }

    static CombatBubbleEntity newBubble(ServerLevel level, LivingEntity owner,
            EntityType<? extends CombatBubbleEntity> type, Vec3 origin) {
        CombatBubbleEntity bubble = new CombatBubbleEntity(type, level);
        bubble.initialize(owner, origin);
        return bubble;
    }

    private static void shoot(CombatBubbleEntity bubble, LivingEntity user, double speed, float inaccuracy) {
        Vec3 direction = user.getLookAngle();
        bubble.shoot(direction.x, direction.y, direction.z, (float) speed, inaccuracy);
    }

    private static void shot(ServerLevel level, LivingEntity user, State state, int heat) {
        boolean overheated = state.addShotHeat(user.tickCount, heat);
        if (state.spinTicks == 0) {
            if (overheated) {
                playSound(level, user.position(), SoftAndWetAddon.OVERHEAT_SOUND.get());
                showStatus(user, "rotp_sw.shooting.overheat");
            }
            if (state.addSpin(SPIN_SHOT_GAIN)) {
                announceSpin(level, user);
            }
        }
        playSound(level, user.position(), SoftAndWetAddon.EXPLOSIVE_SHOT_SOUND.get());
        sync(user);
    }

    public static void hit(LivingEntity user) {
        State state = state(user);
        if (user.level() instanceof ServerLevel level && state != null && state.spinTicks == 0) {
            if (state.addHitSpin(user.tickCount)) {
                announceSpin(level, user);
            }
            sync(user);
        }
    }

    private static void announceSpin(ServerLevel level, LivingEntity user) {
        playSound(level, user.position(), SoftAndWetAddon.EXPLOSIVE_SPIN_SOUND.get());
        showStatus(user, "rotp_sw.shooting.explosive_spin");
    }

    private static void showStatus(LivingEntity user, String key) {
        if (user instanceof ServerPlayer player) {
            player.displayClientMessage(Component.translatable(key), true);
        }
    }

    public static boolean canGoBeyond(LivingEntity user) {
        return hasExplosiveSpin(user) && hasActiveStand(user) && goBeyondTarget(user) != null;
    }

    public static boolean hasExplosiveSpin(LivingEntity user) {
        State state = state(user);
        return state != null && state.spinTicks > 0;
    }

    @Nullable
    public static LivingEntity goBeyondTarget(LivingEntity user) {
        Vec3 start = user.getEyePosition();
        Vec3 ray = user.getLookAngle().scale(GO_BEYOND_RANGE);
        EntityHitResult result = ProjectileUtil.getEntityHitResult(user.level(), user, start, start.add(ray),
                user.getBoundingBox().expandTowards(ray).inflate(1),
                target -> target instanceof LivingEntity && target.isPickable()
                        && SoftAndWetTargets.mayAffect(user, target, SoftAndWetTargets.Kind.DAMAGE)
                        && !PerceptionBlockers.isBlocked(user, target), 0);
        return result == null ? null : (LivingEntity) result.getEntity();
    }

    public static boolean goBeyond(LivingEntity user) {
        State state = state(user);
        if (!(user.level() instanceof ServerLevel level) || state == null || state.spinTicks == 0
                || !hasActiveStand(user)) {
            return false;
        }
        LivingEntity target = goBeyondTarget(user);
        if (target == null) {
            showStatus(user, "jojo.message.action_condition.soft_and_wet_target_lost");
            return false;
        }
        List<GoBeyondEntity> previous = goBeyondEntities(level, user.getUUID());
        GoBeyondEntity projectile = new GoBeyondEntity(SoftAndWetAddon.GO_BEYOND.get(), level);
        projectile.launch(user, target);
        if (!level.addFreshEntity(projectile)) {
            return false;
        }
        previous.forEach(Entity::discard);
        state.spin = 0;
        state.spinTicks = 0;
        playSound(level, projectile.position(), SoftAndWetAddon.GO_BEYOND_LAUNCH_SOUND.get());
        sync(user);
        return true;
    }

    public static int waterShieldCooldown(LivingEntity user) {
        return hasActiveStand(user) ? WaterShield.cooldown(user) : 0;
    }

    public static int waterShield(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level) || !hasActiveStand(user)) {
            return 0;
        }
        int cooldown = WaterShield.consumeWater(user);
        if (cooldown == 0) {
            return 0;
        }
        user.getData(SoftAndWetAddon.SHOOTING).shieldTicks = WATER_SHIELD_TICKS;
        user.clearFire();
        StandPower power = StandPower.get(user);
        Entity stand = power.getSummonedStandEntity();
        if (stand != null) {
            stand.clearFire();
        }
        playSound(level, user.position(), SoftAndWetAddon.WATER_SHIELD_SOUND.get());
        return cooldown;
    }

    static boolean hasWaterShield(LivingEntity user) {
        State state = state(user);
        return state != null && state.shieldTicks > 0 && hasStand(user) && user.isAlive();
    }

    public static void tick(LivingEntity user) {
        if (user.level().isClientSide()) {
            return;
        }
        State state = state(user);
        if (state == null) {
            return;
        }
        if (!user.isAlive() || !hasStand(user)) {
            boolean wasShooting = state.shooting;
            user.removeData(SoftAndWetAddon.SHOOTING);
            sync(user);
            if (wasShooting) {
                SoftAndWetPayloads.syncShootingPose(user, false);
            }
            return;
        }

        int oldHeat = state.heat;
        int oldSpin = state.spin;
        int oldSpinTicks = state.spinTicks;
        boolean oldOverheat = state.overheated;
        boolean oldMode = state.shooting;
        if (state.shooting && !hasActiveStand(user)) {
            state.shooting = false;
        }
        tickMeters(state, user.tickCount);
        if (state.shieldTicks > 0) {
            state.shieldTicks--;
        }
        if (oldHeat != state.heat || oldSpin != state.spin || oldSpinTicks != state.spinTicks
                || oldOverheat != state.overheated || oldMode != state.shooting) {
            sync(user);
        }
        if (oldMode != state.shooting) {
            SoftAndWetPayloads.syncShootingPose(user, state.shooting);
        }
    }

    static void tickMeters(State state, int tick) {
        if (state.heat > 0 && (long) tick - state.lastShotTick > SHOOTING_COOL_DELAY) {
            state.heat = Math.max(0, state.heat - SHOOTING_COOL_STEP);
            if (state.heat < SHOOTING_OVERHEAT_RELEASE) {
                state.overheated = false;
            }
        }
        if (state.spinTicks > 0) {
            if (--state.spinTicks == 0) {
                state.spin = 0;
            }
        } else if (state.lastShotTick != tick && state.lastHitTick != tick) {
            state.spin = Math.max(0, state.spin - SPIN_DECAY);
        }
    }

    public static void close(LivingEntity user) {
        State state = state(user);
        if (state != null) {
            boolean wasShooting = state.shooting;
            state.shooting = false;
            state.shieldTicks = 0;
            sync(user);
            if (wasShooting) {
                SoftAndWetPayloads.syncShootingPose(user, false);
            }
        }
    }

    public static void sync(LivingEntity user) {
        if (user instanceof ServerPlayer player) {
            State state = state(user);
            if (state == null) {
                SoftAndWetPayloads.sendShooting(player, false, 0, 0, 0, false);
            } else {
                SoftAndWetPayloads.sendShooting(player, state.shooting, state.heat(), state.spin(),
                        state.spinTicks, state.overheated);
            }
        }
    }

    /** Another user's shooting mode as the server told this client (ShootingPose): only the mode, no meters. */
    public static void acceptClientPose(LivingEntity user, boolean shooting) {
        if (user.level().isClientSide()) {
            user.getData(SoftAndWetAddon.SHOOTING).shooting = shooting;
        }
    }

    public static void acceptClientState(LivingEntity user, boolean shooting, float heat, float spin, int spinTicks,
            boolean overheated) {
        if (user.level().isClientSide()) {
            State state = user.getData(SoftAndWetAddon.SHOOTING);
            state.shooting = shooting;
            state.heat = Math.round(Mth.clamp(heat, 0, 1) * SHOOTING_METER_MAX);
            state.spin = Math.round(Mth.clamp(spin, 0, 1) * SHOOTING_METER_MAX);
            state.spinTicks = Mth.clamp(spinTicks, 0, SPIN_DURATION);
            state.overheated = overheated;
        }
    }

    public static List<CombatBubbleEntity> bubbles(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level)) {
            return List.of();
        }
        return bubbles(level, user.getUUID()).stream().filter(CombatBubbleEntity::isPopCandidate).toList();
    }

    public static List<CombatBubbleEntity> bubbles(ServerLevel level, UUID owner) {
        return List.copyOf(level.getEntities(EntityTypeTest.forClass(CombatBubbleEntity.class),
                bubble -> !bubble.isRemoved() && owner.equals(bubble.ownerId())));
    }

    static List<CombatBubbleEntity> captures(ServerLevel level, UUID owner) {
        return bubbles(level, owner).stream().filter(CombatBubbleEntity::isShieldCapture).sorted(OLDEST_FIRST).toList();
    }

    public static List<GoBeyondEntity> goBeyondEntities(LivingEntity user) {
        return user.level() instanceof ServerLevel level ? goBeyondEntities(level, user.getUUID()) : List.of();
    }

    public static List<GoBeyondEntity> goBeyondEntities(ServerLevel level, UUID owner) {
        return List.copyOf(level.getEntities(EntityTypeTest.forClass(GoBeyondEntity.class),
                projectile -> !projectile.isRemoved() && owner.equals(projectile.ownerId())));
    }

    public static void playSound(ServerLevel level, Vec3 pos, SoundEvent sound) {
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, 1, 1);
    }

    public static final class State {
        private boolean shooting;
        private int heat;
        private int spin;
        private int spinTicks;
        private boolean overheated;
        private int shieldTicks;
        private long lastShotTick = -SHOOTING_COOL_DELAY - 1;
        private long lastHitTick = -1;
        private long lastExplosiveShot = -EXPLOSIVE_BUBBLE_INTERVAL;

        boolean addShotHeat(int tick, int amount) {
            lastShotTick = tick;
            if (spinTicks != 0) {
                return false;
            }
            heat = Math.min(heat + amount, SHOOTING_METER_MAX);
            if (heat == SHOOTING_METER_MAX) {
                overheated = true;
                return true;
            }
            return false;
        }

        boolean addHitSpin(int tick) {
            lastHitTick = tick;
            return addSpin(SPIN_HIT_GAIN);
        }

        boolean addSpin(int amount) {
            spin = Math.min(spin + amount, SHOOTING_METER_MAX);
            if (spin == SHOOTING_METER_MAX) {
                spinTicks = SPIN_DURATION;
                return true;
            }
            return false;
        }

        public float heat() {
            return (float) heat / SHOOTING_METER_MAX;
        }

        public float spin() {
            return (float) spin / SHOOTING_METER_MAX;
        }

        public int spinTicks() {
            return spinTicks;
        }

        public boolean overheated() {
            return overheated;
        }
    }
}
