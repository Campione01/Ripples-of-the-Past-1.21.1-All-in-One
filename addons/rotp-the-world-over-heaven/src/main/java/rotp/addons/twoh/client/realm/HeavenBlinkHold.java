package rotp.addons.twoh.client.realm;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.realm.RealmHomeField;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * G6-D12 on this client: a Stand the home field stepped in front of its target (the BLINK cue) is drawn there for the
 * attack that stepped it, as the server holds it (RealmHomeField's hold). A following Stand's client places it at its
 * user's offset on every one of its ticks, so without this the user saw his Stand stay at his side while the server
 * had it at the target (12-03 live). Ends with that attack (its ability no longer the Stand's current action), with
 * the target, or after {@link #MAX_TICKS}. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenBlinkHold {
    /** Ticks a hold waits for the attack to show on this client (another player's arrives with his Stand's sync). */
    static final int GRACE_TICKS = 3;
    static final int MAX_TICKS = 200;
    private static final Map<Integer, Hold> HOLDS = new HashMap<>();

    static final class Hold {
        final int targetId;
        EntityActionType ability;
        int ticks;

        Hold(int targetId) {
            this.targetId = targetId;
        }
    }

    private HeavenBlinkHold() {}

    static void start(int standId, int targetId) {
        HOLDS.put(standId, new Hold(targetId));
    }

    static void clear() {
        HOLDS.clear();
    }

    /** After the Stand's own tick on this client: back in front of its target while the attack lasts. */
    static void afterTick(StandEntity stand) {
        if (HOLDS.isEmpty()) return;
        Hold hold = HOLDS.get(stand.getId());
        if (hold == null) return;
        ClientLevel level = (ClientLevel) stand.level();
        Entity entity = level.getEntity(hold.targetId);
        EntityActionInstance action = stand.getCurStandAction();
        if (!keeps(hold, action, entity) || !(entity instanceof LivingEntity target)) {
            HOLDS.remove(stand.getId());
            return;
        }
        Vec3 spot = RealmHomeField.inFrontOf(target, stand);
        stand.setPos(spot.x, spot.y, spot.z);
        stand.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
        stand.setYHeadRot(stand.getYRot());
        stand.yBodyRot = stand.getYRot();
    }

    /** Whether the hold goes on this tick; counts the tick and learns the attack's ability as it shows. */
    static boolean keeps(Hold hold, EntityActionInstance action, Entity target) {
        hold.ticks++;
        if (target == null || !target.isAlive() || hold.ticks > MAX_TICKS) return false;
        if (action == null) return hold.ability == null && hold.ticks <= GRACE_TICKS;
        if (hold.ability == null) hold.ability = action.ability;
        return action.ability == hold.ability;
    }
}
