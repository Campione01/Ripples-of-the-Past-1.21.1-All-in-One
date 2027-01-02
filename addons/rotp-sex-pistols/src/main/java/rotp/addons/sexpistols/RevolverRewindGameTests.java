package rotp.addons.sexpistols;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.sexpistols.content.revolver.item.RevolverItem;
import rotp.addons.sexpistols.registry.SexPistolsItems;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;

@GameTestHolder(SexPistolsIds.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RevolverRewindGameTests implements GameTestListener {
    private final GameTestHelper helper;
    private final ServerLevel level;
    private final BlockPos start;
    private ServerPlayer caster;
    private ServerPlayer other;
    private ItemStack marked;
    private ItemStack closed;
    private ItemEntity drop;
    private WholeWorldSession session;
    private RewindTransaction rewind;

    private RevolverRewindGameTests(GameTestHelper helper) {
        this.helper = helper;
        level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        start = new ChunkPos(origin).getBlockAt(5, origin.getY() + 10, 8);
        helper.testInfo.addListener(this);
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty", batch = "revolver_rewind_toss",
            timeoutTicks = 60 + GameTestChunkTickets.WAIT_TICKS)
    public static void theCasterGetsTheTossedRevolverBackWithItsCylinderOpen(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> new RevolverRewindGameTests(h).mark(false));
    }

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty", batch = "revolver_rewind_pickup",
            timeoutTicks = 60 + GameTestChunkTickets.WAIT_TICKS)
    public static void theCasterKeepsTheOnlyRevolverWhenItsThrowerGoesBack(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> new RevolverRewindGameTests(h).mark(true));
    }

    private ServerPlayer player(String name, BlockPos pos) {
        ServerPlayer player = SexPistolsGameTests.makeCompatibleMockPlayer(helper, name);
        Vec3 at = pos.getBottomCenter();
        player.teleportTo(level, at.x, at.y, at.z, 0, 0);
        player.setNoGravity(true);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private void mark(boolean pickup) {
        caster = player("sp-caster", pickup ? start.east(5) : start);
        if (pickup) other = player("sp-thrower", start);
        ServerPlayer thrower = pickup ? other : caster;
        ItemStack gun = new ItemStack(SexPistolsItems.REVOLVER.get());
        thrower.setItemInHand(InteractionHand.MAIN_HAND, gun);
        SexPistolsItems.REVOLVER.get().toggleReloadMode(level, thrower, gun);
        helper.assertTrue(RevolverItem.switchSelectedChamber(level, thrower, gun, true)
                && RevolverItem.state(gun).reloadMode(), "The cylinder did not open and turn");
        marked = gun.copy();
        count("mark", pickup ? 0 : 1, pickup ? 1 : 0, 0);
        var square = new WholeWorldRequest.Square(level.dimension(), new ChunkPos(start), 1);
        var opened = WorldHistory.openWholeWorld(level.getServer(), WholeWorldRequest.of(
                SexPistolsIds.id("revolver_test"), caster.getUUID(), square));
        helper.assertTrue(opened.opened(), "Square refused the mark: " + opened.refusal());
        session = opened.session();
        helper.runAfterDelay(2, () -> toss(thrower));
        if (pickup) helper.runAfterDelay(4, this::pickUp);
        helper.runAfterDelay(6, this::zero);
        helper.runAfterDelay(7, this::check);
    }

    private void toss(ServerPlayer thrower) {
        helper.assertTrue(session.playersReached().contains(caster.getUUID())
                && session.playersReached().contains(thrower.getUUID()), "The square missed a player");
        helper.assertTrue(ItemStack.isSameItemSameComponents(thrower.getMainHandItem(), marked)
                && thrower.drop(false), "The thrower did not drop the open revolver");
        count("toss", 0, 0, 1);
        drop = drops().getFirst();
        drop.setNoGravity(true);
        drop.setDeltaMovement(Vec3.ZERO);
        closed = drop.getItem().copy();
        helper.assertTrue(!RevolverItem.state(closed).reloadMode()
                && RevolverItem.state(closed).selectedChamber() == RevolverItem.state(marked).selectedChamber(),
                "Tossing must close the cylinder without turning it");
    }

    private void pickUp() {
        other.moveTo(start.north(3).getBottomCenter());
        caster.moveTo(start.getBottomCenter());
        drop.setNoPickUpDelay();
        drop.playerTouch(caster);
        helper.assertTrue(drop.isRemoved() && ItemStack.isSameItemSameComponents(caster.getMainHandItem(), closed),
                "The caster did not pick up the closed revolver");
    }

    private void zero() {
        count("before zero", other == null ? 0 : 1, 0, other == null ? 1 : 0);
        if (other == null) {
            helper.assertTrue(drop.isAlive() && ItemStack.isSameItemSameComponents(drop.getItem(), closed),
                    "The tossed revolver must still lie outside the bag");
        }
        else {
            helper.assertTrue(other.blockPosition().equals(start.north(3)) && caster.blockPosition().equals(start),
                    "Both players must have left their marked positions");
        }
        RewindRequest request = RewindRequest.by(caster.getUUID()).leaving(caster.getUUID()).withoutWhatOthersGot();
        helper.assertTrue(WorldHistory.runAtSafePoint(level.getServer(), () -> {
            rewind = session.prepareRewind(request);
            if (rewind.ready()) rewind.run();
        }), "The safe point refused the rewind");
    }

    private void check() {
        helper.assertTrue(rewind != null && rewind.committed(), "Square rewind failed: "
                + (rewind == null ? "not run" : rewind.refusal() + " " + rewind.status()));
        helper.assertTrue(current(caster) == caster && caster.blockPosition().equals(start)
                && (other == null || current(other).blockPosition().equals(start)), "Only the thrower should go back");
        count("after zero", 1, 0, 0);
        ItemStack gun = caster.getMainHandItem();
        helper.assertTrue(ItemStack.isSameItemSameComponents(gun, other == null ? marked : closed),
                "Expected the " + (other == null ? "marked open" : "picked-up closed")
                        + " revolver, found " + RevolverItem.state(gun));
        helper.succeed();
    }

    private ServerPlayer current(ServerPlayer player) {
        return level.getServer().getPlayerList().getPlayer(player.getUUID());
    }

    private List<ItemEntity> drops() {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(start).inflate(24),
                item -> item.isAlive() && item.getItem().is(SexPistolsItems.REVOLVER.get()));
    }

    private int held(ServerPlayer player) {
        var revolver = SexPistolsItems.REVOLVER.get();
        int count = player.getEnderChestInventory().countItem(revolver);
        for (var slot : player.inventoryMenu.slots) {
            if (slot.getItem().is(revolver)) count += slot.getItem().getCount();
        }
        ItemStack cursor = player.containerMenu.getCarried();
        return count + (cursor.is(revolver) ? cursor.getCount() : 0);
    }

    private void count(String step, int expectedCaster, int expectedOther, int expectedLoose) {
        int kept = held(current(caster));
        int carried = other == null ? 0 : held(current(other));
        int loose = drops().stream().mapToInt(item -> item.getItem().getCount()).sum();
        helper.assertTrue(kept == expectedCaster && carried == expectedOther && loose == expectedLoose,
                step + ": caster=" + kept + ", other=" + carried + ", ground=" + loose);
    }

    private void close() {
        if (session != null) session.close();
        if (drop != null) drop.discard();
        var players = level.getServer().getPlayerList();
        if (other != null && current(other) != null) players.remove(current(other));
        if (caster != null && current(caster) != null) players.remove(current(caster));
    }

    @Override public void testStructureLoaded(GameTestInfo test) {}
    @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
}
