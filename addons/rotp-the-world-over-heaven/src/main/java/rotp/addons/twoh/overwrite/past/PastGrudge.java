package rotp.addons.twoh.overwrite.past;

import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.AngerLevel;
import net.minecraft.world.entity.monster.warden.Warden;
import rotp.core.api.creature.MobCombatStyle;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * Whom a mob is after, however its kind remembers it: as a target, as an anger that lasts, or in its brain. A Stand is
 * taken for its user. Server thread.
 *
 * @param prey whom it goes for right now
 * @param anger whom it stays angry with when it loses sight
 * @param angerTicks how much longer; 0 for as long as its kind stays angry
 */
public record PastGrudge(Optional<UUID> prey, Optional<UUID> anger, int angerTicks) {
    public static final PastGrudge NONE = new PastGrudge(Optional.empty(), Optional.empty(), 0);
    public static final Codec<PastGrudge> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.optionalFieldOf("prey").forGetter(PastGrudge::prey),
            UUIDUtil.CODEC.optionalFieldOf("anger").forGetter(PastGrudge::anger),
            Codec.INT.optionalFieldOf("anger_ticks", 0).forGetter(PastGrudge::angerTicks)
    ).apply(instance, PastGrudge::new));

    /** As long as a piglin stays angry. */
    private static final int BRAIN_ANGER_TICKS = 600;
    private static final int WARDEN_ANGER = AngerLevel.ANGRY.getMinimumAnger() + 20;

    public static PastGrudge of(Mob mob) {
        LivingEntity target = mob.getTarget();
        if (target == null) target = remembered(mob, MemoryModuleType.ATTACK_TARGET).orElse(null);
        if (target == null && mob instanceof Warden warden) target = warden.getEntityAngryAt().orElse(null);
        Optional<UUID> prey = Optional.ofNullable(target).map(StandNullificationEvent::standUserOf).map(LivingEntity::getUUID);
        if (mob instanceof NeutralMob neutral) {
            return new PastGrudge(prey, Optional.ofNullable(neutral.getPersistentAngerTarget()), neutral.getRemainingPersistentAngerTime());
        }
        Optional<UUID> anger = remembered(mob, MemoryModuleType.ANGRY_AT);
        return new PastGrudge(prey, anger, anger.isEmpty() ? 0 : (int) mob.getBrain().getTimeUntilExpiry(MemoryModuleType.ANGRY_AT));
    }

    private static <T> Optional<T> remembered(Mob mob, MemoryModuleType<T> memory) {
        return mob.getBrain().checkMemory(memory, MemoryStatus.REGISTERED) ? mob.getBrain().getMemory(memory) : Optional.empty();
    }

    public static PastGrudge against(LivingEntity foe) {
        return new PastGrudge(Optional.of(foe.getUUID()), Optional.of(foe.getUUID()), 0);
    }

    /** Server only. Even passive mobs can be given attack damage and goals for choosing targets. */
    public static boolean canHold(Mob mob) {
        return mob instanceof Enemy || mob instanceof NeutralMob
                || mob.getBrain().checkMemory(MemoryModuleType.RAM_TARGET, MemoryStatus.REGISTERED)
                || StandCombatControl.styleOf(mob) != MobCombatStyle.NO_NATIVE_ATTACK;
    }

    /** Whom it goes for, or else stays angry with; empty when it is after nobody. */
    public Optional<UUID> foe() {
        return prey.isPresent() ? prey : anger;
    }

    public boolean isAgainst(UUID being) {
        return foe().filter(being::equals).isPresent();
    }

    /** What is left of it after so much time. */
    public PastGrudge after(long elapsedTicks) {
        return angerTicks == 0 ? this : new PastGrudge(prey, angerTicks > elapsedTicks ? anger : Optional.empty(),
                (int) Math.max(0, angerTicks - elapsedTicks));
    }

    /** Lets go of whom it was after and takes this up instead, while the other one is there to be found. */
    public void put(Mob mob) {
        calm(mob);
        LivingEntity foe = foe().map(id -> PastBeing.find(mob.getServer(), id)).orElse(null);
        if (foe == null || foe.level() != mob.level() || !mob.canAttack(foe)) return;
        if (mob instanceof NeutralMob neutral && anger.isPresent()) {
            neutral.setPersistentAngerTarget(foe.getUUID());
            neutral.startPersistentAngerTimer();
            if (angerTicks > 0) neutral.setRemainingPersistentAngerTime(angerTicks);
        }
        Brain<?> brain = mob.getBrain();
        if (brain.checkMemory(MemoryModuleType.ANGRY_AT, MemoryStatus.REGISTERED)) {
            brain.setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, foe.getUUID(), angerTicks > 0 ? angerTicks : BRAIN_ANGER_TICKS);
        }
        if (prey.isEmpty()) return;
        if (mob instanceof Warden warden) warden.increaseAngerAt(foe, WARDEN_ANGER, false);
        if (brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
            brain.setMemory(MemoryModuleType.ATTACK_TARGET, foe);
            brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        }
        mob.setTarget(foe);
    }

    private static void calm(Mob mob) {
        if (mob instanceof Warden warden) warden.getEntityAngryAt().ifPresent(warden::clearAnger);
        if (mob instanceof NeutralMob neutral) {
            neutral.stopBeingAngry();
        } else {
            mob.setLastHurtByMob(null);
            mob.setTarget(null);
        }
        Brain<?> brain = mob.getBrain();
        for (MemoryModuleType<?> memory : new MemoryModuleType<?>[] { MemoryModuleType.ATTACK_TARGET, MemoryModuleType.ROAR_TARGET,
                MemoryModuleType.ANGRY_AT, MemoryModuleType.UNIVERSAL_ANGER, MemoryModuleType.HURT_BY, MemoryModuleType.HURT_BY_ENTITY }) {
            if (brain.hasMemoryValue(memory)) brain.eraseMemory(memory);
        }
        mob.setAggressive(false);
        mob.getNavigation().stop();
    }
}
