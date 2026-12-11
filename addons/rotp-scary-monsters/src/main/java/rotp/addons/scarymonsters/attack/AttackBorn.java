package rotp.addons.scarymonsters.attack;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.core.api.creature.CreatureBonds;

public final class AttackBorn {
    public static final int CRUMBLE_TICKS = 10;
    /** LivingEntity.handleEntityEvent: 60 makes the poof of a body that is gone. */
    static final byte VANISH_EVENT = 60;
    private static final int TRACK_INTERVAL = 10;
    private final UUID shooter;
    private final long expiry;
    private final float damage;
    private final PotionContents potion;
    private Vec3 lastKnown;
    private int strikes;
    private boolean usedSpecial;
    private long crumble = -1L;

    private AttackBorn(UUID shooter, long expiry, float damage, PotionContents potion, Vec3 lastKnown, int strikes) {
        this.shooter = shooter;
        this.expiry = expiry;
        this.damage = damage;
        this.potion = potion;
        this.lastKnown = lastKnown;
        this.strikes = strikes;
    }

    public static boolean spawn(ServerPlayer owner, LivingEntity shooter, Vec3 impact, String id, String variant,
            float damage, PotionContents potion) {
        ServerLevel level = owner.serverLevel();
        long now = level.getGameTime();
        var live = AttackBornIndex.get(level);
        if (!(damage > 0 && Float.isFinite(damage))) return false;
        var kind = DinosaurKinds.get(false, DinosaurKinds.id(id));
        if (kind == null || kind.list() != KindList.ATTACK) return false;
        var dino = ScaryMonstersService.dinosaurType(kind.body()).create(level);
        if (dino == null) return false;
        dino.initialize(kind.sizes().iterator().next(), kind, 0, 0);
        dino.setOwnerUuid(owner.getUUID());
        ScaryMonstersService.recordDinosaurOwnerEpoch(owner, dino);
        dino.setVariant(variant);
        dino.moveTo(impact.x, impact.y, impact.z, 0, 0);
        int strikes = "dart_raptor".equals(id) ? 1 : ScaryMonstersConfig.ATTACK_BORN_STRIKES.get();
        var state = new AttackBorn(shooter.getUUID(), now + ScaryMonstersConfig.ATTACK_BORN_LIFE_TICKS.get(),
                damage, potion, shooter.position(), strikes);
        dino.setAttackBorn(state);
        if (CreatureBonds.relation(dino, shooter).isFriendly()
                || !makeRoom(level, live, owner.getUUID(), now, ScaryMonstersConfig.ATTACK_BORN_CAP.get())
                || !level.addFreshEntity(dino)) return false;
        live.add(owner.getUUID(), dino.getUUID(), state.expiry + CRUMBLE_TICKS);
        dino.setTarget(shooter);
        dino.spawnAnim();
        return true;
    }

    // a full cap does not turn a counter away: its oldest dinosaur crumbles for the newest (r773f6 L4; 1.16 had no
    // ranged counter, so no cap to keep it from one)
    private static boolean makeRoom(ServerLevel level, AttackBornIndex live, UUID owner, long now, int cap) {
        while (!live.hasRoom(owner, now, cap)) {
            UUID oldest = live.oldest(owner);
            if (oldest == null) return false;
            live.remove(owner, oldest);
            for (ServerLevel world : level.getServer().getAllLevels()) {
                if (world.getEntity(oldest) instanceof ScaryDinosaurEntity dinosaur && dinosaur.getAttackBorn() != null) {
                    dinosaur.getAttackBorn().retire(dinosaur, world);
                    break;
                }
            }
        }
        return true;
    }

    public void retire(ScaryDinosaurEntity dinosaur, ServerLevel level) {
        if (crumble < 0) beginCrumble(dinosaur, level);
    }

    public static void untrack(ServerLevel level, ScaryDinosaurEntity dinosaur) {
        AttackBornIndex.get(level).remove(dinosaur.getOwnerUuid(), dinosaur.getUUID());
    }

