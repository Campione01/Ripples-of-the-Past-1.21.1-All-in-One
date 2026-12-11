package rotp.addons.twoh;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.fx.WhirlwindFxOptions;
import rotp.addons.twoh.net.ArmamentPayload;
import rotp.addons.twoh.net.TrueHitPayload;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohArmamentGameTests {
    private static final Set<UUID> OWN_HEAVEN = new HashSet<>();
    private static boolean realmFixtureInstalled;

    private TwohArmamentGameTests() {}

    @GameTest(template = "empty", batch = "twohArmament")
    public static void a50PeerlessStartsWithoutCorpseAndCooldownWaitsForEnd(GameTestHelper helper) {
        TwohMockPlayer owner = owner(helper);
        StandPower power = StandPower.get(owner);
        var type = TwohArmament.PEERLESS.get();
        var ability = type.createInstance(new AbilityId(PowerClass.STAND, TheWorldOverHeavenAddon.STAND_ID,
                TwohArmament.HEAVEN_PEERLESS));
        long start = helper.getLevel().getGameTime();
        long souls = TwohSoulEnergy.get(owner);
        var press = BufferingState.clickOnly();
        helper.assertTrue(CorpsePower.partIds(owner).isEmpty(), "A50 the starting ability fixture carries a corpse part");
        ability.onKeyPress(owner.level(), owner, null, InputMethod.CLICK, 0.0F, press);
        helper.assertTrue(press.isActionSuccess && TwohArmament.active(owner), "A50 zero-part Peerless activation");
        helper.assertValueEqual(TwohArmament.snapshot(owner), new ArmamentPayload(owner.getId(), true, false, 200, start),
                "A50 timed start fields");
        helper.assertValueEqual(TwohSoulEnergy.get(owner), souls, "A50 Peerless charged souls");
        helper.assertValueEqual(power.getAbilityCooldown(TwohArmament.HEAVEN_PEERLESS), 0, "A50 cooldown at activation");
        helper.assertTrue(!TwohArmament.activate(owner), "A50 re-press restarted an active timer");
        TwohArmament.tick(owner, start + 199, false);
        helper.assertValueEqual(TwohArmament.snapshot(owner).remainingTicks(), 1, "A50 last timed tick");
        helper.assertValueEqual(power.getAbilityCooldown(TwohArmament.HEAVEN_PEERLESS), 0, "A50 cooldown began too early");
        TwohArmament.tick(owner, start + 200, false);
        helper.assertTrue(!TwohArmament.active(owner), "A50 timed Armament did not end");
        helper.assertValueEqual(power.getAbilityCooldown(TwohArmament.HEAVEN_PEERLESS),
                power.getAbilityCooldownShare(600), "A50 cooldown starts at timed end");
        helper.assertTrue(!TwohArmament.activate(owner), "A50 cooldown allowed a recast");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohArmament")
    public static void a50OwnHeavenPausesAndResumesArmament(GameTestHelper helper) {
        TwohMockPlayer owner = owner(helper);
        long start = helper.getLevel().getGameTime();
        helper.assertTrue(TwohArmament.activate(owner), "A50 timed effect could not activate");
        TwohArmament.tick(owner, start + 60, true);
        helper.assertValueEqual(TwohArmament.snapshot(owner),
                new ArmamentPayload(owner.getId(), true, true, 140, start), "A50 entering Heaven preserves remainder");
        TwohArmament.tick(owner, start + 1060, true);
        helper.assertValueEqual(TwohArmament.snapshot(owner).remainingTicks(), 140, "A50 permanent mode used timed ticks");
        TwohArmament.tick(owner, start + 1061, false);
        helper.assertValueEqual(TwohArmament.snapshot(owner),
                new ArmamentPayload(owner.getId(), true, false, 140, start), "A50 leaving Heaven resumes remainder");
        TwohArmament.tick(owner, start + 1201, false);
        helper.assertTrue(!TwohArmament.active(owner), "A50 resumed timer did not finish");
        helper.assertTrue(StandPower.get(owner).isAbilityOnCooldown(TwohArmament.HEAVEN_PEERLESS),
                "A50 resumed timer never started cooldown");

        TwohMockPlayer visitor = owner(helper);
        if (!realmFixtureInstalled) {
            TwohArmament.registerPermanentWhile(player -> OWN_HEAVEN.contains(player.getUUID()));
            realmFixtureInstalled = true;
        }
        OWN_HEAVEN.add(visitor.getUUID());
        try {
            TwohArmament.onTick(new PlayerTickEvent.Post(visitor));
            helper.assertValueEqual(TwohArmament.snapshot(visitor),
                    new ArmamentPayload(visitor.getId(), true, true, 0, ArmamentPayload.NO_CAST), "A50 right-arm-free permanent status");
        } finally {
            OWN_HEAVEN.remove(visitor.getUUID());
        }
        TwohArmament.onTick(new PlayerTickEvent.Post(visitor));
        helper.assertTrue(!TwohArmament.active(visitor)
                        && !StandPower.get(visitor).isAbilityOnCooldown(TwohArmament.HEAVEN_PEERLESS),
                "A50 uncast permanent effect has no remainder or cooldown on exit");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohArmament")
    public static void a50RightArmTunesOnlyTheSpecifiedProcs(GameTestHelper helper) {
        var owner = owner(helper);
        ResourceLocation arm = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_right_arm");
        ResourceLocation eye = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_right_eye");
        var base = new TwohArmament.ProcTuning(2, 1.5, 30);
        var upgrade = new TwohArmament.ProcTuning(3, 2.0, 35);
        var values = new TwohArmament.Settings(10, 30, 40, 4, base, upgrade);
        helper.assertValueEqual(TwohArmament.procTuning(owner, values), base, "A50 no-arm proc tuning");
        if (BuiltInRegistries.ITEM.containsKey(arm)) {
            owner.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(eye)));
            owner.tickCount = 20;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(owner));
            helper.assertValueEqual(CorpsePower.partIds(owner), Set.of(eye), "A50 right-eye publication");
            helper.assertValueEqual(TwohArmament.procTuning(owner, values), base, "A50 right eye leaves armament tuning at base");
            owner.getInventory().setItem(1, new ItemStack(BuiltInRegistries.ITEM.get(arm)));
            owner.tickCount = 40;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(owner));
            helper.assertValueEqual(CorpsePower.partIds(owner), Set.of(eye, arm), "A50 right arm and right eye both publish");
            helper.assertValueEqual(TwohArmament.procTuning(owner, values), upgrade, "A50 held-arm proc tuning");
            helper.assertTrue(TwohArmament.activate(owner), "A50 held arm prevents valid activation");
            TwohArmament.tick(owner, helper.getLevel().getGameTime() + 200, false);
            var power = StandPower.get(owner);
            int scaled = TwohCorpsePower.of(owner).cooldownTicks(600);
            helper.assertValueEqual(power.getAbilityCooldown(TwohArmament.HEAVEN_PEERLESS),
                    power.getAbilityCooldownShare(scaled), "A50 cooldown uses corpse multiplier");
            helper.assertTrue(scaled < 600, "A50 corpse power did not exercise the cooldown multiplier");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohArmament")
    public static void a50BarrageProcsAcrossTargetsWithRollingRateLimit(GameTestHelper helper) {
        var owner = owner(helper);
        var power = StandPower.get(owner);
        var action = ((EntityActionAbility) power.getAbility("barrage")).createActionObj();
        Vec3 origin = owner.position();
        LivingEntity first = target(helper, EntityType.COW, origin.add(2, 0, 0));
        LivingEntity fourth = target(helper, EntityType.COW, origin.add(-2, 0, 0));
        long now = helper.getLevel().getGameTime();
        helper.assertTrue(TwohArmament.activate(owner), "A50 barrage owner did not activate Armament");
        try {
            TwohArmament.landedBarrage(owner, action, first, now, 1, 3);
            helper.assertValueEqual(bolts(helper, origin).size(), 0, "A50 proc fired before four landed hits");
            TwohArmament.landedBarrage(owner, action, fourth, now, 1, 1);
            var spawned = bolts(helper, origin);
            helper.assertValueEqual(spawned.size(), 1, "A50 fourth landed punch did not proc across targets");
            var bolt = spawned.getFirst();
            helper.assertTrue(bolt.position().distanceToSqr(fourth.position()) < 1.0E-8
                            && bolt.skyOffsetX() == 0 && bolt.skyOffsetZ() == 0 && !bolt.twohRed(),
                    "A50 fourth-hit bolt is not a vertical yellow bolt at the target");
            TwohArmament.landedBarrage(owner, action, first, now, 1, 12);
            helper.assertValueEqual(bolts(helper, origin).size(), 2, "A50 rolling proc rate cap");
            TwohArmament.landedBarrage(owner, action, first, now + 19, 1, 4);
            helper.assertValueEqual(bolts(helper, origin).size(), 2, "A50 cap reopened before one second");
            TwohArmament.landedBarrage(owner, action, first, now + 20, 1, 4);
            helper.assertValueEqual(bolts(helper, origin).size(), 3, "A50 rate cap did not reopen after one second");
        } finally {
            for (var bolt : bolts(helper, origin)) {
                bolt.discard();
            }
            first.discard();
            fourth.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohArmament")
    public static void a50TornadoNeedsSustainedHitsAndSpareBosses(GameTestHelper helper) {
        TwohMockPlayer owner = owner(helper);
        var power = StandPower.get(owner);
        var action = ((EntityActionAbility) power.getAbility("barrage")).createActionObj();
        var off = new TwohArmament.ProcTuning(0, 1.5, 30);
        var noBolts = new TwohArmament.Settings(10, 30, 40, 4, off, off);
        Vec3 center = owner.position().add(4, 1, 0);
        var main = target(helper, EntityType.COW, center);
        var near = target(helper, EntityType.PIG, center.add(2.5, 0, 0));
        var far = target(helper, EntityType.COW, center.add(0, 0, 4));
        var boss = target(helper, EntityType.WITHER, center.add(-1, 0, 0));
        Vec3 bossBefore = boss.position();
        Vec3 farBefore = far.position();
        long start = helper.getLevel().getGameTime();
        TwohArmament.configure(() -> noBolts);
        try {
            helper.assertTrue(TwohArmament.activate(owner), "A50 control owner did not activate");
            TwohArmament.landedBarrage(owner, action, main, start, 1, 1);
            for (int elapsed = 45; elapsed < 85; elapsed++) {
                TwohArmament.landedBarrage(owner, action, main, start + elapsed, 1, 1);
            }
            helper.assertTrue(!near.hasEffect(ModStatusEffects.STUN), "A50 isolated hit counted as a sustained barrage");
            TwohArmament.landedBarrage(owner, action, main, start + 85, 1, 1);
            helper.assertTrue(near.hasEffect(ModStatusEffects.STUN), "A50 sustained barrage did not immobilize nearby enemy");
            helper.assertValueEqual(near.getEffect(ModStatusEffects.STUN).getDuration(), 30, "A50 small tornado hold duration");
            helper.assertTrue(near.position().distanceToSqr(center.add(0, 1, 0)) < 1.0E-8,
                    "A50 small tornado did not draw and lift its target");
            helper.assertTrue(boss.position().equals(bossBefore) && !boss.hasEffect(ModStatusEffects.STUN),
                    "A50 small tornado moved or stunned the boss");
            helper.assertTrue(far.position().equals(farBefore) && !far.hasEffect(ModStatusEffects.STUN),
                    "A50 small tornado crossed its influence radius");
            TwohArmament.tick(owner, start + 115, false);
            near.setPos(center.add(1, 0, 0));
            near.fallDistance = 2;
            TwohArmament.tick(owner, start + 116, false);
            helper.assertTrue(near.position().equals(center.add(1, 0, 0)), "A50 expired tornado still pulled its target");
        } finally {
            TwohArmament.configure(() -> TwohArmament.Settings.DEFAULTS);
            for (LivingEntity entity : new LivingEntity[] {main, near, far, boss}) {
                entity.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohArmament")
    public static void a50ArmamentFxFieldsAndPerTickBudget(GameTestHelper helper) {
        TwohMockPlayer owner = owner(helper);
        long now = helper.getLevel().getGameTime();
        for (int i = 0; i < 4; i++) {
            helper.assertTrue(TwohArmament.allowTrueHitFx(owner, now), "A50 true-hit FX dropped one of the first four");
        }
        helper.assertTrue(!TwohArmament.allowTrueHitFx(owner, now), "A50 true-hit FX fifth packet escaped");
        helper.assertTrue(TwohArmament.allowTrueHitFx(owner, now + 1), "A50 true-hit FX budget did not reset next tick");
        helper.assertTrue(TwohArmament.allowTrueHitFx(owner(helper), now), "A50 FX budget was shared between owners");

        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var armament = new ArmamentPayload(123456, true, true, 147, 987654321L);
            ArmamentPayload.STREAM_CODEC.encode(buf, armament);
            helper.assertValueEqual(ArmamentPayload.STREAM_CODEC.decode(buf), armament, "A50 Armament wire fields");
            var flash = new TrueHitPayload(-12.5, 104.75, 175.125, 0.85F);
            TrueHitPayload.STREAM_CODEC.encode(buf, flash);
            helper.assertValueEqual(TrueHitPayload.STREAM_CODEC.decode(buf), flash, "A50 true-hit wire fields");
            var minor = new WhirlwindFxOptions(1.5F, 0, 30, true);
            WhirlwindFxOptions.STREAM_CODEC.encode(buf, minor);
            helper.assertValueEqual(WhirlwindFxOptions.STREAM_CODEC.decode(buf), minor, "A50 small-tornado wire flag");
            helper.assertTrue(!new WhirlwindFxOptions(2F, 10, 20).mini(), "A50 regular whirlwind got the mini flag");
            helper.assertValueEqual(buf.readableBytes(), 0, "A50 FX codecs left bytes unread");
        } finally {
            buf.release();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohArmament", timeoutTicks = 75)
    public static void a50NativeRushDispatchesArmamentProcs(GameTestHelper helper) {
        var owner = owner(helper);
        var level = helper.getLevel();
        var chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        Vec3 origin = new Vec3(chunk.getMinBlockX() + 3.5, helper.absolutePos(BlockPos.ZERO).getY() + 9,
                chunk.getMinBlockZ() + 8.5);
        Vec3 impact = origin.add(5.4, 0, 0);
        owner.setPos(origin);
        owner.setNoGravity(true);
        helper.assertTrue(level.addFreshEntity(owner), "A50 native rush could not place the owner");
        var power = StandPower.get(owner);
        helper.assertTrue(TheWorldOverHeavenAddon.TWOH.get().summon(owner, power),
                "A50 native rush could not summon TWOH");
        var stand = power.getSummonedStandEntity();
        power.setStamina(power.getMaxStamina());
        var target = target(helper, EntityType.COW, impact);
        target.setNoGravity(true);
        target.removeFreeWill();
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        int[] landed = {0};
        Set<UUID> spawned = new HashSet<>();
        Consumer<LivingDamageEvent.Post> witness = event -> {
            if (event.getEntity() == target && TwohTrueDamage.landed(event)) {
                var source = event.getSource();
                if (source.getDirectEntity() == stand && source.is(TwohArmament.HEAVEN_TRUE)) {
                    landed[0]++;
                }
                if (source.getDirectEntity() instanceof TwohLightningBolt bolt && source.getEntity() == owner) {
                    spawned.add(bolt.getUUID());
                }
            }
        };
        NeoForge.EVENT_BUS.addListener(witness);
        helper.testInfo.addListener(new GameTestListener() {
            private void cleanUp() {
                NeoForge.EVENT_BUS.unregister(witness);
                target.discard();
                for (var bolt : bolts(helper, origin)) {
                    bolt.discard();
                }
            }

            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanUp(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanUp(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
        Runnable fixAim = () -> {
            target.setPos(impact);
            target.setDeltaMovement(Vec3.ZERO);
            Vec3 at = target.getBoundingBox().getCenter();
            owner.lookAt(Anchor.EYES, at);
            stand.lookAt(Anchor.EYES, at);
            var aim = new ActionTarget(target);
            LivingComponentAction.getComponent(owner).entityAim.setTarget(aim);
            LivingComponentAction.getComponent(stand).entityAim.setTarget(aim);
        };
        helper.onEachTick(() -> {
            if (helper.getTick() >= 24) {
                fixAim.run();
            }
        });
        helper.runAtTickTime(24, () -> {
            helper.assertTrue(TwohArmament.activate(owner), "A50 native rush could not activate Armament");
            fixAim.run();
            var rush = power.getAbility("rush_attack");
            var press = BufferingState.clickOnly();
            AbilityInput.keyPress((short) 62, rush, owner, null, InputMethod.CLICK, 0, press, rush.getAbilityId());
            AbilityInput.keyRelease((short) 62, owner);
            helper.assertTrue(press.isActionSuccess, "A50 native Rush did not start");
        });
        helper.runAtTickTime(64, () -> {
            helper.assertTrue(landed[0] >= 4, "A50 native Rush fixture had fewer than four landed Stand hits: "
                    + landed[0] + ", health=" + target.getHealth());
            helper.assertTrue(!spawned.isEmpty(), "A50 native Rush landed without dispatching the Armament bolt");
            helper.succeed();
        });
    }

    static TwohMockPlayer owner(GameTestHelper helper) {
        var owner = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(owner).setStand(TheWorldOverHeavenAddon.TWOH.get());
        return owner;
    }

    static <T extends LivingEntity> T target(GameTestHelper helper, EntityType<T> type, Vec3 position) {
        T entity = type.create(helper.getLevel());
        helper.assertTrue(entity != null, "A50 could not construct mock target");
        entity.setPos(position);
        entity.getAttribute(Attributes.MAX_HEALTH).setBaseValue(128);
        entity.setHealth(128);
        helper.assertTrue(helper.getLevel().addFreshEntity(entity), "A50 could not add mock target");
        return entity;
    }

    private static java.util.List<TwohLightningBolt> bolts(GameTestHelper helper, Vec3 origin) {
        return helper.getLevel().getEntitiesOfClass(TwohLightningBolt.class, new AABB(origin, origin).inflate(6));
    }
}