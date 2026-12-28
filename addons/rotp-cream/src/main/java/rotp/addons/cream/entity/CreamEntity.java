package rotp.addons.cream.entity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import io.netty.buffer.ByteBuf;

import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.api.stand.StandUserSize;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.util.functions.JojoModUtil;

import rotp.addons.cream.CreamAddon;
import rotp.addons.cream.CreamConfig;
import rotp.addons.cream.CreamSpec;
import rotp.addons.cream.ability.CreamVoidAbility;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class CreamEntity extends StandEntity {
    private static final EntityDataAccessor<Byte> VOID_MODE =
            SynchedEntityData.defineId(
                    CreamEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> VOID_TICKS =
            SynchedEntityData.defineId(
                    CreamEntity.class, EntityDataSerializers.INT);
    private static final int VOID_EFFECT_TICKS = 4;

    /**
     * The owner's rule of 2026-11-06: the void goes on with Cream recalled, out of sight, run from its user's tick on the
     * removed Stand until the next summon takes it over or it ends. On a user attachment with no serializer, so a relog
     * does not bring it back; his own client gets the mode, to know its keys.
     */
    public static final class RecalledVoid {
        public static final StreamCodec<ByteBuf, RecalledVoid> STREAM_CODEC =
                ByteBufCodecs.BYTE.map(
                        id -> new RecalledVoid(null, VoidMode.fromId(id)),
                        recalled -> recalled.mode.id);

        @Nullable
        private final CreamEntity stand;
        private final VoidMode mode;

        public RecalledVoid() {
            this(null, VoidMode.NONE);
        }

        private RecalledVoid(@Nullable CreamEntity stand, VoidMode mode) {
            this.stand = stand;
            this.mode = mode;
        }
    }

    private final Set<UUID> erasedEntities = new HashSet<>();
    // Stand users, not their Stands: a blow on either is one on them. The void that stays on them is still the blow
    // that cost them a part of the Saint's Corpse (R775).
    private final Set<UUID> savedByCorpse = new HashSet<>();
    private final Map<UUID, Integer> damageCooldowns =
            new HashMap<>();

    private VoidMode entryMode = VoidMode.NONE;
    private int totalVoidTicks;
    private final CreamFlightLease flightLease = new CreamFlightLease();
    private boolean leaving;

    public CreamEntity(
            EntityType<? extends CreamEntity> type, Level level) {
        super(type, level);
        // 1.16 CreamEntity.getDefaultOffsetFromUser: straight behind the
        // user, 0.5 up; arms-only at the user's feet. The 0.5 is also the
        // default y of task offsets without their own.
        Y_OFFSET = 0.5D;
        offsetFromUser.idleOffset = new Vec3(0.0D, Y_OFFSET, -0.5D);
        offsetFromUser.idleRotations = StandOffsetFromUser.Rotations.HEAD;
        offsetFromUser.armsOnlyIdleOffset = Vec3.ZERO;
        offsetFromUser.armsOnlyIdleRotations =
                StandOffsetFromUser.Rotations.HEAD;
        offsetFromUser.grabIdleOffset = new Vec3(-1.0D, Y_OFFSET, 1.5D);
        offsetFromUser.resetToIdle();
    }

    @Override
    protected void defineSynchedData(
            SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(VOID_MODE, VoidMode.NONE.id);
        builder.define(VOID_TICKS, 0);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && isInVoidState()) {
            tickVoidState();
        }
    }

    @Override
    public void updatePosition(LivingEntity user) {
        if (!isInVoidState()) {
            super.updatePosition(user);
            return;
        }
        setPos(user.getX(), user.getY(), user.getZ());
        setDeltaMovement(Vec3.ZERO);
        setYRot(user.getYRot());
        setXRot(user.getXRot());
        yBodyRot = user.yBodyRot;
    }

    @Override
    public void setUserAndPower(LivingEntity user, StandPower power) {
        super.setUserAndPower(user, power);
        if (user == null
                || level().isClientSide()
                || !user.hasData(CreamAddon.RECALLED_VOID)) {
            return;
        }
        CreamEntity recalled = user.getData(CreamAddon.RECALLED_VOID).stand;
        user.removeData(CreamAddon.RECALLED_VOID);
        if (recalled == null || recalled == this) {
            return;
        }
        if (recalled.getUser() == user && recalled.level() == level()) {
            takeVoidOver(recalled);
        }
        else {
            recalled.endVoidMode(false);
        }
    }

    private void takeVoidOver(CreamEntity recalled) {
        entityData.set(VOID_MODE, recalled.entityData.get(VOID_MODE), true);
        entityData.set(VOID_TICKS, recalled.getVoidTicks(), true);
        entryMode = recalled.entryMode;
        totalVoidTicks = recalled.totalVoidTicks;
        erasedEntities.addAll(recalled.erasedEntities);
        savedByCorpse.addAll(recalled.savedByCorpse);
        damageCooldowns.putAll(recalled.damageCooldowns);
        flightLease.takeFrom(recalled.flightLease);
        recalled.entityData.set(VOID_MODE, VoidMode.NONE.id, true);
        if (getVoidMode() != VoidMode.SEMI) {
            addEffect(fullInvisibility());
        }
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        if (!level().isClientSide() && !carryVoidThroughRecall()) {
            endVoidMode(false);
        }
        super.remove(reason);
    }

    private boolean carryVoidThroughRecall() {
        LivingEntity user = getUser();
        StandPower power = getUserPower();
        if (!isInVoidState()
                || user == null
                || power == null
                || !user.isAlive()
                || user.isRemoved()
                || user.level() != level()
                || power.getPowerType() != CreamAddon.CREAM.get()
                || !power.canUsePower()) {
            return false;
        }
        user.setData(
                CreamAddon.RECALLED_VOID,
                new RecalledVoid(this, getVoidMode()));
        return true;
    }

    /** A forced unsummon clears the Stand's action before it removes the Stand, and that must not end the void. */
    public void markLeaving() {
        leaving = true;
    }

    public boolean isLeaving() {
        return leaving;
    }

    public boolean isUnsummoning() {
        EntityActionInstance action = getCurStandAction();
        return action != null
                && action.ability == ModSpecialActions.STAND_UNSUMMON.get();
    }

    public VoidMode getVoidMode() {
        return VoidMode.fromId(entityData.get(VOID_MODE));
    }

    public int getVoidTicks() {
        return entityData.get(VOID_TICKS);
    }

    public boolean isInVoidState() {
        return getVoidMode() != VoidMode.NONE;
    }

    public void beginVoidMode(VoidMode requested) {
        if (level().isClientSide()
                || requested == null
                || requested == VoidMode.NONE) {
            return;
        }
        VoidMode current = getVoidMode();
        if (requested == VoidMode.DASH
                && (current == VoidMode.BALL
                        || current == VoidMode.SEMI)) {
            if (entryMode == VoidMode.NONE) {
                entryMode = current;
            }
        }
        else {
            entryMode = requested;
            totalVoidTicks = 0;
            erasedEntities.clear();
            savedByCorpse.clear();
            damageCooldowns.clear();
        }
        entityData.set(VOID_MODE, requested.id, true);
        entityData.set(VOID_TICKS, 0, true);
        grantFlightLease();

        // 1.16 CreamVoidBall :195 and CreamVoidDash :123 sounded the entry;
        // CreamSemiVoidState entered Cream silently.
        if (requested == VoidMode.BALL || requested == VoidMode.DASH) {
            playVoidSound(CreamAddon.CREAM_VOID_START.get());
        }
    }

    public void endVoidMode(boolean applyCooldown) {
        if (level().isClientSide()) {
            return;
        }
        VoidMode ending = getVoidMode();
        if (ending == VoidMode.NONE && !flightLease.isLeased()) {
            return;
        }
        LivingEntity user = getUser();
        VoidMode origin = entryMode;
        int usedTicks = totalVoidTicks;
        entityData.set(VOID_MODE, VoidMode.NONE.id, true);
        entityData.set(VOID_TICKS, 0, true);
        entryMode = VoidMode.NONE;
        totalVoidTicks = 0;
        erasedEntities.clear();
        savedByCorpse.clear();
        damageCooldowns.clear();
        if (user != null
                && user.hasData(CreamAddon.RECALLED_VOID)
                && user.getData(CreamAddon.RECALLED_VOID).stand == this) {
            user.removeData(CreamAddon.RECALLED_VOID);
        }

        restoreFlightLease();
        removeOwnFullInvisibility(this);
        if (user != null) {
            user.removeEffect(CreamAddon.VOIDED);
            user.removeEffect(CreamAddon.INSIDE_CREAM);
            user.removeEffect(CreamAddon.TRUE_BLINDNESS);
            removeOwnFullInvisibility(user);
            // 1.16 CreamVoidBall :404-406 cut the entry sound for its user
            // and sounded the exit, as CreamVoidDash :257 did; leaving Cream
            // (CreamSemiVoidState.onTaskStopped) made no sound.
            if (ending == VoidMode.BALL
                    && user instanceof ServerPlayer player) {
                player.connection.send(new ClientboundStopSoundPacket(
                        CreamAddon.CREAM_VOID_START.getId(),
                        SoundSource.PLAYERS));
            }
            if (ending == VoidMode.BALL || ending == VoidMode.DASH) {
                playVoidSound(CreamAddon.CREAM_VOID_END.get());
            }
            if (applyCooldown
                    && (!(user instanceof Player player)
                            || !player.isCreative())) {
                applyCooldowns(
                        user, origin, ending, usedTicks);
            }
        }
    }

    public static CreamEntity activeFor(LivingEntity user) {
        StandPower power = user != null
                ? StandPower.get(user)
                : null;
        return power != null
                        && power.getSummonedStandEntity()
                                instanceof CreamEntity cream
                ? cream
                : null;
    }

    public static boolean isInVoidState(LivingEntity user) {
        return voidModeOf(user) != VoidMode.NONE;
    }

    /** On either side, with Cream out or recalled. */
    public static VoidMode voidModeOf(LivingEntity user) {
        CreamEntity cream = activeFor(user);
        if (cream != null && cream.isInVoidState()) {
            return cream.getVoidMode();
        }
        RecalledVoid recalled = user != null
                ? user.getExistingDataOrNull(CreamAddon.RECALLED_VOID)
                : null;
        return recalled != null ? recalled.mode : VoidMode.NONE;
    }

    /** The server's holder of a user's void: the recalled Cream if there is one, or else the one out. */
    @Nullable
    public static CreamEntity voidHolder(LivingEntity user) {
        RecalledVoid recalled = user != null
                ? user.getExistingDataOrNull(CreamAddon.RECALLED_VOID)
                : null;
        return recalled != null && recalled.stand != null
                ? recalled.stand
                : activeFor(user);
    }

    /** Runs the void with Cream recalled; a user who can no longer hold it ends it here. */
    public static void tickRecalledVoid(LivingEntity user) {
        RecalledVoid recalled =
                user.getExistingDataOrNull(CreamAddon.RECALLED_VOID);
        if (recalled == null || recalled.stand == null) {
            return;
        }
        StandPower power = StandPower.get(user);
        if (power == null
                || !power.hasPower()
                || power.getPowerType() != CreamAddon.CREAM.get()
                || !power.canUsePower()
                || !user.isAlive()
                || user.isRemoved()
                || recalled.stand.getUser() != user
                || recalled.stand.level() != user.level()) {
            recalled.stand.endVoidMode(false);
            return;
        }
        recalled.stand.tickVoidState();
    }

    /** The dash's tick in the tick its perform starts, before Cream's own tick runs the rest. */
    public void tickVoidDashStart() {
        if (!level().isClientSide()
                && getVoidMode() == VoidMode.DASH) {
            tickVoidState();
        }
    }

    private void tickVoidState() {
        LivingEntity user = getUser();
        StandPower power = getUserPower();
        if (user == null
                || power == null
                || !user.isAlive()
                || user.isRemoved()
                || user instanceof Player player
                        && player.isSpectator()) {
            endAndClearAction(false);
            return;
        }

        VoidMode mode = getVoidMode();
        // 1.16 CreamVoidBall and CreamSemiVoidState cancelled at the top
        // of every tick once the bar read 0, Resolve or not.
        if (mode != VoidMode.DASH && power.getStamina() <= 0.0F) {
            endAndClearAction(true);
            return;
        }
        int modeTicks = getVoidTicks() + 1;
        totalVoidTicks++;
        entityData.set(VOID_TICKS, modeTicks);
        tickDamageCooldowns();

        float staminaCost = staminaCostPerTick(
                user, power, mode);
        if (mode == VoidMode.DASH) {
            // 1.16 CreamVoidDash had only staminaCostTick(4), which
            // StandEntityTask paid as a ticking cost with the result
            // ignored: the dash runs its 20 ticks on a short bar.
            power.consumeStamina(staminaCost, true);
        }
        else if (staminaCost > 0.0F
                && !power.consumeStamina(staminaCost)) {
            endAndClearAction(true);
            return;
        }

        maintainUserState(user, mode);
        if (mode == VoidMode.DASH) {
            Vec3 horizontal = new Vec3(
                    user.getLookAngle().x,
                    0.0D,
                    user.getLookAngle().z);
            if (horizontal.lengthSqr() > 1.0E-5D) {
                horizontal = horizontal.normalize().scale(5.0D);
                user.setDeltaMovement(
                        horizontal.x,
                        user.getDeltaMovement().y,
                        horizontal.z);
                user.hurtMarked = true;
            }
        }

        if (mode == VoidMode.BALL || mode == VoidMode.DASH) {
            eraseNearby(user, mode);
            eraseBlocks(user);
        }

        int duration = mode == VoidMode.BALL
                ? CreamConfig.VOID_BALL_DURATION.get()
                : mode == VoidMode.SEMI
                        ? CreamConfig.SEMI_VOID_DURATION.get()
                        : isDashActionRunning()
                                ? Integer.MAX_VALUE
                                : CreamSpec.VOID_DASH_TICKS;
        // 1.16 CreamVoidBall also let go at the end of the tick that
        // emptied the bar.
        if (modeTicks >= duration
                || mode == VoidMode.BALL && power.getStamina() <= 0.0F) {
            endAndClearAction(true);
        }
    }

    // The dash's own action ends it; a recall takes that action away, and the dash still lasts no longer than it did.
    private boolean isDashActionRunning() {
        EntityActionInstance action = getCurStandAction();
        return action != null && action.ability instanceof CreamVoidAbility;
    }

    private void maintainUserState(
            LivingEntity user, VoidMode mode) {
        grantFlightLease();
        user.fallDistance = 0.0F;
        if (mode == VoidMode.SEMI) {
            user.addEffect(new MobEffectInstance(
                    CreamAddon.INSIDE_CREAM,
                    4,
                    0,
                    false,
                    false,
                    true));
            user.removeEffect(CreamAddon.TRUE_BLINDNESS);
        }
        else {
            user.addEffect(new MobEffectInstance(
                    CreamAddon.VOIDED,
                    4,
                    0,
                    false,
                    false,
                    true));
            user.addEffect(new MobEffectInstance(
                    CreamAddon.TRUE_BLINDNESS,
                    4,
                    0,
                    false,
                    false,
                    true));
        }
        user.addEffect(new MobEffectInstance(
                MobEffects.INVISIBILITY,
                4,
                0,
                false,
                false,
                false));
        // 1.16 VoidedEffect :53 and CreamSemiVoidState :119 hid the user
        // whole (armour and held items too); the ball and the dash hid Cream
        // as well (CreamVoidBall :197, CreamVoidDash :128).
        user.addEffect(fullInvisibility());
        if (mode != VoidMode.SEMI) {
            addEffect(fullInvisibility());
        }
    }

    private static MobEffectInstance fullInvisibility() {
        return new MobEffectInstance(
                ModStatusEffects.FULL_INVISIBILITY,
                VOID_EFFECT_TICKS,
                0,
                false,
                false,
                false);
    }

    // The void keeps its effects up for VOID_EFFECT_TICKS at a time: a longer
    // one came from something else and stays.
    private static void removeOwnFullInvisibility(LivingEntity entity) {
        MobEffectInstance effect =
                entity.getEffect(ModStatusEffects.FULL_INVISIBILITY);
        if (effect != null && effect.getDuration() <= VOID_EFFECT_TICKS) {
            entity.removeEffect(ModStatusEffects.FULL_INVISIBILITY);
        }
    }

    private void grantFlightLease() {
        if (!(getUser() instanceof ServerPlayer player)) {
            return;
        }
        flightLease.capture(
                player.gameMode.getGameModeForPlayer(),
                player.getAbilities());
        float speed = getVoidMode() == VoidMode.SEMI
                ? (player.isSprinting()
                        ? CreamConfig.SEMI_VOID_SPRINT_FLY_SPEED
                                .get().floatValue()
                        : CreamConfig.SEMI_VOID_FLY_SPEED
                                .get().floatValue())
                : 0.05F;
        boolean changed = !player.getAbilities().mayfly
                || !player.getAbilities().flying
                || player.getAbilities().getFlyingSpeed()
                        != speed;
        player.getAbilities().mayfly = true;
        player.getAbilities().flying = true;
        player.getAbilities().setFlyingSpeed(speed);
        if (changed) {
            player.onUpdateAbilities();
        }
    }

    private void restoreFlightLease() {
        if (!flightLease.isLeased()) {
            return;
        }
        if (getUser() instanceof ServerPlayer player) {
            if (flightLease.restore(
                    player.gameMode.getGameModeForPlayer(),
                    player.getAbilities())) {
                player.onUpdateAbilities();
            }
        }
        else {
            flightLease.clear();
        }
    }

    private void eraseNearby(
            LivingEntity user, VoidMode mode) {
        AABB area = user.getBoundingBox()
                .inflate(CreamSpec.VOID_RADIUS * StandUserSize.moveSizeScale(user));
        boolean erased = false;
        List<Entity> reached = level().getEntities(
                user, area, candidate -> candidate != this);
        // Whoever the ball has let go of for a tick is struck anew.
        if (mode != VoidMode.DASH && !savedByCorpse.isEmpty()) {
            Set<UUID> stillReached = new HashSet<>();
            for (Entity entity : reached) {
                if (entity instanceof LivingEntity living) {
                    stillReached.add(StandUtil.getStandUser(living).getUUID());
                }
            }
            savedByCorpse.retainAll(stillReached);
        }
        for (Entity entity : reached) {
            if (entity == user
                    || entity.isPassengerOfSameVehicle(user)
                    || isEntityBlacklisted(entity)
                    || entity instanceof ItemEntity drop
                            && (!deleteItems(mode) || isStandProof(drop.getItem()))) {
                continue;
            }
            // 1.16 gathered without spectators; the ball also spared a
            // player whose abilities.invulnerable was set, the dash any
            // entity with the invulnerable flag (a Creative player stayed
            // hit by the dash's out-of-world damage).
            if (entity.isSpectator()
                    || mode == VoidMode.BALL
                            && entity instanceof Player player
                            && player.getAbilities().invulnerable
                    || mode == VoidMode.DASH
                            && entity.isInvulnerable()) {
                continue;
            }

            if (entity instanceof LivingEntity living) {
                LivingEntity struck = StandUtil.getStandUser(living);
                if (!JojoModUtil.canHarm(user, living)
                        || erasedEntities.contains(
                                living.getUUID())
                        || savedByCorpse.contains(struck.getUUID())) {
                    continue;
                }
                boolean hadTheCorpse =
                        SaintCorpseHolders.isStandUserWithAll(struck);
                boolean hit;
                if (CreamConfig.VOID_INSTAKILLS.get()) {
                    hit = living.hurt(
                            SaintCorpseHolders.asAttack(
                                    living.damageSources().genericKill()),
                            Float.MAX_VALUE);
                    if (hit) {
                        erasedEntities.add(living.getUUID());
                    }
                }
                else if (!damageCooldowns.containsKey(
                        living.getUUID())) {
                    hit = living.hurt(
                            SaintCorpseHolders.asAttack(
                                    living.damageSources().fellOutOfWorld()),
                            CreamConfig.VOID_DAMAGE.get()
                                    .floatValue());
                    damageCooldowns.put(
                            living.getUUID(),
                            CreamConfig.VOID_DAMAGE_COOLDOWN.get());
                }
                else {
                    hit = false;
                }
                if (hadTheCorpse && struck.isAlive()
                        && !SaintCorpseHolders.isStandUserWithAll(struck)) {
                    erasedEntities.remove(living.getUUID());
                    savedByCorpse.add(struck.getUUID());
                }
                erased |= CreamConfig.VOID_INSTAKILLS.get()
                        ? hit
                        : hit && !living.isAlive();
            }
            else if (erasedEntities.add(entity.getUUID())) {
                entity.discard();
                erased |= CreamConfig.VOID_INSTAKILLS.get();
            }
        }
        // 1.16 CreamVoidBall :291 and CreamVoidDash :198: one cream_void a
        // tick for what the void took (the plain-damage mode only for a kill)
        if (erased) {
            playVoidSound(CreamAddon.CREAM_VOID.get());
        }
    }

    private void eraseBlocks(LivingEntity user) {
        int radius = Math.max(1, Math.round(StandUserSize.moveSizeScale(user)));
        if (canBreakBlocks()) {
            BlockPos center = BlockPos.containing(
                    user.getX(),
                    user.getY() - 0.5D,
                    user.getZ());
            for (BlockPos pos : BlockPos.betweenClosed(
                    center.offset(-radius, -radius, -radius),
                    center.offset(radius, radius, radius))) {
                BlockState state = level().getBlockState(pos);
                if (!state.isAir()
                        && state.getDestroySpeed(level(), pos) >= 0.0F
                        && !isBlockBlacklisted(state)
                        && StandBlockBreaking.hit(level(), pos, user)) {
                    level().destroyBlock(pos, false, user);
                }
            }
        }

        if (CreamConfig.CONVERT_GRASS_TO_DIRT.get()) {
            BlockPos below = user.blockPosition().below();
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    BlockPos pos = below.offset(x, 0, z);
                    BlockState state = level().getBlockState(pos);
                    if (state.is(Blocks.GRASS_BLOCK)
                            || state.is(Blocks.MYCELIUM)
                            || state.is(Blocks.PODZOL)) {
                        level().setBlockAndUpdate(
                                pos, Blocks.DIRT.defaultBlockState());
                    }
                }
            }
        }
    }

    private boolean canBreakBlocks() {
        return CreamConfig.EXCLUDE_VOID_FROM_BLOCK_BREAKING.get()
                || JojoModUtil.breakingBlocksEnabled(level(), this);
    }

    private boolean isBlockBlacklisted(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(
                state.getBlock());
        return state.is(CreamAddon.VOID_BARRIER)
                || CreamConfig.VOID_BLOCK_BLACKLIST.get()
                        .contains(id.toString());
    }

    private boolean isEntityBlacklisted(Entity entity) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(
                entity.getType());
        return CreamConfig.VOID_ENTITY_BLACKLIST.get()
                .contains(id.toString());
    }

    public static boolean isStandProof(ItemStack stack) {
        return StandProofHistory.keepsStack(stack);
    }

    private static boolean deleteItems(VoidMode mode) {
        return mode == VoidMode.DASH
                ? CreamConfig.VOID_DASH_DELETE_ITEMS.get()
                : CreamConfig.VOID_BALL_DELETE_ITEMS.get();
    }

    private static float staminaCostPerTick(
            LivingEntity user,
            StandPower power,
            VoidMode mode) {
        if (mode == VoidMode.DASH) {
            return 4.0F;
        }
        boolean vampire = PlayerPower.getPowerData(
                user, ModPlayerPowers.VAMPIRISM).isPresent();
        if (!CreamConfig.PROGRESSIVE_STAMINA_COST.get()) {
            if (mode == VoidMode.BALL) {
                return (vampire
                        ? CreamConfig
                                .VOID_BALL_STAMINA_PER_TICK_VAMPIRE
                        : CreamConfig.VOID_BALL_STAMINA_PER_TICK)
                        .get().floatValue();
            }
            return (vampire
                    ? CreamConfig
                            .SEMI_VOID_STAMINA_PER_TICK_VAMPIRE
                    : CreamConfig.SEMI_VOID_STAMINA_PER_TICK)
                    .get().floatValue();
        }

        int resolve = power.getResolveLevel();
        if (resolve >= 4) {
            return (vampire
                    ? CreamConfig.STAMINA_COST_RESOLVE_4_VAMPIRE
                    : CreamConfig.STAMINA_COST_RESOLVE_4)
                    .get().floatValue();
        }
        if (resolve >= 3) {
            return (vampire
                    ? CreamConfig.STAMINA_COST_RESOLVE_3_VAMPIRE
                    : CreamConfig.STAMINA_COST_RESOLVE_3)
                    .get().floatValue();
        }
        return (vampire
                ? CreamConfig.STAMINA_COST_RESOLVE_2_VAMPIRE
                : CreamConfig.STAMINA_COST_RESOLVE_2)
                .get().floatValue();
    }

    private void applyCooldowns(
            LivingEntity user,
            VoidMode origin,
            VoidMode ending,
            int usedTicks) {
        StandPower power = StandPower.get(user);
        if (power == null) {
            return;
        }
        boolean vampire = PlayerPower.getPowerData(
                user, ModPlayerPowers.VAMPIRISM).isPresent();
        if (ending == VoidMode.DASH) {
            int cooldown = CreamConfig.VOID_DASH_COOLDOWN.get();
            power.setAbilityCooldown(
                    CreamAddon.CREAM_VOID_DASH_NAME, cooldown);
            if (origin == VoidMode.BALL) {
                power.setAbilityCooldown(
                        CreamAddon.CREAM_VOID_BALL_NAME, cooldown);
            }
            else if (origin == VoidMode.SEMI) {
                power.setAbilityCooldown(
                        CreamAddon.CREAM_SEMI_VOID_NAME, cooldown);
            }
            return;
        }
        if (origin == VoidMode.BALL) {
            power.setAbilityCooldown(
                    CreamAddon.CREAM_VOID_BALL_NAME,
                    ballCooldown(usedTicks, vampire));
        }
        else if (origin == VoidMode.SEMI) {
            power.setAbilityCooldown(
                    CreamAddon.CREAM_SEMI_VOID_NAME,
                    semiCooldown(usedTicks, vampire));
        }
    }

    private static int ballCooldown(
            int usedTicks, boolean vampire) {
        if (!CreamConfig.VOID_BALL_DYNAMIC_COOLDOWN.get()) {
            return vampire
                    ? CreamConfig.VOID_BALL_VAMPIRE_COOLDOWN.get()
                    : CreamConfig.VOID_BALL_COOLDOWN.get();
        }
        double multiplier = vampire
                ? CreamConfig
                        .VOID_BALL_VAMPIRE_COOLDOWN_MULTIPLIER
                        .get()
                : CreamConfig.VOID_BALL_DYNAMIC_MULTIPLIER.get();
        int minimum = vampire
                ? CreamConfig.VOID_BALL_VAMPIRE_MINIMUM.get()
                : CreamConfig.VOID_BALL_DYNAMIC_MINIMUM.get();
        return Math.max(
                minimum, (int) Math.ceil(usedTicks * multiplier));
    }

    private static int semiCooldown(
            int usedTicks, boolean vampire) {
        if (!CreamConfig.SEMI_VOID_DYNAMIC_COOLDOWN.get()) {
            return vampire
                    ? CreamConfig.SEMI_VOID_VAMPIRE_COOLDOWN.get()
                    : CreamConfig.SEMI_VOID_COOLDOWN.get();
        }
        double multiplier = vampire
                ? CreamConfig
                        .SEMI_VOID_VAMPIRE_COOLDOWN_MULTIPLIER
                        .get()
                : CreamConfig.SEMI_VOID_DYNAMIC_MULTIPLIER.get();
        int minimum = vampire
                ? CreamConfig.SEMI_VOID_VAMPIRE_MINIMUM.get()
                : CreamConfig.SEMI_VOID_DYNAMIC_MINIMUM.get();
        return Math.max(
                minimum, (int) Math.ceil(usedTicks * multiplier));
    }

    private void tickDamageCooldowns() {
        Iterator<Map.Entry<UUID, Integer>> iterator =
                damageCooldowns.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Integer> entry = iterator.next();
            int remaining = entry.getValue() - 1;
            if (remaining <= 0) {
                iterator.remove();
            }
            else {
                entry.setValue(remaining);
            }
        }
    }

    /** The Disabler's end of a void: as its running out ends it, with the cooldown, and with the action cleared. */
    public void endVoidByNullification() {
        endAndClearAction(true);
    }

    private void endAndClearAction(boolean applyCooldown) {
        boolean goingAnyway = isUnsummoning() || isRemoved();
        endVoidMode(applyCooldown);
        if (!goingAnyway) {
            LivingComponentAction.getComponent(this)
                    .setAction(null, SyncType.TRACKING_AND_SELF);
        }
    }

    private void playVoidSound(
            net.minecraft.sounds.SoundEvent sound) {
        LivingEntity user = getUser();
        if (user != null) {
            level().playSound(
                    null,
                    user.getX(),
                    user.getY(),
                    user.getZ(),
                    sound,
                    SoundSource.PLAYERS,
                    1.0F,
                    1.0F);
        }
    }

    public enum VoidMode {
        NONE((byte) 0),
        BALL((byte) 1),
        DASH((byte) 2),
        SEMI((byte) 3);

        private final byte id;

        VoidMode(byte id) {
            this.id = id;
        }

        private static VoidMode fromId(byte id) {
            return switch (id) {
                case 1 -> BALL;
                case 2 -> DASH;
                case 3 -> SEMI;
                default -> NONE;
            };
        }
    }
}
