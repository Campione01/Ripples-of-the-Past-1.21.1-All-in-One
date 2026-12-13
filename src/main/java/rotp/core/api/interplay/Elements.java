package rotp.core.api.interplay;

import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

/** The public order is credited attacker, then immediate cause. DamageUtil uses the reverse order. */
public final class Elements {
    private Elements() {}

    public static DamageSource source(Entity target, ResourceKey<DamageType> type,
            @Nullable Entity attacker, @Nullable Entity direct) {
        Entity credit = attacker;
        if (credit == null && direct instanceof Projectile projectile) credit = projectile.getOwner();
        if (credit == null && direct instanceof StandEntity stand) credit = stand;
        if (credit instanceof StandEntity stand && stand.getUser() != null) credit = stand.getUser();
        return DamageUtil.make(target.level(), type, direct, credit);
    }

    /** Preserve a donor or add-on's explicit damage type, including its immunity and cooldown rules. */
    public static boolean hurtAs(Entity target, ResourceKey<DamageType> type, float amount,
            @Nullable Entity attacker, @Nullable Entity direct) {
        return target.hurt(source(target, type, attacker, direct), amount);
    }

    /** A null element denotes an ordinary physical Stand hit. */
    public static boolean hurt(Entity target, @Nullable Element element, float amount, Entity attacker, Entity direct) {
        ResourceKey<DamageType> type = switch (element) {
            case null -> direct instanceof Projectile ? ModDamageTypes.STAND_PROJECTILE : ModDamageTypes.STAND_ATTACK;
            case FIRE -> direct instanceof Projectile ? ModDamageTypes.STAND_PROJECTILE_FIRE : ModDamageTypes.STAND_FIRE;
            case COLD -> ModDamageTypes.STAND_COLD;
            case WATER -> ModDamageTypes.STAND_WATER;
            case ELECTRIC -> ModDamageTypes.STAND_ELECTRIC;
            case LIGHT -> ModDamageTypes.STAND_LIGHT;
            case HAMON -> ModDamageTypes.STAND_HAMON;
            case SPIN -> ModDamageTypes.STAND_SPIN;
            case EXPLOSION -> ModDamageTypes.STAND_ELEMENT_EXPLOSION;
        };
        return hurtAs(target, type, amount, attacker, direct);
    }
}
