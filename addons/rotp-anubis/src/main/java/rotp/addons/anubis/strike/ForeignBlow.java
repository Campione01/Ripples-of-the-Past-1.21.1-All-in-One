package rotp.addons.anubis.strike;

import java.util.Optional;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.WantedRule;
import rotp.addons.anubis.api.Wielder;

/**
 * One blow of a sword that is not our antique sword, struck by the spirit's mind as its holder would strike it: through the game's own
 * attack, so that whatever its mod does at a blow happens.
 */
final class ForeignBlow {
    /** Before that a blow of a player has no weight. */
    private static final float SWUNG_BACK_SHARE = 0.9F;

    private ForeignBlow() {}

    static Outcome strike(Wielder wielder, WantedRule wanted) {
        LivingEntity body = wielder.body();
        if (body instanceof Player player && player.getAttackStrengthScale(0.5F) < SWUNG_BACK_SHARE) {
            return Outcome.BUSY;
        }
        Stroke plain = Stroke.SLASHES.getFirst();
        Optional<LivingEntity> target = BladeStrikes.nearestMeant(wielder, plain, wanted);
        if (target.isEmpty()) {
            return Outcome.OUT_OF_REACH;
        }
        if (wielder.hand() == InteractionHand.OFF_HAND || !(body instanceof Player || body instanceof Mob)) {
            // The game knows no blow with the other hand.
            body.swing(wielder.hand(), true);
            BladeStrikes.cut(wielder, plain, wanted);
            return Outcome.DONE;
        }
        body.swing(InteractionHand.MAIN_HAND, true);
        if (body instanceof Player player) {
            player.attack(target.get());
        } else {
            ((Mob) body).doHurtTarget(target.get());
        }
        return Outcome.DONE;
    }
}
