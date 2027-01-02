package rotp.addons.sugarmountain;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;

@GameTestHolder(SugarMountainAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpringRewindGameTests implements GameTestListener {
    private final GameTestHelper h;
    private final BlockPos pool;
    private final ServerPlayer player;
    private WholeWorldSession mark;
    private RewindTransaction rewind;

    private SpringRewindGameTests(GameTestHelper h) {
        this.h = h;
        pool = SpringTrialGameTests.source(h).pos().above();
        var seed = SpringTrialGameTests.visitor(h, "Offerer");
        // A square records players on the server list.
        player = seed.server.getPlayerList().respawn(seed, true, Entity.RemovalReason.CHANGED_DIMENSION);
        player.connection.player = player;
        h.testInfo.addListener(this);
        player.teleportTo(h.getLevel(), pool.getX() + 0.5, pool.getY(), pool.getZ() + 0.5, 0, 90);
    }

    @GameTest(template = "empty", batch = "sugar_rewind")
    public static void theSpringAloneReturnsWhatTheVisitorThrewAfterTheMark(GameTestHelper h) {
        new SpringRewindGameTests(h).offer();
    }

    private void offer() {
        var level = h.getLevel();
        level.setBlockAndUpdate(pool.below(), Blocks.STONE.defaultBlockState());
        h.assertTrue(PortableSpring.plant(player, pool.below()), "The spring was not planted");
        player.getInventory().setItem(0, new ItemStack(Items.PAPER));
        var square = new WholeWorldRequest.Square(level.dimension(), new ChunkPos(pool), 1);
        var opened = WorldHistory.openWholeWorld(player.server, WholeWorldRequest.of(
                SugarMountainAddon.id("spring_test"), player.getUUID(), square));
        h.assertTrue(opened.opened(), "The square was refused: " + opened.refusal());
        mark = opened.session();
        h.runAfterDelay(1, () -> {
            h.assertTrue(mark.playersReached().contains(player.getUUID()), "The visitor was outside the mark");
            player.setXRot(90);
            h.assertTrue(player.drop(true) && player.getMainHandItem().isEmpty()
                    && outsideOffer(Items.PAPER) == 1, "The visitor did not throw one sheet");
        });
        // Let the throw be recorded before it lands and the spring takes it on a later tick.
        h.runAfterDelay(12, this::zero);
    }

    private void zero() {
        CompoundTag offer = SpringTrial.offering(player);
        h.assertTrue(offer != null && offer.getBoolean("Portable") && SpringTrial.source(offer).pos().equals(pool),
                "The thrown sheet never reached the spring");
        int answer = offer.getInt("Answer");
        ItemStack original = SpringTrial.choice(player, offer, answer);
        ItemStack reward = SpringTrial.choice(player, offer, 3 - answer);
        h.assertTrue(original.is(Items.PAPER) && original.getCount() == 1 && reward.is(Items.EMERALD)
                && reward.getCount() >= 3 && reward.getCount() <= 5 && outsideOffer(Items.PAPER) == 0
                && outsideOffer(Items.EMERALD) == 0 && SunsetLedger.outstanding(player) == 0,
                "Before zero the spring alone must hold the paper and show the treasure");
        CompoundTag question = offer.copy();
        h.assertTrue(WorldHistory.runAtSafePoint(player.server, () -> {
            rewind = mark.prepareRewind(RewindRequest.by(player.getUUID()).leaving(player.getUUID()).withoutWhatOthersGot());
            if (rewind.ready()) rewind.run();
        }), "Could not queue the rewind");
        h.runAfterDelay(1, () -> {
            h.assertTrue(rewind != null && rewind.committed() && player.server.getPlayerList().getPlayer(player.getUUID()) == player,
                    "The square did not rewind leaving the visitor in place");
            h.assertTrue(question.equals(player.getExistingDataOrNull(SpringTrial.OFFER)), "Zero changed the question");
            int paidBack = outsideOffer(Items.PAPER);
            int paidEarly = outsideOffer(Items.EMERALD);
            int debt = SunsetLedger.outstanding(player);
            h.assertTrue(SpringTrial.answer(player, answer, question.getUUID("Id")) && !player.hasData(SpringTrial.OFFER),
                    "The spring did not settle the original question");
            int paper = outsideOffer(Items.PAPER);
            int emeralds = outsideOffer(Items.EMERALD);
            h.assertTrue(paidBack == 0 && paidEarly == 0 && debt == 0 && paper == 1 && emeralds == reward.getCount()
                    && player.getInventory().countItem(Items.PAPER) == 1 && player.getInventory().countItem(Items.EMERALD) == emeralds
                    && SunsetLedger.outstanding(player) == emeralds,
                    "Outside the offering, paper/emeralds before and after answering: " + paidBack + "/" + paidEarly
                            + " -> " + paper + "/" + emeralds + ", expected 0/0 -> 1/" + reward.getCount());
            h.succeed();
        });
    }

    private int outsideOffer(Item item) {
        int count = player.getEnderChestInventory().countItem(item);
        for (var slot : player.inventoryMenu.slots) if (slot.getItem().is(item)) count += slot.getItem().getCount();
        ItemStack cursor = player.containerMenu.getCarried();
        if (cursor.is(item)) count += cursor.getCount();
        for (ItemEntity drop : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pool).inflate(8), Entity::isAlive)) {
            if (drop.getItem().is(item)) count += drop.getItem().getCount();
        }
        return count;
    }

    private void close() {
        if (mark != null) mark.close();
        for (PortableSpring spring : h.getLevel().getEntitiesOfClass(PortableSpring.class, new AABB(pool))) spring.discard();
        var players = player.server.getPlayerList();
        var visitor = players.getPlayer(player.getUUID());
        if (visitor != null) {
            for (ItemStack stack : visitor.getInventory().items) {
                if (SunsetLedger.owned(visitor, stack)) SunsetLedger.purchase(visitor, stack, stack.getCount(), ItemStack.EMPTY);
            }
            players.remove(visitor);
        }
    }

    @Override public void testStructureLoaded(GameTestInfo test) {}
    @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
}
