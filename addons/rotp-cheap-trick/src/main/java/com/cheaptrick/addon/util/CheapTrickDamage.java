package com.cheaptrick.addon.util;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.util.functions.DamageUtil;

/**
 * Cheap Trick's two wounds. Their damage types pass armour, effects, guards and caps, but no invulnerable state: whoever
 * can put a hit aside altogether (Love Train, a time erase, Requiem, a totem, creative) does so by their own rules.
 */
public final class CheapTrickDamage {
    public static final ResourceKey<DamageType> CURSE =
            ResourceKey.create(Registries.DAMAGE_TYPE, CheapTrickAddon.id("curse"));
    public static final ResourceKey<DamageType> SHARED_WOUND =
            ResourceKey.create(Registries.DAMAGE_TYPE, CheapTrickAddon.id("shared_wound"));
    /** What the carrier whose back was seen takes, of their maximum health. */
    public static final float CURSE_SHARE = 1.2F;

    private CheapTrickDamage() {}

    /**
     * The back of this one was seen. Server.
     *
     * @param body the attacker; null when it is not in the world
     */
    public static void curse(LivingEntity victim, @Nullable CheapTrickEntity body) {
        LimitBreakingHits.hurt(victim, new DamageSource(type(victim, CURSE), body, body), CURSE_SHARE * victim.getMaxHealth());
    }

    /** A blow on the body, as the one who carries it feels it: struck by the same one, and that is what they die of. */
    public static DamageSource shared(LivingEntity carrier, DamageSource blow) {
        return blow instanceof SharedWound ? blow : new SharedWound(type(carrier, SHARED_WOUND), blow);
    }

    /** Whether a blow on the body could do nothing to the one who carries it. */
    public static boolean isProof(LivingEntity carrier, DamageSource blow) {
        return carrier instanceof Player player && player.getAbilities().invulnerable
                || carrier.isInvulnerableTo(shared(carrier, blow));
    }

    /** @param share of the carrier's maximum health */
    public static void share(LivingEntity carrier, DamageSource blow, float share) {
        DamageUtil.hurtThroughInvulTicks(carrier, shared(carrier, blow), share * carrier.getMaxHealth());
    }

    /**
     * What it costs the carrier to have it torn off. Nobody strikes them.
     *
     * @param share of the carrier's maximum health
     */
    public static void tear(LivingEntity carrier, float share) {
        share(carrier, carrier.damageSources().generic(), share);
    }

    private static Holder<DamageType> type(LivingEntity victim, ResourceKey<DamageType> key) {
        return victim.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key);
    }

    private static final class SharedWound extends DamageSource {
        private final DamageSource blow;

        private SharedWound(Holder<DamageType> type, DamageSource blow) {
            super(type, blow.getDirectEntity(), blow.getEntity());
            this.blow = blow;
        }

        @Override
        public Component getLocalizedDeathMessage(LivingEntity dead) {
            return blow.getLocalizedDeathMessage(dead);
        }
    }
}
