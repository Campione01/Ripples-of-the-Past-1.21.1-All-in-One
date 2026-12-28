package rotp.addons.anubis.strike;

import javax.annotation.Nullable;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.stand.StandHands;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

/**
 * Blows with the blade that are none of our strokes: the combos of the sword it lives in, a creature's plain blow, and whatever
 * the Stand that has it does with its hands.
 */
final class AwakeBlows {
    private AwakeBlows() {}

    /** Whoever strikes this blow with the awake blade; null for every other harm, our own strokes included. */
    @Nullable
    static Wielder strikerOf(DamageSource source) {
        if (BladeBonds.applying() || source instanceof BladeDamage || !(source.getEntity() instanceof LivingEntity body)) {
            return null;
        }
        // Some mods let their swords strike through an entity of its own, but under the name of a plain blow.
        boolean byHand = source.getDirectEntity() == body || source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK);
        Wielder wielder = byHand ? Wielders.of(body) : null;
        if (wielder == null || wielder.body() != body) {
            return null;
        }
        return wielder.lent() || Grips.holdsBare(body, body.getWeaponItem()) ? wielder : null;
    }

    /**
     * Whoever's Stand strikes this blow with the lent blade itself, in a move of its own. Null for its other hand, for a kick, and
     * for what only comes through to the user of a Stand that was struck: that was counted for the Stand.
     */
    @Nullable
    static Wielder lentStrikerOf(DamageSource source) {
        Wielder striker = source instanceof StandLinkDamageSource ? null : strikerOf(source);
        return striker != null && striker.body() instanceof StandEntity stand && source.getDirectEntity() == stand
                && StandHands.strikesWith(stand, striker.hand()) ? striker : null;
    }
}
