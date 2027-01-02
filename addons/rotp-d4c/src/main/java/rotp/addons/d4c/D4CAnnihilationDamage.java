package rotp.addons.d4c;

import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.PowerClass;

/**
 * The last blow of somebody's other self: an ordinary blow of its own type that passes armour, effects and caps and is
 * always enough. A totem does not hold it off, as it never did. Whoever can put a hit aside altogether (Requiem, a Love
 * Train, a time erase, 20th Century Boy, The World Over Heaven, the Saint's Corpse, creative) does so by their own rules.
 */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CAnnihilationDamage {
    static final ResourceKey<DamageType> ANNIHILATED =
            ResourceKey.create(Registries.DAMAGE_TYPE, D4CAddon.id("annihilated"));
    /** Of all the health there is, absorption too. */
    private static final float SHARE = 1.2F;

    private D4CAnnihilationDamage() {}

    /** Whether another power keeps the last blow from them. Server; asked once a blow. */
    public static boolean isRefused(LivingEntity target, @Nullable LivingEntity d4cUser) {
        return PowerEffectImmunity.isImmune(target, d4cUser, PowerClass.STAND, D4CAddon.D4C.getId(),
                PowerEffectImmunity.Kind.VITALS);
    }

    /** Server. Nobody is named as the killer, as in 1.16. */
    public static void annihilate(LivingEntity target) {
        var type = target.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ANNIHILATED);
        LimitBreakingHits.hurt(target, new DamageSource(type),
                SHARE * (target.getMaxHealth() + target.getAbsorptionAmount()));
    }

    @SubscribeEvent
    public static void onTotem(LivingUseTotemEvent event) {
        if (event.getSource().is(ANNIHILATED)) event.setCanceled(true);
    }
}
