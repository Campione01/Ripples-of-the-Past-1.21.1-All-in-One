package rotp.addons.anubis.memory;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.UseAnim;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.strike.Guarding;
import rotp.addons.anubis.strike.StandBarrage;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** What a body does with the blade at the moment a blow arrives. */
enum Stance {
    /** Nothing that would stop one. */
    HELD,
    /** On guard with our blade: it holds back something even of what nobody has seen yet. */
    ON_GUARD,
    /** The guard of the sword it lives in, or the one its user has the Stand hold. Whatever is unknown is theirs to stop. */
    ON_A_GUARD_OF_THEIR_OWN,
    /** The guard has come up just now, against this very blow. */
    STRIKES_OUT,
    /** A barrage of its own. */
    BARRAGES;

    static Stance of(Wielder wielder) {
        LivingEntity body = wielder.body();
        if (body instanceof StandEntity stand) {
            return isHeldOnGuard(stand) ? ON_A_GUARD_OF_THEIR_OWN : StandBarrage.runs(stand) || isInAFlurry(wielder) ? BARRAGES : HELD;
        }
        return switch (Guarding.of(wielder)) {
            case JUST_UP -> STRIKES_OUT;
            case UP -> ON_GUARD;
            case NO -> isInAFlurry(wielder) ? BARRAGES : isOnAGuardOfTheirOwn(wielder) ? ON_A_GUARD_OF_THEIR_OWN : HELD;
        };
    }

    private static boolean isInAFlurry(Wielder wielder) {
        return AnubisServices.moves().running(wielder) == HolderAct.FLURRY;
    }

    /** Not the one that an idle Stand takes up by itself, for a moment, when something has struck it. */
    private static boolean isHeldOnGuard(StandEntity stand) {
        return stand.isStandBlocking() && !stand.isAutoGuarding();
    }

    private static boolean isOnAGuardOfTheirOwn(Wielder wielder) {
        LivingEntity body = wielder.body();
        return body.isBlocking() || body.isUsingItem() && body.getUsedItemHand() == wielder.hand()
                && body.getUseItem().getUseAnimation() == UseAnim.BLOCK;
    }
}