    public boolean canTarget(ScaryDinosaurEntity dinosaur, LivingEntity target) {
        return crumble < 0 && shooter.equals(target.getUUID()) && target.isAlive() && !target.isSpectator()
                && !CreatureBonds.relation(dinosaur, target).isFriendly();
    }

    public long crumbleTick() {
        return crumble;
    }

    public boolean tick(ScaryDinosaurEntity dinosaur, ServerLevel level) {
        long now = level.getGameTime();
        if (crumble >= 0) {
            if (now - crumble >= CRUMBLE_TICKS) {
                // vanilla's poof of a body that is gone (LivingEntity.makePoofParticles), over this body's box
                level.broadcastEntityEvent(dinosaur, VANISH_EVENT);
                dinosaur.discardConsumedSource();
                return false;
            }
            dinosaur.setDeltaMovement(Vec3.ZERO);
            if (now > crumble) dust(dinosaur, level, now - crumble);
            return true;
        }
        if (now >= expiry) {
            if (now - expiry >= CRUMBLE_TICKS) {
                dinosaur.discardConsumedSource();
                return false;
            }
            beginCrumble(dinosaur, level);
        } else if (!dinosaur.isNoAi() && (dinosaur.tickCount + dinosaur.getId()) % TRACK_INTERVAL == 0) {
            track(dinosaur, level);
        }
        return true;
    }

    private void track(ScaryDinosaurEntity dinosaur, ServerLevel level) {
        if (level.getEntity(shooter) instanceof LivingEntity target && canTarget(dinosaur, target)) {
            lastKnown = target.position();
            if (dinosaur.getTarget() != target) dinosaur.setTarget(target);
            if (!usedSpecial) useSpecial(dinosaur, target, level);
            if (dinosaur.distanceToSqr(target) > 32 * 32) approach(dinosaur, level);
        } else {
            dinosaur.setTarget(null);
            approach(dinosaur, level);
        }
    }

    private void approach(ScaryDinosaurEntity dinosaur, ServerLevel level) {
        Vec3 delta = lastKnown.subtract(dinosaur.position());
        if (delta.lengthSqr() < 1) return;
        Vec3 destination = delta.lengthSqr() > 144 ? dinosaur.position().add(delta.normalize().scale(12)) : lastKnown;
        if (level.isPositionEntityTicking(BlockPos.containing(destination))) {
            dinosaur.getNavigation().moveTo(destination.x, destination.y, destination.z, 1.15D);
        }
    }

    public boolean bite(ScaryDinosaurEntity dinosaur, Entity victim) {
        return dinosaur.level() instanceof ServerLevel level && victim instanceof LivingEntity target
                && strike(dinosaur, target, level);
    }

