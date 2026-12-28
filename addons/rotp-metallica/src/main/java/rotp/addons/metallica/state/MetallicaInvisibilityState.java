package rotp.addons.metallica.state;

import java.util.ArrayList;
import java.util.List;

import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;

import rotp.addons.metallica.MetallicaAddon;
import rotp.addons.metallica.MetallicaPhase1Spec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

public final class MetallicaInvisibilityState {
    public static final int OWNED_AMPLIFIER =
            MobEffectInstance.MAX_AMPLIFIER;
    public static final StreamCodec<
            RegistryFriendlyByteBuf,
            MetallicaInvisibilityState> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public MetallicaInvisibilityState decode(
                        RegistryFriendlyByteBuf buffer) {
                    MetallicaInvisibilityState state =
                            new MetallicaInvisibilityState();
                    state.active = buffer.readBoolean();
                    state.lastClearReason = buffer.readEnum(
                            ClearReason.class);
                    return state;
                }

                @Override
                public void encode(
                        RegistryFriendlyByteBuf buffer,
                        MetallicaInvisibilityState state) {
                    buffer.writeBoolean(state.active);
                    buffer.writeEnum(state.lastClearReason);
                }
            };
    private static final int REFRESH_DURATION_TICKS = 40;
    private static final int REFRESH_THRESHOLD_TICKS = 10;

    private boolean active;
    private boolean addedSunResistance;
    // the first burn turns it on until the invisibility ends, whatever other source's resistance comes and goes
    private boolean sunProtection;
    private long activatedAt;
    // the invisibility it took off, shown one first, then the ones vanilla hid under it
    private List<MobEffectInstance> displacedInvisibility = List.of();
    private ClearReason lastClearReason = ClearReason.NEVER_ACTIVE;

    public boolean active() {
        return active;
    }

    public ClearReason lastClearReason() {
        return lastClearReason;
    }

    public boolean toggle(LivingEntity user) {
        if (active) {
            clear(user, ClearReason.USER_TOGGLE);
            return false;
        }
        return activate(user);
    }

    public boolean activate(LivingEntity user) {
        if (user.level().isClientSide() || active) {
            return active;
        }

        MobEffectInstance current =
                user.getEffect(MobEffects.INVISIBILITY);
        if (current != null
                && current.getAmplifier() >= OWNED_AMPLIFIER) {
            lastClearReason = ClearReason.EXTERNAL_EFFECT_WON;
            sync(user);
            return false;
        }
        displacedInvisibility = chainOf(current);
        if (current != null
                && !user.removeEffect(MobEffects.INVISIBILITY)) {
            displacedInvisibility = List.of();
            lastClearReason = ClearReason.EXTERNAL_EFFECT_WON;
            sync(user);
            return false;
        }
        activatedAt = user.level().getGameTime();
        active = true;
        installOwnedEffect(user);
        if (!ownsCurrentEffect(user)) {
            active = false;
            restoreDisplacedEffect(user);
            lastClearReason = ClearReason.EXTERNAL_EFFECT_WON;
            sync(user);
            return false;
        }
        lastClearReason = ClearReason.ACTIVATED;
        protectVampireFromSun(user);
        sync(user);
        return true;
    }

    public void tickServer(LivingEntity user) {
        if (!active || user.level().isClientSide()) {
            return;
        }
        StandPower power = StandPower.get(user);
        // A recall leaves it on (owner's rule of 2026-11-05): it is on the user and pays from his stamina.
        if (!user.isAlive()
                || power == null
                || power.getPowerType()
                        != MetallicaAddon.METALLICA.get()) {
            clear(user, ClearReason.STAND_INACTIVE);
            return;
        }
        if (!ownsCurrentEffect(user)) {
            clear(user, ClearReason.EXTERNAL_EFFECT_REPLACED);
            return;
        }
        Ability invisibility =
                power.getAbility("invisibility");
        // 1.16 MetallicaStandType.tickUser paid 6 a tick with the result
        // ignored and lifted the invisibility once the bar read 0, Resolve
        // or not.
        StandAbilityStamina.consume(
                invisibility,
                power,
                MetallicaPhase1Spec.INVISIBILITY_STAMINA_PER_TICK,
                true);
        if (power.getStamina() <= 0.0F) {
            clear(user, ClearReason.STAMINA_DEPLETED);
            return;
        }

        MobEffectInstance current =
                user.getEffect(MobEffects.INVISIBILITY);
        if (current != null
                && current.getDuration()
                        <= REFRESH_THRESHOLD_TICKS) {
            installOwnedEffect(user);
        }
        protectVampireFromSun(user);
    }

    public void clear(
            LivingEntity user, ClearReason reason) {
        if (user.level().isClientSide()) {
            return;
        }

        boolean ownedEffectPresent = ownsCurrentEffect(user);
        if (ownedEffectPresent) {
            user.removeEffect(MobEffects.INVISIBILITY);
        }
        if (ownedEffectPresent) {
            restoreDisplacedEffect(user);
        }
        if (addedSunResistance) {
            MobEffectInstance resistance = user.getEffect(
                    ModStatusEffects.SUN_RESISTANCE);
            if (hasOwnedSignature(resistance)) {
                user.removeEffect(
                        ModStatusEffects.SUN_RESISTANCE);
            }
        }

        active = false;
        addedSunResistance = false;
        sunProtection = false;
        displacedInvisibility = List.of();
        activatedAt = 0L;
        lastClearReason = reason;
        sync(user);
    }

    private void installOwnedEffect(LivingEntity user) {
        user.addEffect(new MobEffectInstance(
                MobEffects.INVISIBILITY,
                REFRESH_DURATION_TICKS,
                OWNED_AMPLIFIER,
                false,
                false,
                false));
    }

    private static List<MobEffectInstance> chainOf(MobEffectInstance shown) {
        List<MobEffectInstance> chain = new ArrayList<>();
        for (MobEffectInstance entry = shown; entry != null; entry = entry.hiddenEffect) {
            chain.add(new MobEffectInstance(entry));
        }
        return List.copyOf(chain);
    }

    // Deepest first: vanilla hides each longer, weaker one again under the next, and their time ran on together.
    private void restoreDisplacedEffect(LivingEntity user) {
        long elapsed = Math.max(0L, user.level().getGameTime() - activatedAt);
        for (int index = displacedInvisibility.size() - 1; index >= 0; index--) {
            MobEffectInstance displaced = displacedInvisibility.get(index);
            int originalDuration = displaced.getDuration();
            int remaining = originalDuration < 0
                    ? originalDuration
                    : (int) Math.max(0L, originalDuration - elapsed);
            if (remaining != 0) {
                user.addEffect(new MobEffectInstance(
                        displaced.getEffect(),
                        remaining,
                        displaced.getAmplifier(),
                        displaced.isAmbient(),
                        displaced.isVisible(),
                        displaced.showIcon()));
            }
        }
        displacedInvisibility = List.of();
    }

    private boolean ownsCurrentEffect(LivingEntity user) {
        MobEffectInstance current =
                user.getEffect(MobEffects.INVISIBILITY);
        return active && hasOwnedSignature(current);
    }

    private static boolean hasOwnedSignature(
            MobEffectInstance effect) {
        return effect != null
                && effect.getAmplifier() == OWNED_AMPLIFIER
                && effect.getDuration() > 0
                && effect.getDuration() <= REFRESH_DURATION_TICKS
                && !effect.isAmbient()
                && !effect.isVisible()
                && !effect.showIcon();
    }

    private void protectVampireFromSun(LivingEntity user) {
        boolean burning = user.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN);
        sunProtection |= burning;
        if (!sunProtection) {
            return;
        }
        // The first burn grants protection. Keep it up without waiting for another hit.
        MobEffectInstance resistance = user.getEffect(ModStatusEffects.SUN_RESISTANCE);
        if (resistance != null && !hasOwnedSignature(resistance)) {
            addedSunResistance = false;
        }
        if (resistance == null || (addedSunResistance && resistance.getDuration() <= REFRESH_THRESHOLD_TICKS)) {
            user.addEffect(new MobEffectInstance(
                    ModStatusEffects.SUN_RESISTANCE,
                    REFRESH_DURATION_TICKS,
                    OWNED_AMPLIFIER,
                    false,
                    false,
                    false));
            addedSunResistance = hasOwnedSignature(user.getEffect(ModStatusEffects.SUN_RESISTANCE));
        }
        if (burning) {
            user.removeEffect(ModStatusEffects.VAMPIRE_SUN_BURN);
        }
    }

    private static void sync(LivingEntity user) {
        if (!user.level().isClientSide()) {
            user.syncData(MetallicaAddon.INVISIBILITY_STATE);
        }
    }

    public enum ClearReason {
        NEVER_ACTIVE,
        ACTIVATED,
        USER_TOGGLE,
        STAMINA_DEPLETED,
        STAND_INACTIVE,
        OWNER_DEATH,
        OWNER_RESPAWN,
        DIMENSION_CHANGE,
        OWNER_LOGOUT,
        EXTERNAL_EFFECT_WON,
        EXTERNAL_EFFECT_REPLACED,
        NULLIFIED
    }
}
