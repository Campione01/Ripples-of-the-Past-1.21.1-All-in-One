package rotp.addons.tusk.state;

import java.util.Arrays;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class TuskState implements INBTSerializable<CompoundTag> {
    private static final int NAILS_PER_HAND = 5;
    // The first ten slots are the fingernails, the same in every Act; ACT1's burst adds the toenails behind them.
    private static final int FINGERS = 10;
    private static final int NAIL_SLOTS = Act1Nails.MAX_NAILS;
    private static final int MAX_NAIL_COOLDOWN = 1_728_000;
    private static final int MAX_ACT_CHANGE_TICKS = 200;
    private static final int AIR_THROW_DURATION = 10;
    private static final int NAIL_LEAP_DURATION = 60;
    private static final int SHOT_DURATION = 10;
    private static final int SHOCKWAVE_RELEASE_TICK = 11;
    private static final int SHOCKWAVE_DURATION = 14;
    private static final int REMOTE_FACE_DURATION = 12;
    // At full fire every nail that comes back leaves at once; only a longer rest is a gap.
    private static final int NOTICEABLE_GAP_TICKS = 10;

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
    // The nails the charge has loaded and those the last shot took, one bit for each slot.
    private int loadedNails;
    private int shotNails;
    private boolean chargeSoundStarted;
    private boolean perfectChargeSoundPlayed;
    private int shotTicks;
    private int act2FireDelay;
    private int emptyTicks;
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
        return countReady(NAIL_SLOTS);
    }

    public int getFingernailCount() {
        return countReady(FINGERS);
    }

    private int countReady(int slots) {
        int ready = 0;
        for (int slot = 0; slot < slots; slot++) {
            if (isNailReady(slot)) {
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

    /** 1 for a grown nail, else the share that has grown back. */
    public float getNailGrowth(int slot) {
        int cooldown = getNailCooldown(slot);
        return cooldown == 0 ? 1.0F : 1.0F - (float) cooldown / getNailCooldownLength(slot);
    }

    public boolean isNailReady(int slot) {
        return availableHoleSlot(slot) && getNailCooldown(slot) == 0;
    }

    public boolean availableHoleSlot(int slot) {
        return validNailSlot(slot) && (slot < FINGERS || act == TuskAddon.ACT_1)
                && (!holes.armOnly() || armForSlot(slot) == HumanoidArm.RIGHT);
    }

    /** Whether a tap could take this nail, or while a charge loads whether it is loaded. */
    public boolean goesNext(int slot) {
        return isNailReady(slot) && (charging ? (loadedNails & 1 << slot) != 0 : slot < FINGERS);
    }

    private static boolean validNailSlot(int slot) {
        return slot >= 0 && slot < NAIL_SLOTS;
    }

    private boolean creative() {
        return owner.getAbilities().instabuild;
    }

    public int nextAct2Slot() {
        // A nail keeps charging on its finger when one before it grows back.
        int charged = Integer.numberOfTrailingZeros(loadedNails);
        if (charging && act != TuskAddon.ACT_1 && isNailReady(charged)) {
            return charged;
        }
        for (int slot = 0; slot < FINGERS; slot++) {
            if (isNailReady(slot)) {
                return slot;
            }
        }
        return -1;
    }

    public boolean canFireAct2() {
        return (act != TuskAddon.ACT_4 || act4Stand() != null)
                && (creative() || act2FireDelay == 0 && nextAct2Slot() >= 0);
    }

    public boolean canCharge() {
        return act == TuskAddon.ACT_1 ? getNailCount() > 0 : canFireAct2();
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
            shotNails = 1 << slot;
            shotTicks = SHOT_DURATION;
            sync();
        }
    }

    public HumanoidArm getFiringArm() {
        if (holes.armOnly()) {
            return HumanoidArm.RIGHT;
        }
        int nails = activeNails();
        return armForSlot(nails != 0 ? Integer.numberOfTrailingZeros(nails) : nextAct2Slot());
    }

    /** Whether ACT1's burst takes fingernails of both hands, while it loads and as it leaves. */
    public boolean usesBothHands() {
        int nails = activeNails();
        int hand = (1 << NAILS_PER_HAND) - 1;
        return (nails & hand) != 0 && (nails & hand << NAILS_PER_HAND) != 0;
    }

    private int activeNails() {
        // A new charge can switch hands before the previous shot's recoil ends.
        return charging ? loadedNails : shotTicks > 0 ? shotNails : 0;
    }

    private HumanoidArm armForSlot(int slot) {
        HumanoidArm main = owner.getMainArm();
        return slot % FINGERS >= NAILS_PER_HAND ? main.getOpposite() : main;
    }

    public int getVisualNailSlot() {
        return nextAct2Slot();
    }

    public boolean useNail() {
        if (owner.level().isClientSide()) {
            return false;
        }
        if (creative()) {
            return true;
        }
        int slot = nextAct2Slot();
        if (slot < 0) {
            return false;
        }
        setNailCooldown(slot, TuskConfig.cooldown(act));
        return true;
    }

    private boolean payForNails(int count) {
        StandPower power = StandPower.get(owner);
        float cost = nailStamina(count);
        // consumeStamina empties a bar that is too short, so the cost is weighed first.
        if (!StandAbilityStamina.canPay(power, cost)) {
            ConditionCheck.sendActionFailedMessage(null, StandAbilityStamina.check(power, cost), owner);
            return false;
        }
        StandAbilityStamina.consume((Ability) null, power, cost, false);
        return true;
    }

    private float nailStamina(int count) {
        return TuskConfig.nailStamina(act) * count;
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
        int hidden = -1;
        for (int slot = 0; slot < (act == TuskAddon.ACT_1 ? NAIL_SLOTS : FINGERS); slot++) {
            if (sharedCooldowns[slot] == 0) {
                continue;
            }
            if (!availableHoleSlot(slot)) {
                if (hidden < 0 || sharedCooldowns[slot] < sharedCooldowns[hidden]) {
                    hidden = slot;
                }
            } else if (next < 0 || sharedCooldowns[slot] < sharedCooldowns[next]) {
                next = slot;
            }
        }
        // If the projected hand is full, the herb can still restore a nail for when the other hand returns.
        if (next < 0) {
            next = hidden;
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

    /** A save from before the short regrowth can hold a minute for a nail. */
    public void capNailCooldowns() {
        int longest = TuskConfig.longestCooldown();
        for (int slot = 0; slot < NAIL_SLOTS; slot++) {
            if (sharedCooldowns[slot] > longest) {
                storeNailCooldown(slot, longest);
            }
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
        if (canFireAct2()) {
            if (act == TuskAddon.ACT_1) {
                fireBurst(1 << nextAct2Slot());
            } else {
                fireAct2(0);
            }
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
        return charging && !fired ? Integer.bitCount(loadedNails) : 0;
    }

    public int getShotTicks() {
        return shotTicks;
    }

    public int getShotCount() {
        return Integer.bitCount(shotNails);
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
        if (owner.level().isClientSide() || TuskTimeStop.blocked(owner) || !canCharge()) {
            return;
        }
        resetCharge();
        loadNails(0);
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
            int loaded = loadedNails;
            loadNails(chargeTicks);
            if (loadedNails > loaded) {
                playBurstChargeSound(Integer.bitCount(loadedNails));
            }
            if (loadedNails != loaded) {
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
                        SoundSource.VOICE, 1.0F, 1.0F);
            }
        }
    }

    private int fullChargeTicks() {
        return act == TuskAddon.ACT_1 ? Act1Nails.FULL_CHARGE_TICKS : Act2Nails.FULL_CHARGE;
    }

    private void playBurstChargeSound(int count) {
        boolean finger = count <= FINGERS;
        SoundEvent sound = finger ? TuskAddon.ACT1_CHARGE.get() : SoundEvents.EXPERIENCE_ORB_PICKUP;
        float pitch = finger ? 0.8F + (count - 1) * 0.15F : 2.0F - (count - FINGERS) * 0.1F;
        playSound(owner.position(), sound, 1.0F, pitch);
    }

    /** ACT1 loads its nails one by one, fingers before toes; those that grow back in time join, those it cannot pay for stay. */
    private void loadNails(int ticks) {
        StandPower power = StandPower.get(owner);
        int count = Integer.bitCount(loadedNails);
        while (count > 1 && !StandAbilityStamina.canPay(power, nailStamina(count))) {
            loadedNails ^= Integer.highestOneBit(loadedNails);
            count--;
        }
        int full = act == TuskAddon.ACT_1 ? Act1Nails.count(ticks) : 1;
        for (int slot = 0; slot < NAIL_SLOTS && count < full; slot++) {
            if (isNailReady(slot) && (loadedNails & 1 << slot) == 0
                    && (count == 0 || StandAbilityStamina.canPay(power, nailStamina(count + 1)))) {
                loadedNails |= 1 << slot;
                count++;
            }
        }
    }

    public void endCharge(boolean release, int ticks) {
        if (owner.level().isClientSide() || !charging) {
            return;
        }
        if (release && !fired && owner.isAlive() && !TuskTimeStop.blocked(owner)) {
            if (act == TuskAddon.ACT_1) {
                loadNails(ticks);
                fireBurst(loadedNails);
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
        loadedNails = 0;
        chargeSoundStarted = false;
        perfectChargeSoundPlayed = false;
    }

    public void cancelTransient() {
        resetCharge();
        airThrowTicks = 0;
        airThrowMask = 0;
        nailLeapTicks = -1;
        shotTicks = 0;
        shotNails = 0;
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
        if (slot < 0 || !payForNails(1)) {
            return;
        }
        faceRemoteShot();
        fired = true;
        shotNails = 1 << slot;
        shotTicks = SHOT_DURATION;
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
                        SoundSource.VOICE, 1.0F, 1.0F);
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
            Vec3 position = projection != null ? projection.position() : owner.position();
            owner.level().playSound(null, position.x, position.y, position.z,
                    TuskAddon.JOHNNY_GOLDEN_SPIN_NAIL.get(), SoundSource.VOICE, 1.0F, 1.0F);
        }
    }

    private void fireBurst(int nails) {
        int count = Integer.bitCount(nails);
        if (count == 0 || !payForNails(count)) {
            return;
        }
        Vec3 remoteAim = faceRemoteShot();
        fired = true;
        shotNails = nails;
        shotTicks = SHOT_DURATION;
        Vec3 right = Vec3.directionFromRotation(0.0F, owner.getYRot() + 90.0F);
        int fingers = 0;
        int toes = 0;
        for (int slot = 0; slot < NAIL_SLOTS; slot++) {
            if ((nails & 1 << slot) == 0) {
                continue;
            }
            HumanoidArm arm = armForSlot(slot);
            NailEntity nail = new NailEntity(owner, owner.level());
            boolean toe = slot >= FINGERS;
            int order = toe ? toes++ : fingers++;
            if (count == 1 && !toe) {
                nail.setPointShot(true);
                nail.setPos(Act1PointShot.muzzle(owner, arm));
                Vec3 direction = Act1PointShot.direction(owner, nail.position());
                nail.shoot(direction.x, direction.y, direction.z, 1.5F, 0.0F);
            } else {
                int finger = slot % NAILS_PER_HAND;
                double side = arm == HumanoidArm.RIGHT ? 1.0 : -1.0;
                double offset = side * (toe ? 0.16 : 0.28) + (finger - 2) * 0.025;
                double height = toe ? 0.2 : owner.getBbHeight() * 0.75;
                nail.setPos(owner.position().add(right.scale(offset)).add(0.0, height, 0.0));
                float spread = (float) Math.pow(order * 0.35, 2.3);
                if (remoteAim != null) {
                    Vec3 direction = remoteAim.subtract(nail.position());
                    nail.shoot(direction.x, direction.y, direction.z, 1.5F, spread);
                } else {
                    nail.shootFromRotation(owner, owner.getXRot() - 0.5F, owner.getYRot(), 0.0F, 1.5F, spread);
                }
            }
            nail.setGuardBreak(count >= FINGERS && !toe);
            owner.level().addFreshEntity(nail);
            if (!creative()) {
                storeNailCooldown(slot, TuskConfig.cooldown(act));
            }
        }
        playSound(owner.position(), TuskAddon.ACT1_SHOOT.get(), 1.0F, 1.0F);
        if (count > FINGERS) {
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

    // Only the shooter needs to know that the gap is over, and hears it where they look from.
    private void playNailReturn() {
        StandPower power = StandPower.get(owner);
        if (owner instanceof ServerPlayer player && power != null && power.isSummoned()) {
            Vec3 at = holes.active() ? holes.eye() : owner.position();
            player.connection.send(new ClientboundSoundPacket(TuskAddon.NAIL_RETURN, owner.getSoundSource(),
                    at.x, at.y, at.z, 0.4F, 1.6F, owner.getRandom().nextLong()));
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
        // A synced display can animate progress, but only the server's completion packet unlocks a nail.
        int cooldownFloor = stateSynced ? 1 : 0;
        for (int slot = 0; slot < NAIL_SLOTS; slot++) {
            if (sharedCooldowns[slot] > cooldownFloor) {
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
        if (nextAct2Slot() < 0) {
            emptyTicks++;
        } else {
            if (nailReady && emptyTicks >= NOTICEABLE_GAP_TICKS && !charging) {
                playNailReturn();
            }
            emptyTicks = 0;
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
        tag.putInt("LoadedNails", loadedNails);
        tag.putInt("ShotTicks", shotTicks);
        tag.putInt("ShotNails", shotNails);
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
        loadedNails = tag.getInt("LoadedNails") & (1 << NAIL_SLOTS) - 1;
        shotTicks = Mth.clamp(tag.getInt("ShotTicks"), 0, SHOT_DURATION);
        shotNails = tag.getInt("ShotNails") & (1 << NAIL_SLOTS) - 1;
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
            int count = Mth.clamp(tag.getInt("NailCount"), 0, FINGERS);
            int fallbackAct = act == TuskAddon.ACT_4 && !tag.contains("Act4Cooldowns", Tag.TAG_INT_ARRAY)
                    ? TuskAddon.ACT_4 : TuskAddon.ACT_3;
            int period = TuskConfig.cooldown(fallbackAct);
            int first = tag.contains("NailRegenTimer", Tag.TAG_ANY_NUMERIC)
                    ? Mth.clamp(tag.getInt("NailRegenTimer"), 1, MAX_NAIL_COOLDOWN) : period;
            for (int slot = count; slot < FINGERS; slot++) {
                int remaining = Mth.clamp(first + (slot - count) * period, 1, MAX_NAIL_COOLDOWN);
                mergeLegacySlot(slot, remaining, Math.max(remaining, period));
            }
        }
    }

    private void mergeLegacyCooldowns(CompoundTag tag, String timerKey, String lengthKey, int fallback) {
        int[] timers = tag.getIntArray(timerKey);
        int[] lengths = tag.getIntArray(lengthKey);
        for (int slot = 0; slot < Math.min(FINGERS, timers.length); slot++) {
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
