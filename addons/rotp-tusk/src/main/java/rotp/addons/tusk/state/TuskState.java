package rotp.addons.tusk.state;

import java.util.Arrays;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.INBTSerializable;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.ability.Act1Nails;
import rotp.addons.tusk.ability.Act1PointShot;
import rotp.addons.tusk.ability.Act2Nails;
import rotp.addons.tusk.ability.Act4Nails;
import rotp.addons.tusk.ability.TuskShockwave;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.entity.NailAirBladeEntity;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.stand.TuskActStats;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.addons.tusk.util.NailAirSlashMotion;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class TuskState implements INBTSerializable<CompoundTag> {
    private static final int NAILS_PER_HAND = 5;
    private static final int NAIL_SLOTS = 10;
    private static final int MAX_NAIL_COOLDOWN = 1_728_000;
    private static final int MAX_ACT_CHANGE_TICKS = 200;
    private static final int AIR_THROW_DURATION = 10;
    private static final int NAIL_LEAP_DURATION = 60;
    private static final int SHOT_DURATION = 10;
    private static final int SHOCKWAVE_RELEASE_TICK = 11;
    private static final int SHOCKWAVE_DURATION = 14;
    private static final int REMOTE_FACE_DURATION = 12;

    private final Player owner;
    private final TuskEvolution evolution;
    private final HoleControl holes;
    private final HoleTargetMark holeMark;
    private final int[] sharedCooldowns = new int[NAIL_SLOTS];
    private final int[] sharedCooldownLengths = new int[NAIL_SLOTS];
    private int act;
    private int previousAct;
    private int pendingAct = -1;
    private int changeTicks;
    private UUID changingStand;
    private ResourceKey<Level> changeDimension;
    private boolean stateSynced;
    private int cavalrySpin;
    private boolean infiniteSpinning;
    private boolean standInNail;
    private boolean executionCharging;
    private boolean nailMode;
    private boolean charging;
    private boolean fired;
    private int chargeTicks;
    private boolean chargeSoundStarted;
    private boolean perfectChargeSoundPlayed;
    private int shotTicks;
    private int shotCount;
    private int shotSlot;
    private int act2FireDelay;
    private int shockTicks = -1;
    private int nailLeapTicks = -1;
    private int airThrowTicks;
    private int airThrowMask;
    private HumanoidArm airThrowArm = HumanoidArm.RIGHT;
    private Vec3 remoteFacePoint;
    private int remoteFaceTicks;

    public TuskState(Player owner) {
        this.owner = owner;
        this.evolution = new TuskEvolution(owner);
        this.holes = new HoleControl(owner, this);
        this.holeMark = new HoleTargetMark(owner, this);
    }

    public TuskEvolution evolution() {
        return evolution;
    }

    public int getAct() {
        return act;
    }

    public int getPrevAct() {
        return previousAct;
    }

    public boolean isChangingAct() {
        return pendingAct >= 0;
    }

    public int getPendingAct() {
        return pendingAct;
    }

    public HoleControl holes() {
        return holes;
    }

    public HoleTargetMark holeMark() {
        return holeMark;
    }

    public int getCavalrySpin() {
        return owner.level().isClientSide() ? cavalrySpin : TuskGoldenSpin.amount(owner);
    }

    public boolean isInfiniteSpinning() {
        return owner.level().isClientSide() ? infiniteSpinning : TuskGoldenSpin.active(owner);
    }

    public boolean isExecutionCharging() {
        if (owner.level().isClientSide()) {
            return executionCharging;
        }
        TuskEntity stand = act4Stand();
        return stand != null && stand.isExecutionCharging();
    }

    public boolean isStandInNail() {
        if (owner.level().isClientSide()) {
            return standInNail;
        }
        TuskEntity stand = act4Stand();
        return stand != null && stand.getNailPhase() == 2;
    }

    public int getNailCount() {
        if (act == TuskAddon.ACT_1) {
            return Act1Nails.MAX_NAILS;
        }
        int ready = 0;
        for (int slot = 0; slot < NAIL_SLOTS; slot++) {
            if (availableHoleSlot(slot) && isNailReady(slot)) {
                ready++;
            }
        }
        return ready;
    }

    public int getNailCooldown(int slot) {
        return validNailSlot(slot) && !creative() ? sharedCooldowns[slot] : 0;
    }

    public int getNailCooldownLength(int slot) {
        return validNailSlot(slot) ? Math.max(1, sharedCooldownLengths[slot]) : 1;
    }

    public boolean isNailReady(int slot) {
        return validNailSlot(slot) && getNailCooldown(slot) == 0;
    }

    public boolean availableHoleSlot(int slot) {
        return validNailSlot(slot) && (!holes.armOnly() || armForSlot(slot) == HumanoidArm.RIGHT);
    }

    private static boolean validNailSlot(int slot) {
        return slot >= 0 && slot < NAIL_SLOTS;
    }

    private boolean creative() {
        return owner.getAbilities().instabuild;
    }

    public int nextAct2Slot() {
        for (int slot = 0; slot < NAIL_SLOTS; slot++) {
            if (availableHoleSlot(slot) && isNailReady(slot)) {
                return slot;
            }
        }
        return -1;
    }

    public boolean canFireAct2() {
        return (act != TuskAddon.ACT_4 || act4Stand() != null)
                && (creative() || act2FireDelay == 0 && nextAct2Slot() >= 0);
    }

    private TuskEntity act4Stand() {
        if (act != TuskAddon.ACT_4) {
            return null;
        }
        StandPower power = StandPower.get(owner);
        if (power != null && power.getSummonedStandEntity() instanceof TuskEntity stand
                && stand.getAct() == TuskAddon.ACT_4 && stand.getUser() == owner
                && stand.isAlive() && !stand.isRemoved()) {
            return stand;
        }
        return null;
    }

    public void playSkillNailShot(int slot) {
        if (validNailSlot(slot)) {
            shotSlot = slot;
            shotCount = 1;
            shotTicks = SHOT_DURATION;
            sync();
        }
    }

    public HumanoidArm getFiringArm() {
        return holes.armOnly() ? HumanoidArm.RIGHT : armForSlot(shotTicks > 0 ? shotSlot : nextAct2Slot());
    }

    private HumanoidArm armForSlot(int slot) {
        HumanoidArm main = owner.getMainArm();
        return slot >= NAILS_PER_HAND ? main.getOpposite() : main;
    }

    public int getVisualNailSlot() {
        return nextAct2Slot();
    }

    public boolean useNail() {
        if (owner.level().isClientSide()) {
            return false;
        }
        if (act == TuskAddon.ACT_1 || creative()) {
            return true;
        }
        int slot = nextAct2Slot();
        if (slot < 0) {
            return false;
        }
        setNailCooldown(slot, TuskConfig.cooldown(act));
        return true;
    }

    public void setNailCooldown(int slot, int cooldown) {
        if (!owner.level().isClientSide() && validNailSlot(slot)) {
            storeNailCooldown(slot, cooldown);
            sync();
        }
    }

    private void storeNailCooldown(int slot, int cooldown) {
        int ticks = Mth.clamp(cooldown, 0, MAX_NAIL_COOLDOWN);
        sharedCooldowns[slot] = ticks;
        sharedCooldownLengths[slot] = ticks;
    }

    public boolean regrowOneNail() {
        if (owner.level().isClientSide()) {
            return false;
        }
        int next = -1;
        for (int slot = 0; slot < NAIL_SLOTS; slot++) {
            if (sharedCooldowns[slot] > 0 && (next < 0 || sharedCooldowns[slot] < sharedCooldowns[next])) {
                next = slot;
            }
        }
        if (next < 0) {
            return false;
        }
        setNailCooldown(next, 0);
        return true;
    }

    public void clearNailCooldowns() {
        if (!owner.level().isClientSide()) {
            Arrays.fill(sharedCooldowns, 0);
            Arrays.fill(sharedCooldownLengths, 0);
            sync();
        }
    }

    public boolean isNailMode() {
        return nailMode;
    }

    public void toggleNailMode() {
        nailMode = !nailMode;
        sync();
    }

    public void fireQuickNail() {
        if (act == TuskAddon.ACT_1) {
            fireBurst(1);
        } else if (canFireAct2()) {
            fireAct2(0);
        }
        resetCharge();
        sync();
    }

    public boolean isCharging() {
        return charging;
    }

    public boolean hasFired() {
        return fired;
    }

    public int getChargeTicks() {
        return chargeTicks;
    }

    public int getChargeCount() {
        if (!charging || fired) {
            return 0;
        }
        return act == TuskAddon.ACT_1 ? Act1Nails.count(chargeTicks) : 1;
    }

    public int getShotTicks() {
        return shotTicks;
    }

    public int getShotCount() {
        return shotCount;
    }

    public int getShockTicks() {
        return shockTicks;
    }

    public boolean isShockwaving() {
        return shockTicks >= 0;
    }

    public int getNailLeapTicks() {
        return nailLeapTicks;
    }

    public boolean isNailLeaping() {
        return nailLeapTicks >= 0 && nailLeapTicks < 7;
    }

    public int airThrowTicks() {
        return airThrowTicks;
    }

    public int airThrowMask() {
        return airThrowMask;
    }

    public HumanoidArm airThrowArm() {
        return airThrowArm;
    }

    public void beginCharge() {
        if (owner.level().isClientSide() || TuskTimeStop.blocked(owner)
                || act != TuskAddon.ACT_1 && !canFireAct2()) {
            return;
        }
        resetCharge();
        charging = true;
        faceRemoteShot();
        if (act == TuskAddon.ACT_1) {
            playBurstChargeSound(1);
        }
        sync();
    }

    public void chargeTick(int ticks) {
        if (owner.level().isClientSide() || !charging || fired || TuskTimeStop.blocked(owner)) {
            return;
        }
        int previous = chargeTicks;
        chargeTicks = Mth.clamp(ticks, 0, fullChargeTicks());
        if (act == TuskAddon.ACT_1) {
            int count = Act1Nails.count(chargeTicks);
            if (Act1Nails.count(previous) != count) {
                playBurstChargeSound(count);
                sync();
            }
            return;
        }
        if (!chargeSoundStarted && chargeTicks >= 20) {
            chargeSoundStarted = true;
            playSound(holes.active() ? holes.eye() : owner.position(), TuskAddon.ACT2_CHARGE.get(), 1.0F, 1.0F);
        }
        playPerfectChargeVoice(chargeTicks);
        if (previous / 5 != chargeTicks / 5) {
            sync();
        }
    }

    private void playPerfectChargeVoice(int ticks) {
        if (ticks >= Act2Nails.FULL_CHARGE && !perfectChargeSoundPlayed && TuskGoldenSpin.active(owner)) {
            TuskEntity stand = act4Stand();
            if (stand != null && !stand.isManuallyControlled() && !stand.isNailAssaultBusy()) {
                perfectChargeSoundPlayed = true;
                owner.level().playSound(null, owner, TuskAddon.JOHNNY_PERFECT_GOLDEN_SPIN.get(),
                        owner.getSoundSource(), 1.0F, 1.0F);
            }
        }
    }

    private int fullChargeTicks() {
        return act == TuskAddon.ACT_1 ? Act1Nails.FULL_CHARGE_TICKS : Act2Nails.FULL_CHARGE;
    }

    private void playBurstChargeSound(int count) {
        boolean finger = count <= NAIL_SLOTS;
        SoundEvent sound = finger ? TuskAddon.ACT1_CHARGE.get() : SoundEvents.EXPERIENCE_ORB_PICKUP;
        float pitch = finger ? 0.8F + (count - 1) * 0.15F : 2.0F - (count - NAIL_SLOTS) * 0.1F;
        playSound(owner.position(), sound, 1.0F, pitch);
    }

    public void endCharge(boolean release, int ticks) {
        if (owner.level().isClientSide() || !charging) {
            return;
        }
        if (release && !fired && owner.isAlive() && !TuskTimeStop.blocked(owner)) {
            if (act == TuskAddon.ACT_1) {
                fireBurst(Act1Nails.count(ticks));
            } else if (canFireAct2()) {
                fireAct2(ticks);
            }
        }
        resetCharge();
        sync();
    }

    private void resetCharge() {
        charging = false;
        fired = false;
        chargeTicks = 0;
        chargeSoundStarted = false;
        perfectChargeSoundPlayed = false;
    }

    public void cancelTransient() {
        resetCharge();
        airThrowTicks = 0;
        airThrowMask = 0;
        nailLeapTicks = -1;
        shotTicks = 0;
        shotCount = 0;
        shockTicks = -1;
        remoteFacePoint = null;
        remoteFaceTicks = 0;
        holes.stop(false);
    }

    private void fireAct2(int ticks) {
        boolean act4 = act == TuskAddon.ACT_4;
        if (TuskTimeStop.frozen(owner) && (!act4 || ticks < Act2Nails.FULL_CHARGE)) {
            return;
        }
        int slot = nextAct2Slot();
        if (slot < 0) {
            return;
        }
        faceRemoteShot();
        fired = true;
        shotSlot = slot;
        shotTicks = SHOT_DURATION;
        shotCount = 1;
        if (creative()) {
            act2FireDelay = 0;
        } else {
            storeNailCooldown(slot, TuskConfig.cooldown(act));
            act2FireDelay = Act2Nails.FIRE_DELAY;
        }

        if (act4) {
            playPerfectChargeVoice(ticks);
            TuskEntity stand = act4Stand();
            if (ticks >= Act2Nails.FULL_CHARGE && TuskGoldenSpin.active(owner)
                    && stand != null && !stand.isManuallyControlled() && stand.beginNailShot(ticks, slot)) {
                return;
            }
            NailEntity nail = Act4Nails.spawn(owner, ticks, slot, false);
            if (nail != null && nail.isGolden()) {
                owner.level().playSound(null, owner, TuskAddon.JOHNNY_GOLDEN_SPIN_NAIL.get(),
                        owner.getSoundSource(), 1.0F, 1.0F);
            }
            return;
        }

        HumanoidArm arm = armForSlot(slot);
        boolean inHole = holes.active();
        NailEntity nail = new NailEntity(owner, owner.level());
        nail.setPointShot(true);
        nail.setChargeTicks(ticks);
        nail.setPos(inHole ? holes.muzzle(arm) : Act1PointShot.muzzle(owner, arm));
        Vec3 direction = inHole ? holes.aimPoint().subtract(nail.position()).normalize()
                : Act1PointShot.direction(owner, nail.position());
        nail.shoot(direction.x, direction.y, direction.z, Act2Nails.speed(ticks), 0.0F);
        owner.level().addFreshEntity(nail);

        playSound(nail.position(), TuskAddon.ACT2_SHOOT.get(), 1.0F, 0.9F + owner.getRandom().nextFloat() * 0.2F);
        if (nail.isGolden()) {
            LivingEntity projection = inHole ? holes.projection() : null;
            playSound(projection != null ? projection.position() : owner.position(),
                    TuskAddon.JOHNNY_GOLDEN_SPIN_NAIL.get(), 1.0F, 1.0F);
        }
    }

    private void fireBurst(int count) {
        Vec3 remoteAim = faceRemoteShot();
        fired = true;
        shotCount = count;
        shotTicks = SHOT_DURATION;
        Vec3 right = Vec3.directionFromRotation(0.0F, owner.getYRot() - 90.0F);
        for (int i = 0; i < count; i++) {
            NailEntity nail = new NailEntity(owner, owner.level());
            boolean toe = i >= NAIL_SLOTS;
            if (count == 1) {
                nail.setPointShot(true);
                nail.setPos(Act1PointShot.muzzle(owner));
                Vec3 direction = Act1PointShot.direction(owner, nail.position());
                nail.shoot(direction.x, direction.y, direction.z, 1.5F, 0.0F);
            } else {
                int finger = i % NAILS_PER_HAND;
                double side = i % NAIL_SLOTS < NAILS_PER_HAND ? 1.0 : -1.0;
                double offset = side * (toe ? 0.16 : 0.28) + (finger - 2) * 0.025;
                double height = toe ? 0.2 : owner.getBbHeight() * 0.75;
                nail.setPos(owner.position().add(right.scale(offset)).add(0.0, height, 0.0));
                float spread = (float) Math.pow((i % NAIL_SLOTS) * 0.35, 2.3);
                if (remoteAim != null) {
                    Vec3 direction = remoteAim.subtract(nail.position());
                    nail.shoot(direction.x, direction.y, direction.z, 1.5F, spread);
                } else {
                    nail.shootFromRotation(owner, owner.getXRot() - 0.5F, owner.getYRot(), 0.0F, 1.5F, spread);
                }
            }
            nail.setGuardBreak(count >= NAIL_SLOTS && !toe);
            owner.level().addFreshEntity(nail);
        }
        playSound(owner.position(), TuskAddon.ACT1_SHOOT.get(), 1.0F, 1.0F);
        if (count > NAIL_SLOTS) {
            playSound(owner.position(), TuskAddon.ACT1_SHOOT.get(), 0.7F, 2.0F);
        }
        sync();
    }

    public void startNailLeap() {
        if (act >= TuskAddon.ACT_4 || owner.level().isClientSide() || !owner.onGround() || owner.isPassenger()
                || holes.active() || charging || isShockwaving() || isNailLeaping()) {
            return;
        }
        nailLeapTicks = 0;
        Vec3 look = owner.getLookAngle().multiply(1.0, 0.0, 1.0);
        look = look.lengthSqr() < 1.0E-6 ? Vec3.directionFromRotation(0.0F, owner.getYRot()) : look.normalize();
        owner.setDeltaMovement(look.scale(2.0).add(0.0, 3.0, 0.0).normalize().scale(1.3));
        owner.hasImpulse = true;
        owner.hurtMarked = true;
        owner.fallDistance = 0.0F;
        if (owner instanceof ServerPlayer player) {
            player.connection.send(new ClientboundSetEntityMotionPacket(owner));
        }

        NailAirBladeEntity burst = new NailAirBladeEntity(owner, owner.level());
        burst.setLeapBurst();
        burst.setPos(owner.position().add(0.0, 0.8, 0.0));
        if (owner.level().addFreshEntity(burst)) {
            burst.tick();
        }
        playSound(owner.position(), TuskAddon.TUSK_NAIL_LEAP.get(), 1.0F, 1.0F);
        sync();
    }

    public void startShockwave() {
        if (act < TuskAddon.ACT_4 && !owner.level().isClientSide() && owner.onGround()
                && !holes.active() && !charging && !isShockwaving()) {
            shockTicks = 0;
            playSound(owner.position(), TuskAddon.TUSK_NAIL_LEAP.get(), 1.0F, 1.0F);
            sync();
        }
    }

    public void startAirThrow(HumanoidArm arm) {
        if (!owner.level().isClientSide()) {
            airThrowTicks = AIR_THROW_DURATION;
            airThrowArm = arm;
            airThrowMask = NailAirSlashMotion.readyMask(owner, this, arm);
            sync();
        }
    }

    private void playSound(Vec3 position, SoundEvent sound, float volume, float pitch) {
        owner.level().playSound(null, position.x, position.y, position.z, sound, owner.getSoundSource(), volume, pitch);
    }

    public boolean selectAct(int next) {
        StandPower power = StandPower.get(owner);
        if (!canSelectAct(power, next)) {
            return false;
        }
        if (next == act) {
            return true;
        }
        cancelTransient();
        nailMode = false;
        previousAct = act;
        act = next;
        if (act == TuskAddon.ACT_1) {
            holeMark.clear(false);
        }
        stopAction(LivingComponentAction.getExistingComponent(owner, PowerClass.STAND));
        TuskActStats.apply(owner);
        if (power.getSummonedStandEntity() instanceof TuskEntity stand) {
            stopAction(LivingComponentAction.getExistingComponent(stand));
            stand.applyAct(act);
        }
        sync();
        return true;
    }

    public void restoreActForMigration(int savedAct) {
        clearActChange();
        evolution.markLegacyMigration();
        evolution.refresh();
        previousAct = act;
        act = Mth.clamp(savedAct, TuskAddon.ACT_1, TuskAddon.ACT_4);
        TuskActStats.apply(owner);
    }

    public boolean requestAct(int next) {
        StandPower power = StandPower.get(owner);
        if (!canSelectAct(power, next) || TuskTimeStop.blocked(owner)) {
            return false;
        }
        if (isChangingAct()) {
            return pendingAct == next;
        }
        if (next == act) {
            return true;
        }
        stopAction(LivingComponentAction.getExistingComponent(owner, PowerClass.STAND));
        cancelTransient();
        if (power.getSummonedStandEntity() instanceof TuskEntity stand) {
            stopAction(LivingComponentAction.getExistingComponent(stand));
            pendingAct = next;
            changingStand = stand.getUUID();
            changeDimension = owner.level().dimension();
            changeTicks = 0;
            power.getPowerType().unsummon(owner, power);
            sync();
            return true;
        }
        return selectAct(next) && TuskAddon.TUSK.get().summonAfterActChange(owner, power);
    }

    private boolean canSelectAct(StandPower power, int next) {
        if (owner.level().isClientSide() || !owner.isAlive()
                || next < TuskAddon.ACT_1 || next > TuskAddon.ACT_4
                || power == null || !TuskAddon.isTuskUser(owner) || !power.canUsePower()) {
            return false;
        }
        evolution.refresh();
        return evolution.canChooseAct(next);
    }

    private static void stopAction(LivingComponentAction component) {
        if (component != null && component.getAction() != null) {
            component.setAction(null, SyncType.TRACKING_AND_SELF);
        }
    }

    private void clearActChange() {
        pendingAct = -1;
        changingStand = null;
        changeDimension = null;
        changeTicks = 0;
    }

    private void tickActChange() {
        if (!isChangingAct()) {
            return;
        }

        StandPower power = StandPower.get(owner);
        if (owner.isRemoved() || !owner.level().dimension().equals(changeDimension)
                || !canSelectAct(power, pendingAct) || ++changeTicks > MAX_ACT_CHANGE_TICKS) {
            clearActChange();
            sync();
            return;
        }

        StandEntity stand = power.getSummonedStandEntity();
        if (power.isSummoned()) {
            if (stand == null || !stand.getUUID().equals(changingStand)) {
                clearActChange();
                sync();
                return;
            }
            if (stand.isAddedToLevel() && !stand.isRemoved()) {
                return;
            }
            power.getPowerType().forceUnsummon(owner, power);
        }

        int next = pendingAct;
        clearActChange();
        if (selectAct(next)) {
            TuskAddon.TUSK.get().summonAfterActChange(owner, power);
        }
    }

    private Vec3 faceRemoteShot() {
        if (Act1PointShot.aimView(owner) == owner) {
            return null;
        }
        remoteFacePoint = Act1PointShot.aimPoint(owner);
        remoteFaceTicks = REMOTE_FACE_DURATION;
        return remoteFacePoint;
    }

    private void tickRemoteFacing() {
        if (remoteFaceTicks <= 0) {
            return;
        }
        if (!owner.isAlive() || owner.isRemoved() || owner.isUsingItem() || Act1PointShot.aimView(owner) == owner) {
            remoteFacePoint = null;
            remoteFaceTicks = 0;
            return;
        }
        if (charging) {
            remoteFacePoint = Act1PointShot.aimPoint(owner);
        }
        Vec3 delta = remoteFacePoint.subtract(owner.getEyePosition());
        if (delta.lengthSqr() >= 1.0E-8) {
            float yaw = delta.horizontalDistanceSqr() > 1.0E-8
                    ? (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0) : owner.getYRot();
            float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
            owner.setYRot(turn(owner.getYRot(), yaw, 60.0F));
            owner.setXRot(turn(owner.getXRot(), pitch, 35.0F));
            owner.yHeadRot = owner.getYRot();
            owner.yBodyRot = owner.getYRot();
        }
        if (!charging && --remoteFaceTicks == 0) {
            remoteFacePoint = null;
        }
    }

    private static float turn(float current, float target, float maximum) {
        float error = Mth.wrapDegrees(target - current);
        return current + (Math.abs(error) < 0.5F ? error : Mth.clamp(error * 0.7F, -maximum, maximum));
    }

    public void tick() {
        if (airThrowTicks > 0) {
            airThrowTicks--;
        }
        if (nailLeapTicks >= 0) {
            owner.fallDistance = 0.0F;
            if (++nailLeapTicks > NAIL_LEAP_DURATION) {
                nailLeapTicks = -1;
            }
        }
        holes.tick();
        holeMark.tick();
        tickRemoteFacing();
        if (shotTicks > 0) {
            shotTicks--;
        }
        if (act2FireDelay > 0) {
            act2FireDelay--;
        }

        boolean hasCooldown = false;
        boolean nailReady = false;
        for (int slot = 0; slot < NAIL_SLOTS; slot++) {
            if (sharedCooldowns[slot] > 0) {
                hasCooldown = true;
                if (--sharedCooldowns[slot] == 0) {
                    nailReady = true;
                }
            }
        }
        if (owner.level().isClientSide()) {
            if (charging && !fired) {
                chargeTicks = Math.min(chargeTicks + 1, fullChargeTicks());
            }
            if (isShockwaving() && ++shockTicks > SHOCKWAVE_DURATION) {
                shockTicks = -1;
            }
            return;
        }
        if (nailMode && act4Stand() == null) {
            nailMode = false;
            sync();
        }
        tickActChange();
        TuskGoldenSpin.tick(owner);
        if (nailReady || hasCooldown && owner.tickCount % 20 == 0) {
            sync();
        }
        tickNailActions();
        holes.finishServerTick();
    }

    private void tickNailActions() {
        if (!charging && !isShockwaving()) {
            return;
        }
        StandPower power = StandPower.get(owner);
        if (!owner.isAlive() || power == null || !power.isSummoned() || !TuskAddon.isTuskUser(owner)
                || !power.canUsePower() || owner.isUsingItem()) {
            cancelTransient();
            sync();
            return;
        }
        if (isShockwaving()) {
            if (++shockTicks == SHOCKWAVE_RELEASE_TICK) {
                TuskShockwave.release(owner);
            }
            if (shockTicks > SHOCKWAVE_DURATION) {
                shockTicks = -1;
                sync();
            }
        }
    }

    public void sync() {
        if (owner instanceof ServerPlayer player) {
            TuskStateSync.send(player);
        }
    }

    public CompoundTag toNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Act", act);
        tag.putInt("PrevAct", previousAct);
        evolution.save(tag);
        tag.putIntArray("NailCooldowns", sharedCooldowns.clone());
        tag.putIntArray("NailCooldownLengths", sharedCooldownLengths.clone());
        return tag;
    }

    public CompoundTag toSyncNBT() {
        CompoundTag tag = toNBT();
        evolution.writeSync(tag);
        tag.putInt("PendingAct", pendingAct);
        tag.putInt("CavalrySpin", getCavalrySpin());
        tag.putBoolean("InfiniteSpinning", isInfiniteSpinning());
        tag.putBoolean("StandInNail", isStandInNail());
        tag.putBoolean("ExecutionCharging", isExecutionCharging());
        tag.putInt("NailLeapTicks", nailLeapTicks);
        tag.putInt("AirThrowTicks", airThrowTicks);
        tag.putInt("AirThrowMask", airThrowMask);
        tag.putBoolean("AirThrowLeft", airThrowArm == HumanoidArm.LEFT);
        tag.putBoolean("NailMode", nailMode);
        tag.putBoolean("Charging", charging);
        tag.putBoolean("Fired", fired);
        tag.putInt("ChargeTicks", chargeTicks);
        tag.putInt("ShotTicks", shotTicks);
        tag.putInt("ShotCount", shotCount);
        tag.putInt("ShotSlot", shotSlot);
        tag.putInt("Act2FireDelay", act2FireDelay);
        tag.putInt("ShockTicks", shockTicks);
        tag.putInt("RemoteFaceTicks", remoteFaceTicks);
        if (remoteFacePoint != null) {
            tag.putDouble("RemoteFaceX", remoteFacePoint.x);
            tag.putDouble("RemoteFaceY", remoteFacePoint.y);
            tag.putDouble("RemoteFaceZ", remoteFacePoint.z);
        }
        holes.write(tag);
        holeMark.write(tag);
        return tag;
    }

    public boolean isStateSynced() {
        return stateSynced;
    }

    public void fromSyncNBT(CompoundTag tag) {
        readActAndCooldowns(tag);
        evolution.readSync(tag);
        if (tag.contains("PendingAct", Tag.TAG_ANY_NUMERIC)) {
            pendingAct = Mth.clamp(tag.getInt("PendingAct"), -1, TuskAddon.ACT_4);
        }
        cavalrySpin = Mth.clamp(tag.getInt("CavalrySpin"), 0, 800);
        infiniteSpinning = tag.getBoolean("InfiniteSpinning");
        standInNail = tag.getBoolean("StandInNail");
        executionCharging = tag.getBoolean("ExecutionCharging");
        nailLeapTicks = tag.contains("NailLeapTicks", Tag.TAG_ANY_NUMERIC)
                ? Mth.clamp(tag.getInt("NailLeapTicks"), -1, NAIL_LEAP_DURATION) : -1;
        airThrowTicks = Mth.clamp(tag.getInt("AirThrowTicks"), 0, AIR_THROW_DURATION);
        airThrowMask = tag.getInt("AirThrowMask") & ((1 << NAILS_PER_HAND) - 1);
        airThrowArm = tag.getBoolean("AirThrowLeft") ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        nailMode = tag.getBoolean("NailMode");
        charging = tag.getBoolean("Charging");
        fired = tag.getBoolean("Fired");
        chargeTicks = Mth.clamp(tag.getInt("ChargeTicks"), 0, fullChargeTicks());
        shotTicks = Mth.clamp(tag.getInt("ShotTicks"), 0, SHOT_DURATION);
        shotCount = Mth.clamp(tag.getInt("ShotCount"), 0, Act1Nails.MAX_NAILS);
        shotSlot = Mth.clamp(tag.getInt("ShotSlot"), 0, NAIL_SLOTS - 1);
        act2FireDelay = Mth.clamp(tag.getInt("Act2FireDelay"), 0, Act2Nails.FIRE_DELAY);
        shockTicks = tag.contains("ShockTicks", Tag.TAG_ANY_NUMERIC)
                ? Mth.clamp(tag.getInt("ShockTicks"), -1, SHOCKWAVE_DURATION) : -1;
        readRemoteFacing(tag);
        holes.read(tag);
        holeMark.read(tag);
        stateSynced = true;
    }

    private void readRemoteFacing(CompoundTag tag) {
        remoteFacePoint = null;
        remoteFaceTicks = Mth.clamp(tag.getInt("RemoteFaceTicks"), 0, REMOTE_FACE_DURATION);
        if (remoteFaceTicks > 0 && tag.contains("RemoteFaceX", Tag.TAG_ANY_NUMERIC)
                && tag.contains("RemoteFaceY", Tag.TAG_ANY_NUMERIC) && tag.contains("RemoteFaceZ", Tag.TAG_ANY_NUMERIC)) {
            double x = tag.getDouble("RemoteFaceX");
            double y = tag.getDouble("RemoteFaceY");
            double z = tag.getDouble("RemoteFaceZ");
            if (Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)) {
                remoteFacePoint = new Vec3(x, y, z);
                return;
            }
        }
        remoteFaceTicks = 0;
    }

    public void fromNBT(CompoundTag tag) {
        cancelTransient();
        holeMark.clear(false);
        airThrowArm = HumanoidArm.RIGHT;
        shotSlot = 0;
        act2FireDelay = 0;
        stateSynced = false;
        nailMode = false;
        cavalrySpin = 0;
        infiniteSpinning = false;
        standInNail = false;
        executionCharging = false;
        readActAndCooldowns(tag);
        evolution.load(tag);
    }

    private void readActAndCooldowns(CompoundTag tag) {
        clearActChange();
        act = Mth.clamp(tag.getInt("Act"), TuskAddon.ACT_1, TuskAddon.ACT_4);
        previousAct = Mth.clamp(tag.getInt("PrevAct"), TuskAddon.ACT_1, TuskAddon.ACT_4);
        Arrays.fill(sharedCooldowns, 0);
        Arrays.fill(sharedCooldownLengths, 0);
        if (tag.contains("NailCooldowns", Tag.TAG_INT_ARRAY)) {
            int[] timers = tag.getIntArray("NailCooldowns");
            int[] lengths = tag.getIntArray("NailCooldownLengths");
            for (int slot = 0; slot < NAIL_SLOTS; slot++) {
                int remaining = slot < timers.length ? Mth.clamp(timers[slot], 0, MAX_NAIL_COOLDOWN) : 0;
                int length = slot < lengths.length ? Mth.clamp(lengths[slot], 0, MAX_NAIL_COOLDOWN) : remaining;
                sharedCooldowns[slot] = remaining;
                sharedCooldownLengths[slot] = Math.max(remaining, length);
            }
            return;
        }

        mergeLegacyCooldowns(tag, "Act2Cooldowns", "Act2CooldownLengths", 1200);
        if (tag.contains("Act4Cooldowns", Tag.TAG_INT_ARRAY)) {
            mergeLegacyCooldowns(tag, "Act4Cooldowns", "Act4CooldownLengths", TuskConfig.cooldown(TuskAddon.ACT_4));
        }
        if (tag.contains("NailCount", Tag.TAG_ANY_NUMERIC)) {
            int count = Mth.clamp(tag.getInt("NailCount"), 0, NAIL_SLOTS);
            int fallbackAct = act == TuskAddon.ACT_4 && !tag.contains("Act4Cooldowns", Tag.TAG_INT_ARRAY)
                    ? TuskAddon.ACT_4 : TuskAddon.ACT_3;
            int period = TuskConfig.cooldown(fallbackAct);
            int first = tag.contains("NailRegenTimer", Tag.TAG_ANY_NUMERIC)
                    ? Mth.clamp(tag.getInt("NailRegenTimer"), 1, MAX_NAIL_COOLDOWN) : period;
            for (int slot = count; slot < NAIL_SLOTS; slot++) {
                int remaining = Mth.clamp(first + (slot - count) * period, 1, MAX_NAIL_COOLDOWN);
                mergeLegacySlot(slot, remaining, Math.max(remaining, period));
            }
        }
    }

    private void mergeLegacyCooldowns(CompoundTag tag, String timerKey, String lengthKey, int fallback) {
        int[] timers = tag.getIntArray(timerKey);
        int[] lengths = tag.getIntArray(lengthKey);
        for (int slot = 0; slot < Math.min(NAIL_SLOTS, timers.length); slot++) {
            int remaining = Mth.clamp(timers[slot], 0, MAX_NAIL_COOLDOWN);
            int length = slot < lengths.length ? Mth.clamp(lengths[slot], 0, MAX_NAIL_COOLDOWN) : fallback;
            mergeLegacySlot(slot, remaining, Math.max(remaining, length));
        }
    }

    private void mergeLegacySlot(int slot, int remaining, int length) {
        if (remaining > sharedCooldowns[slot]
                || remaining > 0 && remaining == sharedCooldowns[slot] && length > sharedCooldownLengths[slot]) {
            sharedCooldowns[slot] = remaining;
            sharedCooldownLengths[slot] = length;
        }
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider registries) {
        return toNBT();
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
        fromNBT(tag);
    }
}
