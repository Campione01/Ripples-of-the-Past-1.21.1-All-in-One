package rotp.addons.wonderofu.gametest;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.wonderofu.WonderOfUAddon;
import rotp.addons.wonderofu.WonderOfUDamageTypes;
import rotp.addons.wonderofu.entity.WonderOfUStandEntity;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

/** This server loads only Wonder of U. Soft & Wet tests its real shots against the same two tags. */
@GameTestHolder("rotp_wou_car")
@PrefixGameTestTemplate(false)
public final class WonderOfUBeyondGameTests {
    private static final ResourceLocation TAG =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "interplay/beyond_calamity");

    private WonderOfUBeyondGameTests() {}

    @GameTest(template = "empty", batch = "wou_beyond_calamity", timeoutTicks = 40)
    public static void beyondCalamityIsLimitedToTheTaggedHit(GameTestHelper helper) {
        var level = helper.getLevel();
        Pig user = helper.spawnWithNoFreeWill(EntityType.PIG, 1, 2, 1);
        Pig attacker = helper.spawnWithNoFreeWill(EntityType.PIG, 3, 2, 1);
        StandPower power = PowerClass.STAND.attachGet(user);
        Projectile tagged = EntityType.ARROW.create(level);
        Projectile ordinary = EntityType.SNOWBALL.create(level);
        WonderOfUStandEntity stand = null;
        try {
            power.setStand(WonderOfUAddon.WONDER_OF_YOU.get());
            helper.assertTrue(power.getPowerType().summon(user, power), "Could not summon Wonder of U");
            stand = (WonderOfUStandEntity) power.getSummonedStandEntity();
            stand.setPassiveEnabled(true);
            for (Projectile shot : List.of(tagged, ordinary)) {
                shot.setOwner(attacker);
                shot.setPos(attacker.getEyePosition());
                helper.assertTrue(level.addFreshEntity(shot), "Could not add a projectile");
            }

            Registry<DamageType> types = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
            Runnable restoreDamage = bind(types, TagKey.create(Registries.DAMAGE_TYPE, TAG),
                    types.getHolderOrThrow(DamageTypes.ARROW));
            try {
                Runnable restoreEntities = bind(BuiltInRegistries.ENTITY_TYPE, TagKey.create(Registries.ENTITY_TYPE, TAG),
                        EntityType.ARROW.builtInRegistryHolder());
                try {
                    // A hit of 40% maximum health grants Resolve before damage. Stay below that
                    // threshold so the measured reduction belongs only to the calamity passive.
                    float damage = 3.0F;
                    reset(user, power);
                    float before = user.getHealth();
                    helper.assertTrue(user.hurt(DamageUtil.make(level, DamageTypes.ARROW, ordinary, attacker), damage)
                                    && Math.abs(before - user.getHealth() - damage) < 0.0001F,
                            "The passive reduced a damage type beyond calamity");
                    assertUnharmed(helper, attacker);

                    // An entity tag alone must get through both the car and the passive.
                    reset(user, power);
                    stand.setCarEnabled(true);
                    before = user.getHealth();
                    helper.assertTrue(user.hurt(DamageUtil.make(level, DamageTypes.THROWN, tagged, attacker), damage)
                                    && Math.abs(before - user.getHealth() - damage) < 0.0001F
                                    && stand.getCurrentCarUuid() == null && stand.isCarEnabled() && stand.isPassiveEnabled(),
                            "A tagged projectile was intercepted, reduced or switched calamity off");
                    assertUnharmed(helper, attacker);

                    reset(user, power);
                    stand.setCarEnabled(false);
                    before = user.getHealth();
                    helper.assertTrue(user.hurt(DamageUtil.make(level, DamageTypes.THROWN, ordinary, attacker), damage)
                                    && Math.abs(before - user.getHealth() - damage * 0.2F) < 0.0001F
                                    && attacker.getHealth() < attacker.getMaxHealth()
                                    && attacker.getLastDamageSource() != null
                                    && attacker.getLastDamageSource().is(WonderOfUDamageTypes.CALAMITY_REFLECTION)
                                    && attacker.hasEffect(MobEffects.POISON)
                                    && attacker.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                                    && attacker.hasEffect(MobEffects.BLINDNESS),
                            "The next ordinary projectile lost the passive's reduction, reflection or effects");

                    stand.setActiveEnabled(true);
                    helper.assertTrue(!EventHooks.onProjectileImpact(tagged, new EntityHitResult(user))
                                    && !tagged.isRemoved(), "Active calamity destroyed a tagged projectile");
                    helper.assertTrue(EventHooks.onProjectileImpact(ordinary, new EntityHitResult(user))
                                    && ordinary.isRemoved(), "Active calamity let an ordinary projectile through");
                }
                finally {
                    restoreEntities.run();
                }
            }
            finally {
                restoreDamage.run();
            }
        }
        finally {
            UUID car = stand != null ? stand.getCurrentCarUuid() : null;
            if (car != null && level.getEntity(car) != null) level.getEntity(car).discard();
            if (power.isSummoned()) power.getPowerType().forceUnsummon(user, power);
            tagged.discard();
            ordinary.discard();
            attacker.discard();
            user.discard();
        }
        helper.succeed();
        com.mojang.logging.LogUtils.getLogger().info("R775_WOU_BEYOND_PASS tagged_hit");
    }

    /** A being that no power of fate may touch and whose hits no answer may meet, beside an ordinary one. */
    @GameTest(template = "empty", batch = "wou_untouchable", timeoutTicks = 40)
    public static void calamityLeavesTheUntouchableAndItsHitsAlone(GameTestHelper helper) {
        var level = helper.getLevel();
        ResourceLocation rule = WonderOfUAddon.id("untouchable_gametest");
        Pig user = helper.spawnWithNoFreeWill(EntityType.PIG, 1, 2, 1);
        Pig free = helper.spawnWithNoFreeWill(EntityType.PIG, 3, 2, 1);
        Pig ordinary = helper.spawnWithNoFreeWill(EntityType.PIG, 1, 2, 3);
        StandPower power = PowerClass.STAND.attachGet(user);
        List<Projectile> shots = List.of(EntityType.SNOWBALL.create(level), EntityType.SNOWBALL.create(level));
        PowerEffectImmunity.Verdict[] verdict = {PowerEffectImmunity.Verdict.VOID};
        var shield = new PowerEffectImmunity.Provider() {
            @Override
            public PowerEffectImmunity.Mode mode() {
                return PowerEffectImmunity.Mode.VOID;
            }

            @Override
            public boolean protects(Entity entity) {
                return entity == free;
            }

            @Override
            public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
                return verdict[0];
            }

            @Override
            public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) {
                return verdict[0];
            }
        };
        try (var hits = HitAnswerExemptions.register(rule, (victim, source) -> source.getEntity() == free);
                var body = PowerEffectImmunity.register(rule, 100, shield)) {
            PowerEffectImmunity.protect(rule, free);
            power.setStand(WonderOfUAddon.WONDER_OF_YOU.get());
            helper.assertTrue(power.getPowerType().summon(user, power), "Could not summon Wonder of U");
            var stand = (WonderOfUStandEntity) power.getSummonedStandEntity();
            stand.setPassiveEnabled(true);
            stand.setCarEnabled(true);
            reset(user, power);
            helper.assertTrue(user.hurt(level.damageSources().mobAttack(free), 3.0F)
                            && Math.abs(user.getMaxHealth() - user.getHealth() - 3.0F) < 0.0001F
                            && stand.getCurrentCarUuid() == null,
                    "The car or the passive met a hit that no answer may meet");
            assertUnharmed(helper, free);

            stand.setCarEnabled(false);
            reset(user, power);
            helper.assertTrue(user.hurt(level.damageSources().mobAttack(ordinary), 3.0F)
                            && Math.abs(user.getMaxHealth() - user.getHealth() - 0.6F) < 0.0001F
                            && ordinary.getHealth() < ordinary.getMaxHealth(),
                    "An ordinary hit lost the passive's reduction or reflection");

            ordinary.setHealth(ordinary.getMaxHealth());
            ordinary.removeAllEffects();
            ordinary.invulnerableTime = 0;
            stand.setActiveEnabled(true);
            for (int i = 0; i < shots.size(); i++) {
                Projectile shot = shots.get(i);
                shot.setOwner(i == 0 ? free : ordinary);
                shot.setPos(user.getEyePosition());
                helper.assertTrue(level.addFreshEntity(shot), "Could not add a projectile");
                boolean stopped = EventHooks.onProjectileImpact(shot, new EntityHitResult(user));
                helper.assertTrue(stopped == (i == 1) && shot.isRemoved() == stopped,
                        "Active calamity must destroy the ordinary projectile alone");
            }
            free.setTarget(user);
            assertUnharmed(helper, free);
            ordinary.setTarget(user);
            helper.assertTrue(ordinary.getHealth() < ordinary.getMaxHealth() && ordinary.hasEffect(MobEffects.POISON),
                    "An ordinary pursuer met no calamity");
            assertUnharmed(helper, free);

            // R778: whoever only sends harm back (Requiem, the Love Trains) is struck, or their answer would never come.
            verdict[0] = PowerEffectImmunity.Verdict.RETURNED;
            free.setTarget(null);
            free.setTarget(user);
            helper.assertTrue(free.getHealth() < free.getMaxHealth(), "Calamity passed by whoever would have sent it back");
        }
        finally {
            PowerEffectImmunity.unprotect(rule, free);
            if (power.isSummoned()) power.getPowerType().forceUnsummon(user, power);
            shots.forEach(Entity::discard);
            ordinary.discard();
            free.discard();
            user.discard();
        }
        helper.succeed();
        com.mojang.logging.LogUtils.getLogger().info("R775_WOU_BEYOND_PASS untouchable");
    }

    private static void reset(Pig user, StandPower power) {
        power.resolveCounter.resetResolveValue(power);
        user.setHealth(user.getMaxHealth());
        user.invulnerableTime = 0;
    }

    private static void assertUnharmed(GameTestHelper helper, Pig attacker) {
        helper.assertTrue(attacker.getHealth() == attacker.getMaxHealth()
                        && !attacker.hasEffect(MobEffects.POISON)
                        && !attacker.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                        && !attacker.hasEffect(MobEffects.BLINDNESS),
                "Calamity reached the attacker for a tagged hit");
    }

    private static <T> Runnable bind(Registry<T> registry, TagKey<T> tag, Holder<T> member) {
        Map<TagKey<T>, List<Holder<T>>> original = new IdentityHashMap<>();
        registry.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        original.putIfAbsent(tag, List.of());
        Map<TagKey<T>, List<Holder<T>>> bound = new IdentityHashMap<>(original);
        bound.put(tag, List.of(member));
        registry.bindTags(bound);
        return () -> registry.bindTags(original);
    }
}
