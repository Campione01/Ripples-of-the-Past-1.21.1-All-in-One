package rotp.addons.wired;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.wired.WiredBait.Spot;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(WiredAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WiredBaitGameTests {
    private static final BlockPos POT = new BlockPos(3, 3, 3);

    private WiredBaitGameTests() {}

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_bait")
    public static void looseBaitTracksAndResortsByExit(GameTestHelper helper) {
        withUser(helper, user -> {
            BlockPos pot = helper.absolutePos(POT);
            Item item = Items.DIAMOND_HOE;
            ItemEntity far = helper.spawnItem(item, Vec3.atCenterOf(POT.east(8)));
            ItemEntity near = helper.spawnItem(item, Vec3.atCenterOf(POT.east(4)));
            near.getItem().setDamageValue(7);
            ItemEntity inPot = helper.spawnItem(item, Vec3.atCenterOf(POT));
            ItemEntity wrong = helper.spawnItem(Items.IRON_HOE, Vec3.atCenterOf(POT.east(2)));
            List<Spot> spots = find(helper, user, item);
            Spot selected = new Spot(near, null);
            helper.assertTrue(spots.indexOf(selected) >= 0 && spots.indexOf(selected) < spots.indexOf(new Spot(far, null)),
                    "Damaged bait must match by item and precede the farther exit");
            helper.assertFalse(contains(spots, inPot) || contains(spots, wrong), "Pot and wrong item must not match");
            helper.assertTrue(selected.entityId().equals(near.getUUID()), "Item identity must survive movement");
            near.setPos(Vec3.atCenterOf(helper.absolutePos(POT.east(11))));
            spots = find(helper, user, item);
            helper.assertTrue(contains(spots, far) && spots.indexOf(selected) > spots.indexOf(new Spot(far, null))
                    && selected.position().equals(near.position().add(0, 0.2, 0)), "Moved item must keep its identity and resort");
            helper.assertTrue(selected.matches(helper.getLevel(), user, pot, new ItemStack(item)), "Valid moving bait lost");
            helper.assertFalse(selected.matches(helper.getLevel(), user, pot.west(96), new ItemStack(item)),
                    "An exit outside the search box stayed active");
            near.discard();
            helper.assertFalse(selected.matches(helper.getLevel(), user, pot, new ItemStack(item)), "Removed bait stayed active");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_bait")
    public static void equippedAndFramedBaitExcludeTheCaster(GameTestHelper helper) {
        withUser(helper, user -> {
            Item item = Items.TURTLE_HELMET;
            user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(item));
            var wearer = helper.spawnWithNoFreeWill(EntityType.HUSK, POT.east(5));
            wearer.setItemSlot(EquipmentSlot.HEAD, new ItemStack(item));
            BlockPos framePos = POT.east(8);
            helper.setBlock(framePos.north(), Blocks.STONE);
            ItemFrame frame = new ItemFrame(helper.getLevel(), helper.absolutePos(framePos), Direction.SOUTH);
            frame.setItem(new ItemStack(item), false);
            helper.getLevel().addFreshEntity(frame);
            skill(user, "holders", false);
            List<Spot> locked = find(helper, user, item);
            helper.assertFalse(contains(locked, wearer) || contains(locked, frame), "Locked holders exposed bait");
            skill(user, "holders", true);
            List<Spot> found = find(helper, user, item);
            helper.assertTrue(contains(found, wearer) && contains(found, frame) && !contains(found, user),
                    "Armor and frames must match, excluding the caster's hand");
            Spot spot = new Spot(frame, null);
            helper.assertTrue(spot.position().equals(frame.position().add(0, 0, 0.3))
                    && spot.hookPosition().equals(frame.position()), "Frame exit should project from the face");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_bait")
    public static void featherMatchesChickenLootWithoutKilling(GameTestHelper helper) {
        withUser(helper, user -> {
            var chicken = helper.spawnWithNoFreeWill(EntityType.CHICKEN, POT.east(6));
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, POT.east(9));
            StandPower power = StandPower.get(user);
            var skills = power.getCurTypeData();
            skills.setExp(125, power);
            helper.assertTrue(skills.unlockSkill(power, "wired_bait_holders") && skills.getExp() == 100,
                    "Holders must be available for 25 XP after starting with loose bait");
            helper.assertFalse(contains(find(helper, user, Items.FEATHER), chicken), "Locked mob drops exposed chicken");
            helper.assertTrue(skills.unlockSkill(power, "wired_bait_mob_drops") && skills.getExp() == 0,
                    "Mob drops must cost another 100 XP");
            List<Spot> found = find(helper, user, Items.FEATHER);
            helper.assertTrue(contains(found, chicken) && !contains(found, cow) && chicken.isAlive(),
                    "Only a living mob with feather in its loot table matches");
            Spot spot = new Spot(chicken, null);
            helper.assertTrue(spot.position().equals(chicken.position().add(0, chicken.getBbHeight() + 0.6, 0))
                    && spot.hookPosition().equals(chicken.position().add(0, chicken.getBbHeight() * 0.55, 0)),
                    "Living bait has separate portal and cable anchors");
        });
    }

    // R775 review rotp-wired W02: mob drops follow loose bait in the tree, yet found nothing until holders were learned.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_bait")
    public static void mobDropsWorkWithoutHolders(GameTestHelper helper) {
        withUser(helper, user -> {
            var chicken = helper.spawnWithNoFreeWill(EntityType.CHICKEN, POT.east(6));
            StandPower power = StandPower.get(user);
            var skills = power.getCurTypeData();
            skills.setExp(100, power);
            helper.assertTrue(skills.unlockSkill(power, "wired_bait_mob_drops") && !skills.isSkillUnlocked("wired_bait_holders"),
                    "Fixture: mob drops must be learnable straight after loose bait");
            helper.assertTrue(contains(find(helper, user, Items.FEATHER), chicken), "Mob drops without holders found no chicken");
        });
    }

    // R775 review rotp-wired N2: the exit over a container under a solid block lay inside that block.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_bait")
    public static void aCoveredContainerIsNoExit(GameTestHelper helper) {
        withUser(helper, user -> {
            Item item = Items.PRISMARINE_SHARD;
            BlockPos open = POT.east(4);
            BlockPos covered = POT.east(7);
            for (BlockPos pos : List.of(open, covered)) {
                helper.setBlock(pos, Blocks.BARREL);
                BarrelBlockEntity barrel = helper.getBlockEntity(pos);
                barrel.setItem(0, new ItemStack(item));
            }
            helper.setBlock(covered.above(), Blocks.BARREL);
            skill(user, "containers", true);
            List<Spot> found = find(helper, user, item);
            helper.assertTrue(found.contains(new Spot(null, helper.absolutePos(open)))
                    && !found.contains(new Spot(null, helper.absolutePos(covered))),
                    "A barrel under another barrel offered an exit inside the upper one");
        });
    }

    // R775 review rotp-wired W03: bait in a loaded chunk that does not tick entities opened an exit there, and a barb
    // that flew into such a chunk hung in the air, frozen.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_far", timeoutTicks = 600)
    public static void baitAndBarbsStayWhereEntitiesTick(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos anchor = helper.absolutePos(POT).offset(4096, 0, 0);
        ChunkPos ticking = new ChunkPos(anchor);
        BlockPos pot = new BlockPos(ticking.getMinBlockX() + 4, anchor.getY(), ticking.getMinBlockZ() + 8);
        BlockPos still = pot.east(20);
        level.setChunkForced(ticking.x, ticking.z, true);
        // the land takes its time, and a busy machine runs through all the ticks of the test before it is there
        ChunkPos.rangeClosed(ticking, 2).forEach(near -> level.getChunk(near.x, near.z));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(pot)
                        && level.getChunkSource().getChunkNow(ticking.x + 1, ticking.z) != null, "The far chunks are loading"))
                .thenExecute(() -> {
                    FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "WiredBaitFar"));
                    user.setPos(Vec3.atBottomCenterOf(helper.absolutePos(POT.south(2))));
                    level.addNewPlayer(user);
                    var owner = EntityType.COW.create(level);
                    try {
                        helper.assertFalse(level.isPositionEntityTicking(still), "Fixture: the next chunk ticks its entities");
                        PowerClass.STAND.attachGet(user).setStand(WiredAddon.WIRED.get());
                        Item item = Items.NAUTILUS_SHELL;
                        ItemEntity near = loose(level, pot.east(6), item);
                        ItemEntity far = loose(level, still, item);
                        List<Spot> spots = WiredBait.find(level, user, pot, new ItemStack(item));
                        helper.assertTrue(contains(spots, near) && !contains(spots, far)
                                && !new Spot(far, null).matches(level, user, pot, new ItemStack(item)),
                                "Bait where entities do not tick opened an exit");
                        near.discard();
                        far.discard();
                        owner.moveTo(Vec3.atBottomCenterOf(pot));
                        owner.setNoAi(true);
                        owner.setNoGravity(true);
                        helper.assertTrue(level.addFreshEntity(owner), "Fixture: the cow was not added");
                        WiredData data = WiredData.of(owner);
                        data.active(true);
                        WiredHook hook = new WiredHook(WiredAddon.HOOK.get(), level);
                        Vec3 mouth = owner.getEyePosition().subtract(0, 0.14, 0);
                        hook.cast(owner, 0, mouth, new Vec3(still.getX() + 0.5, mouth.y, mouth.z), false);
                        helper.assertTrue(level.addFreshEntity(hook), "Fixture: the barb was not added");
                        data.bind(0, hook);
                        for (int step = 0; step < 20 && hook.isAlive(); step++) {
                            hook.tick();
                        }
                        helper.assertTrue(hook.isRemoved(), "A barb flew on into a chunk that does not tick it");
                    } finally {
                        WiredData.of(owner).stop(owner);
                        owner.discard();
                        level.removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
                        level.setChunkForced(ticking.x, ticking.z, false);
                    }
                })
                .thenSucceed();
    }

    private static ItemEntity loose(ServerLevel level, BlockPos pos, Item item) {
        ItemEntity drop = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, new ItemStack(item), 0, 0, 0);
        drop.setNoGravity(true);
        level.addFreshEntity(drop);
        return drop;
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_bait")
    public static void spawnEggSwitchesExclusivelyToItsSpecies(GameTestHelper helper) {
        withUser(helper, user -> {
            var sheep = helper.spawnWithNoFreeWill(EntityType.SHEEP, POT.east(5));
            var pig = helper.spawnWithNoFreeWill(EntityType.PIG, POT.east(6));
            Item egg = Items.SHEEP_SPAWN_EGG;
            ItemEntity drop = helper.spawnItem(egg, Vec3.atCenterOf(POT.east(7)));
            StandPower power = StandPower.get(user);
            var skills = power.getCurTypeData();
            skills.setExp(125, power);
            List<Spot> loose = find(helper, user, egg);
            helper.assertTrue(contains(loose, drop) && !contains(loose, sheep),
                    "The untrained egg is an ordinary physical item");
            helper.assertTrue(skills.unlockSkill(power, "wired_bait_mob_drops")
                    && skills.unlockSkill(power, "wired_bait_eggs") && skills.getExp() == 0,
                    "Survival users should unlock spawn eggs after mob drops for 25 XP");
            List<Spot> found = find(helper, user, egg);
            helper.assertTrue(contains(found, sheep) && !contains(found, pig) && !contains(found, drop),
                    "A trained spawn egg must select only its own species");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_bait")
    public static void aSpectatorCannotOpenOrKeepAnExit(GameTestHelper helper) {
        withUser(helper, user -> {
            ServerLevel level = helper.getLevel();
            FakePlayer other = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "WiredWitness"));
            other.setPos(Vec3.atBottomCenterOf(helper.absolutePos(POT.east(5))));
            level.addNewPlayer(other);
            try {
                other.setGameMode(GameType.SURVIVAL);
                Item item = Items.SPYGLASS;
                other.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(item));
                skill(user, "holders", true);
                Spot spot = new Spot(other, null);
                helper.assertTrue(find(helper, user, item).contains(spot), "The living holder was not found");
                other.setGameMode(GameType.SPECTATOR);
                helper.assertTrue(other.isSpectator() && !find(helper, user, item).contains(spot)
                        && !spot.matches(level, user, helper.absolutePos(POT), new ItemStack(item)),
                        "A spectator still attracted a link or kept a moving exit");
            } finally {
                level.removePlayerImmediately(other, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_bait")
    public static void mobDropsIncludeNestedTablesAndItemTags(GameTestHelper helper) {
        withUser(helper, user -> {
            var sheep = helper.spawnWithNoFreeWill(EntityType.SHEEP, POT.east(5));
            sheep.setSheared(false);
            var creeper = helper.spawnWithNoFreeWill(EntityType.CREEPER, POT.east(7));
            skill(user, "mob_drops", true);
            helper.assertTrue(contains(find(helper, user, Items.MUTTON), sheep),
                    "The wool table did not pass through to the sheep's mutton");
            helper.assertTrue(contains(find(helper, user, Items.MUSIC_DISC_CAT), creeper),
                    "An item from the creeper's music disc tag was not recognized");
            helper.assertFalse(contains(find(helper, user, Items.MUTTON), creeper),
                    "A creeper matched a sheep's drops");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_bait")
    public static void inventoryBaitNeedsTheInventorySkill(GameTestHelper helper) {
        withUser(helper, user -> {
            var villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, POT.east(7));
            Item item = Items.RABBIT_HIDE;
            villager.getInventory().setItem(2, new ItemStack(item));
            FakePlayer other = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "WiredCarrier"));
            other.setPos(Vec3.atBottomCenterOf(helper.absolutePos(POT.east(10))));
            helper.getLevel().addNewPlayer(other);
            try {
                other.getInventory().setItem(12, new ItemStack(item));
                skill(user, "holders", true);
                skill(user, "inventories", false);
                List<Spot> locked = find(helper, user, item);
                helper.assertFalse(contains(locked, villager) || contains(locked, other), "Holders alone exposed bag contents");
                skill(user, "inventories", true);
                List<Spot> found = find(helper, user, item);
                helper.assertTrue(contains(found, villager) && contains(found, other), "Carrier or player bag was not found");
                villager.getInventory().clearContent();
                helper.assertFalse(new Spot(villager, null).matches(helper.getLevel(), user, helper.absolutePos(POT),
                        new ItemStack(item)), "Cleared bag retained an exit");
            } finally {
                helper.getLevel().removePlayerImmediately(other, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_bait")
    public static void containerBaitSearchesBlocksAndVehicles(GameTestHelper helper) {
        withUser(helper, user -> {
            Item item = Items.AMETHYST_SHARD;
            BlockPos barrelPos = POT.east(4);
            helper.setBlock(barrelPos, Blocks.BARREL);
            BarrelBlockEntity barrel = helper.getBlockEntity(barrelPos);
            barrel.setItem(5, new ItemStack(item));
            MinecartChest cart = helper.spawn(EntityType.CHEST_MINECART, POT.east(7));
            cart.setItem(3, new ItemStack(item));
            BlockPos unopened = POT.south(8);
            helper.setBlock(unopened, Blocks.CHEST);
            ChestBlockEntity chest = helper.getBlockEntity(unopened);
            chest.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON, 22L);
            MinecartChest sealed = helper.spawn(EntityType.CHEST_MINECART, POT.south(5));
            sealed.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
            BlockPos block = helper.absolutePos(barrelPos);
            Spot target = new Spot(null, block);
            skill(user, "containers", false);
            List<Spot> locked = find(helper, user, item);
            helper.assertFalse(locked.contains(target) || contains(locked, cart), "Containers exposed bait before unlock");
            skill(user, "containers", true);
            List<Spot> found = find(helper, user, item);
            helper.assertTrue(found.contains(target) && contains(found, cart), "Block and vehicle containers must both match");
            helper.assertTrue(target.matches(helper.getLevel(), user, helper.absolutePos(POT), new ItemStack(item)),
                    "A valid loaded block failed revalidation");
            helper.assertTrue(chest.getLootTable() == null && sealed.getLootTable() == null,
                    "Container bait skipped the slots of unopened chests or minecarts");
            helper.assertTrue(target.position().equals(Vec3.atBottomCenterOf(block).add(0, 1.6, 0))
                    && target.hookPosition().equals(Vec3.atCenterOf(block)), "Incorrect container anchors");
            barrel.clearContent();
            helper.assertFalse(target.matches(helper.getLevel(), user, helper.absolutePos(POT), new ItemStack(item)),
                    "Emptied barrel retained an exit");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_bait")
    public static void enderBaitUsesOnlyTheCastersEnderInventory(GameTestHelper helper) {
        withUser(helper, user -> {
            BlockPos pos = POT.east(4);
            helper.setBlock(pos, Blocks.ENDER_CHEST);
            Spot target = new Spot(null, helper.absolutePos(pos));
            Item item = Items.ECHO_SHARD;
            skill(user, "containers", true);
            skill(user, "ender_chests", true);
            user.getInventory().setItem(12, new ItemStack(item));
            helper.assertFalse(find(helper, user, item).contains(target), "Ordinary inventory opened an ender exit");
            user.getEnderChestInventory().setItem(4, new ItemStack(item));
            helper.assertTrue(find(helper, user, item).contains(target), "Caster's ender storage must activate a loaded chest");
            skill(user, "ender_chests", false);
            helper.assertFalse(target.matches(helper.getLevel(), user, helper.absolutePos(POT), new ItemStack(item)),
                    "Locked ender storage remained available through ordinary container skill");
        });
    }

    private static void withUser(GameTestHelper helper, Consumer<FakePlayer> test) {
        helper.runAfterDelay(1, () -> {
            ServerLevel level = helper.getLevel();
            FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "WiredBait"));
            user.setPos(Vec3.atBottomCenterOf(helper.absolutePos(POT.south(2))));
            level.addNewPlayer(user);
            try {
                user.setGameMode(GameType.SURVIVAL);
                PowerClass.STAND.attachGet(user).setStand(WiredAddon.WIRED.get());
                test.accept(user);
            } finally {
                level.removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            }
            helper.succeed();
        });
    }

    private static void skill(FakePlayer user, String path, boolean unlocked) {
        StandPower.get(user).getCurTypeData()._setSkillUnlocked("wired_bait_" + path, unlocked, false);
    }

    private static List<Spot> find(GameTestHelper helper, FakePlayer user, Item item) {
        return WiredBait.find(helper.getLevel(), user, helper.absolutePos(POT), new ItemStack(item));
    }

    private static boolean contains(List<Spot> spots, Entity entity) {
        return spots.contains(new Spot(entity, null));
    }
}
