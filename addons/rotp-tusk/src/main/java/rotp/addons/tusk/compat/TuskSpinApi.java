package rotp.addons.tusk.compat;

import java.util.function.BiConsumer;
import java.util.function.Predicate;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.effect.InfiniteSpinRules;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;

public final class TuskSpinApi {
    // Keep writing the legacy launch markers for one compatibility release.
    public static final String GOLDEN_SPIN_TAG = "rotp_golden_spin";
    public static final String SPIN_NAIL_TAG = "rotp_spin_nail";

    private static BiConsumer<LivingEntity, Float> gallopConsumer;

    private TuskSpinApi() {}

    public static void registerGallopConsumer(BiConsumer<LivingEntity, Float> consumer) {
        gallopConsumer = consumer;
    }

    static void consumeGallop(LivingEntity user, float fraction) {
        if (gallopConsumer != null) {
            gallopConsumer.accept(user, fraction);
        }
    }

    public static boolean isTuskUser(LivingEntity user) {
        return TuskAddon.isTuskUser(user);
    }

    public static boolean isAct4User(LivingEntity user) {
        return TuskAddon.isAct4User(user);
    }

    public static Class<NailEntity> nailEntityClass() {
        return NailEntity.class;
    }

    public static Class<TuskEntity> standEntityClass() {
        return TuskEntity.class;
    }

    public static void addNailSpinCharge(Entity nail, int charge) {
        if (nail instanceof NailEntity tuskNail && !nail.level().isClientSide() && charge > 0) {
            tuskNail.setSpinCharge((int) Math.min(Integer.MAX_VALUE, (long) tuskNail.getSpinCharge() + charge));
            // The optional Golden Spin lesson applies on join, after shoot(). Never downgrade Infinite Spin.
            if (Interplay.strength(tuskNail, Element.SPIN) < 2) {
                LivingEntity owner = tuskNail.getOwner();
                Interplay.charge(tuskNail, Element.SPIN, 2, tuskNail.ticksLifespan(),
                        owner != null ? owner.getUUID() : tuskNail.getUUID());
            }
        }
    }

    public static boolean regrowOneNail(Player user) {
        return user != null && !user.level().isClientSide() && isTuskUser(user)
                && TuskAddon.state(user).regrowOneNail();
    }

    public static void reportGoldenSpin(LivingEntity user, boolean gallopSuperSpin, float gallopProgress) {
        TuskGoldenSpin.report(user, gallopSuperSpin, gallopProgress);
    }

    public static boolean isInfiniteSpinning(LivingEntity victim) {
        return InfiniteSpinEffect.active(victim);
    }

    public static boolean infiniteSpinAppliedWithPerfectGoldenSpin(LivingEntity victim) {
        return InfiniteSpinEffect.isGolden(victim);
    }

    /** Server side. Takes the rotation, a golden one too, off the victim's body and Stand; false if there was none. */
    public static boolean clearInfiniteSpin(LivingEntity victim) {
        return InfiniteSpinEffect.clear(victim);
    }

    /**
     * Asked on the server each tick of a body with the rotation: while one rule says yes, the rotation stays on it but does
     * nothing, no harm, no pull and no Slowness, and afterwards goes on from the same step. Register once, at setup.
     */
    public static void registerInfiniteSpinPause(Predicate<LivingEntity> braced) {
        InfiniteSpinRules.addPause(braced);
    }

    /**
     * Asked on the server when the rotation would begin on a body: while one rule says yes, nothing can put it on. One
     * that is on the body already stays and goes on. Register once, at setup.
     */
    public static void registerInfiniteSpinShelter(Predicate<LivingEntity> sheltered) {
        InfiniteSpinRules.addShelter(sheltered);
    }

    /** Server side. The same person goes on in another body: the rotation goes with them, its caster, step and start too. */
    public static void moveInfiniteSpin(LivingEntity from, LivingEntity to) {
        InfiniteSpinEffect.move(from, to);
    }
}
