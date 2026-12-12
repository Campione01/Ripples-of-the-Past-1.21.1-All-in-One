package rotp.addons.tusk.compat;

import java.util.function.BiConsumer;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.TuskEntity;

public final class TuskSpinApi {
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

    public static boolean clearInfiniteSpin(LivingEntity victim) {
        return InfiniteSpinEffect.clear(victim);
    }
}
