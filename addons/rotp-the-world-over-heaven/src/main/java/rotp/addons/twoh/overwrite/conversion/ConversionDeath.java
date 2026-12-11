package rotp.addons.twoh.overwrite.conversion;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.twoh.overwrite.conversion.mixin.VesselKillCreditAccessor;
import rotp.core.api.sinner.SinnerVessels;

final class ConversionDeath {
    static final ResourceKey<DamageType> DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("rotp_twoh", "form_destroyed"));

    private ConversionDeath() {}

    static void kill(LivingEntity victim, @Nullable UUID causeId, @Nullable UUID directId) {
        ServerLevel level = (ServerLevel) victim.level();
        Entity cause = find(level.getServer(), causeId);
        Entity direct = find(level.getServer(), directId);
        var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DAMAGE);
        var damage = new DamageSource(type, direct != null ? direct : cause, cause);

        // The vessel was already destroyed. Enter the native death flow without trying another attack.
        victim.getCombatTracker().recordDamage(damage, victim.getHealth());
        victim.setLastHurtByMob(cause instanceof LivingEntity living ? living : null);
        Player killer = SinnerVessels.responsiblePlayer(damage);
        victim.setLastHurtByPlayer(killer);
        ((VesselKillCreditAccessor) victim).twoh$setVesselCreditTicks(killer == null ? 0 : 100);
        victim.setHealth(0);
        victim.die(damage);
    }

    @Nullable
    private static Entity find(MinecraftServer server, @Nullable UUID id) {
        if (id == null) return null;
        Player player = server.getPlayerList().getPlayer(id);
        if (player != null) return player;
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(id);
            if (entity != null) return entity;
        }
        return null;
    }
}
