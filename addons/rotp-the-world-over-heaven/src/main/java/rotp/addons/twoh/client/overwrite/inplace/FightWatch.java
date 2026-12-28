package rotp.addons.twoh.client.overwrite.inplace;

import javax.annotation.Nullable;

import rotp.core.client.ClientGlobals;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.JojoModUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.damagesource.DamageSource;

/** Notices when the fight goes on: somebody hits him, or his Stand sets about something else. Asked once a client tick. */
final class FightWatch {
    /** Reaching out to write is what the words come from. */
    private static final String TOUCH = "overwrite_touch";

    @Nullable
    private DamageSource lastHit;
    @Nullable
    private EntityActionInstance lastAction;
    private boolean hit;
    private boolean struck;

    /** From here on; what has happened until now does not count. */
    FightWatch() {
        tick();
        hit = false;
        struck = false;
    }

    void tick() {
        LocalPlayer player = Minecraft.getInstance().player;
        DamageSource source = player == null ? null : player.getLastDamageSource();
        hit = source != null && source != lastHit && source.getEntity() != null;
        lastHit = source;
        StandEntity stand = ClientGlobals.playerStandEntity;
        EntityActionInstance action = stand == null ? null : stand.getCurStandAction();
        struck = action != null && action != lastAction && calls(action.ability);
        lastAction = action;
    }

    /** Whether somebody hit him in this tick. */
    boolean hit() {
        return hit;
    }

    /** Whether his Stand began something in this tick that is neither a guard nor a stop of time. */
    boolean struck() {
        return struck;
    }

    private static boolean calls(EntityActionType ability) {
        AbilityId id = ability.getAbilityId();
        return !(id != null && TOUCH.equals(id.nameInMoveset())) && !JojoModUtil.isStandGuardAbility(ability)
                && !(ability instanceof TimeStopAbility);
    }
}
