package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.api.power.PowerEffectImmunity;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphStatusAbilityGameTests {
    private MorphStatusAbilityGameTests() {}

    @GameTest(template = "empty", batch = "m4StatusDolphin")
    public static void morphDolphinBenefitsOnlyNearbySwimmers(GameTestHelper helper) {
        Vec3 origin = sceneOrigin(helper);
        ServerPlayer caster = morph(helper, EntityType.DOLPHIN, origin);
        ServerPlayer swimmer = receiver(helper, origin.add(4, 0, 0));
        ServerPlayer standing = receiver(helper, origin.add(0, 0, 2));
        ServerPlayer outside = receiver(helper, origin.add(6, 0, 0));
        caster.setSwimming(true);
        swimmer.setSwimming(true);
        outside.setSwimming(true);
        helper.assertTrue(MorphAbilityService.cast(caster, 0), "Dolphin cast did not apply grace");
        helper.assertTrue(effect(caster, MobEffects.DOLPHINS_GRACE, 100, 0)
                        && effect(swimmer, MobEffects.DOLPHINS_GRACE, 100, 0),
                "M4_DOLPHIN_GRACE: swimming caster and nearby swimmer need 100 ticks of Dolphin's Grace I");
        helper.assertTrue(!standing.hasEffect(MobEffects.DOLPHINS_GRACE) && !outside.hasEffect(MobEffects.DOLPHINS_GRACE),
                "M4_DOLPHIN_FILTER: a standing or out-of-range player received Dolphin's Grace");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4StatusElderGuardian")
    public static void morphElderGuardianKeepsNativeFatigueRefreshAndFriends(GameTestHelper helper) {
        Vec3 origin = sceneOrigin(helper);
        ServerPlayer caster = morph(helper, EntityType.ELDER_GUARDIAN, origin);
        ServerPlayer recipient = receiver(helper, origin.add(3, 0, 0));
        ServerPlayer active = receiver(helper, origin.add(4, 0, 0));
        ServerPlayer nearlyDone = receiver(helper, origin.add(5, 0, 0));
        ServerPlayer ally = receiver(helper, origin.add(6, 0, 0));
        ServerPlayer guardian = morph(helper, EntityType.GUARDIAN, origin.add(7, 0, 0));
        ServerPlayer outside = receiver(helper, origin.add(51, 0, 0));
        helper.getLevel().addNewPlayer(guardian);
        var scoreboard = helper.getLevel().getScoreboard();
        var team = scoreboard.addPlayerTeam("m4ElderAllies");
        scoreboard.addPlayerToTeam(caster.getScoreboardName(), team);
        scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
        afterTest(helper, () -> scoreboard.removePlayerTeam(team));
        active.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 1200, 2));
        nearlyDone.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 1199, 2));
        var server = helper.getLevel().getServer();
        boolean previousPvp = server.isPvpAllowed();
        try {
            server.setPvpAllowed(false);
            helper.assertFalse(MorphAbilityService.cast(caster, 0),
                    "M4_ELDER_PVP: fatigue reached players with PvP disabled");
            server.setPvpAllowed(true);
            helper.assertTrue(MorphAbilityService.cast(caster, 0), "Elder Guardian did not cast fatigue");
        } finally {
            server.setPvpAllowed(previousPvp);
        }
        helper.assertTrue(effect(recipient, MobEffects.DIG_SLOWDOWN, 6000, 2)
                        && effect(nearlyDone, MobEffects.DIG_SLOWDOWN, 6000, 2)
                        && effect(active, MobEffects.DIG_SLOWDOWN, 1200, 2),
                "M4_ELDER_REFRESH: fatigue duration, amplifier or native 1200-tick threshold changed");
        helper.assertTrue(!caster.hasEffect(MobEffects.DIG_SLOWDOWN) && !ally.hasEffect(MobEffects.DIG_SLOWDOWN)
                        && !guardian.hasEffect(MobEffects.DIG_SLOWDOWN) && !outside.hasEffect(MobEffects.DIG_SLOWDOWN),
                "M4_ELDER_FILTER: fatigue reached the caster, a friend, teammate or remote player");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4StatusAxolotl", timeoutTicks = 210)
    public static void morphAxolotlFeignRequiresLowHealthAndEndsWithFormOrTime(GameTestHelper helper) {
        Vec3 origin = sceneOrigin(helper);
        ServerPlayer caster = morph(helper, EntityType.AXOLOTL, origin);
        ServerPlayer shortForm = morph(helper, EntityType.AXOLOTL, origin.add(1, 0, 0));
        var zombie = mob(helper, EntityType.ZOMBIE, origin.add(3, 0, 0));
        caster.setHealth(caster.getMaxHealth() * 0.5F);
        helper.assertFalse(MorphAbilityService.cast(caster, 0),
                "M4_AXOLOTL_HEALTH: playing dead worked at exactly half health");
        zombie.setTarget(caster);
        helper.assertTrue(zombie.getTarget() == caster, "Zombie could not target the idle fixture");
        caster.setHealth(caster.getMaxHealth() * 0.4F);
        shortForm.setHealth(shortForm.getMaxHealth() * 0.4F);
        helper.assertTrue(MorphAbilityService.cast(caster, 0) && MorphAbilityService.cast(shortForm, 0)
                        && effect(caster, MobEffects.REGENERATION, 200, 0),
                "M4_AXOLOTL_REGEN: wounded axolotl did not get Regeneration I for 200 ticks");
        zombie.setTarget(shortForm);
        helper.assertTrue(zombie.getTarget() == null, "M4_AXOLOTL_TARGET: a zombie acquired a feigning player");
        helper.runAfterDelay(2, () -> helper.assertTrue(ConversionMorphs.clear(shortForm), "Could not clear the short form"));
        helper.runAfterDelay(4, () -> {
            zombie.setTarget(shortForm);
            helper.assertTrue(zombie.getTarget() == shortForm && !shortForm.hasEffect(MobEffects.REGENERATION),
                    "M4_AXOLOTL_FORM: clearing the form left targeting blocked or regeneration active");
        });
        helper.runAfterDelay(199, () -> {
            zombie.setTarget(caster);
            helper.assertTrue(zombie.getTarget() == null, "M4_AXOLOTL_DURATION: the target restriction ended too early");
        });
        helper.runAfterDelay(201, () -> {
            zombie.setTarget(caster);
            helper.assertTrue(zombie.getTarget() == caster && !caster.hasEffect(MobEffects.REGENERATION),
                    "M4_AXOLOTL_DURATION: targeting or regeneration outlived the 200-tick ability");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "m4StatusIllusioner")
    public static void morphIllusionerBlindsOnlyAnAimedVisibleTarget(GameTestHelper helper) {
        Vec3 origin = sceneOrigin(helper);
        ServerPlayer caster = morph(helper, EntityType.ILLUSIONER, origin);
        ServerPlayer outside = morph(helper, EntityType.ILLUSIONER, origin.add(0, 0, 4));
        var target = mob(helper, EntityType.COW, origin.add(4, 0, 0));
        var behindWall = mob(helper, EntityType.COW, origin.add(4, 0, 4));
        var level = helper.getLevel();
        BlockPos wall = BlockPos.containing(outside.getEyePosition().add(2, 0, 0));
        var old = level.getBlockState(wall);
        level.setBlock(wall, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        afterTest(helper, () -> level.setBlock(wall, old, Block.UPDATE_CLIENTS));
        MorphAbilityFixtures.aim(caster, target.getEyePosition());
        MorphAbilityFixtures.aim(outside, behindWall.getEyePosition());
        List<Holder<MobEffect>> order = new ArrayList<>();
        Consumer<MobEffectEvent.Added> observe = event -> {
            if (event.getEntity() == caster || event.getEntity() == target) {
                order.add(event.getEffectInstance().getEffect());
            }
        };
        NeoForge.EVENT_BUS.addListener(observe);
        try {
            helper.assertTrue(MorphAbilityService.cast(caster, 0) && MorphAbilityService.cast(outside, 0),
                    "Illusioner cast failed");
        } finally {
            NeoForge.EVENT_BUS.unregister(observe);
        }
        helper.assertValueEqual(order, List.of(MobEffects.INVISIBILITY, MobEffects.BLINDNESS),
                "M4_ILLUSIONER_ORDER: self invisibility must precede aimed blindness");
        helper.assertTrue(effect(caster, MobEffects.INVISIBILITY, 1200, 0)
                        && effect(outside, MobEffects.INVISIBILITY, 1200, 0)
                        && effect(target, MobEffects.BLINDNESS, 400, 0),
                "M4_ILLUSIONER_EFFECTS: self invisibility or aimed blindness used the wrong target or duration");
        helper.assertFalse(behindWall.hasEffect(MobEffects.BLINDNESS),
                "M4_ILLUSIONER_LOS: blindness crossed the wall");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4StatusPufferfish", timeoutTicks = 70)
    public static void morphPufferfishPoisonRequiresContactAndChecksImmunityOnce(GameTestHelper helper) {
        Vec3 origin = sceneOrigin(helper);
        ServerPlayer caster = morph(helper, EntityType.PUFFERFISH, origin);
        var touch = mob(helper, EntityType.COW, origin.add(0.35, 0, 0));
        Vec3 immuneContact = origin.add(0, 0, -0.35);
        var immune = mob(helper, EntityType.COW, immuneContact);
        var near = mob(helper, EntityType.COW, origin.add(1.0, 0, 0.1));
        var arrives = mob(helper, EntityType.COW, origin.add(-3, 0, -2));
        var late = mob(helper, EntityType.COW, origin.add(-1.5, 0, 0));
        var owner = ResourceLocation.fromNamespaceAndPath("m4_fixture", "puff_contact");
        var attempts = new AtomicInteger();
        var registration = PowerEffectImmunity.register(owner, 100, new PowerEffectImmunity.Provider() {
            @Override public PowerEffectImmunity.Mode mode() { return PowerEffectImmunity.Mode.VOID; }
            @Override public boolean protects(Entity target) { return target == immune; }
            @Override public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
                return query.target() == immune && query.sourceUser() == caster
                        && query.kind() == PowerEffectImmunity.Kind.STATE
                        ? PowerEffectImmunity.Verdict.VOID : PowerEffectImmunity.Verdict.PASS;
            }
            @Override public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) {
                attempts.incrementAndGet();
                return test(query);
            }
        });
        PowerEffectImmunity.protect(owner, immune);
        afterTest(helper, () -> {
            PowerEffectImmunity.unprotect(owner, immune);
            registration.close();
        });
        helper.assertTrue(MorphAbilityService.cast(caster, 0) && effect(touch, MobEffects.POISON, 60, 0),
                "M4_PUFF_POISON: contact did not apply 60 ticks of Poison I");
        helper.assertFalse(near.hasEffect(MobEffects.POISON),
                "M4_PUFF_CONTACT: nearby non-contacting cow was poisoned");
        touch.setPos(origin.add(2, 0, 2));
        for (int tick = 1; tick <= 6; tick++) {
            helper.runAfterDelay(tick, () -> {
                immune.setPos(immuneContact);
                immune.setDeltaMovement(Vec3.ZERO);
            });
        }
        helper.runAfterDelay(7, () -> {
            helper.assertTrue(attempts.get() == 1 && !immune.hasEffect(MobEffects.POISON),
                    "M4_PUFF_IMMUNITY: sustained contact did not produce exactly one blocked application");
        });
        helper.runAfterDelay(45, () -> {
            arrives.setDeltaMovement(Vec3.ZERO);
            arrives.setPos(origin.add(-0.35, 0, 0));
        });
        helper.runAfterDelay(47, () -> {
            helper.assertTrue(arrives.hasEffect(MobEffects.POISON),
                    "M4_PUFF_DURATION: contact during the active window did not get poisoned");
            arrives.setPos(origin.add(-3, 0, -2));
        });
        helper.runAfterDelay(60, () -> late.setPos(origin.add(-0.35, 0, 0)));
        helper.runAfterDelay(63, () -> {
            helper.assertFalse(late.hasEffect(MobEffects.POISON),
                    "M4_PUFF_DURATION: new contact was poisoned after the 60-tick window");
            helper.succeed();
        });
    }

    private static boolean effect(LivingEntity target, Holder<MobEffect> effect, int duration, int amplifier) {
        var active = target.getEffect(effect);
        return active != null && active.getDuration() == duration && active.getAmplifier() == amplifier;
    }

    private static Vec3 sceneOrigin(GameTestHelper helper) {
        BlockPos anchor = helper.absolutePos(BlockPos.ZERO);
        var chunk = new ChunkPos(anchor);
        return new Vec3(chunk.getMinBlockX() + 4.5, anchor.getY() + 9, chunk.getMinBlockZ() + 7.5);
    }

    private static ServerPlayer morph(GameTestHelper helper, EntityType<?> species, Vec3 pos) {
        return place(MorphAbilityFixtures.morph(helper, species), pos);
    }

    private static ServerPlayer receiver(GameTestHelper helper, Vec3 pos) {
        var player = place(new TwohMockPlayer(helper), pos);
        helper.getLevel().addNewPlayer(player);
        return player;
    }

    private static ServerPlayer place(ServerPlayer player, Vec3 pos) {
        player.setNoGravity(true);
        player.setPos(pos);
        return player;
    }

    private static <T extends Mob> T mob(GameTestHelper helper, EntityType<T> type, Vec3 pos) {
        T mob = type.create(helper.getLevel());
        if (mob == null) {
            throw new IllegalStateException("Could not create status test mob " + type);
        }
        mob.setPos(pos);
        mob.setNoGravity(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Could not add status test mob");
        TwohTestIsolation.of(helper).allow(mob);
        afterTest(helper, mob::discard);
        return mob;
    }

    private static void afterTest(GameTestHelper helper, Runnable cleanup) {
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
    }
}
