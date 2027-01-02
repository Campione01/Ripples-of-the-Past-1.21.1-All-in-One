package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.compat.RequiemCompat;
import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.data.CheapTrickData.Loose;
import com.cheaptrick.addon.entity.BackSeat;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.entity.CheapTrickEntity.Lean;
import com.cheaptrick.addon.util.CheapTrickDamage;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Keeps the one body in the world where the record has Cheap Trick, and no second one. */
@EventBusSubscriber(modid = CheapTrickAddon.MOD_ID)
public final class CheapTrickBodies {
    private CheapTrickBodies() {}

    /** Server: whether the record has this very body, and in this level. */
    public static boolean isKnown(CheapTrickEntity body) {
        return body.level() instanceof ServerLevel level && CheapTrickData.get(level.getServer()).exists()
                && body == find(level.getServer());
    }

    /** The body in the world, also in the tick in which Cheap Trick has gone; null while its host or its place is not loaded. */
    @Nullable
    public static CheapTrickEntity find(MinecraftServer server) {
        CheapTrickData data = CheapTrickData.get(server);
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(data.body()) instanceof CheapTrickEntity body) {
                return body;
            }
        }
        return null;
    }

    /**
     * Whether an aim passes the body on somebody's back, both sides: the host's own and that of their Stand, unless they
     * steer it from afar, and everybody's whom the host is hidden from.
     */
    public static boolean isPassedBy(@Nullable Entity viewer, Entity target, PerceptionBlockers.Sight sight) {
        LivingEntity host = target instanceof CheapTrickEntity body ? body.host() : null;
        return host != null && (isOwn(viewer, host) || PerceptionBlockers.isBlocked(viewer, host, sight));
    }

    private static boolean isOwn(@Nullable Entity viewer, LivingEntity host) {
        return viewer instanceof LivingEntity living && StandUtil.getStandUser(living) == host && !steersAStand(host);
    }

    static boolean steersAStand(LivingEntity user) {
        StandPower power = StandPower.get(user);
        StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
        return stand != null && stand.isManuallyControlled();
    }

    // What the host throws starts within the margin in which the game lets a projectile hit.
    @SubscribeEvent
    public static void onProjectile(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit && hit.getEntity() instanceof CheapTrickEntity body
                && body.host() != null && isOwn(event.getProjectile().getOwner(), body.host())) {
            event.setCanceled(true);
        }
    }

    /** Whether the host themselves or their own Stand struck, unless they steer it from afar. */
    public static boolean isHostsOwn(DamageSource blow, LivingEntity host) {
        return isOwn(blow.getEntity(), host) || isOwn(blow.getDirectEntity(), host);
    }

    /** Server: a blow landed on the body on somebody's back; {@code share} is of its whole health. */
    public static void wounded(CheapTrickEntity body, DamageSource blow, float share) {
        body.wounds.add(new Wound(blow, share));
    }

    /** Server: a blow landed on the loose body. */
    public static void looseHurt(CheapTrickEntity body) {
        CheapTrickData data = CheapTrickData.get(((ServerLevel) body.level()).getServer());
        if (data.loose() != null && isKnown(body) && !body.isDeadOrDying()) {
            data.setLoose(data.loose().withHealth(body.getHealth()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingDamageEvent.Post event) {
        if (CheapTrickManager.isCarrier(event.getEntity()) && event.getEntity().level() instanceof ServerLevel level) {
            CheapTrickEntity body = find(level.getServer());
            if (body != null) {
                body.hostHurtBy.add(event.getSource());
            }
        }
    }

    /**
     * What landed on the body in this tick, on its host. A blast or a sweep that met both of them was one blow, which the
     * host has felt already.
     */
    static void shareWounds(MinecraftServer server) {
        CheapTrickEntity body = find(server);
        if (body == null) {
            return;
        }
        List<Wound> wounds = List.copyOf(body.wounds);
        List<DamageSource> felt = List.copyOf(body.hostHurtBy);
        LivingEntity host = body.host();
        for (Wound wound : wounds) {
            if (host != null && host.isAlive() && felt.stream().noneMatch(wound::isPartOf)) {
                CheapTrickDamage.share(host, wound.blow(), Math.min(1, wound.share()));
            }
        }
        body.wounds.clear();
        body.hostHurtBy.clear();
    }

    /** A blow on the body on somebody's back; {@code share} is of its whole health. */
    public record Wound(DamageSource blow, float share) {
        private boolean isPartOf(DamageSource other) {
            return blow == other || blow.getEntity() == other.getEntity() && blow.getDirectEntity() == other.getDirectEntity();
        }
    }

    /** The gold of a thing Requiem returned to zero. On a back it is the host who is drawn, with Cheap Trick on them. */
    static void showZero(MinecraftServer server) {
        LivingEntity host = CheapTrickManager.getOnlineCarrier(server);
        LivingEntity shown = host != null ? host : find(server);
        if (shown != null) {
            RequiemCompat.showZero(shown);
        }
    }

    /** At the end of a tick, when everybody has moved: the body goes, comes or is made where the record says. */
    static void settle(MinecraftServer server) {
        CheapTrickData data = CheapTrickData.get(server);
        boolean enabled = CheapTrickConfig.enabled();
        LivingEntity host = enabled ? CheapTrickManager.getOnlineCarrier(server) : null;
        if (host != null && (!host.isAlive() || host.isSpectator())) {
            host = null;
        }
        Loose loose = enabled ? data.loose() : null;
        ServerLevel level = host != null ? (ServerLevel) host.level() : null;
        if (loose != null && (level = server.getLevel(loose.place().level())) != null
                && !level.isPositionEntityTicking(BlockPos.containing(loose.place().at()))) {
            if (!CheapTrickHunt.isErased(level)) {
                CheapTrickHunt.passUnloaded(level, data);
            }
            level = null;
        }
        CheapTrickEntity body = find(server);
        if (body != null && body.level() != level) {
            body.discard();
            body = null;
        }
        if (level == null) {
            return;
        }
        boolean made = body == null;
        if (made) {
            body = new CheapTrickEntity(CheapTrickAddon.BODY.get(), level);
            body.setUUID(data.body());
            PowerEffectImmunity.protect(CheapTrickAddon.CLINGING, body);
        }
        if (host != null) {
            body.rideOn(host);
        }
        else {
            if (CheapTrickGrip.isHeld(body)) {
                // It goes where the hand goes, and its prey has peace until some time after it is let go.
                loose = loose.at(body.position()).hanging(CheapTrickManager.now(server) + CheapTrickHunt.TORN_OFF_TICKS);
                data.setLoose(loose);
            }
            body.hangAt(loose.place().at(), loose.health());
            body.hold(CheapTrickManager.now(server) < data.heldUntil() || CheapTrickHunt.isErased(level) ? Lean.AS_IT_IS
                    : loose.hangs() ? Lean.UPRIGHT : Lean.FORWARD);
        }
        if (made) {
            Vec3 at = host != null ? BackSeat.on(host) : loose.place().at();
            body.moveTo(at.x, at.y, at.z, body.getYRot(), 0);
            if (!level.addFreshEntity(body)) {
                CheapTrickAddon.debug("the level refused Cheap Trick's body at {}", at);
            }
        }
    }
}
