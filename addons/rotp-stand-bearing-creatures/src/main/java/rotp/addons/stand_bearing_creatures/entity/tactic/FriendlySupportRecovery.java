package rotp.addons.stand_bearing_creatures.entity.tactic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Mob;
import rotp.core.api.stand.StandSlots;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

final class FriendlySupportRecovery {
    // TLM death photos restore the Stand but omit this recovery flag.
    private static final String RECOVERY = "rotp_mwp:support_recovery";
    private static final String PHASE = "phase";
    private static final float RESUME_RATIO = 0.35F;

    enum Phase {
        READY, RECALL_PENDING, RECOVERING, EMERGENCY_USED, EMERGENCY_RECALL_PENDING
    }

    private final Mob mob;
    private final StandInstance[] identities = new StandInstance[StandSlots.MAX_EXTRA_SLOTS + 1];

    FriendlySupportRecovery(Mob mob) {
        this.mob = mob;
    }

    void reconcile(FriendlySupportLineup lineup) {
        if (!mob.getPersistentData().contains(RECOVERY, Tag.TAG_COMPOUND)) {
            return;
        }
        CompoundTag saved = mob.getPersistentData().getCompound(RECOVERY);
        for (int slot = 0; slot < identities.length; slot++) {
            String key = Integer.toString(slot);
            if (!saved.contains(key, Tag.TAG_COMPOUND)) {
                continue;
            }
            StandPower power = StandSlots.power(mob, slot);
            StandInstance instance = power == null ? null : power.getStandInstance().orElse(null);
            if (instance == null || identities[slot] != null && identities[slot] != instance
                    || !saved.getCompound(key).contains(id(power), Tag.TAG_COMPOUND)) {
                saved.remove(key);
                identities[slot] = null;
            }
            else {
                identities[slot] = instance;
                finishRecall(power, lineup);
            }
        }
        if (saved.isEmpty()) {
            mob.getPersistentData().remove(RECOVERY);
        }
    }

    void evaluate(StandPower power, float ratio, boolean ordinary, boolean emergency, FriendlySupportLineup lineup) {
        Phase phase = phase(power);
        if (phase == Phase.READY && !ordinary && !emergency) {
            set(power, FriendlySupportLineup.manifested(power) ? Phase.RECALL_PENDING : Phase.RECOVERING);
        }
        else if (phase != Phase.READY && !recallPending(power) && ratio > RESUME_RATIO && ordinary) {
            set(power, Phase.READY);
        }
        finishRecall(power, lineup);
    }

    boolean recallPending(StandPower power) {
        Phase phase = phase(power);
        return phase == Phase.RECALL_PENDING || phase == Phase.EMERGENCY_RECALL_PENDING;
    }

    private void finishRecall(StandPower power, FriendlySupportLineup lineup) {
        Phase phase = phase(power);
        if (phase != Phase.RECALL_PENDING && phase != Phase.EMERGENCY_RECALL_PENDING) {
            return;
        }
        if (FriendlySupportLineup.manifested(power)) {
            if (lineup.recallProtected(power)) {
                return;
            }
            StandSlots.unsummon(mob, StandSlots.slotOf(power));
            lineup.advance();
        }
        set(power, phase == Phase.EMERGENCY_RECALL_PENDING ? Phase.EMERGENCY_USED : Phase.RECOVERING);
    }

    boolean permits(StandPower power, boolean emergency) {
        Phase phase = phase(power);
        return phase == Phase.READY || emergency && phase == Phase.RECOVERING;
    }

    boolean breakingRecovery(StandPower power) {
        return phase(power) == Phase.RECOVERING;
    }

    void spent(StandPower power) {
        if (phase(power) == Phase.RECOVERING) {
            set(power, Phase.EMERGENCY_RECALL_PENDING);
        }
    }

    private Phase phase(StandPower power) {
        if (!power.hasPower() || power.getPowerType() == null
                || !mob.getPersistentData().contains(RECOVERY, Tag.TAG_COMPOUND)) {
            return Phase.READY;
        }
        int ordinal = mob.getPersistentData().getCompound(RECOVERY).getCompound(slot(power))
                .getCompound(id(power)).getByte(PHASE);
        return ordinal >= 0 && ordinal < Phase.values().length ? Phase.values()[ordinal] : Phase.READY;
    }

    private void set(StandPower power, Phase phase) {
        CompoundTag saved = mob.getPersistentData().getCompound(RECOVERY);
        String slot = slot(power);
        if (phase == Phase.READY) {
            saved.remove(slot);
            identities[StandSlots.slotOf(power)] = null;
            return;
        }
        CompoundTag entry = new CompoundTag();
        entry.putByte(PHASE, (byte) phase.ordinal());
        CompoundTag slotState = new CompoundTag();
        slotState.put(id(power), entry);
        saved.put(slot, slotState);
        mob.getPersistentData().put(RECOVERY, saved);
        identities[StandSlots.slotOf(power)] = power.getStandInstance().orElse(null);
    }

    private static String slot(StandPower power) {
        return Integer.toString(StandSlots.slotOf(power));
    }

    private static String id(StandPower power) {
        return power.getPowerType().getId().toString();
    }
}
