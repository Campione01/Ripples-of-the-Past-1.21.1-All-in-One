package rotp.addons.ultimate_lifeform.power;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.time.TimeFlowMotion;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.customobjects.AfterimageEntity;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerData;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.playerpower.PassiveEffects;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerData;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonWallClimbingHelper;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.util.functions.UtilFunctions;
import rotp.addons.ultimate_lifeform.UltimateLifeformAddon;
import rotp.addons.ultimate_lifeform.action.UltimateLifeformCombat;
import rotp.addons.ultimate_lifeform.config.UltimateLifeformConfig;
import rotp.addons.ultimate_lifeform.entity.UltimateProjectileEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class UltimateLifeformData extends PlayerPowerData {
    public static final float MAX_ENERGY = 12000.0F;
    private static final int TAKE_OFF_TICKS = 10;
    private static final int SIZE_RECOVERY_INTERVAL = 4;
    private static final double SIZE_RECOVERY_SECONDS = SIZE_RECOVERY_INTERVAL / 20.0D;
    private static final String BLOWN_SKYWARD_TAG = "BlownSkyward";
    private static final String CORE_HAMON_TAG = "CoreHamon";
    private static final String HAMON_BEFORE_TAG = "HamonBefore";
    private static final String HELD_TAG = "Held";
    private static final String DATA_TAG = "Data";
    public static final ResourceLocation MOVEMENT_MODIFIER_ID =
            UltimateLifeformAddon.id("movement_speed");
    public static final ResourceLocation ATTACK_MODIFIER_ID =
            UltimateLifeformAddon.id("attack_damage");
    private static final AttributeModifier MOVEMENT_MODIFIER =
            new AttributeModifier(
                    MOVEMENT_MODIFIER_ID,
                    0.04D,
                    AttributeModifier.Operation.ADD_VALUE);
    private static final AttributeModifier ATTACK_MODIFIER =
            new AttributeModifier(
                    ATTACK_MODIFIER_ID,
                    4.0D,
                    AttributeModifier.Operation.ADD_VALUE);
    public static final ResourceLocation HEALTH_MODIFIER_ID =
            UltimateLifeformAddon.id("body_health");
    public static final ResourceLocation ARMOR_MODIFIER_ID =
            UltimateLifeformAddon.id("body_armor");
    private static final double HEALTH_A_LEVEL = 4.0D;
    private static final int MAX_HEALTH_LEVEL = 20;
    private static final String ARMOR_ON_TAG = "ArmorOn";
    private static final ResourceLocation SPRINT =
            UltimateLifeformAddon.id("sprint");
    private static final ResourceLocation WATER =
            UltimateLifeformAddon.id("water");
    // how long the speed of a sprint and of swimming lasts after it
    private static final int MOVING_GIFT_TICKS = 10;

    public enum ArmorType {
        NONE(0.0D),
        NORMAL(20.0D),
        FIRE(11.0D);

        private final double armor;

        ArmorType(double armor) {
            this.armor = armor;
        }
    }

    private float energy;
    private int sizeRecoveryTicks;
    // the core's Hamon was given with this body; saves from before it came
    // have no such mark
    private boolean coreHamonGiven;
    // what of the core's Hamon stood here when a reversible exchange made this
    // body, null for a body that was gained
    @Nullable private CompoundTag hamonBefore;
    // detached by an exchange; another one brings the body back as new data,
    // so only one that failed attaches this same data again
    private boolean detached;
    private PillarmanMode previousMode = PillarmanMode.NONE;
    private ArmorType armorType = ArmorType.NONE;
    // fire takes the armor off and leaves its type
    private boolean armorOn;
    // a save up to R777 tells by the effects on the body whether it is on
    private boolean armorOnInOldEffects;
    private boolean stoneForm;
    private boolean flying;
    // how long a leap may still be on its way from the client
    private int takeOffTicks;
    private boolean glideSeenSinceLeap;
    private boolean bladesVisible;
    private boolean blownSkyward;
    private int fireDamageTaken;
    private int summonedRabbitsCount;
    private int summonedPhantomsCount;
    private int summonedRabbitsLifetime;
    private int summonedPhantomsLifetime;
    private int healthDebuff;
    private final List<Integer> eatenTntFuses =
            new ArrayList<>();
    private final Map<String, Integer> abilityCooldowns =
            new HashMap<>();
    private final Map<String, Integer> abilityCooldownTotals =
            new HashMap<>();
    private final Set<UUID> actionHitEntities = new HashSet<>();
    @Nullable private UltimateLifeformSpec heldAbility;
    private int hamonBarrageHits;
    private int immortalityLevel;
    private int heldTicks;
    private boolean wallClimbing;
    private Direction wallFace = Direction.NORTH;
    private boolean wallMoving;
    private int wallClimbTicks;
    private float wallInputStrafe;
    private float wallInputForward;
    private boolean wallInputJump;
    private long lastWallInputGameTime = Long.MIN_VALUE;
    @Nullable private UUID guardianEndpointUuid;
    private int syncTicker;
    private long receivedSyncCount;
    private boolean lastSyncSentToTracking;

    public UltimateLifeformData() {
        super(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get());
    }

    @Override
    public CompoundTag serializeNBT(
            HolderLookup.Provider provider) {
        CompoundTag nbt = super.serializeNBT(provider);
        nbt.putFloat("Energy", energy);
        nbt.putBoolean(CORE_HAMON_TAG, coreHamonGiven);
        if (hamonBefore != null) {
            nbt.put(HAMON_BEFORE_TAG, hamonBefore.copy());
        }
        nbt.putString("PillarmanMode", previousMode.name());
        nbt.putString("ArmorType", armorType.name());
        if (!armorOnInOldEffects) {
            nbt.putBoolean(ARMOR_ON_TAG, armorOn);
        }
        nbt.putBoolean("StoneForm", stoneForm);
        nbt.putBoolean("IsFlying", flying);
        nbt.putBoolean("BladesVisible", bladesVisible);
        if (blownSkyward) {
            nbt.putBoolean(BLOWN_SKYWARD_TAG, true);
        }
        nbt.putInt("FireDamageTaken", fireDamageTaken);
        nbt.putInt("SummonedRabbitsCount", summonedRabbitsCount);
        nbt.putInt("SummonedPhantomsCount", summonedPhantomsCount);
        nbt.putInt("SummonedRabbitsLifetime", summonedRabbitsLifetime);
        nbt.putInt("SummonedPhantomsLifetime", summonedPhantomsLifetime);
        nbt.putInt("HealthDebuff", healthDebuff);
        nbt.putIntArray(
                "EatenTntFuse",
                eatenTntFuses.stream()
                        .mapToInt(Integer::intValue)
                        .toArray());
        CompoundTag cooldowns = new CompoundTag();
        abilityCooldowns.forEach((name, cooldown) ->
                cooldowns.putIntArray(
                        name,
                        new int[] {
                                cooldown,
                                abilityCooldownTotals.getOrDefault(
                                        name, cooldown)
                        }));
        nbt.put("AbilityCooldowns", cooldowns);
        return nbt;
    }

    @Override
    public void deserializeNBT(
            HolderLookup.Provider provider, CompoundTag nbt) {
        super.deserializeNBT(provider, nbt);
        energy = Mth.clamp(
                nbt.getFloat("Energy"), 0.0F, MAX_ENERGY);
        coreHamonGiven = nbt.getBoolean(CORE_HAMON_TAG);
        hamonBefore = nbt.contains(HAMON_BEFORE_TAG, Tag.TAG_COMPOUND)
                ? nbt.getCompound(HAMON_BEFORE_TAG).copy()
                : null;
        previousMode = parseEnum(
                PillarmanMode.class,
                nbt.getString("PillarmanMode"),
                PillarmanMode.NONE);
        armorType = parseEnum(
                ArmorType.class,
                nbt.getString("ArmorType"),
                ArmorType.NONE);
        armorOn = nbt.getBoolean(ARMOR_ON_TAG);
        armorOnInOldEffects = !nbt.contains(ARMOR_ON_TAG);
        stoneForm = nbt.getBoolean("StoneForm");
        flying = nbt.getBoolean("IsFlying");
        bladesVisible = nbt.getBoolean("BladesVisible");
        blownSkyward = nbt.getBoolean(BLOWN_SKYWARD_TAG);
        fireDamageTaken = Math.max(
                nbt.getInt("FireDamageTaken"), 0);
        summonedRabbitsCount = Math.max(
                nbt.getInt("SummonedRabbitsCount"), 0);
        summonedPhantomsCount = Math.max(
                nbt.getInt("SummonedPhantomsCount"), 0);
        summonedRabbitsLifetime = Math.max(
                nbt.getInt("SummonedRabbitsLifetime"), 0);
        summonedPhantomsLifetime = Math.max(
                nbt.getInt("SummonedPhantomsLifetime"), 0);
        healthDebuff = Math.max(
                nbt.getInt("HealthDebuff"), 0);
        eatenTntFuses.clear();
        for (int fuse : nbt.getIntArray("EatenTntFuse")) {
            if (fuse > 0) {
                eatenTntFuses.add(fuse);
            }
        }
        readCooldowns(nbt.getCompound("AbilityCooldowns"));
        clearHeldState();
        wallClimbing = false;
        wallMoving = false;
        wallClimbTicks = 0;
        guardianEndpointUuid = null;
    }

    @Override
    public void toBuf(
            FriendlyByteBuf buf, boolean isSentToTracking) {
        super.toBuf(buf, isSentToTracking);
        buf.writeFloat(energy);
        buf.writeEnum(previousMode);
        buf.writeEnum(armorType);
        buf.writeBoolean(armorOn);
        buf.writeBoolean(stoneForm);
        buf.writeBoolean(flying);
        buf.writeBoolean(bladesVisible);
        buf.writeBoolean(wallClimbing);
        buf.writeEnum(wallFace);
        buf.writeBoolean(wallMoving);
        buf.writeVarInt(wallClimbTicks);
        buf.writeVarInt(fireDamageTaken);
        buf.writeVarInt(summonedRabbitsCount);
        buf.writeVarInt(summonedPhantomsCount);
        buf.writeVarInt(summonedRabbitsLifetime);
        buf.writeVarInt(summonedPhantomsLifetime);
        buf.writeVarInt(healthDebuff);
        buf.writeVarInt(immortalityLevel);
        buf.writeUtf(heldAbility != null ? heldAbility.id : "");
        buf.writeVarInt(heldTicks);
        buf.writeVarInt(abilityCooldowns.size());
        abilityCooldowns.forEach((name, cooldown) -> {
            buf.writeUtf(name);
            buf.writeVarInt(cooldown);
            buf.writeVarInt(
                    abilityCooldownTotals.getOrDefault(
                            name, cooldown));
        });
    }

    @Override
    public void fromBuf(
            FriendlyByteBuf buf, boolean isSentToTracking) {
        super.fromBuf(buf, isSentToTracking);
        energy = Mth.clamp(
                buf.readFloat(), 0.0F, MAX_ENERGY);
        previousMode = buf.readEnum(PillarmanMode.class);
        armorType = buf.readEnum(ArmorType.class);
        armorOn = buf.readBoolean();
        stoneForm = buf.readBoolean();
        flying = buf.readBoolean();
        bladesVisible = buf.readBoolean();
        wallClimbing = buf.readBoolean();
        wallFace = buf.readEnum(Direction.class);
        wallMoving = buf.readBoolean();
        wallClimbTicks = buf.readVarInt();
        fireDamageTaken = buf.readVarInt();
        summonedRabbitsCount = buf.readVarInt();
        summonedPhantomsCount = buf.readVarInt();
        summonedRabbitsLifetime = buf.readVarInt();
        summonedPhantomsLifetime = buf.readVarInt();
        healthDebuff = buf.readVarInt();
        immortalityLevel = buf.readVarInt();
        heldAbility = UltimateLifeformSpec.byId(buf.readUtf());
        heldTicks = buf.readVarInt();
        abilityCooldowns.clear();
        abilityCooldownTotals.clear();
        int size = buf.readVarInt();
        for (int i = 0; i < size; i++) {
            String name = buf.readUtf();
            int cooldown = buf.readVarInt();
            int total = buf.readVarInt();
            if (cooldown > 0) {
                abilityCooldowns.put(name, cooldown);
                abilityCooldownTotals.put(
                        name, Math.max(total, cooldown));
            }
        }
        receivedSyncCount++;
        lastSyncSentToTracking = isSentToTracking;
    }

    @Override
    public void onPowerGiven(
            Power<?> userPower,
            @Nullable PowerType oldType,
            @Nullable PowerData oldData) {
        LivingEntity user = userPower.getUser();
        if (!user.level().isClientSide()) {
            // 1.16 NonStandPower.onNewPowerGiven: empty, full only in creative
            energy = user instanceof Player player
                            && player.getAbilities().instabuild
                    ? MAX_ENERGY
                    : 0.0F;
            giveCoreHamon(user);
            // 1.16 onPowerGiven kept the mode of a Pillar Man made an
            // Ultimate Lifeform by any route, one that is still held too
            PillarmanData pillarman = oldData instanceof PillarmanData old
                    ? old
                    : PlayerPower.getPowerData(
                            user, ModPlayerPowers.PILLAR_MAN).orElse(null);
            if (pillarman != null) {
                previousMode = pillarman.getMode() != null
                        ? pillarman.getMode()
                        : PillarmanMode.NONE;
            }
            applyBodyModifiers(user);
            PassiveEffects.refresh(this, user);
            user.level().playSound(
                    null,
                    user,
                    UltimateLifeformAddon.SOUNDS
                            .get("awaken").get(),
                    user.getSoundSource(),
                    1.0F,
                    1.0F);
            syncOnUpdate(user);
        }
        super.onPowerGiven(userPower, oldType, oldData);
    }

    // The core's Hamon stands beside this body, trained to its end; what was
    // learned before stays. UltimateHamonForm raises it while the body lasts.
    private void giveCoreHamon(LivingEntity user) {
        coreHamonGiven = true;
        PlayerPower.get(user).givePower(ModPlayerPowers.HAMON.get());
        PlayerPower.getPowerData(user, ModPlayerPowers.HAMON)
                .ifPresent(hamon -> hamon.raiseToFull(user));
    }

    /**
     * A reversible exchange made this body (an overwritten race): its Hamon is
     * lent, and {@link #onReversiblePowerDetached} puts back what was here, as
     * {@link #onPowerCleared} does when somebody takes the body by itself. A
     * body that was gained comes back with nothing to give.
     */
    @Override
    public void onReversiblePowerAttached(
            PlayerPower power, @Nullable PlayerPowerType<?> previousType) {
        super.onReversiblePowerAttached(power, previousType);
        LivingEntity user = power.getUser();
        if (armorType != ArmorType.NONE) {
            setArmorType(user, armorType);
        }
        if (detached) {
            // the lent Hamon is held again too, only its passive state is off
            detached = false;
            if (hamonBefore != null) {
                PlayerPower.getPowerData(user, ModPlayerPowers.HAMON)
                        .ifPresent(hamon -> hamon.onTemporaryPowerRestored(
                                PlayerPower.get(user), getPowerType()));
                giveCoreHamon(user);
            }
            return;
        }
        if (coreHamonGiven && hamonBefore == null) {
            return;
        }
        CompoundTag before = new CompoundTag();
        HamonData hamon = PlayerPower.getPowerData(
                user, ModPlayerPowers.HAMON).orElse(null);
        before.putBoolean(HELD_TAG, hamon != null);
        if (hamon != null) {
            before.put(DATA_TAG, hamon.serializeNBT(user.registryAccess()));
        }
        hamonBefore = before;
        giveCoreHamon(user);
    }

    @Override
    public void onReversiblePowerDetached(
            PlayerPower power, @Nullable PlayerPowerType<?> nextType) {
        super.onReversiblePowerDetached(power, nextType);
        LivingEntity user = power.getUser();
        detached = true;
        takeBodyOff(user);
        takeLentHamonBack(user);
    }

    /**
     * Puts back what of the core's Hamon was here before a reversible exchange
     * made this body; nothing for a body that was gained. After a death that
     * took the body the user is the new player. Server.
     */
    public void takeLentHamonBack(LivingEntity user) {
        if (hamonBefore == null) {
            return;
        }
        if (!hamonBefore.getBoolean(HELD_TAG)) {
            PlayerPower.get(user).takePower(ModPlayerPowers.HAMON.get());
            return;
        }
        PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).ifPresent(hamon -> {
            hamon.deserializeNBT(
                    user.registryAccess(), hamonBefore.getCompound(DATA_TAG));
            hamon.syncOnUpdate(user);
        });
    }

    @Override
    public void onPowerCleared(
            Power<?> userPower, @Nullable PowerType newType) {
        takeBodyOff(userPower.getUser());
        takeLentHamonBack(userPower.getUser());
        super.onPowerCleared(userPower, newType);
    }

    @Override
    protected void onBodyPutBack(LivingEntity user) {
        removeUnsavedModifiers(user);
    }

    private static void removeUnsavedModifiers(LivingEntity user) {
        removeModifier(user, Attributes.MOVEMENT_SPEED, MOVEMENT_MODIFIER_ID);
        removeModifier(user, Attributes.ATTACK_DAMAGE, ATTACK_MODIFIER_ID);
        removeModifier(user, Attributes.ARMOR, ARMOR_MODIFIER_ID);
        if (user instanceof Player player) {
            UltimateLifeformPowerType.disableFlight(player);
        }
    }

    // what this body does to its user beside its data
    private void takeBodyOff(LivingEntity user) {
        removeUnsavedModifiers(user);
        removeModifier(user, Attributes.MAX_HEALTH, HEALTH_MODIFIER_ID);
        if (user.getHealth() > user.getMaxHealth()) {
            user.setHealth(user.getMaxHealth());
        }
        NativeGifts.takeBack(user, SPRINT);
        NativeGifts.takeBack(user, WATER);
        PassiveEffects.withdraw(this, user);
        clearGuardianEndpoint(user);
        stopWallClimbing(user);
        clearHeldState();
    }

    @Override
    public void tick(Power<?> userPower) {
        super.tick(userPower);
        LivingEntity user = userPower.getUser();
        tickCooldowns(PlayerPower.cooldownSteps(userPower));
        if (user.level().isClientSide()) {
            // the regeneration is the server's, synced every ten ticks: the client counts it on between syncs, so that its
            // check of a press (which decides whether vanilla's click or pick goes off with it) does not refuse a move
            // the server already has the energy for
            tickEnergy(user);
            return;
        }
        if (!coreHamonGiven) {
            giveCoreHamon(user);
        }
        if (armorOnInOldEffects) {
            takeOverFromOldEffects(user);
        }
        // 1.16 raised the attack attribute's own saved value; a modifier is
        // gone after a login or a respawn
        applyBodyModifiers(user);
        tickEnergy(user);
        tickSizeRecovery(user);
        tickPassives(user);
        tickHeld(user);
        tickWallClimbing(user);
        tickTnt(user);
        if (++syncTicker >= 10) {
            syncTicker = 0;
            syncOnUpdate(user);
        }
    }

    public boolean beginHeld(
            LivingEntity user, UltimateLifeformSpec spec) {
        if (heldAbility != null) {
            return false;
        }
        heldAbility = spec;
        heldTicks = 0;
        actionHitEntities.clear();
        bladesVisible = spec == UltimateLifeformSpec.BLADE_BARRAGE
                || spec == UltimateLifeformSpec.BLADE_DASH_ATTACK;
        syncOnUpdate(user);
        return true;
    }

    public void releaseHeld(LivingEntity user) {
        UltimateLifeformSpec released = heldAbility;
        int ticks = heldTicks;
        clearHeldState();
        if (released != null && released.holdOnly()) {
            setAbilityCooldown(released.id, released.cooldownTicks(
                    user instanceof Player player
                            && player.getAbilities().instabuild,
                    ticks));
        }
        if (released != null) {
            UltimateLifeformCombat.release(
                    user, this, released, ticks);
            if (released == UltimateLifeformSpec.GUARDIAN_LASER) {
                clearGuardianEndpoint(user);
            }
            syncOnUpdate(user);
        }
    }

    private void tickHeld(LivingEntity user) {
        if (heldAbility == null) {
            return;
        }
        UltimateLifeformSpec spec = heldAbility;
        float tickCost = spec.heldTickEnergyCost();
        // 1.16 NonStandPowerType.consumeEnergy took nothing from a creative
        // user
        boolean creative = user instanceof Player player
                && player.getAbilities().instabuild;
        if (tickCost > 0.0F
                && !creative
                && !consumeEnergy(user, tickCost)) {
            releaseHeld(user);
            return;
        }
        heldTicks++;
        UltimateLifeformCombat.tickHeld(
                user, this, spec, heldTicks);
    }

    private void tickEnergy(LivingEntity user) {
        if (energy >= MAX_ENERGY || user.isFallFlying()) {
            return;
        }
        if (stoneForm) {
            addEnergy(user, 24.0F);
        }
        else if (armorType == ArmorType.NONE
                && user.level().canSeeSky(user.blockPosition())) {
            addEnergy(user, 12.0F);
        }
    }

    private void tickSizeRecovery(LivingEntity user) {
        if (!user.isAlive() || ++sizeRecoveryTicks < SIZE_RECOVERY_INTERVAL) {
            return;
        }
        sizeRecoveryTicks = 0;
        boolean creative = user instanceof Player player && player.getAbilities().instabuild;
        float cost = (float) (UltimateLifeformConfig.SIZE_RECOVERY_ENERGY_PER_SECOND.get() * SIZE_RECOVERY_SECONDS);
        if (!creative && !hasEnergy(cost)) {
            return;
        }
        float maxStep = (float) (UltimateLifeformConfig.SIZE_RECOVERY_RATE_PER_SECOND.get() * SIZE_RECOVERY_SECONDS);
        boolean moved = StandUserSize.stepTowardNaturalSize(user, maxStep);
        if (moved && !creative) {
            consumeEnergy(user, cost);
        }
    }

    private void tickPassives(LivingEntity user) {
        if (!user.isAlive()) {
            clearHeldState();
            stoneForm = false;
            flying = false;
            // 1.16 UltimateLifeformData.tick: a dead user's armor type went
            // back to NONE, so the armor did not come back after respawning
            if (armorType != ArmorType.NONE) {
                armorType = ArmorType.NONE;
                armorOn = false;
                syncOnUpdate(user);
            }
        }
        if (user instanceof Player player) {
            player.getFoodData().setFoodLevel(20);
            player.getFoodData().setSaturation(20.0F);
        }
        // 1.16 tickUser / UltimateLifeformData.tick put effects on every tick
        // for what this body does by itself; the owner, 2026-12-31: what helps
        // it is its nature (nativeGiftLevel) and no effect
        if (user.isSprinting() && !user.isFallFlying()) {
            NativeGifts.lend(user, SPRINT, NativeGift.SPEED, 4, MOVING_GIFT_TICKS);
            AfterimageEntity.addAfterimages(user, 3, 100);
        }
        if (user.isSwimming() || user.isInWater()) {
            NativeGifts.lend(user, WATER, NativeGift.SWIMMING, 1, MOVING_GIFT_TICKS);
            user.setAirSupply(user.getMaxAirSupply());
        }
        if (stoneForm) {
            applyShownEffect(
                    user, ModStatusEffects.STUN, 20, 0);
            applyShownEffect(
                    user, MobEffects.BLINDNESS, 40, 0);
        }
        // 1.16 UltimateArmorEffect / UltimateFireArmorEffect.applyEffectTick:
        // a fire hit within the last 40 ticks took the armor off or put the
        // fire out. The armor type stayed.
        DamageSource lastDamage = user.getLastDamageSource();
        if (lastDamage != null
                && (lastDamage.is(DamageTypes.IN_FIRE)
                        || lastDamage.is(DamageTypes.CAMPFIRE)
                        || lastDamage.is(DamageTypes.ON_FIRE)
                        || lastDamage.is(DamageTypes.LAVA))) {
            if (isArmorOn(ArmorType.NORMAL)) {
                loseArmor(user);
            }
            if (isArmorOn(ArmorType.FIRE)) {
                user.clearFire();
            }
        }
        // 1.16 UltimateLifeformPowerType.tickUser: only the fire armor came
        // off, the armor type stayed FIRE
        if (fireDamageTaken >= 1200) {
            fireDamageTaken = 0;
            if (isArmorOn(ArmorType.FIRE)) {
                loseArmor(user);
            }
        }
        // 1.16 UltimateArmorEffect / UltimateFireArmorEffect.applyEffectTick
        // set the Caelus flight to 0 on every tick the user glided with the
        // armor on
        if (user instanceof Player player
                && player.isFallFlying()
                && armorOn) {
            UltimateLifeformPowerType.disableFlight(player);
        }
        // The leap is the client's. A server tick between its packet and the
        // first position off the ground finds the leaper still standing, and
        // ends the glide: no landing, so the wings open again in the air.
        if (flying && takeOffTicks > 0) {
            if (user.onGround()) {
                takeOffTicks--;
            }
            else {
                takeOffTicks = 0;
                if (user instanceof Player player && !player.isFallFlying()) {
                    player.startFallFlying();
                }
            }
        }
        else if (user.onGround()) {
            flying = false;
        }
        // 1.16 tickUser took the flight away on every tick without a glide;
        // the flag only bridges the leap until the server sees the glide, so
        // a glide that ends in the air needs a new leap
        if (flying && takeOffTicks > 0) {
            glideSeenSinceLeap = false;
        }
        else if (flying && user.isFallFlying()) {
            glideSeenSinceLeap = true;
        }
        else if (flying && glideSeenSinceLeap) {
            flying = false;
            syncOnUpdate(user);
        }
        if (!flying) {
            glideSeenSinceLeap = false;
        }
        if (user instanceof Player player
                && !player.isFallFlying()
                && !flying) {
            UltimateLifeformPowerType.disableFlight(player);
        }
    }

    private void tickTnt(LivingEntity user) {
        for (int i = eatenTntFuses.size() - 1;
                i >= 0;
                i--) {
            int fuse = eatenTntFuses.get(i) - 1;
            if (fuse <= 0) {
                user.level().explode(
                        user,
                        user.getX(),
                        user.getY(),
                        user.getZ(),
                        2.0F,
                        false,
                        net.minecraft.world.level.Level
                                .ExplosionInteraction.NONE);
                eatenTntFuses.remove(i);
            }
            else {
                eatenTntFuses.set(i, fuse);
            }
        }
    }

    private void tickCooldowns(int steps) {
        if (steps == 0) {
            return;
        }
        Iterator<Map.Entry<String, Integer>> iterator =
                abilityCooldowns.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Integer> entry = iterator.next();
            int remaining = entry.getValue() - steps;
            if (remaining > 0) {
                entry.setValue(remaining);
            }
            else {
                abilityCooldownTotals.remove(entry.getKey());
                iterator.remove();
            }
        }
    }

    private void readCooldowns(CompoundTag cooldowns) {
        abilityCooldowns.clear();
        abilityCooldownTotals.clear();
        for (String name : cooldowns.getAllKeys()) {
            int[] values = cooldowns.getIntArray(name);
            int cooldown = values.length > 0 ? values[0] : 0;
            int total = values.length > 1
                    ? values[1]
                    : cooldown;
            // a save may name moves that are gone
            if (cooldown > 0 && UltimateLifeformSpec.byId(name) != null) {
                abilityCooldowns.put(name, cooldown);
                abilityCooldownTotals.put(
                        name, Math.max(total, cooldown));
            }
        }
    }

    public float getEnergy() {
        return energy;
    }

    public float getEnergyRatio() {
        return energy / MAX_ENERGY;
    }

    public boolean hasEnergy(float amount) {
        return amount <= 0.0F || energy >= amount;
    }

    public boolean consumeEnergy(
            LivingEntity user, float amount) {
        if (!hasEnergy(amount)) {
            return false;
        }
        energy = Mth.clamp(
                energy - Math.max(amount, 0.0F),
                0.0F,
                MAX_ENERGY);
        return true;
    }

    public void addEnergy(
            LivingEntity user, float amount) {
        energy = Mth.clamp(
                energy + amount, 0.0F, MAX_ENERGY);
    }

    // /jojoenergy hooks (1.16 getMaxEnergy 12000); no @Override so older cores still load this.
    public float getCommandMaxEnergy(LivingEntity user) {
        return MAX_ENERGY;
    }

    public float getCommandEnergy() {
        return energy;
    }

    public void setCommandEnergy(
            LivingEntity user, float amount) {
        energy = Mth.clamp(amount, 0.0F, MAX_ENERGY);
        syncOnUpdate(user);
    }

    public PillarmanMode getPreviousMode() {
        return previousMode;
    }

    public void setPreviousMode(
            LivingEntity user, PillarmanMode mode) {
        previousMode = mode != null
                ? mode
                : PillarmanMode.NONE;
        syncOnUpdate(user);
    }

    public ArmorType getArmorType() {
        return armorType;
    }

    public void setArmorType(
            LivingEntity user, ArmorType armorType) {
        this.armorType = armorType != null
                ? armorType
                : ArmorType.NONE;
        if (this.armorType != ArmorType.NONE
                && user instanceof Player player) {
            UltimateLifeformPowerType.disableFlight(player);
            player.stopFallFlying();
            flying = false;
        }
        // a fire hit or 1200 cancelled fire hits take it off again
        armorOn = this.armorType != ArmorType.NONE;
        if (!user.level().isClientSide()) {
            applyBodyModifiers(user);
        }
        syncOnUpdate(user);
    }

    /** Whether an armor is grown and has not been lost to fire. Both sides. */
    public boolean isArmorOn() {
        return armorOn;
    }

    /** {@link #isArmorOn()} for this kind of it. Both sides. */
    public boolean isArmorOn(ArmorType type) {
        return armorOn && armorType == type;
    }

    private void loseArmor(LivingEntity user) {
        armorOn = false;
        applyBodyModifiers(user);
        syncOnUpdate(user);
    }

    // What a save up to R777 has as effects, once. The new health modifier goes
    // on first, or the health would be cut to a human's.
    private void takeOverFromOldEffects(LivingEntity user) {
        armorOnInOldEffects = false;
        armorOn = armorType == ArmorType.NORMAL
                        && user.hasEffect(UltimateLifeformAddon.ULTIMATE_ARMOR)
                || armorType == ArmorType.FIRE
                        && user.hasEffect(UltimateLifeformAddon.ULTIMATE_FIRE_ARMOR);
        applyBodyModifiers(user);
        user.removeEffect(UltimateLifeformAddon.ULTIMATE_HEALTH_BOOST);
        user.removeEffect(UltimateLifeformAddon.ULTIMATE_ARMOR);
        user.removeEffect(UltimateLifeformAddon.ULTIMATE_FIRE_ARMOR);
    }

    public boolean isStoneForm() {
        return stoneForm;
    }

    public void toggleStoneForm(LivingEntity user) {
        stoneForm = !stoneForm;
        bladesVisible = false;
        syncOnUpdate(user);
    }

    public boolean isFlying() {
        return flying;
    }

    public void setFlying(
            LivingEntity user, boolean flying) {
        this.flying = flying;
        takeOffTicks = flying ? TAKE_OFF_TICKS : 0;
        glideSeenSinceLeap = false;
        syncOnUpdate(user);
    }

    @Override
    protected int nativeGiftLevel(LivingEntity user, NativeGift gift) {
        return switch (gift) {
            // 1.16 tickUser: not while it burns, and not above Y 400
            case HEALING -> user.getRemainingFireTicks() < 0
                    && user.getY() < 400.0D ? 3 : 0;
            case NIGHT_VISION -> 1;
            case RESISTANCE -> stoneForm ? 4 : 0;
            case FIRE_PROOF -> stoneForm ? 1 : 0;
            default -> 0;
        };
    }

    @Override
    protected void onNewBody(LivingEntity user) {
        applyBodyModifiers(user);
    }

    // 1.16 writeNBT kept no healthDebuff either: after a relog the maximum
    // health lost to dead summons was back
    public void clearHealthDebuffOnLogin(LivingEntity user) {
        if (healthDebuff != 0) {
            healthDebuff = 0;
            syncOnUpdate(user);
        }
    }

    public boolean isBladesVisible() {
        return bladesVisible;
    }

    public void setBladesVisible(
            LivingEntity user, boolean bladesVisible) {
        if (this.bladesVisible == bladesVisible) {
            return;
        }
        this.bladesVisible = bladesVisible;
        syncOnUpdate(user);
    }

    /** Thrown up by a blast and not yet back below the height at which it freezes. Server. */
    public boolean isBlownSkyward() {
        return blownSkyward;
    }

    public void setBlownSkyward(boolean blown) {
        blownSkyward = blown;
    }

    @Nullable
    public UltimateLifeformSpec getHeldAbility() {
        return heldAbility;
    }

    public int getHeldTicks() {
        return heldTicks;
    }

    // 1.16 UltimateLifeformHamonBarrage.hurtCount, kept across holds
    public int countHamonBarrageHit() {
        return ++hamonBarrageHits;
    }

    public void resetHamonBarrageHits() {
        hamonBarrageHits = 0;
    }

    // 1.16 UltimateLifeformAbsoluteImmortality.effectLevel (an action field,
    // read per user here): the last Absorption step, back to 0 only when a
    // held tick heals; not saved
    public int getImmortalityLevel() {
        return immortalityLevel;
    }

    public int raiseImmortalityLevel() {
        return ++immortalityLevel;
    }

    public void resetImmortalityLevel() {
        immortalityLevel = 0;
    }

    public boolean markActionHit(LivingEntity target) {
        return target != null && actionHitEntities.add(target.getUUID());
    }

    public boolean isWallClimbing() {
        return wallClimbing;
    }

    public Direction getWallFace() {
        return wallFace;
    }

    public boolean isWallMoving() {
        return wallMoving;
    }

    public int getWallClimbTicks() {
        return wallClimbTicks;
    }

    public void startWallClimbing(
            LivingEntity user, BlockPos blockPos, Direction face) {
        if (face == null || face.getAxis() == Direction.Axis.Y) {
            return;
        }
        // 1.16 UltimateLifeformWallClimb.perform: nothing happens on the wall
        // the climber is already on
        if (wallClimbing && wallFace == face) {
            return;
        }
        Vec3 grip = Vec3.atLowerCornerOf(
                face.getOpposite().getNormal()).scale(0.5D);
        Vec3 collided = HamonWallClimbingHelper.collide(
                user, user.getBoundingBox(), grip, true);
        if (collided.subtract(grip).lengthSqr() < 1.0E-7D) {
            return;
        }
        Vec3 outward = Vec3.atLowerCornerOf(face.getNormal())
                .scale(user.getBbWidth() * 0.15D);
        Vec3 moveTo = user.position().add(collided).add(outward);
        user.teleportTo(moveTo.x, moveTo.y, moveTo.z);
        climbLimitHeadRot(user, face);
        if (user instanceof Player player) {
            player.displayClientMessage(Component.translatable(
                    "jojo.message.wall_climb.hint_jump",
                    Component.keybind("key.jump")), true);
        }
        wallClimbing = true;
        wallFace = face;
        wallMoving = false;
        wallClimbTicks = 0;
        wallInputStrafe = 0.0F;
        wallInputForward = 0.0F;
        wallInputJump = false;
        lastWallInputGameTime = Long.MIN_VALUE;
        user.fallDistance = 0.0F;
        syncOnUpdate(user);
    }

    /**
     * 1.16 LivingWallClimbing.climbLimitPlayerHeadRot: the body turns to the
     * negated climb rotation, which faces the wall, and the head stays within
     * 75 degrees of it.
     */
    public static void climbLimitHeadRot(LivingEntity user, Direction face) {
        float bodyYRot = face.toYRot() - 180.0F;
        user.setYBodyRot(bodyYRot);
        user.yBodyRotO = user.yBodyRot;
        float turn = Mth.wrapDegrees(user.getYRot() - bodyYRot);
        float limited = Mth.clamp(turn, -75.0F, 75.0F);
        user.yRotO += limited - turn;
        user.setYRot(user.getYRot() + limited - turn);
        user.setYHeadRot(user.getYRot());
    }

    public void stopWallClimbing(LivingEntity user) {
        if (!wallClimbing) {
            return;
        }
        wallClimbing = false;
        wallMoving = false;
        wallClimbTicks = 0;
        wallInputStrafe = 0.0F;
        wallInputForward = 0.0F;
        wallInputJump = false;
        lastWallInputGameTime = Long.MIN_VALUE;
        if (!user.level().isClientSide()) {
            syncOnUpdate(user);
        }
    }

    public void acceptWallInput(
            LivingEntity user,
            float strafe,
            float forward,
            boolean jump) {
        if (!wallClimbing
                || !Float.isFinite(strafe)
                || !Float.isFinite(forward)) {
            return;
        }
        wallInputStrafe = Mth.clamp(strafe, -1.0F, 1.0F);
        wallInputForward = Mth.clamp(forward, -1.0F, 1.0F);
        wallInputJump = jump;
        lastWallInputGameTime = user.level().getGameTime();
    }

    /**
     * 1.16 UltimateLifeformWallClimb.travelWallClimb: while the climb holds, this moves
     * the player instead of vanilla travel (no gravity, no input acceleration). Returns
     * true when vanilla travel must be skipped. The client passes its own travel vector
     * and jump key; the server uses the input the client reported.
     */
    public boolean travelWallClimb(
            Player user, Vec3 travelVector, boolean localJump) {
        if (!wallClimbing) {
            return false;
        }
        user.fallDistance = 0.0F;
        if (!canKeepWallClimbing(user)) {
            stopWallClimbing(user);
            return false;
        }
        float strafe;
        float forward;
        boolean jump;
        if (user.level().isClientSide()) {
            strafe = (float) travelVector.x;
            forward = (float) travelVector.z;
            jump = localJump;
        }
        else {
            long gameTime = user.level().getGameTime();
            boolean packetFresh =
                    gameTime - lastWallInputGameTime <= 5L;
            strafe = packetFresh ? wallInputStrafe : user.xxa;
            forward = packetFresh ? wallInputForward : user.zza;
            jump = packetFresh && wallInputJump;
        }
        Vec3 movement = resolveWallMovement(user, strafe, forward, jump);
        if (movement == null) {
            return false;
        }
        TimeFlowMotion.setImpulse(user, TimeFlowMotion.velocityFromTravel(user, movement));
        user.move(MoverType.SELF, movement);
        user.calculateEntityAnimation(false);
        user.fallDistance = 0.0F;
        return true;
    }

    // 1.16 MCUtil.itemHandFree: an empty hand or open-finger gloves.
    private static boolean canKeepWallClimbing(LivingEntity user) {
        return user.isAlive()
                && !(user instanceof Player player && player.isSpectator())
                && UtilFunctions.itemHandFree(user.getMainHandItem())
                && UtilFunctions.itemHandFree(user.getOffhandItem());
    }

    // 1.16 tickWallClimbing is empty for the Ultimate Lifeform: the climb
    // costs no energy and has no time limit.
    private void tickWallClimbing(LivingEntity user) {
        if (!wallClimbing) {
            return;
        }
        if (!canKeepWallClimbing(user)) {
            stopWallClimbing(user);
            return;
        }
        long gameTime = user.level().getGameTime();
        boolean packetFresh = gameTime - lastWallInputGameTime <= 5L;
        float strafe = packetFresh ? wallInputStrafe : user.xxa;
        float forward = packetFresh ? wallInputForward : user.zza;
        boolean jump = packetFresh && wallInputJump;
        applyWallMovement(user, strafe, forward, jump);
    }

    private void applyWallMovement(
            LivingEntity user,
            float strafe,
            float forward,
            boolean jump) {
        Vec3 movement = resolveWallMovement(user, strafe, forward, jump);
        if (movement == null) {
            return;
        }
        wallMoving = movement.lengthSqr() > 1.0E-7D;
        wallClimbTicks++;
        TimeFlowMotion.setImpulse(user, TimeFlowMotion.velocityFromTravel(user, movement));
        user.hurtMarked = true;
        user.fallDistance = 0.0F;
    }

    @Nullable
    private Vec3 resolveWallMovement(
            LivingEntity user,
            float strafe,
            float forward,
            boolean jump) {
        strafe = Mth.clamp(strafe, -1.0F, 1.0F);
        forward = Mth.clamp(forward, -1.0F, 1.0F);
        Vec3 grip = Vec3.atLowerCornerOf(
                wallFace.getOpposite().getNormal()).scale(0.5D);
        if (!hasWallGrip(user, user.getBoundingBox(), grip)) {
            stopWallClimbing(user);
            return null;
        }
        double climbSpeed = 2.0D * TimeFlowMotion.unscaledAttributeValue(
                user, Attributes.MOVEMENT_SPEED);
        Vec3 localMovement = new Vec3(
                strafe * 0.5D,
                forward > 0.0F ? forward : forward * 0.5D,
                0.0D);
        if (localMovement.lengthSqr() > 1.0D) {
            localMovement = localMovement.normalize();
        }
        if (Math.abs(strafe) > 1.0E-4F
                && Math.abs(forward) > 1.0E-4F) {
            climbSpeed *= forward > 0.0F
                    ? 1.0D / Math.sqrt(1.25D)
                    : 0.5D / Math.sqrt(0.5D);
        }
        float climbYRot = (180.0F - wallFace.toYRot())
                * Mth.DEG_TO_RAD;
        Vec3 movement = TimeFlowMotion.travelDisplacement(user,
                localMovement.scale(climbSpeed).yRot(climbYRot));
        Vec3 horizontal = new Vec3(movement.x, 0.0D, movement.z);
        // 1.16 travelWallClimb grips with the upper half of the body: a
        // descent that reaches the ground ends the climb, and the climber
        // can pull up once the wall ends below its head.
        AABB gripBox = user.getBoundingBox().contract(
                0.0D, -user.getBbHeight() * 0.5D, 0.0D);
        boolean canPullUp = false;
        if (movement.y < 0.0D) {
            if (user.onGround()) {
                stopWallClimbing(user);
                return null;
            }
            if (!hasWallGrip(
                    user,
                    gripBox.move(0.0D,
                            -gripBox.getYsize() + movement.y, 0.0D),
                    grip)) {
                movement = horizontal;
            }
        }
        if (!hasWallGrip(
                user,
                gripBox.move(0.0D, gripBox.getYsize(), 0.0D),
                grip)) {
            if (movement.y > 0.0D) {
                movement = horizontal;
            }
            canPullUp = true;
        }
        if (horizontal.lengthSqr() > 1.0E-7D
                && !hasWallGrip(
                        user,
                        gripBox.move(horizontal.normalize().scale(
                                horizontal.length()
                                        + user.getBbWidth() + 0.1D)),
                        grip)) {
            movement = new Vec3(0.0D, movement.y, 0.0D);
        }
        if (jump) {
            stopWallClimbing(user);
            // Space pulls up at the ledge; below it, it only lets go
            if (canPullUp) {
                user.move(MoverType.SELF,
                        new Vec3(0.0D, user.getBbHeight(), 0.0D));
                user.setDeltaMovement(grip.normalize().scale(0.1D));
            }
            return null;
        }
        return movement;
    }

    private static boolean hasWallGrip(
            LivingEntity user, AABB box, Vec3 grip) {
        Vec3 collided = HamonWallClimbingHelper.collide(
                user, box, grip, true);
        return collided.subtract(grip).lengthSqr() >= 1.0E-7D;
    }

    public void setGuardianEndpoint(
            UltimateProjectileEntity endpoint) {
        guardianEndpointUuid = endpoint != null
                ? endpoint.getUUID()
                : null;
    }

    @Nullable
    public UltimateProjectileEntity getGuardianEndpoint(
            ServerLevel level) {
        if (guardianEndpointUuid == null) {
            return null;
        }
        net.minecraft.world.entity.Entity entity =
                level.getEntity(guardianEndpointUuid);
        return entity instanceof UltimateProjectileEntity projectile
                && projectile.getType()
                        == UltimateLifeformAddon.LASER_END.get()
                ? projectile
                : null;
    }

    public void clearGuardianEndpoint(LivingEntity user) {
        if (guardianEndpointUuid != null
                && user.level() instanceof ServerLevel level) {
            net.minecraft.world.entity.Entity entity =
                    level.getEntity(guardianEndpointUuid);
            if (entity != null) {
                entity.discard();
            }
        }
        guardianEndpointUuid = null;
    }

    public void syncCooldownsAtRate(ServerPlayer user) {
        if (!abilityCooldowns.isEmpty()) {
            syncToPlayer(user);
        }
    }

    public boolean isAbilityOnCooldown(String name) {
        return abilityCooldowns.getOrDefault(name, 0) > 0;
    }

    public int getAbilityCooldownTicks(String name) {
        return abilityCooldowns.getOrDefault(name, 0);
    }

    public int getAbilityCooldownTotalTicks(String name) {
        return abilityCooldownTotals.getOrDefault(name, 0);
    }

    public Map<String, Integer> getAbilityCooldownsSnapshot() {
        return Map.copyOf(abilityCooldowns);
    }

    public long getReceivedSyncCount() {
        return receivedSyncCount;
    }

    public boolean wasLastSyncSentToTracking() {
        return lastSyncSentToTracking;
    }

    public void setAbilityCooldown(
            String name, int cooldown) {
        if (cooldown <= 0) {
            return;
        }
        abilityCooldowns.put(name, cooldown);
        abilityCooldownTotals.put(name, cooldown);
    }

    // core hook: entering Creative clears every cooldown (1.16 resetCooldowns).
    // No @Override so the add-on still loads on cores without the hook.
    public void resetAbilityCooldowns(LivingEntity user) {
        if (abilityCooldowns.isEmpty()
                && abilityCooldownTotals.isEmpty()) {
            return;
        }
        abilityCooldowns.clear();
        abilityCooldownTotals.clear();
        syncOnUpdate(user);
    }

    @Override
    public float getAbilityCooldownRatio(
            String abilityName, float partialTick) {
        int cooldown =
                abilityCooldowns.getOrDefault(abilityName, 0);
        int total =
                abilityCooldownTotals.getOrDefault(
                        abilityName, cooldown);
        return total > 0
                ? Mth.clamp(
                        (cooldown - partialTick) / total,
                        0.0F,
                        1.0F)
                : 0.0F;
    }

    public void addFireDamageCount() {
        fireDamageTaken++;
    }

    public int getFireDamageCount() {
        return fireDamageTaken;
    }

    public int getSummonedRabbitsCount() {
        return summonedRabbitsCount;
    }

    public int getSummonedPhantomsCount() {
        return summonedPhantomsCount;
    }

    public int getSummonedRabbitsLifetime() {
        return summonedRabbitsLifetime;
    }

    public int getSummonedPhantomsLifetime() {
        return summonedPhantomsLifetime;
    }

    public int getHealthDebuff() {
        return healthDebuff;
    }

    public void setSummonedRabbits(
            int count, int lifetime) {
        summonedRabbitsCount = Math.max(count, 0);
        summonedRabbitsLifetime = Math.max(lifetime, 0);
    }

    public void setSummonedPhantoms(
            int count, int lifetime) {
        summonedPhantomsCount = Math.max(count, 0);
        summonedPhantomsLifetime = Math.max(lifetime, 0);
    }

    // 1.16: each summon wrote its age into the data on every tick and took
    // itself off the count when it vanished at the owner (no debuff)
    public void setSummonedRabbitsLifetime(int lifetime) {
        summonedRabbitsLifetime = Math.max(lifetime, 0);
    }

    public void setSummonedPhantomsLifetime(int lifetime) {
        summonedPhantomsLifetime = Math.max(lifetime, 0);
    }

    public void summonedRabbitReturned() {
        summonedRabbitsCount = Math.max(summonedRabbitsCount - 1, 0);
    }

    public void summonedPhantomReturned() {
        summonedPhantomsCount = Math.max(summonedPhantomsCount - 1, 0);
    }

    public void summonedRabbitDied() {
        summonedRabbitsCount =
                Math.max(summonedRabbitsCount - 1, 0);
        healthDebuff++;
    }

    public void summonedPhantomDied() {
        summonedPhantomsCount =
                Math.max(summonedPhantomsCount - 1, 0);
        healthDebuff += 2;
    }

    public void clearSummons() {
        summonedRabbitsCount = 0;
        summonedPhantomsCount = 0;
        summonedRabbitsLifetime = 0;
        summonedPhantomsLifetime = 0;
        healthDebuff = 0;
    }

    private void clearHeldState() {
        heldAbility = null;
        heldTicks = 0;
        bladesVisible = false;
        actionHitEntities.clear();
    }

    // This body's own, which add to those of a vampire's body or a Pillar
    // Man's beside it. The health is saved: the game cuts it to the most there
    // is as it loads.
    private void applyBodyModifiers(LivingEntity user) {
        putModifier(user, Attributes.MOVEMENT_SPEED, MOVEMENT_MODIFIER, false);
        putModifier(user, Attributes.ATTACK_DAMAGE, ATTACK_MODIFIER, false);
        putModifier(user, Attributes.ARMOR, new AttributeModifier(
                ARMOR_MODIFIER_ID,
                armorOn ? armorType.armor : 0.0D,
                AttributeModifier.Operation.ADD_VALUE), false);
        int healthLevel = MAX_HEALTH_LEVEL
                - (summonedPhantomsCount * 2
                        + summonedRabbitsCount
                        + healthDebuff);
        putModifier(user, Attributes.MAX_HEALTH, new AttributeModifier(
                HEALTH_MODIFIER_ID,
                HEALTH_A_LEVEL * Math.max(healthLevel, 0),
                AttributeModifier.Operation.ADD_VALUE), true);
    }

    private static void putModifier(
            LivingEntity user,
            Holder<Attribute> attribute,
            AttributeModifier modifier,
            boolean saved) {
        AttributeInstance instance = user.getAttribute(attribute);
        if (instance == null
                || modifier.equals(instance.getModifier(modifier.id()))) {
            return;
        }
        instance.removeModifier(modifier.id());
        if (modifier.amount() == 0.0D) {
            return;
        }
        if (saved) {
            instance.addPermanentModifier(modifier);
        }
        else {
            instance.addTransientModifier(modifier);
        }
    }

    private static void removeModifier(
            LivingEntity user,
            Holder<Attribute> attribute,
            ResourceLocation id) {
        AttributeInstance instance = user.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    // A vampire's cure in its last stage gives the same blindness hidden and
    // without end (PassiveEffects); vanilla would turn that one into a shown
    // one.
    private static void applyShownEffect(
            LivingEntity user,
            Holder<MobEffect> effect,
            int duration,
            int amplifier) {
        MobEffectInstance current = user.getEffect(effect);
        if (current != null
                && !current.isVisible()
                && !current.showIcon()
                && current.getAmplifier() >= amplifier) {
            return;
        }
        user.addEffect(new MobEffectInstance(
                effect, duration, amplifier, false, false, true));
    }

    private static <E extends Enum<E>> E parseEnum(
            Class<E> type, String name, E fallback) {
        try {
            return Enum.valueOf(type, name);
        }
        catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
