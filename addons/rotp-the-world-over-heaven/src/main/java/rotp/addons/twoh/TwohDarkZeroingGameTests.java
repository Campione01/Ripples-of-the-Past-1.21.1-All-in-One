package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohDarkZeroingGameTests {
    private static final String GER = "geraddon";

    /** What a Return to Zero of somebody with a part more than the caster stops here. */
    private static Set<UUID> zero(ServerPlayer zeroer, AABB region) {
        TwohMockPlayer.holdParts(zeroer, 1);
        return TwohTimeIntegration.zeroReleasedSkills(new ZeroingEvent(zeroer, zeroer.serverLevel(), region, false));
    }

    @GameTest(template = "empty", batch = "twoh_dark_zeroing")
    public static void o78ZeroingEndsOnlyReleasedDarkFields(GameTestHelper helper) {
        var zeroer = new TwohMockPlayer(helper);
        for (String name : new String[]{"dark_energy", "dark_tornado"}) {
            var user = new TwohMockPlayer(helper);
            var power = PowerClass.STAND.attachGet(user);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power.setStand(type);
            try {
                helper.assertTrue(type.summon(user, power), "Dark field caster's Stand did not summon");
                var stand = power.getSummonedStandEntity();
                power.setStamina(power.getMaxStamina());
                var press = BufferingState.clickOnly();
                power.getAbility(name).onKeyPress(helper.getLevel(), user, null, InputMethod.CLICK, 0, press);
                var cast = stand.getCurStandAction();
                helper.assertTrue(press.isActionSuccess && cast != null && cast.getPhase() == ActionPhase.WINDUP,
                        name + " did not enter windup");
                var covering = AABB.ofSize(stand.position(), 16, 16, 16);
                var authors = zero(zeroer, covering);
                helper.assertTrue(cast.getPhase() == ActionPhase.WINDUP && authors.isEmpty(),
                        "Zeroing cancelled a charge that had not released");

                cast.setPhaseStart(ActionPhase.PERFORM);
                cast._tickAction();
                var away = AABB.ofSize(stand.position().add(new Vec3(64, 0, 0)), 6, 6, 6);
                authors = zero(zeroer, away);
                helper.assertTrue(cast.getPhase() == ActionPhase.PERFORM && authors.isEmpty(),
                        "Zeroing ended a field outside the rewind");
                authors = zero(zeroer, covering);
                helper.assertTrue(authors.equals(Set.of(user.getUUID())) && cast.getPhase() == ActionPhase.PERFORM,
                        "Committed zeroing did not report the field or cut the body animation");
                helper.assertTrue(zero(zeroer, covering).isEmpty(),
                        "Committed zeroing reported an ended field twice");
            } finally {
                power.getPowerType().unsummon(user, power);
                user.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_lightning_zeroing")
    public static void o78ZeroingStopsPendingLightningBolts(GameTestHelper helper) {
        var level = helper.getLevel();
        var user = new TwohMockPlayer(helper);
        var zeroer = new TwohMockPlayer(helper);
        var power = PowerClass.STAND.attachGet(user);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        power.setStand(type);
        var origin = helper.absoluteVec(new Vec3(0.5, 1, 0.5));
        user.setPos(origin);
        var aim = origin.add(6, user.getEyeHeight(), 0);
        var block = net.minecraft.core.BlockPos.containing(aim);
        level.setBlockAndUpdate(block, net.minecraft.world.level.block.Blocks.OXIDIZED_COPPER.defaultBlockState());
        var region = AABB.ofSize(aim, 12, 12, 12);
        var far = AABB.ofSize(aim.add(64, 0, 0), 4, 4, 4);
        try {
            helper.assertTrue(type.summon(user, power), "Lightning caster's Stand did not summon");
            var stand = power.getSummonedStandEntity();
            power.setStamina(power.getMaxStamina());
            user.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, aim);
            stand.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, aim);
            var press = BufferingState.clickOnly();
            power.getAbility("lightning_strike").onKeyPress(level, user, null, InputMethod.CLICK, 0, press);
            var action = stand.getCurStandAction();
            helper.assertTrue(press.isActionSuccess && action != null && action.getPhase() == ActionPhase.WINDUP,
                    "Lightning failed to enter windup");
            helper.assertTrue(zero(zeroer, region).isEmpty()
                            && action.getPhase() == ActionPhase.WINDUP,
                    "Zeroing cancelled a lightning charge before release");

            action.setPhaseStart(ActionPhase.PERFORM);
            action._tickAction();
            var landed = level.getEntitiesOfClass(TwohLightningBolt.class, region);
            helper.assertTrue(!landed.isEmpty() && landed.size() < TwohTuning.LIGHTNING_BOLT_COUNT,
                    "Fixture did not publish the first bolt with later bolts still pending");
            helper.assertTrue(zero(zeroer, far).isEmpty(),
                    "Zeroing stopped a lightning cluster outside the rewind");
            helper.assertTrue(zero(zeroer, region).equals(Set.of(user.getUUID()))
                            && action.getPhase() == ActionPhase.PERFORM && !landed.getFirst().isRemoved(),
                    "Released lightning was not stopped without cancelling the body action or landed bolt");
            helper.assertTrue(zero(zeroer, region).isEmpty(),
                    "Stopped lightning was reported twice");
            for (int tick = 0; tick < 12 && action.getPhase() == ActionPhase.PERFORM; tick++) {
                action._tickAction();
            }
            helper.assertTrue(level.getEntitiesOfClass(TwohLightningBolt.class, region).equals(landed)
                            && action.getPhase() == ActionPhase.RECOVERY,
                    "Zeroed lightning spawned later bolts or lost its scheduled recovery");
        } finally {
            for (var bolt : level.getEntitiesOfClass(TwohLightningBolt.class, region)) {
                bolt.discard();
            }
            power.getPowerType().unsummon(user, power);
            user.discard();
            level.removeBlock(block, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_ger_lightning_rewind")
    public static void gerZeroingKeepsLandedLightningUntilItExpires(GameTestHelper helper) {
        if (!ModList.get().isLoaded(GER)) {
            helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requireGer"),
                    "The native lightning rewind fixture requires geraddon");
            helper.succeed();
            return;
        }

        var level = helper.getLevel();
        var caster = new TwohMockPlayer(helper);
        var zeroer = new TwohMockPlayer(helper);
        var casterPower = PowerClass.STAND.attachGet(caster);
        var gerPower = PowerClass.STAND.attachGet(zeroer);
        var twoh = TheWorldOverHeavenAddon.TWOH.get();
        var ger = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.fromNamespaceAndPath(GER, "ger_stand"));
        helper.assertTrue(ger != null, "The GER stand is missing from the native fixture");
        casterPower.setStand(twoh);
        gerPower.setStand(ger);

        // Keep the impact and the zeroer inside one marked chunk.
        BlockPos anchor = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(anchor);
        BlockPos target = new BlockPos(chunk.getMinBlockX() + 8, anchor.getY() + 9, chunk.getMinBlockZ() + 8);
        Vec3 aim = Vec3.atCenterOf(target);
        var previous = level.getBlockState(target);
        level.setBlockAndUpdate(target, Blocks.OXIDIZED_COPPER.defaultBlockState());
        caster.setPos(aim.add(-6, -caster.getEyeHeight(), 0));
        zeroer.setPos(aim.add(0, -1, 6));
        TwohMockPlayer.holdParts(zeroer, 1);
        var region = new AABB(target).inflate(6);

        var beforeMark = TwohLightningBolt.create(level, aim, false);
        var expiredId = beforeMark.getUUID();
        var control = new ItemEntity(level, aim.x, aim.y + 2, aim.z, new ItemStack(Items.COBBLESTONE));
        helper.testInfo.addListener(TwohOnePressGameTests.after(() -> {
            level.getEntitiesOfClass(TwohLightningBolt.class, region).forEach(TwohLightningBolt::discard);
            control.discard();
            level.setBlockAndUpdate(target, previous);
        }));
        level.addNewPlayer(zeroer);
        gerPower.skipProgression();
        helper.assertTrue(ger.summon(zeroer, gerPower) && WorldStateExemptions.isExempt(zeroer),
                "The native GER user could not zero TWOH skills");
        gerPower.setStamina(gerPower.getMaxStamina());
        helper.assertTrue(level.addFreshEntity(beforeMark), "Could not spawn the lightning present at the mark");
        pressRequiem(helper, zeroer, false);
        Runnable[] check = new Runnable[1];
        helper.startSequence().thenWaitUntil(() -> assertRunning(helper, zeroer, true)).thenExecuteAfter(10, () -> {
            tickBolt(beforeMark, TwohTuning.LIGHTNING_VISUAL_TICKS - beforeMark.tickCount);
            helper.assertTrue(beforeMark.isRemoved() && level.getEntity(expiredId) == null,
                    "The bolt present at the mark did not expire before the rewind");

            helper.assertTrue(twoh.summon(caster, casterPower), "Lightning caster's Stand did not summon");
            var stand = casterPower.getSummonedStandEntity();
            casterPower.setStamina(casterPower.getMaxStamina());
            caster.lookAt(Anchor.EYES, aim);
            stand.lookAt(Anchor.EYES, aim);
            var press = BufferingState.clickOnly();
            casterPower.getAbility("lightning_strike").onKeyPress(level, caster, null, InputMethod.CLICK, 0, press);
            var action = stand.getCurStandAction();
            helper.assertTrue(press.isActionSuccess && action != null && action.getPhase() == ActionPhase.WINDUP,
                    "Lightning failed to enter windup");
            action.setPhaseStart(ActionPhase.PERFORM);
            action._tickAction();
            var first = level.getEntitiesOfClass(TwohLightningBolt.class, region);
            helper.assertTrue(!first.isEmpty() && first.size() < first.getFirst().twohCastCount(),
                    "Lightning did not have a landed bolt with later bolts still pending");
            int ageBeforeRewind = 4;
            first.forEach(bolt -> tickBolt(bolt, ageBeforeRewind));
            helper.assertTrue(level.addFreshEntity(control), "Could not spawn an ordinary post-mark item");

            // The Stand still ticks between input and the safe point. Count every bolt already landed at that point.
            List<TwohLightningBolt> landed = new ArrayList<>();
            List<UUID> landedIds = new ArrayList<>();
            Consumer<ZeroingStartEvent> before = event -> {
                if (event.getUser() == zeroer) {
                    landed.addAll(level.getEntitiesOfClass(TwohLightningBolt.class, region));
                    landed.forEach(bolt -> landedIds.add(bolt.getUUID()));
                }
            };
            NeoForge.EVENT_BUS.addListener(ZeroingStartEvent.class, before);
            helper.testInfo.addListener(TwohOnePressGameTests.after(() -> NeoForge.EVENT_BUS.unregister(before)));
            TwohMockPlayer.holdParts(zeroer, 1);
            pressRequiem(helper, zeroer, true);
            check[0] = () -> {
                helper.assertTrue(gerPower.getAbilityCooldown("ger_return_to_zero") > 0, "The zero did not commit");
                helper.assertTrue(landed.containsAll(first) && landed.size() < first.getFirst().twohCastCount(),
                        "The first bolts or the pending strikes were gone at zero: " + landedIds);
                helper.assertTrue(level.getEntity(expiredId) == null, "GER resurrected an expired bolt from the mark");
                helper.assertTrue(control.isRemoved(), "GER kept an ordinary post-mark item");
                for (int i = 0; i < landed.size(); i++) {
                    helper.assertTrue(level.getEntity(landedIds.get(i)) == landed.get(i) && !landed.get(i).isRemoved(),
                            "GER removed or replaced a landed bolt");
                }

                helper.assertTrue(TwohAttacks.activeStand(caster, stand) && action.getPhase() == ActionPhase.PERFORM,
                        "The lightning caster lost the ability to run the remaining schedule");
                for (int tick = 0; tick < 12 && action.getPhase() == ActionPhase.PERFORM; tick++) {
                    action._tickAction();
                }
                helper.assertTrue(action.getPhase() == ActionPhase.RECOVERY
                                && level.getEntitiesOfClass(TwohLightningBolt.class, region).equals(landed),
                        "GER zeroing emitted another bolt or stopped the body's recovery animation");

                for (int i = 0; i < landed.size(); i++) {
                    var bolt = landed.get(i);
                    var id = landedIds.get(i);
                    int age = bolt.tickCount + (first.contains(bolt) ? ageBeforeRewind : 0);
                    tickBolt(bolt, TwohTuning.LIGHTNING_VISUAL_TICKS - age - 1);
                    helper.assertTrue(!bolt.isRemoved() && level.getEntity(id) == bolt,
                            "GER shortened the landed bolt's remaining lifetime");
                    bolt.tick();
                    helper.assertTrue(bolt.isRemoved() && level.getEntity(id) == null,
                            "GER extended the landed bolt's remaining lifetime");
                }
            };
        }).thenWaitUntil(() -> assertRunning(helper, zeroer, false)).thenExecute(() -> check[0].run()).thenSucceed();
    }

    private static void tickBolt(TwohLightningBolt bolt, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            bolt.tick();
        }
    }

    /** The GER GameTests use the same slot check and key press, with the two bits sent by the client. */
    public static void pressRequiem(GameTestHelper helper, ServerPlayer user, boolean second) {
        if (!second) StandPower.get(user).getSummonedStandEntity().summonLockTicks = 0;
        try {
            Class.forName("rotp.addons.ger.gametest.GerRtzTimeStatesGameTests")
                    .getMethod("pressReturnToZero", GameTestHelper.class, ServerPlayer.class, boolean.class)
                    .invoke(null, helper, user, second);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not press Return to Zero", failure);
        }
    }

    public static void assertRunning(GameTestHelper helper, ServerPlayer user, boolean running) {
        boolean open = WorldHistory.sessions(user.server).stream().anyMatch(session ->
                session.source().equals(ResourceLocation.fromNamespaceAndPath(GER, "return_to_zero"))
                        && user.getUUID().equals(session.owner()));
        helper.assertValueEqual(open, running, "Return to Zero is running");
    }

    @GameTest(template = "empty", batch = "twoh_ger_open_realm", timeoutTicks = 200)
    public static void aFriendlyCreatureInAnOpenArenaCancelsTheSecondUse(GameTestHelper helper) throws IOException {
        var arena = new TwohRealmFormsGameTests.Arena(helper);
        var cow = arena.cow(TwohAuthorScene.TARGET);
        var user = new TwohOnlinePlayer(helper, TwohAuthorScene.OTHER).player();
        cancelled(helper, arena, user, () -> {
            arena.enter(cow);
            TwohMockPlayer.holdParts(arena.author(), 0);
            TwohMockPlayer.holdParts(user, 1);
        }, () -> {
            helper.assertTrue(RealmService.isOpen(arena.realm, arena.author().position()), "The zero ended the arena");
            helper.assertTrue(RealmService.back(arena.author()), "The arena did not close afterwards");
        });
    }

    @GameTest(template = "empty", batch = "twoh_ger_same_parts", timeoutTicks = 200)
    public static void aWriterWithAsManyPartsCancelsTheSecondUse(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        var user = new TwohOnlinePlayer(helper, TwohAuthorScene.OTHER).player();
        cancelled(helper, scene, user, () -> {
            TwohMockPlayer.holdParts(scene.author(), 1);
            TwohMockPlayer.holdParts(user, 1);
        }, () -> helper.assertTrue(scene.author().isAlive(), "The writer is gone"));
    }

    private static void cancelled(GameTestHelper helper, TwohAuthorScene scene, ServerPlayer user,
            Runnable before, Runnable after) {
        var power = PowerClass.STAND.attachGet(user);
        var type = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.fromNamespaceAndPath(GER, "ger_stand"));
        power.setStand(type);
        power.skipProgression();
        helper.assertTrue(type.summon(user, power), "The Requiem did not appear");
        power.setStamina(power.getMaxStamina());
        List<Object> events = new ArrayList<>();
        Consumer<ZeroingStartEvent> start = events::add;
        Consumer<ZeroingEvent> end = events::add;
        Consumer<RewindAppliedEvent> applied = events::add;
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, ZeroingStartEvent.class, start);
        NeoForge.EVENT_BUS.addListener(ZeroingEvent.class, end);
        NeoForge.EVENT_BUS.addListener(RewindAppliedEvent.class, applied);
        scene.onEnd(() -> {
            NeoForge.EVENT_BUS.unregister(start);
            NeoForge.EVENT_BUS.unregister(end);
            NeoForge.EVENT_BUS.unregister(applied);
        });
        pressRequiem(helper, user, false);
        helper.startSequence().thenWaitUntil(() -> assertRunning(helper, user, true))
                .thenExecuteAfter(10, () -> {
                    before.run();
                    pressRequiem(helper, user, true);
                })
                .thenWaitUntil(() -> helper.assertTrue(events.stream().anyMatch(ZeroingEvent.class::isInstance),
                        "The second use was not answered"))
                .thenExecute(() -> {
                    assertRunning(helper, user, true);
                    helper.assertTrue(events.size() == 2 && events.getFirst() instanceof ZeroingStartEvent asked
                                    && asked.isCanceled() && asked.getUser() == user
                                    && events.getLast() instanceof ZeroingEvent answer && answer.getUser() == user
                                    && !answer.isAutomatic() && power.getAbilityCooldown("ger_return_to_zero") == 0
                                    && power.getStamina() == power.getMaxStamina(),
                            "A cancelled press should give only self-defence and cost nothing: " + events);
                    after.run();
                }).thenSucceed();
    }
}
