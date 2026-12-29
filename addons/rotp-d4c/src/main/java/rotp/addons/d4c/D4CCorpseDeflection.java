package rotp.addons.d4c;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;

@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CCorpseDeflection {
    private static final String READY_AT = "rotp_d4c.head_deflection_ready_at";
    private static final int COOLDOWN = 12 * 20;
    private static final ResourceLocation NAIL = ResourceLocation.fromNamespaceAndPath("rotp_t", "nail");
    private static final ResourceLocation BALL = ResourceLocation.fromNamespaceAndPath("rotp_spin", "steel_ball");
    private static boolean warnedSpin;

    private D4CCorpseDeflection() {}

    // After Fate's evasion, before on-hit payloads such as a Hamon charge.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onImpact(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        if (!(shot.level() instanceof ServerLevel level)
                || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(TargetContacts.owner(hit.getEntity()) instanceof LivingEntity holder)
                || shot instanceof OwnerBoundProjectileEntity || shot.getDeltaMovement().lengthSqr() == 0.0D
                || !D4CCorpseService.holdsPart(holder, D4CAddon.SAINT_CORPSE_HEAD.get())) {
            return;
        }

        CompoundTag data = holder.getPersistentData();
        CompoundTag clock = holder instanceof Player ? data.getCompound(Player.PERSISTED_NBT_TAG) : data;
        long now = level.getGameTime();
        if (clock.getLong(READY_AT) > now || shot instanceof ModdedProjectileEntity mod && !mod.canBeDeflected(holder)) {
            return;
        }
        LivingEntity shooter = StandNullificationEvent.standUserOf(shot.getOwner());
        if (shooter != null && (D4CMisfortuneFilter.spares(holder, shooter) || D4CMisfortuneFilter.spares(shooter, holder))) {
            return;
        }
        if (D4CCorpseService.crossesLoveTrain(holder, shot) || passesWithSpin(shot)) {
            return;
        }
        if (shot.deflect(ProjectileDeflection.REVERSE, holder, shot.getOwner(), false)) {
            event.setCanceled(true);
            clock.putLong(READY_AT, now + COOLDOWN);
            if (holder instanceof Player) data.put(Player.PERSISTED_NBT_TAG, clock);
        }
    }

    private static boolean passesWithSpin(Projectile shot) {
        if (Interplay.strength(shot, Element.SPIN) >= 2) return true;
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(shot.getType());
        try {
            // The nail keeps its launch ACT even if the user changes ACT in flight.
            if (NAIL.equals(type)) {
                int act = (int) shot.getClass().getMethod("getAct").invoke(shot);
                return act == Class.forName("rotp.addons.tusk.TuskAddon").getField("ACT_4").getInt(null);
            }
            // Spin's Love Train mixin also admits qualified balls after a reload, when the transient charge is gone.
            return BALL.equals(type) && (boolean) Class.forName("rotp.addons.spin.compat.SpinLoveTrain")
                    .getMethod("passesInterception", Projectile.class).invoke(null, shot);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (!warnedSpin) {
                warnedSpin = true;
                LogUtils.getLogger().warn("Could not read the Spin carried by {}, letting the shot through", type, failure);
            }
            return true;
        }
    }
}
