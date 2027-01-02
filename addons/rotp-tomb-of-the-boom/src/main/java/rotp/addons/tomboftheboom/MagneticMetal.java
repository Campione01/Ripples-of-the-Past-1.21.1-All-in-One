package rotp.addons.tomboftheboom;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.entity.SteeredMotion;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.nullification.StandStatusOrigins;
import rotp.core.util.functions.MathUtil;

final class MagneticMetal {
    static EntityType<?> flyingBlade;
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TombOfTheBoomAddon.MOD_ID);
    private static final Supplier<AttachmentType<Impact>> IMPACT = TYPES.register("pulled_metal",
            () -> AttachmentType.builder(Impact::new).build());

    private static final class Impact {
        long nextHit;
        long tick;
        UUID user;
        UUID target;
        int tier;
        float damage;
    }

    private MagneticMetal() {}

    static void register(IEventBus bus) {
        TYPES.register(bus);
        NeoForge.EVENT_BUS.addListener(MagneticMetal::incoming);
        NeoForge.EVENT_BUS.addListener(MagneticMetal::landed);
    }

    private static void move(Entity metal, Vec3 velocity, double cap) {
        metal.setDeltaMovement(velocity.lengthSqr() > cap * cap ? velocity.normalize().scale(cap) : velocity);
        metal.hurtMarked = true;
    }

    static void pull(LivingEntity user, LivingEntity entity, Vec3 force) {
        double extra = Math.min(TombConfig.ARMOR_CAP.get(), Iron.armorPieces(entity) * TombConfig.ARMOR_BONUS.get());
        Vec3 impulse = force.scale(1 + extra);
        if (entity instanceof ServerPlayer player) {
            SteeredMotion.push(user, player, impulse, TombConfig.ENTITY_SPEED.get());
        }
        else {
            move(entity, entity.getDeltaMovement().add(impulse), TombConfig.ENTITY_SPEED.get());
        }
    }

    static void pullPair(LivingEntity user, LivingEntity a, LivingEntity b, int tierA, int tierB, double scale) {
        double multiplier = Math.max(TombConfig.tier(tierA).pull().get(), TombConfig.tier(tierB).pull().get());
        if (tierA > 0 && tierB > 0) multiplier += TombConfig.PAIR_BONUS.get();
        double distance = Math.max(1, MathUtil.getAABBDistance(a.getBoundingBox(), b.getBoundingBox()));
        double ratio = Math.sqrt(b.getBoundingBox().getSize() / a.getBoundingBox().getSize());
        double strength = Math.min(multiplier, TombConfig.FORCE_CAP.get()) * scale * TombConfig.PAIR_POWER.get();
        Vec3 force = b.position().subtract(a.position()).normalize().scale(strength / distance);
        pull(user, a, force.scale(ratio));
        pull(user, b, force.scale(-1 / ratio));
    }

    static void attract(ServerLevel level, LivingEntity user, LivingEntity target, int tier, double factor) {
        TombConfig.Tier profile = TombConfig.tier(tier);
        boolean guided = Magnetism.curvesShots(user) && Magnetism.learned(user, "projectile_magnets");
        double radius = TombCombat.size(user, profile.radius().get());
        double reach = guided ? Math.max(radius, TombCombat.range(user, profile.range().get())) : radius;
        Vec3 center = target.getBoundingBox().getCenter();
        for (Entity metal : level.getEntities(target, target.getBoundingBox().inflate(reach),
                e -> e != user && e.isAlive() && (e instanceof Projectile || e instanceof ItemEntity || e instanceof LivingEntity))) {
            Vec3 gap = center.subtract(metal.getBoundingBox().getCenter());
            boolean blade = metal.getType() == flyingBlade;
            if (gap.lengthSqr() > radius * radius) {
                // Outside the local field, only the caster's own guided metal shots can turn.
                if (guided && gap.lengthSqr() <= reach * reach && metal instanceof Projectile shot
                        && shot.getOwner() instanceof LivingEntity shooter && StandUtil.getStandUser(shooter) == user
                        && !(shot instanceof SandProjectile) && (blade || Iron.metal(shot))) {
                    move(shot, shot.getDeltaMovement().add(gap.normalize().scale(TombConfig.GUIDANCE.get() * factor)),
                            TombConfig.METAL_SPEED.get());
                }
                continue;
            }
            if (metal instanceof Projectile shot && !(shot instanceof SandProjectile) && (blade || Iron.metal(shot))) {
                if (shot instanceof AbstractArrow arrow) arrow.inGround = false;
                Vec3 velocity = shot.getDeltaMovement();
                Vec3 incoming = gap.normalize().scale(velocity.length() + TombConfig.SHOT_ACCEL.get());
                move(shot, velocity.lerp(incoming, TombConfig.SHOT_TURN.get() * factor), TombConfig.METAL_SPEED.get());
                if (blade) continue; // The blade keeps its own impact damage.
                Impact impact = shot.getData(IMPACT);
                impact.tick = level.getGameTime();
                impact.target = target.getUUID();
                impact.user = user.getUUID();
                impact.tier = tier;
                impact.damage = damage(profile, shot.getDeltaMovement().length(), 1);
            } else if (metal instanceof ItemEntity item && Iron.metal(item.getItem())) {
                if (!item.getBoundingBox().intersects(target.getBoundingBox())) {
                    move(item, item.getDeltaMovement().add(gap.normalize().scale(TombConfig.ITEM_ACCEL.get() * factor)),
                            TombConfig.METAL_SPEED.get());
                    continue;
                }
                double speed = item.getDeltaMovement().length();
                Impact impact = item.getData(IMPACT);
                if (speed > TombConfig.MIN_IMPACT.get() && level.getGameTime() >= impact.nextHit) {
                    double weight = item.getItem().getItem() instanceof BlockItem ? TombConfig.BLOCK_WEIGHT.get()
                            : Math.sqrt(item.getItem().getCount());
                    float amount = damage(profile, speed, weight);
                    impact.nextHit = level.getGameTime() + TombConfig.IMPACT_INTERVAL.get();
                    move(item, Vec3.ZERO, 0);
                    if (TombCombat.hit(user, target, amount)) bleed(user, target, tier, amount);
                }
            } else if (metal instanceof LivingEntity mob && !(mob instanceof StandEntity) && !mob.isSpectator()
                    && !Magnetism.isMarked(user, mob) && Iron.armored(mob) && !TombCombat.protectedFromMob(user, mob)
                    && !PowerEffectImmunity.isProof(mob, user, PowerEffectImmunity.Kind.CONTROL)) {
                pull(user, mob, gap.normalize().scale(TombConfig.ARMOR_PULL.get() * factor / Math.max(1, gap.length())));
            }
        }
    }

    private static float damage(TombConfig.Tier profile, double speed, double weight) {
        double fraction = Math.min(1, speed * weight / TombConfig.METAL_SPEED.get());
        return (float) (profile.lowHit().get() + (profile.highHit().get() - profile.lowHit().get()) * fraction);
    }

    // Use the original projectile's damage pipeline and attribution. Do not inflict a second hit.
    private static Impact collision(Entity direct, LivingEntity victim) {
        if (!(direct instanceof Projectile shot) || !shot.hasData(IMPACT)) return null;
        Impact impact = shot.getData(IMPACT);
        return victim.getUUID().equals(impact.target) && victim.level().getGameTime() - impact.tick <= 1 ? impact : null;
    }

    private static void incoming(LivingIncomingDamageEvent event) {
        Impact impact = collision(event.getSource().getDirectEntity(), event.getEntity());
        if (impact != null && event.getEntity().level().getGameTime() >= impact.nextHit) event.setAmount(impact.damage);
    }

    private static void landed(LivingDamageEvent.Post event) {
        LivingEntity target = event.getEntity();
        Impact impact = collision(event.getSource().getDirectEntity(), target);
        if (impact == null || !(target.level() instanceof ServerLevel level) || event.getNewDamage() <= 0
                || level.getGameTime() < impact.nextHit) return;
        impact.nextHit = level.getGameTime() + TombConfig.IMPACT_INTERVAL.get();
        if (level.getEntity(impact.user) instanceof LivingEntity user) bleed(user, target, impact.tier, event.getNewDamage());
    }

    private static void bleed(LivingEntity user, LivingEntity target, int tier, float damage) {
        if (tier == 3 && damage >= TombConfig.HEAVY.get() && target.isAlive() && JojoDefinitions.canBleed(target)) {
            StandStatusOrigins.apply(target, new MobEffectInstance(ModStatusEffects.BLEEDING, TombConfig.BLEED_TICKS.get(), 0), user);
        }
    }
}
