package rotp.addons.softandwet.shooting;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.util.functions.DamageUtil;

public final class ShootingDamage {
    public static final ResourceKey<DamageType> EXPLOSIVE_BUBBLE = key("explosive_bubble");
    public static final ResourceKey<DamageType> CHARGED_BOMB = key("charged_bomb");
    public static final ResourceKey<DamageType> ITEM_BUBBLE = key("item_bubble");
    public static final ResourceKey<DamageType> GO_BEYOND = key("go_beyond");

    private ShootingDamage() {}

    private static ResourceKey<DamageType> key(String path) {
        return ResourceKey.create(Registries.DAMAGE_TYPE,
                ResourceLocation.fromNamespaceAndPath(SoftAndWetAddon.MOD_ID, path));
    }

    static boolean isShootingDamage(DamageSource source) {
        return source.is(EXPLOSIVE_BUBBLE) || source.is(CHARGED_BOMB)
                || source.is(ITEM_BUBBLE) || source.is(GO_BEYOND);
    }

    public static DamageSource source(ResourceKey<DamageType> type, Entity projectile, LivingEntity owner) {
        return DamageUtil.make(projectile.level(), type, projectile, owner);
    }

    public static DamageSource withoutKnockback(ResourceKey<DamageType> type, Entity projectile, LivingEntity owner) {
        DamageSource source = source(type, projectile, owner);
        ((DamageSourceModified) source).jojo_ripples$modifyKnockback(0, 0);
        return source;
    }
}
