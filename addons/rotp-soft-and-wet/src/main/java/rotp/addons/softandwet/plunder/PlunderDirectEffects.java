package rotp.addons.softandwet.plunder;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

import java.util.UUID;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.plunder.PlunderedState.Entry;
import rotp.core.api.entity.TargetContacts;

public final class PlunderDirectEffects {
    private static final int BLINDNESS = 1;
    private static final int WEAKNESS = 2;
    private static final int SLOWNESS = 4;

    private PlunderDirectEffects() {}

    public static boolean start(LivingEntity target, PlunderBubbleEntity bubble, int duration) {
        return start((Entity) target, bubble, duration);
    }

    public static boolean start(Entity contact, PlunderBubbleEntity bubble, int duration) {
        if (!(TargetContacts.owner(contact) instanceof LivingEntity target)) {
            return false;
        }
        PlunderKind kind = bubble.getPlunderKind();
        PlunderedState state = PlunderedState.get(target);
        long now = target.level().getGameTime();
        if (state.has(kind) || kind == PlunderKind.SIGHT && now < state.sightCooldownUntil()) {
            return false;
        }

        int previousValue = switch (kind) {
            case OXYGEN -> target.getAirSupply();
            case HEAT -> target.getTicksFrozen();
            default -> 0;
        };
        Entry entry = new Entry(kind, bubble.ownerId(), bubble.getUUID(), now + duration, previousValue, 0);
        long cooldown = kind == PlunderKind.SIGHT ? now + PLUNDER_SIGHT_RESTEAL_TICKS : state.sightCooldownUntil();
        PlunderedState.update(target, state.with(entry, cooldown));
        switch (kind) {
            case SIGHT -> {
                if (target instanceof Mob mob) {
                    if (mob.getTarget() != null) {
                        mob.setTarget(null);
                    }
                    mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
                }
            }
            case MOISTURE -> contact.hurt(target.damageSources().dryOut(), PLUNDER_DEHYDRATION_DAMAGE);
            case OXYGEN -> target.setAirSupply(0);
            case HEAT -> target.setTicksFrozen(target.getTicksRequiredToFreeze());
            default -> {}
        }
        sustain(target, bubble, entry, duration);
        return true;
    }

    static void sustain(LivingEntity target, PlunderBubbleEntity bubble, Entry entry, int duration) {
        int managed = entry.managedEffects();
        switch (entry.kind()) {
            case SIGHT -> {
                if (target instanceof Player) {
                    managed |= addIfAbsent(target, MobEffects.BLINDNESS, BLINDNESS, bubble, duration);
                }
            }
            case MOISTURE -> {
                managed |= addIfAbsent(target, MobEffects.WEAKNESS, WEAKNESS, bubble, duration);
                managed |= addIfAbsent(target, MobEffects.MOVEMENT_SLOWDOWN, SLOWNESS, bubble, duration);
            }
            case HEAT -> target.setTicksFrozen(target.getTicksRequiredToFreeze());
            default -> {}
        }
        if (managed != entry.managedEffects()) {
            PlunderedState state = PlunderedState.get(target);
            if (entry.equals(state.entry(entry.kind()))) {
                PlunderedState.update(target, state.with(entry.withManagedEffects(managed), state.sightCooldownUntil()));
            }
        }
    }

    public static void release(LivingEntity target, PlunderKind kind, UUID bubbleId) {
        PlunderedState state = PlunderedState.get(target);
        Entry entry = state.entry(kind);
        if (entry == null || !entry.bubbleId().equals(bubbleId)) {
            return;
        }
        PlunderedState.update(target, state.without(entry));
        switch (kind) {
            case SIGHT -> removeIfManaged(target, MobEffects.BLINDNESS, BLINDNESS, entry);
            case MOISTURE -> {
                removeIfManaged(target, MobEffects.WEAKNESS, WEAKNESS, entry);
                removeIfManaged(target, MobEffects.MOVEMENT_SLOWDOWN, SLOWNESS, entry);
            }
            case OXYGEN -> target.setAirSupply(Math.max(target.getAirSupply(), entry.previousValue()));
            case HEAT -> target.setTicksFrozen(Math.min(target.getTicksFrozen(), entry.previousValue()));
            default -> {}
        }
    }

    static void relinquishManagedEffect(LivingEntity target, Holder<MobEffect> effect) {
        PlunderKind kind;
        int bit;
        if (effect.equals(MobEffects.BLINDNESS)) {
            kind = PlunderKind.SIGHT;
            bit = BLINDNESS;
        } else if (effect.equals(MobEffects.WEAKNESS)) {
            kind = PlunderKind.MOISTURE;
            bit = WEAKNESS;
        } else if (effect.equals(MobEffects.MOVEMENT_SLOWDOWN)) {
            kind = PlunderKind.MOISTURE;
            bit = SLOWNESS;
        } else {
            return;
        }
        PlunderedState state = PlunderedState.get(target);
        Entry entry = state.entry(kind);
        if (entry != null && (entry.managedEffects() & bit) != 0) {
            PlunderedState.update(target, state.with(
                    entry.withManagedEffects(entry.managedEffects() & ~bit), state.sightCooldownUntil()));
        }
    }

    private static int addIfAbsent(LivingEntity target, Holder<MobEffect> effect, int bit,
                                   PlunderBubbleEntity source, int duration) {
        if (duration > 0 && !target.hasEffect(effect)
                && target.addEffect(new MobEffectInstance(effect, duration, 0, false, false, true), source)) {
            return bit;
        }
        return 0;
    }

    private static void removeIfManaged(LivingEntity target, Holder<MobEffect> effect, int bit, Entry entry) {
        if ((entry.managedEffects() & bit) != 0) {
            MobEffectInstance active = target.getEffect(effect);
            if (active != null && active.getAmplifier() == 0 && !active.isVisible()) {
                target.removeEffect(effect);
            }
        }
    }
}