    private boolean strike(ScaryDinosaurEntity dinosaur, LivingEntity target, ServerLevel level) {
        if (!canTarget(dinosaur, target)) return false;
        String kind = dinosaur.getKind().id().getPath();
        String school = dinosaur.getVariant();
        boolean sonic = kind.equals("sonic_parasaur");
        float amount = (float) (damage * ScaryMonstersConfig.ATTACK_BORN_DAMAGE_SCALE.get());
        if (kind.equals("spell_raptor") && school.equals("holy") && target.isInvertedHealAndHarm()) amount *= 2.0F;
        float before = target.getHealth();
        if (!(amount > 0) || !target.hurt(sonic ? level.damageSources().sonicBoom(dinosaur) : level.damageSources().mobAttack(dinosaur), amount)) {
            return false;
        }
        for (var effect : potion.getAllEffects()) {
            if (effect.getEffect().value().isInstantenous()) {
                effect.getEffect().value().applyInstantenousEffect(dinosaur, dinosaur, target, effect.getAmplifier(), 1.0D);
            } else {
                target.addEffect(new MobEffectInstance(effect), dinosaur);
            }
        }
        switch (kind) {
            case "ember_raptor" -> target.igniteForSeconds(5);
            case "skull_raptor" -> target.addEffect(new MobEffectInstance(MobEffects.WITHER, 80, 1), dinosaur);
            case "homing_ptero" -> target.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 40), dinosaur);
            case "gust_ptero" -> target.knockback(2.0D, dinosaur.getX() - target.getX(), dinosaur.getZ() - target.getZ());
            case "spell_raptor" -> spellEffect(dinosaur, target, level, before - target.getHealth());
            default -> {}
        }
        if (--strikes <= 0) beginCrumble(dinosaur, level);
        return true;
    }

    private void useSpecial(ScaryDinosaurEntity dinosaur, LivingEntity target, ServerLevel level) {
        String kind = dinosaur.getKind().id().getPath();
        double distance = dinosaur.distanceToSqr(target);
        if (kind.equals("lunge_ichthyo")) {
            int length = dinosaur.isInWater() || level.isRainingAt(dinosaur.blockPosition()) ? 12 : 6;
            if (distance > 4 && distance <= length * length && dinosaur.hasLineOfSight(target)
                    && level.isPositionEntityTicking(target.blockPosition())) {
                usedSpecial = true;
                Vec3 path = target.position().subtract(dinosaur.position());
                dinosaur.move(MoverType.SELF, path.normalize().scale(Math.min(length, path.length() - 1)));
            }
        } else if ((kind.equals("spit_dilo") && distance <= 36 || kind.equals("sonic_parasaur") && distance <= 144)
                && dinosaur.hasLineOfSight(target)) {
            usedSpecial = true;
            double[] mouth = AttackBornEffects.mouth(dinosaur.getX(), dinosaur.getEyeY(), dinosaur.getZ(),
                    dinosaur.getYHeadRot(), dinosaur.getBbWidth());
            Vec3 eyes = target.getEyePosition();
            if (kind.equals("spit_dilo")) {
                Vec3 way = eyes.subtract(mouth[0], mouth[1], mouth[2]).normalize();
                for (double[] puff : AttackBornEffects.spitTrail(mouth[0], mouth[1], mouth[2], eyes.x, eyes.y, eyes.z)) {
                    level.sendParticles(ParticleTypes.SPIT, puff[0], puff[1], puff[2], 0, way.x, way.y, way.z,
                            AttackBornEffects.SPIT_DRIFT);
                }
                level.sendParticles(ParticleTypes.SPIT, target.getX(), target.getEyeY(), target.getZ(), 4, 0.12D, 0.1D, 0.12D, 0.0D);
                level.playSound(null, dinosaur.getX(), dinosaur.getY(), dinosaur.getZ(), SoundEvents.LLAMA_SPIT,
                        dinosaur.getSoundSource(), 1.0F, 1.0F + (dinosaur.getRandom().nextFloat() - dinosaur.getRandom().nextFloat()) * 0.2F);
                if (strike(dinosaur, target, level)) {
                    target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40), dinosaur);
                }
            } else {
                // vanilla's Warden: the line, then the boom at its volume
                for (double[] ring : AttackBornEffects.sonicLine(mouth[0], mouth[1], mouth[2], eyes.x, eyes.y, eyes.z)) {
                    level.sendParticles(ParticleTypes.SONIC_BOOM, ring[0], ring[1], ring[2], 1, 0.0D, 0.0D, 0.0D, 0.0D);
                }
                dinosaur.playSound(SoundEvents.WARDEN_SONIC_BOOM, 3.0F, 1.0F);
                strike(dinosaur, target, level);
            }
        }
    }

    private void spellEffect(ScaryDinosaurEntity dinosaur, LivingEntity target, ServerLevel level, float dealt) {
        switch (dinosaur.getVariant()) {
            case "fire" -> target.igniteForSeconds(4);
            case "ice" -> {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1), dinosaur);
                target.setTicksFrozen(Math.max(target.getTicksFrozen(), target.getTicksRequiredToFreeze()));
            }
            case "lightning" -> {
                var bolt = EntityType.LIGHTNING_BOLT.create(level);
                if (bolt == null) return;
                bolt.setVisualOnly(true);
                bolt.moveTo(target.position());
                level.addFreshEntity(bolt);
            }
            case "holy" -> target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100), dinosaur);
            case "ender" -> {
                double angle = dinosaur.getRandom().nextDouble() * 2 * Math.PI;
                double x = target.getX() + Math.cos(angle) * 4;
                double z = target.getZ() + Math.sin(angle) * 4;
                if (level.isLoaded(BlockPos.containing(x, target.getY(), z))) {
                    target.randomTeleport(x, target.getY(), z, true);
                }
            }
            case "blood" -> dinosaur.heal(Math.max(0, dealt));
            case "nature" -> target.addEffect(new MobEffectInstance(MobEffects.POISON, 80), dinosaur);
            case "eldritch" -> target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80), dinosaur);
            default -> {}
        }
    }

    private void beginCrumble(ScaryDinosaurEntity dinosaur, ServerLevel level) {
        crumble = level.getGameTime();
        dinosaur.setCrumbleTick(crumble);
        dinosaur.getNavigation().stop();
        dinosaur.setTarget(null);
        dinosaur.setNoAi(true);
        dinosaur.setNoGravity(true);
        dinosaur.setInvulnerable(true);
        dinosaur.setDeltaMovement(Vec3.ZERO);
        dust(dinosaur, level, 0L);
    }

    /** The crumble's block dust on its {@code tick}: a band of the body, from its top down to its feet, as an armour stand breaks. */
    private static void dust(ScaryDinosaurEntity dinosaur, ServerLevel level, long tick) {
        var block = BuiltInRegistries.BLOCK.get(dinosaur.getKind().profile().crumbleBlock());
        var state = block == Blocks.AIR ? Blocks.GRAVEL.defaultBlockState() : block.defaultBlockState();
        float width = dinosaur.getBbWidth();
        float height = dinosaur.getBbHeight();
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), dinosaur.getX(),
                AttackBornEffects.dustY(dinosaur.getY(), height, tick, CRUMBLE_TICKS), dinosaur.getZ(),
                AttackBornEffects.dustPerTick(width, height), width / 4.0D, AttackBornEffects.dustBand(height, CRUMBLE_TICKS),
                width / 4.0D, AttackBornEffects.DUST_SPEED);
    }

    public CompoundTag save(ScaryDinosaurEntity dinosaur) {
        CompoundTag data = new CompoundTag();
        data.putUUID("Shooter", shooter);
        data.putLong("Expiry", expiry);
        data.putFloat("Damage", damage);
        data.putDouble("LastX", lastKnown.x);
        data.putDouble("LastY", lastKnown.y);
        data.putDouble("LastZ", lastKnown.z);
        data.putInt("Strikes", strikes);
        data.putBoolean("Special", usedSpecial);
        if (crumble >= 0) data.putLong("Crumble", crumble);
        if (!potion.equals(PotionContents.EMPTY)) {
            PotionContents.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, dinosaur.registryAccess()), potion)
                    .result().ifPresent(tag -> data.put("Potion", tag));
        }
        return data;
    }

    @Nullable
    public static AttackBorn load(ScaryDinosaurEntity dinosaur, CompoundTag data) {
        if (!data.hasUUID("Shooter") || !data.contains("Expiry")) return null;
        PotionContents potion = data.contains("Potion")
                ? PotionContents.CODEC.parse(RegistryOps.create(NbtOps.INSTANCE, dinosaur.registryAccess()), data.get("Potion"))
                        .result().orElse(PotionContents.EMPTY)
                : PotionContents.EMPTY;
        var state = new AttackBorn(data.getUUID("Shooter"), data.getLong("Expiry"), data.getFloat("Damage"), potion,
                new Vec3(data.getDouble("LastX"), data.getDouble("LastY"), data.getDouble("LastZ")), data.getInt("Strikes"));
        state.usedSpecial = data.getBoolean("Special");
        if (data.contains("Crumble")) state.crumble = data.getLong("Crumble");
        return state;
    }
}
