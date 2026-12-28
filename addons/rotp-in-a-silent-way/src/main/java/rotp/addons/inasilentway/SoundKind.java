package rotp.addons.inasilentway;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.SimpleExplosionDamageCalculator;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.Relation;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.util.functions.DamageUtil;

/** Canon sounds and the extra phenomena harvested from the Minecraft world. */
public enum SoundKind {
    NONE("ン", 0xB6B5B2, 0),
    CUT("ザ", 0xB83B3A, 15),
    BURN("ボ", 0xC96A24, 20),
    BOOM("ド", 0xC9AE54, 50),
    WHOOSH("ヒュ", 0x6E9E96, 10),
    ELDER_GUARDIAN("ゴ", 0x547D73, 30),
    SHRIEKER("ギ", 0x3E7E85, 20),
    FREEZE("キ", 0x6E94B2, 15),
    MACE("ガ", 0x847F99, 50),
    LIGHTNING("バ", 0x9C90BA, 25),
    WIND_CHARGE("ヒュ", 0x8B96B8, 15),
    SPRING("ボ", 0x6E9B4B, 10),
    THRUST("ゴ", 0xB58760, 15),
    RESONATE("ン", 0xD1B04A, 20),
    SHATTER("バ", 0x8CAAB8, 25),
    PIERCE("ザ", 0xAD876B, 30),
    CRUSH("ガ", 0x75838F, 40);

    private final String glyph;
    private final int color;
    private final int stamina;

    SoundKind(String glyph, int color, int stamina) {
        this.glyph = glyph;
        this.color = color;
        this.stamina = stamina;
    }

    public String glyph() { return glyph; }
    public int color() { return color; }
    public int stamina() { return stamina; }

    public static SoundKind selected(LivingEntity user) {
        return SoundBank.get(user).selected();
    }

    /** The carrier supplies the point of impact. The Stand user still owns the hit. */
    public void strike(LivingEntity user, Entity direct, LivingEntity target, float multiplier) {
        strikeContact(user, direct, target, multiplier);
    }

