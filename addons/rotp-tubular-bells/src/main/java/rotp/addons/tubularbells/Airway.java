package rotp.addons.tubularbells;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import rotp.core.util.functions.DamageUtil;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;

@EventBusSubscriber(modid = TubularBellsAddon.MOD_ID)
public final class Airway {
    private static final ResourceLocation CREAM = ResourceLocation.fromNamespaceAndPath("rotp_zcs", "cream_starter");
    private static final ResourceKey<DamageType> RECOIL =
            ResourceKey.create(Registries.DAMAGE_TYPE, TubularBellsAddon.id("internal_recoil"));

    private Airway() {}

    // CreamOperations.impairTarget applies blindness on a face hit, slowness on a leg hit.
    // The mob tactic passes the caster directly instead of running an entity action.
    @SubscribeEvent
    public static void faceHit(MobEffectEvent.Added event) {
        var effect = event.getEffectInstance();
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || !effect.is(MobEffects.BLINDNESS)) return;
        StandDamageContext.Owner owner = StandDamageContext.running();
        StandPower source = event.getEffectSource() instanceof Mob mob ? StandPower.get(mob) : null;
        if ((owner != null && CREAM.equals(owner.type().getId()))
                || (source != null && source.hasPower() && CREAM.equals(source.getPowerType().getId()))) {
            BellState.get(victim).sealedUntil = victim.level().getGameTime() + effect.getDuration();
        }
    }

    // The seal lasts as long as the blindness that made it: a cure or its end lets a later, unrelated one pass.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void cured(MobEffectEvent.Remove event) {
        if (!event.isCanceled() && event.getEffect().is(MobEffects.BLINDNESS)) unseal(event.getEntity());
    }

    @SubscribeEvent
    public static void wornOff(MobEffectEvent.Expired event) {
        var effect = event.getEffectInstance();
        if (effect != null && effect.is(MobEffects.BLINDNESS)) unseal(event.getEntity());
    }

    private static void unseal(LivingEntity victim) {
        if (!victim.level().isClientSide() && BellState.present(victim)) BellState.get(victim).sealedUntil = 0;
    }

    static boolean blocked(LivingEntity user) {
        return user.isUnderWater() && user.getAirSupply() <= 0
                || BellState.present(user) && BellState.get(user).sealedUntil > user.level().getGameTime()
                        && user.hasEffect(MobEffects.BLINDNESS);
    }

    static void recoil(LivingEntity user) {
        ServerLevel level = (ServerLevel) user.level();
        Vec3 throat = user.getEyePosition().add(0, -0.25, 0);
        level.playSound(null, throat.x, throat.y, throat.z, SoundEvents.PLAYER_HURT_DROWN,
                user.getSoundSource(), 0.8F, 1.2F);
        level.sendParticles(ParticleTypes.CLOUD, throat.x, throat.y, throat.z, 8, 0.12, 0.08, 0.12, 0.04);
        level.playSound(null, throat.x, throat.y, throat.z, SoundEvents.FIREWORK_ROCKET_BLAST,
                user.getSoundSource(), 0.35F, 1.7F);
        level.sendParticles(ParticleTypes.CRIT, throat.x, throat.y, throat.z, 14, 0.08, 0.08, 0.08, 0.15);
        level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, throat.x, throat.y, throat.z, 4, 0.1, 0.06, 0.1, 0.04);
        if (user instanceof Player player) {
            player.displayClientMessage(Component.translatable(TubularBellsAddon.MOD_ID + ".message.airway_blocked"), true);
        }
        user.hurt(DamageUtil.make(level, RECOIL), 6.0F);
    }
}
