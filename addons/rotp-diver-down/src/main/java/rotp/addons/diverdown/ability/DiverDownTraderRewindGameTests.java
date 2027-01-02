package rotp.addons.diverdown.ability;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.diverdown.DiverDownAddon;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder("rotp_dd_review_fixes")
@PrefixGameTestTemplate(false)
public final class DiverDownTraderRewindGameTests implements GameTestListener {
    private static final short KEY = 96;
    private final GameTestHelper helper;
    private final DiverDownWallsGameTests.Scene scene;
    private final ServerPlayer thief;
    private final BlockPos start;
    private final Consumer<LivingConversionEvent.Post> conversion = this::converted;
    private ServerPlayer caster;
    private WanderingTrader trader;
    private Villager nitwit;
    private UUID outcome;
    private WholeWorldSession mark;
    private RewindTransaction rewind;

    private DiverDownTraderRewindGameTests(GameTestHelper helper, GameTestPlacement placement) {
        this.helper = helper;
        scene = new DiverDownWallsGameTests.Scene(helper, placement, true);
        thief = (ServerPlayer) scene.owner;
        start = thief.blockPosition();
        helper.testInfo.addListener(this);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_dd_review_fixes", batch = "dd_trader_rewind",
            timeoutTicks = GameTestPlacement.WAIT_TEST_TICKS + 100)
    public static void onlyTheOriginalTraderReturnsAfterDiverDownEmptiesHisStock(GameTestHelper helper) {
        GameTestPlacement.whenTicking(helper, 4, placement -> new DiverDownTraderRewindGameTests(helper, placement).begin());
    }

    private void begin() {
        scene.unsummon();
        scene.look(0);
        caster = DiverDownWallsGameTests.serverPlayer(helper, "dd-trader", GameType.SURVIVAL);
        caster.setNoGravity(true);
        caster.moveTo(start.east(3).getBottomCenter());
        trader = scene.trader(2.5D, scene.lastUseOffer(Items.APPLE, 1), scene.spentOffer(Items.BREAD, 1));
        helper.assertTrue(merchants().equals(List.of(trader)), "Expected just the original trader at the mark");
        var square = new WholeWorldRequest.Square(helper.getLevel().dimension(), new ChunkPos(start), 1);
        var opened = WorldHistory.openWholeWorld(caster.server,
                WholeWorldRequest.of(DiverDownAddon.id("gametest_trader"), caster.getUUID(), square));
        helper.assertTrue(opened.opened(), "Square refused the mark: " + opened.refusal());
        mark = opened.session();
        NeoForge.EVENT_BUS.addListener(LivingConversionEvent.Post.class, conversion);
        helper.startSequence()
                .thenIdle(2)
                .thenExecute(this::steal)
                .thenWaitUntil(() -> helper.assertTrue(trader.isRemoved(), "Steal Item did not empty the trader"))
                .thenExecute(this::replacement)
                .thenIdle(2)
                .thenExecute(this::zero)
                .thenIdle(1)
                .thenExecute(this::check)
                .thenSucceed();
    }

    private void steal() {
        helper.assertTrue(mark.playersReached().containsAll(List.of(thief.getUUID(), caster.getUUID()))
                        && mark.beings().stream().anyMatch(b -> b.id().equals(trader.getUUID()) && b.then() != null),
                "The square missed a player or the original trader");
        var steal = scene.power.getAbility(DiverDownAddon.STEAL_ITEM_NAME);
        scene.expectPress(steal, "the trader on his last use");
        var buffering = BufferingState.clickOnly();
        AbilityInput.keyPress(KEY, steal, thief, null, InputMethod.HOLD, 0, buffering, steal.getAbilityId());
        helper.assertTrue(buffering.isActionSuccess, "Steal Item did not begin charging");
    }

    private void converted(LivingConversionEvent.Post event) {
        if (event.getEntity() == trader) outcome = event.getOutcome().getUUID();
    }

    private void replacement() {
        AbilityInput.keyRelease(KEY, thief);
        var live = merchants();
        helper.assertTrue(scene.heldCount(thief) == 1 && live.size() == 1 && live.getFirst() instanceof Villager villager
                        && villager.getVillagerData().getProfession() == VillagerProfession.NITWIT,
                "Expected one stolen item and one nitwit in place of the trader, found " + live);
        nitwit = (Villager) live.getFirst();
        nitwit.setNoAi(true);
        nitwit.setNoGravity(true);
        thief.moveTo(start.east().getBottomCenter());
        caster.moveTo(start.east(2).getBottomCenter());
    }

    private void zero() {
        var beings = mark.beings();
        Set<UUID> stays = new HashSet<>();
        stays.add(caster.getUUID());
        for (var being : beings) {
            var live = helper.getLevel().getEntity(being.id());
            if (live instanceof Mob mob && mob.isAlive() && !(mob instanceof Enemy) && mob.getTarget() != caster) {
                stays.add(being.id());
            }
        }
        helper.assertTrue(stays.contains(nitwit.getUUID()), "The square missed the living friendly replacement");
        // A friendly creature's new body goes back only if the conversion points to a body saved at the mark.
        if (outcome != null && beings.stream().anyMatch(b -> b.id().equals(trader.getUUID()) && b.then() != null)) {
            stays.remove(outcome);
        }
        var request = RewindRequest.by(caster.getUUID()).leaving(stays.toArray(UUID[]::new)).withoutWhatOthersGot();
        helper.assertTrue(WorldHistory.runAtSafePoint(caster.server, () -> {
            rewind = mark.prepareRewind(request);
            if (rewind.ready()) rewind.run();
        }), "The safe point refused the rewind");
    }

    private void check() {
        helper.assertTrue(rewind != null && rewind.committed(), "Square rewind failed: "
                + (rewind == null ? "not run" : rewind.refusal() + " " + rewind.status()));
        var restored = caster.server.getPlayerList().getPlayer(thief.getUUID());
        helper.assertTrue(rewind.summary().playersRestored() == 1 && restored.blockPosition().equals(start)
                        && scene.heldCount(restored) == 0 && caster.blockPosition().equals(start.east(2)),
                "Only the Diver Down user must go back, without the stolen item");
        var live = merchants();
        helper.assertTrue(live.size() == 1 && live.getFirst() instanceof WanderingTrader original
                        && original.getUUID().equals(trader.getUUID()) && !original.getOffers().getFirst().isOutOfStock()
                        && helper.getLevel().getEntity(nitwit.getUUID()) == null,
                "Expected only the marked trader after zero, found " + live + ", conversion outcome=" + outcome);
    }

    private List<AbstractVillager> merchants() {
        return helper.getLevel().getEntitiesOfClass(AbstractVillager.class, new AABB(start).inflate(16), Entity::isAlive);
    }

    private void close() {
        if (mark != null) {
            NeoForge.EVENT_BUS.unregister(conversion);
            mark.close();
        }
        AbilityInput.keyRelease(KEY, thief);
        if (nitwit != null) nitwit.discard();
        if (trader != null && helper.getLevel().getEntity(trader.getUUID()) instanceof WanderingTrader original) {
            original.discard();
        }
        if (caster != null) caster.server.getPlayerList().remove(caster);
        scene.close();
        StandUniqueness.releaseAll(thief.server, thief.getUUID());
        StandHolders.get(thief.server).setHeld(thief.getUUID(), null);
    }

    @Override public void testStructureLoaded(GameTestInfo test) {}
    @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { close(); }
}
