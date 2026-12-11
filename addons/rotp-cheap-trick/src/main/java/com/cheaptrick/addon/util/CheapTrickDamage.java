package com.cheaptrick.addon.util;

import com.cheaptrick.addon.CheapTrickAddon;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;

public final class CheapTrickDamage {
    public static final ResourceKey<DamageType> CURSE =
            ResourceKey.create(Registries.DAMAGE_TYPE, CheapTrickAddon.id("curse"));

    private CheapTrickDamage() {}

    public static void kill(ServerPlayer victim) {
        if (!victim.isAlive()) {
            return;
        }
        DamageSource source = new DamageSource(victim.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(CURSE));
        victim.hurt(source, Float.MAX_VALUE);
        if (victim.isAlive()) {
            victim.setHealth(0);
            victim.die(source);
        }
    }
}
