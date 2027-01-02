package rotp.addons.diverdown.ability;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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
public final class DiverDownRewindGameTests implements GameTestListener {
    private static final short KEY = 96;
    private final GameTestHelper helper;
    private final DiverDownWallsGameTests.Scene scene;
    private final ServerPlayer thief;
    private final BlockPos start;
    private final BlockPos chest;
    private ServerPlayer caster;
    private WholeWorldSession mark;
    private RewindTransaction rewind;
    private ItemEntity gift;

    private DiverDownRewindGameTests(GameTestHelper helper, GameTestPlacement placement) {
        this.helper = helper;
        scene = new DiverDownWallsGameTests.Scene(helper, placement, true);
        thief = (ServerPlayer) scene.owner;
        start = thief.blockPosition();
        chest = start.south(2).above();
        helper.testInfo.addListener(this);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_dd_review_fixes", batch = "dd_square_rewind",
            timeoutTicks = GameTestPlacement.WAIT_TEST_TICKS + 100)
    public static void aChestDoesNotRecoverWhatDiverDownStoleAndGaveTheCaster(GameTestHelper helper) {
        GameTestPlacement.whenTicking(helper, 3, placement -> new DiverDownRewindGameTests(helper, placement).begin());
    }

    private void begin() {
        scene.unsummon();
        scene.look(0);
        caster = DiverDownWallsGameTests.serverPlayer(helper, "dd-rewind", GameType.SURVIVAL);
        caster.setNoGravity(true);
        caster.moveTo(start.east(3).getBottomCenter());
        scene.block(chest, Blocks.CHEST.defaultBlockState());
        container().setItem(0, new ItemStack(Items.DIAMOND, 5));
        count("mark", 5, 0, 0, 0);
        var square = new WholeWorldRequest.Square(helper.getLevel().dimension(), new ChunkPos(start), 1);
        var opened = WorldHistory.openWholeWorld(caster.server,
                WholeWorldRequest.of(DiverDownAddon.id("gametest_steal"), caster.getUUID(), square));
        helper.assertTrue(opened.opened(), "Square refused the mark: " + opened.refusal());
        mark = opened.session();
        helper.startSequence()
                .thenIdle(2)
                .thenExecute(this::steal)
                .thenWaitUntil(() -> helper.assertTrue(thief.getMainHandItem().is(Items.DIAMOND),
                        "Steal Item did not take the marked stack"))
                .thenExecute(() -> {
                    AbilityInput.keyRelease(KEY, thief);
                    count("stolen", 0, 5, 0, 0);
                })
                .thenIdle(2)
                .thenExecute(this::toss)
                .thenIdle(2)
                .thenExecute(this::take)
                .thenIdle(2)
                .thenExecute(this::zero)
                .thenIdle(1)
                .thenExecute(this::check)
                .thenSucceed();
    }

    private void steal() {
        helper.assertTrue(mark.playersReached().containsAll(List.of(thief.getUUID(), caster.getUUID()))
                        && mark.reaches(helper.getLevel().dimension(), new ChunkPos(chest)),
                "The square missed a player or the chest");
        var steal = scene.power.getAbility(DiverDownAddon.STEAL_ITEM_NAME);
        scene.expectPress(steal, "the marked chest");
        var buffering = BufferingState.clickOnly();
        AbilityInput.keyPress(KEY, steal, thief, null, InputMethod.HOLD, 0, buffering, steal.getAbilityId());
        helper.assertTrue(buffering.isActionSuccess, "Steal Item did not begin charging");
    }

    private void toss() {
        thief.moveTo(start.east().getBottomCenter());
        helper.assertTrue(thief.drop(true), "The thief did not drop the diamonds");
        count("thrown", 0, 0, 0, 5);
        gift = drops().getFirst();
        gift.setNoGravity(true);
        gift.setDeltaMovement(Vec3.ZERO);
    }

    private void take() {
        caster.moveTo(start.east().getBottomCenter());
        gift.setNoPickUpDelay();
        gift.playerTouch(caster);
        helper.assertTrue(gift.isRemoved(), "The caster did not pick up the gift");
    }

    private void zero() {
        count("before zero", 0, 0, 5, 0);
        helper.assertTrue(thief.blockPosition().equals(start.east()) && caster.blockPosition().equals(start.east()),
                "Both players must have moved since the mark");
        var request = RewindRequest.by(caster.getUUID()).leaving(caster.getUUID()).withoutWhatOthersGot();
        helper.assertTrue(WorldHistory.runAtSafePoint(caster.server, () -> {
            rewind = mark.prepareRewind(request);
            if (rewind.ready()) rewind.run();
        }), "The safe point refused the rewind");
    }

    private void check() {
        helper.assertTrue(rewind != null && rewind.committed(), "Square rewind failed: "
                + (rewind == null ? "not run" : rewind.refusal() + " " + rewind.status()));
        helper.assertTrue(rewind.summary().playersRestored() == 1 && current(thief).blockPosition().equals(start)
                        && current(caster).blockPosition().equals(start.east()),
                "Only the Diver Down user must go back");
        count("after zero", 0, 0, 5, 0);
    }

    private ChestBlockEntity container() {
        var block = helper.getLevel().getBlockEntity(chest);
        helper.assertTrue(block instanceof ChestBlockEntity, "Missing chest at " + chest);
        return (ChestBlockEntity) block;
    }

    private List<ItemEntity> drops() {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(chest).inflate(24),
                item -> item.isAlive() && item.getItem().is(Items.DIAMOND));
    }

    private static ServerPlayer current(ServerPlayer player) {
        return player.server.getPlayerList().getPlayer(player.getUUID());
    }

    private static int diamonds(ServerPlayer player) {
        int total = player.getEnderChestInventory().countItem(Items.DIAMOND);
        for (var slot : player.inventoryMenu.slots) {
            if (slot.getItem().is(Items.DIAMOND)) total += slot.getItem().getCount();
        }
        var cursor = player.containerMenu.getCarried();
        return total + (cursor.is(Items.DIAMOND) ? cursor.getCount() : 0);
    }

    private void count(String step, int stored, int stolen, int kept, int loose) {
        int box = container().countItem(Items.DIAMOND);
        int a = diamonds(current(thief));
        int b = diamonds(current(caster));
        int ground = drops().stream().mapToInt(item -> item.getItem().getCount()).sum();
        helper.assertTrue(box == stored && a == stolen && b == kept && ground == loose,
                step + ": chest=" + box + ", thief=" + a + ", caster=" + b + ", ground=" + ground);
    }

    private void close() {
        if (mark != null) mark.close();
        AbilityInput.keyRelease(KEY, thief);
        if (gift != null && !gift.isRemoved()) gift.discard();
        if (helper.getLevel().getBlockEntity(chest) instanceof ChestBlockEntity box) box.clearContent();
        if (caster != null && current(caster) != null) caster.server.getPlayerList().remove(current(caster));
        scene.close();
        StandUniqueness.releaseAll(thief.server, thief.getUUID());
        StandHolders.get(thief.server).setHeld(thief.getUUID(), null);
    }

    @Override public void testStructureLoaded(GameTestInfo test) {}
    @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { close(); }
}