    void strikeContact(LivingEntity user, Entity direct, Entity contact, float multiplier) {
        if (!(TargetContacts.owner(contact) instanceof LivingEntity target)) return;
        if (this == NONE || !(target.level() instanceof ServerLevel level) || user.level() != level
                || !SoundBank.get(user).has(this) || !Float.isFinite(multiplier) || multiplier <= 0 || !canHit(user, target)) {
            return;
        }
        Entity carrier = direct != null && direct.level() == level ? direct : user;
        try (var running = StandDamageContext.enter(InASilentWayAddon.power(user));
                var scope = PowerAbilityScope.open(user, PowerClass.STAND, InASilentWayAddon.id("sound"), carrier)) {
            switch (this) {
                case CUT -> {
                    if (hit(user, carrier, contact, ModDamageTypes.STAND_ATTACK, 6F * multiplier)) {
                        effect(user, target, new MobEffectInstance(ModStatusEffects.BLEEDING, 80));
                        play(level, target, SoundEvents.PLAYER_ATTACK_CRIT);
                    }
                }
                case BURN -> {
                    if (!target.fireImmune() && DamageUtil.dealDamageAndSetOnFire(target,
                            victim -> hit(user, carrier, contact, ModDamageTypes.STAND_PROJECTILE_FIRE, 5F * multiplier),
                            100, true)) {
                        play(level, target, SoundEvents.FIRE_AMBIENT);
                    }
                }
                case BOOM -> blast(level, user, carrier, target, contact, 8F * multiplier);
                case WHOOSH -> {
                    if (hit(user, carrier, contact, ModDamageTypes.STAND_ATTACK, 4F * multiplier)) {
                        play(level, target, SoundEvents.WIND_CHARGE_BURST.value());
                        level.sendParticles(ParticleTypes.GUST, target.getX(), target.getY(0.5), target.getZ(), 1, 0, 0, 0, 0);
                    }
                }
                case ELDER_GUARDIAN -> {
                    if (effect(user, target, new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 200, 2, true, true))) {
                        play(level, target, SoundEvents.ELDER_GUARDIAN_CURSE);
                        if (target instanceof ServerPlayer player && player.connection != null) {
                            // The spatial sound above already covers the victim.
                            player.connection.send(new ClientboundGameEventPacket(
                                    ClientboundGameEventPacket.GUARDIAN_ELDER_EFFECT, 0F));
                        }
                    }
                }
                case SHRIEKER -> {
                    if (effect(user, target, new MobEffectInstance(MobEffects.DARKNESS, 260, 2, true, true))) {
                        play(level, target, SoundEvents.SCULK_SHRIEKER_SHRIEK);
                    }
                }
                case FREEZE -> {
                    if (!PowerEffectImmunity.isImmune(target, user, PowerEffectImmunity.Kind.STATE)) {
                        target.setIsInPowderSnow(true);
                        target.setTicksFrozen(200);
                        level.playSound(null, target, SoundEvents.POWDER_SNOW_BREAK, target.getSoundSource(), 3F, 1F);
                    }
                }
                case MACE -> {
                    boolean heavy = carrier.fallDistance > 5F;
                    if (carrier.fallDistance > 0 && hit(user, carrier, contact, ModDamageTypes.STAND_ATTACK,
                            fallDamage(carrier) * multiplier)) {
                        play(level, target, heavy ? SoundEvents.MACE_SMASH_GROUND_HEAVY : SoundEvents.MACE_SMASH_GROUND);
                    }
                }
                case LIGHTNING -> lightning(level, user, carrier, target, contact, multiplier);
                case WIND_CHARGE -> windCharge(level, user, target);
                case SPRING -> {
                    if (!PowerEffectImmunity.isImmune(target, user, PowerEffectImmunity.Kind.DISPLACEMENT)) {
                        Vec3 old = target.getDeltaMovement();
                        target.setDeltaMovement(old.x, 0.85D, old.z);
                        target.hurtMarked = true;
                        target.fallDistance = 0;
                        play(level, target, SoundEvents.SLIME_BLOCK_FALL);
                    }
                }
                case THRUST -> thrust(level, user, carrier, target, contact, multiplier);
                case RESONATE, SHATTER -> area(level, user, carrier, contact.position(), multiplier);
                case PIERCE -> {
                    if (hit(user, carrier, contact, ModDamageTypes.STAND_ATTACK, multiplier * 8F)) {
                        effect(user, target, new MobEffectInstance(ModStatusEffects.BLEEDING, 60));
                        play(level, target, SoundEvents.POINTED_DRIPSTONE_LAND);
                    }
                }
                case CRUSH -> {
                    if (hit(user, carrier, contact, ModDamageTypes.STAND_ATTACK, 10F * multiplier)) {
                        effect(user, target, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 2));
                        play(level, target, SoundEvents.ANVIL_LAND);
                    }
                }
                case NONE -> {}
            }
        }
    }

    /** Re-evaluate the bond on impact, including a Stand's user and splash victims. */
    public static boolean friendly(LivingEntity user, LivingEntity target) {
        LivingEntity victim = StandUtil.getStandUser(target);
        if (!(user instanceof Mob mob)) {
            return user.isAlliedTo(victim) || CreatureBonds.isBondedTo(victim, user.getUUID());
        }
        Relation relation = CreatureBonds.relation(mob, victim);
        return relation == Relation.SELF || relation.isFriendly() || mob.isAlliedTo(victim)
                || CreatureBonds.isProtectedCreature(mob, victim);
    }

    static boolean canHit(LivingEntity user, LivingEntity target) {
        LivingEntity victim = StandUtil.getStandUser(target);
        return target.isAlive() && !target.isSpectator() && !target.isInvulnerable() && !friendly(user, victim)
                && (!(victim instanceof Player player) || !player.isCreative()
                    && (!(user instanceof Player caster) || caster.canHarmPlayer(player)))
                && DamageUtil.isNotFriendlyFire(user, victim);
    }

    private static boolean effect(LivingEntity user, LivingEntity target, MobEffectInstance effect) {
        return target.isAlive() && !PowerEffectImmunity.isImmune(target, user, PowerEffectImmunity.Kind.STATE)
                && target.addEffect(effect, user);
    }

    private boolean hit(LivingEntity user, Entity carrier, Entity target, ResourceKey<DamageType> type, float damage) {
        return hit(user, carrier, target, type, damage, carrier.position());
    }

    private boolean hit(LivingEntity user, Entity carrier, Entity target, ResourceKey<DamageType> type,
            float damage, Vec3 origin) {
        // A mark directly under the victim has no horizontal facing. Use its owner's instead of random knockback.
        if (target.position().subtract(origin).horizontalDistanceSqr() < 1.0E-5) {
            origin = user.position();
            if (target.position().subtract(origin).horizontalDistanceSqr() < 1.0E-5) {
                origin = target.position().subtract(Vec3.directionFromRotation(0, user.getYRot()));
            }
        }
        DamageSource source = DamageUtil.make(target.level(), type, carrier, user, origin);
        if (source instanceof DamageSourceModified modified) {
            modified.jojo_ripples$setStandPower(InASilentWayAddon.power(user));
            if (this == WHOOSH) {
                // Change the single native 0.4 impulse so resistance and knockback events still apply once.
                modified.jojo_ripples$modifyKnockback(1.8F - 0.4F, 1F);
            }
        }
        if (this == PIERCE && TargetContacts.owner(target) instanceof LivingEntity living) {
            damage = DamageUtil.addArmorPiercing(damage, 1F, living, source);
        }
        return target.hurt(source, damage);
    }

    private void thrust(ServerLevel level, LivingEntity user, Entity carrier, LivingEntity target, Entity contact, float multiplier) {
        if (PowerEffectImmunity.isImmune(target, user, PowerEffectImmunity.Kind.DISPLACEMENT)) return;
        Vec3 travel = carrier instanceof SoundMark mark ? mark.strokeDirection(user, target) : carrier.getDeltaMovement();
        Vec3 stroke = (travel.lengthSqr() > 0 ? travel.normalize() : user.getLookAngle()).scale(1.3D);
        // Sweep the victim's full box along the stroke. Other entities are not walls.
        Vec3 free = Entity.collideBoundingBox(target, stroke, target.getBoundingBox(), level, List.of());
        if (free.distanceToSqr(stroke) > 1.0E-10) {
            hit(user, carrier, contact, ModDamageTypes.STAND_ATTACK, 3F * multiplier);
        }
        target.setDeltaMovement(stroke);
        target.hurtMarked = true;
        play(level, target, SoundEvents.PISTON_EXTEND);
    }

    private static boolean hostile(LivingEntity user, LivingEntity other) {
        if (other instanceof Enemy || user.getLastHurtByMob() == other || user.getLastHurtMob() == other) return true;
        if (user instanceof Mob mob && (mob.getTarget() == other
                || CreatureBonds.relation(mob, other) == Relation.HOSTILE)) return true;
        return other instanceof Mob aggressor && aggressor.getTarget() == user;
    }

    /** Remote area effects originate at the imprint even when nobody is touching it. */
    void pulse(LivingEntity user, SoundMark mark, Vec3 center, float multiplier) {
        try (var running = StandDamageContext.enter(InASilentWayAddon.power(user));
                var scope = PowerAbilityScope.open(user, PowerClass.STAND, InASilentWayAddon.id("sound"), mark)) {
            area((ServerLevel) user.level(), user, mark, center, multiplier);
        }
    }

    private void area(ServerLevel level, LivingEntity user, Entity carrier, Vec3 center, float multiplier) {
        boolean reveal = this == RESONATE;
        float size = StandUserSize.stand(user).moveSizeScale();
        double radius = (reveal ? 6.0D : 2.0D) * size;
        Set<LivingEntity> seen = new HashSet<>();
        for (var strike : TargetContacts.partContacts(level, new AABB(center, center).inflate(radius), center,
                (part, owner) -> owner instanceof LivingEntity && !owner.isSpectator()
                        && part.distanceToSqr(center) <= radius * radius)) {
            LivingEntity body = (LivingEntity) strike.owner();
            LivingEntity victim = StandUtil.getStandUser(body);
            if (!canHit(user, victim) || !hostile(user, victim) || !seen.add(victim)) continue;
            if (reveal) {
                effect(user, victim, new MobEffectInstance(MobEffects.GLOWING, 80));
            } else if (hit(user, carrier, victim == body ? strike.contact() : victim,
                    ModDamageTypes.STAND_ATTACK, multiplier * 5F, center)) {
                effect(user, victim, new MobEffectInstance(ModStatusEffects.BLEEDING, 40));
            }
        }
        if (!reveal) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()),
                    center.x, center.y + 0.6 * size, center.z, 28, 0.6 * size, 0.35 * size, 0.6 * size, 0.16);
        }
        // Entity audio is separate from the positional world events used to learn a sound.
        level.playSound(null, carrier, reveal ? SoundEvents.BELL_RESONATE : SoundEvents.GLASS_BREAK,
                carrier.getSoundSource(), 1F, 1F);
    }

    private void blast(ServerLevel level, LivingEntity user, Entity carrier, LivingEntity target, Entity contact, float damage) {
        // The damage does not fall off. No terrain damage and no harvestable second explosion.
        Vec3 center = contact.position();
        double radius = 3 * StandUserSize.stand(user).moveSizeScale();
        Set<LivingEntity> hitUsers = new HashSet<>();
        hitUsers.add(StandUtil.getStandUser(target));
        hit(user, carrier, contact, ModDamageTypes.STAND_EXPLOSION, damage);
        for (var strike : TargetContacts.partContacts(level, contact.getBoundingBox().inflate(radius), center,
                (part, owner) -> owner instanceof LivingEntity && part.distanceToSqr(center) <= radius * radius)) {
            LivingEntity other = (LivingEntity) strike.owner();
            if (canHit(user, other) && hitUsers.add(StandUtil.getStandUser(other))) {
                hit(user, carrier, strike.contact(), ModDamageTypes.STAND_EXPLOSION, damage, center);
            }
        }
        play(level, target, SoundEvents.GENERIC_EXPLODE.value());
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y, center.z, 1, 0, 0, 0, 0);
    }

    private static float fallDamage(Entity carrier) {
        float fall = carrier.fallDistance;
        float base = fall <= 3F ? 4F * fall : fall <= 8F ? 12F + 2F * (fall - 3F) : 22F + fall - 8F;
        return base + (float) carrier.getBoundingBox().getSize() * fall;
    }

    private record Thunder(LivingEntity target, Entity contact, DamageSource source) {}

    private static Thunder thunder;

    private static void lightning(ServerLevel level, LivingEntity user, Entity carrier, LivingEntity target, Entity contact, float multiplier) {
        // A local thunderHit preserves vanilla transformations without spawning a new ambient bolt.
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null && !PowerEffectImmunity.isImmune(target, user, PowerEffectImmunity.Kind.STATE)) {
            bolt.setPos(contact.position());
            bolt.setDamage(bolt.getDamage() * multiplier);
            if (user instanceof ServerPlayer player) {
                bolt.setCause(player);
            }
            DamageSource source = DamageUtil.make(level, DamageTypes.LIGHTNING_BOLT, carrier, user, contact.position());
            if (source instanceof DamageSourceModified modified) {
                modified.jojo_ripples$setStandPower(InASilentWayAddon.power(user));
            }
            Thunder previous = thunder;
            thunder = new Thunder(target, contact, source);
            try {
                target.thunderHit(level, bolt);
            } finally {
                thunder = previous;
            }
            play(level, target, SoundEvents.LIGHTNING_BOLT_THUNDER);
        }
    }

    /** Vanilla thunder hurts with an unowned source. The stored hit still belongs to the Stand user. */
    static boolean attributeThunder(LivingEntity victim, DamageSource source, float amount) {
        Thunder pending = thunder;
        if (pending == null || pending.target() != victim || !source.is(DamageTypes.LIGHTNING_BOLT)
                || source.getEntity() != null) return false;
        thunder = null;
        try {
            // Unlike the Stand damage types, lightning does not bypass the preceding sword hit.
            if (InASilentWayAddon.HAS_ANUBIS && AnubisBond.fromBlade(pending.source())) {
                DamageUtil.hurtThroughInvulTicks(pending.contact(), pending.source(), amount);
            } else {
                pending.contact().hurt(pending.source(), amount);
            }
        } finally {
            thunder = pending;
        }
        return true;
    }

    private static void windCharge(ServerLevel level, LivingEntity user, LivingEntity target) {
        var calculator = new SimpleExplosionDamageCalculator(true, false, Optional.of(1.22F),
                BuiltInRegistries.BLOCK.getTag(BlockTags.BLOCKS_WIND_CHARGE_EXPLOSIONS).map(Function.identity())) {
            // The gust spares whoever a direct hit would spare.
            @Override
            public float getKnockbackMultiplier(Entity entity) {
                if (entity instanceof LivingEntity living && (StandUtil.getStandUser(living) == user
                        || !canHit(user, living)
                        || PowerEffectImmunity.isImmune(living, user, PowerEffectImmunity.Kind.DISPLACEMENT))) return 0F;
                return super.getKnockbackMultiplier(entity);
            }
        };
        level.explode(user, null, calculator, target.getX(), target.getY(), target.getZ(),
                2F * StandUserSize.stand(user).moveSizeScale(), false,
                Level.ExplosionInteraction.TRIGGER, ParticleTypes.GUST_EMITTER_SMALL, ParticleTypes.GUST_EMITTER_LARGE,
                SoundEvents.WIND_CHARGE_BURST);
    }

    private static void play(ServerLevel level, LivingEntity target, SoundEvent sound) {
        level.playSound(null, target.getX(), target.getY(), target.getZ(), sound, target.getSoundSource(), 1F, 1F);
    }
}
