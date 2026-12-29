package rotp.addons.maidinheaven.ops;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.MihMaidFight;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

/**
 * Her Stand while MiH itself uses it for a show. With her fight switch off the mob Stand AI puts her Stands away every
 * tick (MihCombatTarget's DENY), the Whitesnake MiH had just called out included, and so broke off every take-up,
 * extraction, Use and return. A held Stand is left to MiH: the DENY is lifted and the AI answered as for a mob that
 * cannot use its Stand now (MobStandAI.Think.HELD), so it summons, presses and puts away nothing of hers. A Stand MiH
 * called out is held until it has gone back into her, any other until its show is answered. With the switch on her
 * Stands are the AI's as ever and nothing is held. Server thread.
 */
public final class MihShowHold {
    private record Hold(Mob maid, StandEntity stand, boolean untilGone) {}

    private static final Map<UUID, Hold> HOLDS = new HashMap<>();

    private MihShowHold() {}

    /** Before a show of this Stand of hers; {@code calledOut} when MiH summoned it for the show. */
    static void begin(Mob maid, StandEntity stand, boolean calledOut) {
        if (DiscBackpack.fight(maid)) {
            return;
        }
        Hold before = HOLDS.get(maid.getUUID());
        boolean untilGone = calledOut || before != null && before.stand() == stand && before.untilGone();
        HOLDS.put(maid.getUUID(), new Hold(maid, stand, untilGone));
        MihMaidFight.updateUse(maid);
    }

    /** The show was answered, or did not start. */
    static void end(Mob maid, @Nullable StandEntity stand) {
        Hold hold = HOLDS.get(maid.getUUID());
        if (hold != null && hold.stand() == stand && !hold.untilGone()) {
            release(hold);
        }
    }

    /** Her fight switch was turned: the hold is over, the policy follows the switch. */
    static void switched(Mob maid) {
        HOLDS.remove(maid.getUUID());
        MihMaidFight.updateUse(maid);
    }

    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || HOLDS.isEmpty() || !(event.getEntity() instanceof StandEntity stand)) {
            return;
        }
        for (Hold hold : List.copyOf(HOLDS.values())) {
            if (hold.stand() == stand) {
                release(hold);
            }
        }
    }

    public static boolean holds(LivingEntity maid) {
        Hold hold = HOLDS.get(maid.getUUID());
        return hold != null && hold.maid() == maid;
    }

    private static void release(Hold hold) {
        HOLDS.remove(hold.maid().getUUID(), hold);
        MihMaidFight.updateUse(hold.maid());
    }

    /** Forgets the in-memory state (server stop). */
    public static void reset() {
        HOLDS.clear();
    }
}
