package rotp.addons.catchtherainbow.effect;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import rotp.addons.catchtherainbow.CatchTheRainbowAddon;
import rotp.addons.catchtherainbow.util.RainExposure;
import rotp.core.api.stand.StandSlots;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.effect.UserStandEffects;

@EventBusSubscriber(modid = CatchTheRainbowAddon.MOD_ID)
public final class RainShieldEffect extends StandEffectInstance {
    private static final float MIN_STAMINA = 10.0F;
    private static final float TICK_COST = 2.0F;
    UUID generation = UUID.randomUUID();
    long expires;
    boolean underlyingShield;

    public RainShieldEffect(EntityCustomEffectType<?> type) {
        super(type);
    }

    public static float firstUpkeep(StandPower power) {
        return Math.max(MIN_STAMINA, power.getStaminaCostShare(TICK_COST));
    }

    public static void toggle(StandPower power) {
        var effects = power.userStandEffects;
        var type = CatchTheRainbowAddon.SHIELD.get();
        effects.getEffectOfType(type).ifPresentOrElse(RainShieldEffect::remove,
                () -> effects.getOrCreateEffect(type));
    }

    static boolean eligible(StandPower power) {
        return power.isSummoned() && power.getStamina() >= MIN_STAMINA && RainExposure.isExposedToRain(power.getUser());
    }

    private boolean sustained() {
        LivingEntity user = getStandUser();
        if (expires > 0) {
            if (level.getServer().overworld().getGameTime() < expires) return eligible(userPower);
            if (!underlyingShield) return false;
            expires = 0;
            underlyingShield = false;
        }
        return userPower.isSummoned() && (CatchTheRainbowAddon.isCreative(user)
                || userPower.getStamina() >= MIN_STAMINA && RainExposure.isExposedToRain(user));
    }

    @Override
    protected void tick() {
        if (level.isClientSide()) return;
        if (!sustained()) {
            remove();
            return;
        }
        userPower.consumeStamina(TICK_COST, true);
    }

    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        if (shot.level().isClientSide() || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity user)) return;
        if (shot.getTags().contains("rotp_golden_spin")) return;
        RainShieldEffect shield = UserStandEffects.getEffectOfType(user, CatchTheRainbowAddon.SHIELD.get()).orElse(null);
        if (shield == null && StandSlots.extraSlots(user) > 0) {
            shield = StandSlots.powers(user).stream()
                    .flatMap(power -> power.userStandEffects.getEffectsOfType(CatchTheRainbowAddon.SHIELD.get()))
                    .filter(effect -> !effect.isStopped()).findFirst().orElse(null);
        }
        if (shield == null || shield.isStopped() || !shield.sustained()) return;
        if (shot instanceof ModdedProjectileEntity modded && !modded.canBeDeflected(user)) return;
        if (shot.deflect(ProjectileDeflection.REVERSE, user, shot.getOwner(), user instanceof Player)) {
            if (shot instanceof ModdedProjectileEntity modded) {
                modded.setIsDeflected(shot.getDeltaMovement(), hit.getLocation());
            }
            event.setCanceled(true);
            shield.userPower.consumeStamina(10.0F, true);
            shield.userPower.addExp(0.2F);
        }
    }

    @Override
    protected void start() {
        if (!level.isClientSide()) getStandUser().getPersistentData().remove(RainOverwrite.SHIELD_REMOVED);
    }

    @Override
    protected void writeAdditionalSaveData(CompoundTag tag) {
        super.writeAdditionalSaveData(tag);
        tag.putUUID("Generation", generation);
        tag.putLong("Expires", expires);
        tag.putBoolean("Underlying", underlyingShield);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Generation")) generation = tag.getUUID("Generation");
        expires = tag.getLong("Expires");
        underlyingShield = tag.getBoolean("Underlying");
    }
    @Override protected void stop() {}
}
