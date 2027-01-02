package rotp.addons.harvest.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.harvest.HarvestAddon;
import rotp.addons.harvest.ability.HarvestCommandAbility.Command;
import rotp.addons.harvest.entity.HarvestMemberEntity;
import rotp.addons.harvest.entity.HarvestMemberMode;
import rotp.addons.harvest.entity.HarvestStandEntity;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(HarvestAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HarvestRewindGameTests implements GameTestListener {
    private final GameTestHelper helper;
    private final ServerLevel level;
    private final BlockPos start;
    private final AABB area;
    private ServerPlayer owner;
    private ServerPlayer caster;
    private HarvestStandEntity stand;
    private HarvestMemberEntity carrier;
    private ItemEntity drop;
    private WholeWorldSession session;
    private RewindTransaction rewind;

    private HarvestRewindGameTests(GameTestHelper helper) {
        this.helper = helper;
        level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        start = new ChunkPos(origin).getBlockAt(4, origin.getY() + 10, 8);
        area = new AABB(start).inflate(24);
        helper.testInfo.addListener(this);
    }

    @GameTest(template = "empty", batch = "harvest_square_rewind", timeoutTicks = 200)
    public static void aMemberCollectsTheMarkedStackOnlyOnceWhenItsOwnerGoesBack(GameTestHelper helper) {
        HarvestRewindGameTests scene = new HarvestRewindGameTests(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(scene.level.isPositionEntityTicking(scene.start),
                        "Harvest's chunk did not start ticking"))
                .thenExecute(scene::players)
                .thenExecute(scene::summon)
                .thenWaitUntil(scene::swarmReady)
                .thenExecute(() -> scene.mark(false))
                .thenIdle(2)
                .thenExecute(() -> scene.search(false))
                .thenWaitUntil(scene::collected)
                .thenExecute(scene::zero)
                .thenIdle(1)
                .thenExecute(() -> scene.check("after zero", false))
                .thenIdle(2)
                .thenExecute(() -> scene.check("two ticks later", false))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "harvest_delivery_rewind", timeoutTicks = 200)
    public static void theCasterKeepsTheDeliveredStackOnlyOnceWhenItsOwnerGoesBack(GameTestHelper helper) {
        delivery(helper, false);
    }

    @GameTest(template = "empty", batch = "harvest_bag_rewind", timeoutTicks = 200)
    public static void theDeliveredStackDoesNotReturnToTheBagItCameFrom(GameTestHelper helper) {
        delivery(helper, true);
    }

    private static void delivery(GameTestHelper helper, boolean fromBag) {
        HarvestRewindGameTests scene = new HarvestRewindGameTests(helper);
        var sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(scene.level.isPositionEntityTicking(scene.start),
                        "Harvest's chunk did not start ticking"))
                .thenExecute(scene::players)
                .thenExecute(scene::summon)
                .thenWaitUntil(scene::swarmReady)
                .thenExecute(() -> scene.mark(fromBag))
                .thenIdle(2);
        if (fromBag) sequence.thenExecute(scene::throwStack).thenIdle(2);
        sequence.thenExecute(() -> scene.search(fromBag))
                .thenWaitUntil(scene::collected)
                .thenExecute(() -> scene.carrier.moveTo(scene.owner.position()))
                .thenWaitUntil(() -> helper.assertTrue(scene.carrier.getMode() == HarvestMemberMode.SEARCH,
                        "The member did not return the marked stack"))
                .thenExecute(scene::pickUpDelivery)
                .thenExecute(scene::zero)
                .thenIdle(1)
                .thenExecute(() -> scene.check("after zero", true))
                .thenIdle(2)
                .thenExecute(() -> scene.check("two ticks later", true))
                .thenSucceed();
    }

    private ServerPlayer online(BlockPos pos) {
        ServerPlayer seed = HarvestWallsGameTests.makeServerPlayer(level, pos);
        // A square samples the server's player list, not just the players added to the level.
        ServerPlayer player = level.getServer().getPlayerList().respawn(seed, true, Entity.RemovalReason.CHANGED_DIMENSION);
        player.connection.player = player;
        Vec3 at = pos.getBottomCenter();
        player.teleportTo(level, at.x, at.y, at.z, 0, 0);
        player.setNoGravity(true);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private void players() {
        owner = online(start);
        caster = online(start.north(5));
        StandPower power = PowerClass.STAND.attachGet(owner);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(HarvestAddon.HARVEST_STAND.get()))
                .status() == StandPowerTransitions.Status.APPLIED, "Could not grant Harvest");
    }

    private void summon() {
        StandPower power = StandPower.get(owner);
        helper.assertTrue(HarvestAddon.HARVEST_STAND.get().summon(owner, power)
                && power.getSummonedStandEntity() instanceof HarvestStandEntity, "Could not summon Harvest");
        stand = (HarvestStandEntity) power.getSummonedStandEntity();
    }

    private List<HarvestMemberEntity> members() {
        return level.getEntitiesOfClass(HarvestMemberEntity.class, area,
                member -> member.isAlive() && member.isOwnedBy(owner.getUUID()) && member.isBoundTo(stand.getUUID()));
    }

    // Members already out at the mark go with their Stand. A later spawn gets its own removal.
    private void swarmReady() {
        helper.assertTrue(members().size() == HarvestStandEntity.MEMBER_CAP, "Harvest is still spawning");
    }

    private void mark(boolean fromBag) {
        ItemStack stack = new ItemStack(Items.AMETHYST_SHARD, 3);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putUUID("HarvestSearch", owner.getUUID()));
        if (fromBag) {
            owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
        } else {
            Vec3 at = start.east(8).getBottomCenter();
            drop = new ItemEntity(level, at.x, at.y, at.z, stack);
            drop.setNoGravity(true);
            drop.setDeltaMovement(Vec3.ZERO);
            helper.assertTrue(level.addFreshEntity(drop), "Could not lay the stack down");
        }
        count("mark", fromBag ? 0 : 3, 0, 0, fromBag ? 3 : 0);
        var square = new WholeWorldRequest.Square(level.dimension(), new ChunkPos(start), 1);
        var opened = WorldHistory.openWholeWorld(level.getServer(),
                WholeWorldRequest.of(HarvestAddon.id("gametest_search"), caster.getUUID(), square));
        helper.assertTrue(opened.opened(), "Square refused the mark: " + opened.refusal());
        session = opened.session();
    }

    private void throwStack() {
        helper.assertTrue(owner.drop(true), "The owner could not throw the three shards");
        drop = drops().stream().filter(item -> item.getOwner() == owner).findFirst().orElseThrow();
        drop.setPos(start.east(8).getBottomCenter());
        drop.setNoGravity(true);
        drop.setDeltaMovement(Vec3.ZERO);
        count("after the throw", 3, 0, 0);
    }

    private void search(boolean fromBag) {
        helper.assertTrue(session.playersReached().containsAll(List.of(owner.getUUID(), caster.getUUID()))
                && session.beings().stream().anyMatch(being -> being.id().equals(drop.getUUID())
                        && (being.then() == null) == fromBag), "The square did not record the expected source");
        owner.moveTo(start.south(3).getBottomCenter());
        stand.executeCommand(Command.SEARCH, owner);
        carrier = members().get(0);
        carrier.setNoGravity(true);
        carrier.setNoAi(true);
        carrier.moveTo(drop.position());
        carrier.setDeltaMovement(Vec3.ZERO);
        carrier.assignSearchTarget(drop.getUUID());
    }

    private void collected() {
        helper.assertTrue(carrier.getMode() == HarvestMemberMode.RETURN_ITEM,
                "The assigned member did not collect the marked stack");
        helper.assertTrue(drop.isRemoved() && held(carrier) == 3 && owner.blockPosition().equals(start.south(3)),
                "The member must carry the marked stack away from its displaced owner");
        count("collected", 0, 3, 0);
    }

    private void pickUpDelivery() {
        count("delivered", 3, 0, 0);
        ItemEntity delivery = drops().getFirst();
        helper.assertTrue(delivery.getPersistentData().getBoolean(HarvestMemberEntity.RETURNED_ITEM_TAG),
                "The loose stack did not come from the member");
        caster.moveTo(delivery.position());
        delivery.playerTouch(caster);
        count("picked up before zero", 0, 0, 3);
    }

    private void zero() {
        RewindRequest request = RewindRequest.by(caster.getUUID()).leaving(caster.getUUID())
                .withoutWhatOthersGot();
        helper.assertTrue(WorldHistory.runAtSafePoint(level.getServer(), () -> {
            rewind = session.prepareRewind(request);
            if (rewind.ready()) rewind.run();
        }), "The safe point refused the rewind");
    }

    private void check(String step, boolean delivered) {
        helper.assertTrue(rewind != null && rewind.committed(), "Square rewind failed: "
                + (rewind == null ? "not run" : rewind.refusal() + " " + rewind.status()));
        helper.assertTrue(rewind.summary().playersRestored() == 1 && current(owner).blockPosition().equals(start),
                "Only the Harvest owner must go back");
        count(step, delivered ? 0 : 3, 0, delivered ? 3 : 0);
        Entity original = level.getEntity(drop.getUUID());
        if (delivered) {
            helper.assertTrue(original == null, step + ": the delivered stack returned too");
        } else {
            helper.assertTrue(original instanceof ItemEntity item && item.isAlive() && shards(item.getItem()) == 3
                    && ItemStack.isSameItemSameComponents(item.getItem(), drop.getItem()),
                    step + ": the original marked stack did not return");
        }
    }

    private static int held(LivingEntity entity) {
        return shards(entity.getMainHandItem()) + shards(entity.getOffhandItem());
    }

    private static int shards(ItemStack stack) {
        return stack.is(Items.AMETHYST_SHARD) ? stack.getCount() : 0;
    }

    private List<ItemEntity> drops() {
        return level.getEntitiesOfClass(ItemEntity.class, area, item -> item.isAlive() && shards(item.getItem()) > 0);
    }

    private ServerPlayer current(ServerPlayer player) {
        return level.getServer().getPlayerList().getPlayer(player.getUUID());
    }

    private void count(String step, int expectedLoose, int expectedHeld, int expectedCaster) {
        count(step, expectedLoose, expectedHeld, expectedCaster, 0);
    }

    private void count(String step, int expectedLoose, int expectedHeld, int expectedCaster, int expectedOwner) {
        int loose = drops().stream().mapToInt(item -> shards(item.getItem())).sum();
        int carried = level.getEntitiesOfClass(HarvestMemberEntity.class, area, Entity::isAlive).stream()
                .mapToInt(HarvestRewindGameTests::held).sum();
        int stands = level.getEntitiesOfClass(HarvestStandEntity.class, area, Entity::isAlive).stream()
                .mapToInt(HarvestRewindGameTests::held).sum();
        int user = current(owner).getInventory().countItem(Items.AMETHYST_SHARD);
        int other = current(caster).getInventory().countItem(Items.AMETHYST_SHARD);
        helper.assertTrue(loose == expectedLoose && carried == expectedHeld && stands == 0 && user == expectedOwner
                        && other == expectedCaster,
                step + ": ground=" + loose + ", members=" + carried + ", Stands=" + stands
                        + ", owner=" + user + ", caster=" + other);
    }

    private void remove(ServerPlayer player) {
        if (player == null || current(player) == null) return;
        ServerPlayer online = current(player);
        StandPower power = StandPower.get(online);
        if (power != null && power.isSummoned()) HarvestAddon.HARVEST_STAND.get().forceUnsummon(online, power);
        level.getServer().getPlayerList().remove(online);
        StandUniqueness.releaseAll(level.getServer(), player.getUUID());
        StandHolders.get(level.getServer()).setHeld(player.getUUID(), null);
    }

    private void close() {
        if (session != null) session.close();
        remove(owner);
        remove(caster);
        if (drop != null) {
            drops().stream().filter(item -> ItemStack.isSameItemSameComponents(item.getItem(), drop.getItem()))
                    .forEach(ItemEntity::discard);
        }
    }

    @Override public void testStructureLoaded(GameTestInfo info) {}
    @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
    @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
    @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) { close(); }
}
