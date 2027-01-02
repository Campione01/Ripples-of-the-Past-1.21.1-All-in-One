package rotp.addons.d4c;

import static rotp.addons.d4c.D4CCorpseUniquenessGameTests.enforced;
import static rotp.addons.d4c.D4CDeathRescueGameTests.fallen;
import static rotp.addons.d4c.D4CDeathRescueGameTests.layDown;
import static rotp.addons.d4c.D4CDeathRescueGameTests.onTheGround;

import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.UnaryOperator;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;

/** What holds an original and goes, or is emptied, without a drop of its own does not take it out of the world. */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CGoneHolderGameTests {
    private static final Vec3 HOLDER = new Vec3(1.5D, 2.0D, 1.5D);
    private static final Vec3 PLAYER = new Vec3(3.5D, 2.0D, 1.5D);
    private static final BlockPos WALL = new BlockPos(2, 2, 4);

    private D4CGoneHolderGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_gone_frame")
    public static void aFrameLetsItsPartFallHoweverItIsEmptied(GameTestHelper helper) {
        emptied(helper, false, GameType.SURVIVAL, (frame, player) -> frame.kill());
        emptied(helper, true, GameType.SURVIVAL, (frame, player) -> frame.kill());
        emptied(helper, false, GameType.CREATIVE, (frame, player) -> {
            player.attack(frame);
            helper.assertTrue(!frame.isRemoved() && frame.getItem().isEmpty(), "the blow did not empty the frame alone");
        });
        // What drops its part itself drops it once.
        emptied(helper, false, GameType.SURVIVAL, (frame, player) -> player.attack(frame));
        helper.succeed();
    }

    private static void emptied(GameTestHelper helper, boolean glowing, GameType mode, BiConsumer<ItemFrame, ServerPlayer> end) {
        enforced(helper, registry -> {
            Item leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-frame-blow", PLAYER);
            player.setGameMode(mode);
            helper.setBlock(WALL, Blocks.STONE);
            BlockPos at = helper.absolutePos(WALL.north());
            ItemFrame frame = glowing ? new GlowItemFrame(helper.getLevel(), at, Direction.NORTH)
                    : new ItemFrame(helper.getLevel(), at, Direction.NORTH);
            try {
                helper.assertTrue(helper.getLevel().addFreshEntity(frame), "setup: the frame does not hang");
                frame.setItem(original(helper, frame, leg));
                D4CCorpseEvents.ask(frame);
                UUID token = registry.entry(leg).token();
                helper.assertTrue(frame.getUUID().equals(registry.entry(leg).holder()), "setup: the part is not booked to the frame");
                end.accept(frame, player);
                onTheGround(helper, frame, 1);
                helper.assertTrue(token.equals(registry.entry(leg).token()), "another part fell than the frame had");
            }
            finally {
                frame.discard();
                fallen(frame).forEach(Entity::discard);
                helper.setBlock(WALL, Blocks.AIR);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_gone_display")
    public static void anItemDisplayRemovedLaysItsPartDown(GameTestHelper helper) {
        enforced(helper, registry -> {
            Item leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var display = helper.spawn(EntityType.ITEM_DISPLAY, HOLDER);
            try {
                display.getSlot(0).set(original(helper, display, leg));
                display.kill();
                onTheGround(helper, display, 1);
            }
            finally {
                display.discard();
                fallen(display).forEach(Entity::discard);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_gone_donkey")
    public static void aDiscardedPackAnimalLaysDownWhatItsChestHolds(GameTestHelper helper) {
        enforced(helper, registry -> {
            Item leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var donkey = helper.spawnWithNoFreeWill(EntityType.DONKEY, HOLDER);
            try {
                donkey.getSlot(499).set(new ItemStack(Items.CHEST));
                donkey.getInventory().setItem(1, original(helper, donkey, leg));
                D4CCorpseStorage.beforeMobileSave(donkey);
                helper.assertTrue(registry.entry(leg).holderKind() == HolderKind.CONTAINER, "setup: the part is not booked to the chest");
                donkey.discard();
                onTheGround(helper, donkey, 1);
            }
            finally {
                donkey.discard();
                fallen(donkey).forEach(Entity::discard);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_gone_sand")
    public static void suspiciousSandDugUpLetsThePartInItFall(GameTestHelper helper) {
        enforced(helper, registry -> {
            Item arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
            var level = helper.getLevel();
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-digger", HOLDER);
            BlockPos at = helper.absolutePos(WALL);
            level.setBlockAndUpdate(at.below(), Blocks.SANDSTONE.defaultBlockState());
            level.setBlockAndUpdate(at, Blocks.SUSPICIOUS_SAND.defaultBlockState());
            try {
                var ground = (BrushableBlockEntity) level.getBlockEntity(at);
                var data = ground.saveWithoutMetadata(level.registryAccess());
                data.put("item", registry.issueArchaeology(arm, level, at).save(level.registryAccess()));
                ground.loadWithComponents(data, level.registryAccess());
                helper.assertTrue(ground.getItem().is(arm), "setup: the arm is not in the sand");
                helper.assertTrue(player.gameMode.destroyBlock(at) && level.isEmptyBlock(at), "setup: the sand is still there");
                onTheGround(helper, player, 1);
            }
            finally {
                level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(at.below(), Blocks.AIR.defaultBlockState());
                fallen(player).forEach(Entity::discard);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_gone_peaceful")
    public static void aMobThatPeacefulTakesLaysDownAPartThatWaits(GameTestHelper helper) {
        takenByPeaceful(helper, part -> part);
        takenByPeaceful(helper, D4CGoneHolderGameTests::boxed);
        helper.succeed();
    }

    private static void takenByPeaceful(GameTestHelper helper, UnaryOperator<ItemStack> packed) {
        enforced(helper, registry -> {
            Item leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var level = helper.getLevel();
            var before = level.getDifficulty();
            ServerPlayer owner = D4CCorpseTestPlayers.silent(helper, "d4c-gone-owner", PLAYER);
            var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, HOLDER);
            try {
                // Packed away where the owner's scan does not see it, then the owner logs out.
                owner.getInventory().setItem(0, new ItemStack(leg));
                D4CCorpseEvents.scan(owner);
                ItemStack part = owner.getInventory().removeItemNoUpdate(0);
                D4CCorpseEvents.scan(owner);
                owner.discard();
                zombie.setItemInHand(InteractionHand.MAIN_HAND, packed.apply(part));
                zombie.tick();
                var entry = registry.entry(leg);
                helper.assertTrue(entry.pendingConfirmation() && owner.getUUID().equals(entry.holder())
                        && registry.placeIsSilent(part, level.getServer()), "setup: the part does not wait for its owner");
                level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
                zombie.checkDespawn();
                var lying = fallen(zombie);
                helper.assertTrue(zombie.isRemoved() && lying.size() == 1 && lying.getFirst().getItem().is(leg)
                        && registry.activeStack(lying.getFirst().getItem()), "the part went with the zombie: " + lying);
            }
            finally {
                level.getServer().setDifficulty(before, true);
                zombie.discard();
                fallen(zombie).forEach(Entity::discard);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_gone_copy")
    public static void aBodyThatIsOnlyACopyLaysNothingDown(GameTestHelper helper) {
        for (boolean packedAway : new boolean[] {false, true}) {
            besideItsCopy(helper, packedAway, part -> part);
            besideItsCopy(helper, packedAway, D4CGoneHolderGameTests::boxed);
        }
        helper.succeed();
    }

    private static void besideItsCopy(GameTestHelper helper, boolean packedAway, UnaryOperator<ItemStack> packed) {
        enforced(helper, registry -> {
            Item leg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var level = helper.getLevel();
            ServerPlayer owner = D4CCorpseTestPlayers.silent(helper, "d4c-copy-owner", PLAYER);
            var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, HOLDER);
            // As KingCrimsonCreatureErase.fakeBody makes one; this test server has no King Crimson.
            var copy = EntityType.ZOMBIE.create(level);
            try {
                owner.getInventory().setItem(0, new ItemStack(leg));
                D4CCorpseEvents.scan(owner);
                ItemStack part = owner.getInventory().removeItemNoUpdate(0);
                if (packedAway) {
                    D4CCorpseEvents.scan(owner);
                    owner.discard();
                }
                zombie.setItemInHand(InteractionHand.MAIN_HAND, packed.apply(part));
                zombie.tick();
                copy.moveTo(zombie.position());
                copy.setNoAi(true);
                copy.setItemInHand(InteractionHand.MAIN_HAND, zombie.getMainHandItem().copy());
                copy.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
                copy.getPersistentData().putBoolean("rotp_kingcrimson:erase_fake_body", true);
                helper.assertTrue(level.addFreshEntity(copy), "setup: the copy is not in the world");
                copy.tick();
                // Now its place can be asked, and the copy is asked first.
                if (packedAway) D4CCorpseTestPlayers.silent(helper, owner.getGameProfile(), PLAYER);
                D4CCorpseEvents.ask(copy);
                D4CCorpseEvents.ask(zombie);
                copy.discard();
                helper.assertTrue(fallen(zombie).isEmpty(), "the copy laid down " + fallen(zombie));
                zombie.discard();
                var lying = fallen(zombie);
                helper.assertTrue(lying.size() == 1 && lying.getFirst().getItem().is(leg)
                        && registry.activeStack(lying.getFirst().getItem()), "the original is not with the real one: " + lying);
            }
            finally {
                copy.discard();
                zombie.discard();
                fallen(zombie).forEach(Entity::discard);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_gone_frame_box")
    public static void aBoxInAFrameLetsItsPartFallOnlyWhereItIsLost(GameTestHelper helper) {
        for (GameType mode : new GameType[] {GameType.CREATIVE, GameType.SURVIVAL}) {
            enforced(helper, registry -> {
                ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-frame-box", PLAYER);
                player.setGameMode(mode);
                helper.setBlock(WALL, Blocks.STONE);
                ItemFrame frame = new ItemFrame(helper.getLevel(), helper.absolutePos(WALL.north()), Direction.NORTH);
                try {
                    helper.assertTrue(helper.getLevel().addFreshEntity(frame), "setup: the frame does not hang");
                    frame.setItem(boxed(original(helper, frame, D4CAddon.SAINT_CORPSE_RIGHT_LEG.get())));
                    player.attack(frame);
                    boolean creative = mode == GameType.CREATIVE;
                    var boxes = boxesBy(frame);
                    helper.assertTrue(frame.getItem().isEmpty() && fallen(frame).size() == (creative ? 1 : 0)
                                    && boxes.size() == (creative ? 0 : 1),
                            "in " + mode + " there lie " + fallen(frame) + " and " + boxes);
                    if (!creative) {
                        ItemStack inside = boxes.getFirst().getItem().get(DataComponents.CONTAINER).copyOne();
                        helper.assertTrue(registry.activeStack(inside), "the box fell without its part");
                    }
                }
                finally {
                    frame.discard();
                    fallen(frame).forEach(Entity::discard);
                    boxesBy(frame).forEach(Entity::discard);
                    helper.setBlock(WALL, Blocks.AIR);
                }
            });
        }
        helper.succeed();
    }

    private static List<ItemEntity> boxesBy(Entity place) {
        return place.level().getEntitiesOfClass(ItemEntity.class, place.getBoundingBox().inflate(3.0D),
                drop -> drop.getItem().is(Items.SHULKER_BOX));
    }

    private static ItemStack boxed(ItemStack stack) {
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(stack)));
        return box;
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_gone_box")
    public static void aBoxOnTheGroundWithAPartInsideStays(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-box", HOLDER);
            ItemEntity box = agedOut(helper, boxed(original(helper, player, D4CAddon.SAINT_CORPSE_RIGHT_LEG.get())));
            ItemEntity empty = agedOut(helper, new ItemStack(Items.SHULKER_BOX));
            try {
                helper.assertTrue(!box.isRemoved() && empty.isRemoved(),
                        "a box is to go with its age, but not with a part inside: " + box + ", " + empty);
                int floor = helper.getLevel().getMinBuildHeight();
                box.setPos(box.getX(), floor - 10.0D, box.getZ());
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(box));
                helper.assertTrue(box.getY() >= floor, "the box falls out of the world with the part");
            }
            finally {
                box.discard();
                empty.discard();
            }
        });
        helper.succeed();
    }

    private static ItemEntity agedOut(GameTestHelper helper, ItemStack stack) {
        Vec3 at = helper.absoluteVec(HOLDER);
        ItemEntity item = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, stack);
        item.setNoPickUpDelay();
        item.lifespan = 2;
        helper.getLevel().addFreshEntity(item);
        for (int i = 0; i < 4 && !item.isRemoved(); i++) item.tick();
        return item;
    }

    private static ItemStack original(GameTestHelper helper, Entity beside, Item part) {
        ItemEntity drop = layDown(helper, beside, part);
        ItemStack stack = drop.getItem();
        drop.discard();
        return stack;
    }
}
