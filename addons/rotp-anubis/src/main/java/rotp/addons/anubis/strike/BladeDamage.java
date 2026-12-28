package rotp.addons.anubis.strike;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.Wielder;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

/**
 * A hit by one of the blade's own strokes. To the game it is a melee hit of the body that strikes; by its class our listeners
 * know it, and it names the real sword also when that lies in the other hand or is lent.
 */
public final class BladeDamage extends DamageSource {
    private final ItemStack sword;
    private final Stroke stroke;
    private final float armourPassed;

    private BladeDamage(Holder<DamageType> type, LivingEntity body, ItemStack sword, Stroke stroke, float extra) {
        super(type, body);
        this.sword = sword;
        this.stroke = stroke;
        armourPassed = Math.min(0.85F, stroke.armourPassedShare() + extra);
    }

    static BladeDamage of(Wielder wielder, Stroke stroke, float extra) {
        LivingEntity body = wielder.body();
        BladeDamage damage = new BladeDamage(DamageUtil.type(body.level(), type(body)), body, wielder.sword(), stroke, extra);
        if (body instanceof StandEntity) {
            damage.forTheCore().jojo_ripples$setStandPower(StandPower.get(wielder.holder()));
        }
        return damage;
    }

    /** What the core adds to every damage source while the game loads, which this class does not say by itself. */
    DamageSourceModified forTheCore() {
        return (DamageSourceModified) (DamageSource) this;
    }

    private static ResourceKey<DamageType> type(LivingEntity body) {
        if (body instanceof StandEntity) {
            return ModDamageTypes.STAND_ATTACK;
        }
        return body instanceof Player ? DamageTypes.PLAYER_ATTACK : DamageTypes.MOB_ATTACK;
    }

    /** The real stack of the holder, never the copy in their Stand's hand. */
    @Override
    public ItemStack getWeaponItem() {
        return sword;
    }

    /** Whether nothing that is held before a body stops it. */
    public boolean passesMatter() {
        return stroke.shape().passesMatter();
    }

    float armourPassedShare() {
        return armourPassed;
    }
}
