package rotp.addons.cream;

import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;

/**
 * What the void does to whoever it touches: an ordinary blow of its own types that passes armour, effects and caps and is
 * always enough. A totem does not hold it off, for nothing is left of the body. Whoever can put a hit aside altogether
 * (Requiem, a Love Train, a time erase, 20th Century Boy, The World Over Heaven, creative) does so by their own rules.
 */
@EventBusSubscriber(modid = CreamAddon.MOD_ID)
public final class CreamVoidDamage {
    /** The void takes them whole. */
    static final ResourceKey<DamageType> TAKEN = key("void_taken");
    /** The void only wounds, as the setting has it. */
    static final ResourceKey<DamageType> WOUNDED = key("void_wounded");
    /** Of all the health there is, absorption too. */
    private static final float SHARE = 1.2F;

    private CreamVoidDamage() {}

    /**
     * Server. Nobody is named as the killer, as in 1.16.
     *
     * @param body whom the void touches, a Stand as well
     * @return whether it did them any harm
     */
    public static boolean take(LivingEntity body, LivingEntity creamUser) {
        if (isRefused(body, creamUser)) return false;
        // 1.16's ball took what carries the invulnerable flag too; the dash never comes here with one
        DamageSource blow = body.isInvulnerable()
                ? SaintCorpseHolders.asAttack(body.damageSources().genericKill()) : source(body, TAKEN);
        return LimitBreakingHits.hurt(body, blow,
                SHARE * Math.max(allHealth(body), allHealth(StandUtil.getStandUser(body))));
    }

    /** Server. */
    public static boolean wound(LivingEntity body, LivingEntity creamUser, float amount) {
        if (isRefused(body, creamUser)) return false;
        return body.hurt(body.isInvulnerable()
                ? SaintCorpseHolders.asAttack(body.damageSources().fellOutOfWorld()) : source(body, WOUNDED), amount);
    }

    private static boolean isRefused(LivingEntity body, LivingEntity creamUser) {
        return PowerEffectImmunity.isImmune(body, creamUser, PowerClass.STAND, CreamAddon.CREAM.getId(),
                PowerEffectImmunity.Kind.VITALS);
    }

    private static float allHealth(LivingEntity living) {
        return living.getMaxHealth() + living.getAbsorptionAmount();
    }

    private static DamageSource source(LivingEntity body, ResourceKey<DamageType> type) {
        return new DamageSource(body.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type));
    }

    private static ResourceKey<DamageType> key(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, CreamAddon.id(name));
    }

    @SubscribeEvent
    public static void onTotem(LivingUseTotemEvent event) {
        if (event.getSource().is(TAKEN) || event.getSource().is(WOUNDED)) event.setCanceled(true);
    }
}
