package rotp.addons.sugarmountain;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.PowerClass;

/**
 * The tree takes whoever has broken its contract. The blow is an ordinary one that passes armour, effects and caps and is
 * always enough; a totem does not hold it off, for the tree takes the body. Whoever can put a hit aside altogether does so
 * by their own rules: the Saint's Corpse, creative, and every power that is asked first ({@link #isRefused}).
 */
public final class Assimilation {
    static final ResourceKey<DamageType> TAKEN = ResourceKey.create(Registries.DAMAGE_TYPE, SugarMountainAddon.id("taken"));
    /** The game lets nothing hurt a player who has just come into the world: the tree waits so long. */
    static final int NEW_PLAYER_TICKS = 60;
    /** Of all the health there is, absorption too. */
    private static final float SHARE = 1.2F;

    private Assimilation() {}

    static boolean mustWait(ServerPlayer visitor) {
        return visitor.tickCount <= NEW_PLAYER_TICKS;
    }

    /** Whether another power keeps the visitor from being taken now. Asked once, for some of them have to pay for it. */
    static boolean isRefused(ServerPlayer visitor) {
        return PowerEffectImmunity.isImmune(visitor, null, PowerClass.STAND, SugarMountainAddon.id("great_tree"),
                PowerEffectImmunity.Kind.TRANSFORM);
    }

    static void take(ServerPlayer visitor) {
        var type = visitor.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(TAKEN);
        LimitBreakingHits.hurt(visitor, new DamageSource(type),
                SHARE * (visitor.getMaxHealth() + visitor.getAbsorptionAmount()));
    }

    @SubscribeEvent
    public static void onTotem(LivingUseTotemEvent event) {
        if (event.getSource().is(TAKEN)) event.setCanceled(true);
    }
}
