package rotp.addons.d4c;

import static rotp.addons.d4c.D4CCorpseUniquenessGameTests.enforced;
import static rotp.addons.d4c.D4CDeathRescueGameTests.NOT_LOADED;
import static rotp.addons.d4c.D4CDeathRescueGameTests.atAScan;
import static rotp.addons.d4c.D4CDeathRescueGameTests.fallen;
import static rotp.addons.d4c.D4CDeathRescueGameTests.layDown;
import static rotp.addons.d4c.D4CDeathRescueGameTests.onTheGround;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.Entry;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;

/** An original whose booked place cannot be asked stays what it is, until it can be asked or somebody uses it. */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CSilentPlaceGameTests {
    private static final Vec3 OWNER = new Vec3(1.5D, 2.0D, 1.5D);
    private static final Vec3 OTHER = new Vec3(3.5D, 2.0D, 1.5D);
    private static final BlockPos WALL = new BlockPos(2, 2, 4);

    private D4CSilentPlaceGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_silent_frame")
    public static void aPartOutOfAFrameStaysRealWhileItsOwnerIsOffline(GameTestHelper helper) {
        enforced(helper, registry -> {
            Item legs = D4CAddon.SAINT_CORPSE_LEGS.get();
            ServerPlayer owner = D4CCorpseTestPlayers.silent(helper, "d4c-frame-owner", OWNER);
            ServerPlayer other = D4CCorpseTestPlayers.silent(helper, "d4c-frame-other", OTHER);
            helper.setBlock(WALL, Blocks.STONE);
            ItemFrame frame = new ItemFrame(helper.getLevel(), helper.absolutePos(WALL.north()), Direction.NORTH);
            try {
                helper.assertTrue(helper.getLevel().addFreshEntity(frame), "setup: the frame does not hang");
                owner.getInventory().setItem(owner.getInventory().selected, new ItemStack(legs));
                D4CCorpseEvents.scan(owner);
                Entry entry = registry.entry(legs);
                owner.interactOn(frame, InteractionHand.MAIN_HAND);
                helper.assertTrue(frame.getItem().is(legs) && owner.getMainHandItem().isEmpty(), "setup: the part is not in the frame");
                owner.discard();
                atAScan(frame);
                helper.assertTrue(frame.getItem().is(legs) && owner.getUUID().equals(entry.holder()),
                        "the frame did not wait for its owner: " + frame.getItem());

                other.attack(frame);
                var drops = fallen(frame);
                helper.assertTrue(frame.getItem().isEmpty() && drops.size() == 1, "the original fell out of the frame as a copy: " + drops);
                pickUp(other, drops.getFirst());
                D4CCorpseEvents.scan(other);
                helper.assertTrue(other.getInventory().countItem(legs) == 1 && owner.getUUID().equals(entry.holder()),
                        "in the other's bag it did not wait for its owner");
                owner = D4CCorpseTestPlayers.silent(helper, owner.getGameProfile(), OWNER);
                D4CCorpseEvents.scan(other);
                helper.assertTrue(other.getInventory().countItem(legs) == 1 && isHeldBy(entry, HolderKind.PLAYER, other),
                        "with its owner back the part was not booked to the one who has it");

                ItemStack found = other.getInventory().items.stream().filter(stack -> stack.is(legs)).findFirst().orElseThrow();
                other.getInventory().removeItem(found);
                other.getInventory().setItem(other.getInventory().selected, found);
                other.interactOn(frame, InteractionHand.MAIN_HAND);
                atAScan(frame);
                helper.assertTrue(frame.getItem().is(legs) && isHeldBy(entry, HolderKind.ITEM_ENTITY, frame),
                        "a part in a frame is not booked there");
            }
            finally {
                frame.discard();
                fallen(owner).forEach(Entity::discard);
                helper.setBlock(WALL, Blocks.AIR);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_silent_ground")
    public static void aPartOffTheGroundWaitsUntilItsOldPlaceIsLoaded(GameTestHelper helper) {
        enforced(helper, registry -> {
            Item legs = D4CAddon.SAINT_CORPSE_LEGS.get();
            Item thorax = D4CAddon.SAINT_CORPSE_THORAX.get();
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-silent-bag", OWNER);
            try {
                ItemEntity gone = layDown(helper, player, legs);
                Entry entry = registry.entry(legs);
                BlockPos lay = entry.pos();
                ItemStack taken = gone.getItem();
                gone.discard();
                entry.pos = NOT_LOADED;
                ItemEntity again = new ItemEntity(helper.getLevel(), player.getX(), player.getY(), player.getZ(), taken);
                helper.assertTrue(helper.getLevel().addFreshEntity(again) && again.getItem().is(legs) && again.isInvulnerable(),
                        "an original on the ground became a copy: " + again.getItem());
                pickUp(player, again);
                D4CCorpseEvents.scan(player);
                helper.assertTrue(player.getInventory().countItem(legs) == 1 && entry.holderKind() == HolderKind.ITEM_ENTITY,
                        "in the bag the original did not wait");
                entry.pos = lay;
                D4CCorpseEvents.scan(player);
                helper.assertTrue(player.getInventory().countItem(legs) == 1 && isHeldBy(entry, HolderKind.PLAYER, player),
                        "the old place is loaded and has nothing, but the part is not the player's");

                // The original still lies there: the one in the bag is the copy.
                ItemEntity real = layDown(helper, player, thorax);
                Entry other = registry.entry(thorax);
                player.getInventory().add(real.getItem().copy());
                silence(other, () -> D4CCorpseEvents.scan(player));
                helper.assertTrue(player.getInventory().countItem(thorax) == 1, "judged while the old place was silent");
                D4CCorpseEvents.scan(player);
                helper.assertTrue(player.getInventory().countItem(thorax) == 0 && real.getItem().is(thorax)
                        && isHeldBy(other, HolderKind.ITEM_ENTITY, real), "the old place has it and the bag kept its copy");

                // Whoever uses one meanwhile has it, and the one that turns up is the copy.
                player.getInventory().add(real.getItem().copy());
                silence(other, () -> {
                    int slot = player.getInventory().findSlotMatchingItem(real.getItem());
                    helper.assertTrue(D4CCorpseEvents.absorb(player, player.getInventory().getItem(slot)).isEmpty(),
                            "a waiting part could not be taken in");
                });
                D4CCorpseEvents.ask(real);
                helper.assertTrue(isHeldBy(other, HolderKind.PLAYER, player) && other.state() == State.ABSORBED
                                && real.getItem().is(D4CAddon.SAINT_CORPSE_REPLICA.get()),
                        "after the use there are two, or none: " + other.holderKind() + ", " + real.getItem());
            }
            finally {
                fallen(player).forEach(Entity::discard);
                helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3.0D)).forEach(Entity::discard);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_silent_chest")
    public static void aChestIsAskedAgainOnceTheOldPlaceIsLoaded(GameTestHelper helper) {
        enforced(helper, registry -> {
            Item legs = D4CAddon.SAINT_CORPSE_LEGS.get();
            var level = helper.getLevel();
            var clock = (ServerLevelData) level.getLevelData();
            long now = level.getGameTime();
            helper.setBlock(WALL, Blocks.CHEST);
            ChestBlockEntity chest = helper.getBlockEntity(WALL);
            try {
                ItemEntity drop = layDown(helper, D4CCorpseTestPlayers.silent(helper, "d4c-silent-chest", OWNER), legs);
                Entry entry = registry.entry(legs);
                BlockPos lay = entry.pos();
                ItemStack original = drop.getItem();
                drop.discard();
                entry.pos = NOT_LOADED;
                chest.setItem(0, original);
                chest.setChanged();
                registry.storage().scanLevel(level);
                helper.assertTrue(chest.getItem(0).is(legs) && entry.holderKind() == HolderKind.ITEM_ENTITY,
                        "the chest did not wait: " + chest.getItem(0));
                entry.pos = lay;
                clock.setGameTime(now - now % D4CCorpseEvents.SCAN_INTERVAL_TICKS);
                registry.storage().scanLevel(level);
                helper.assertTrue(chest.getItem(0).is(legs) && entry.holderKind() == HolderKind.CONTAINER,
                        "nobody asked again for the part in the chest: " + entry.holderKind());
            }
            finally {
                clock.setGameTime(now);
                chest.clearContent();
                helper.setBlock(WALL, Blocks.AIR);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_silent_stand")
    public static void anArmourStandGoneWithoutADropLaysItsPartDown(GameTestHelper helper) {
        goesAndLeavesItsPart(helper, GameType.SURVIVAL, (stand, player) -> stand.kill());
        goesAndLeavesItsPart(helper, GameType.CREATIVE, (stand, player) -> player.attack(stand));
        // What drops its things itself drops them once.
        goesAndLeavesItsPart(helper, GameType.SURVIVAL, (stand, player) -> {
            player.attack(stand);
            player.attack(stand);
        });
        helper.succeed();
    }

    private interface End {
        void of(ArmorStand stand, ServerPlayer player);
    }

    private static void goesAndLeavesItsPart(GameTestHelper helper, GameType mode, End end) {
        enforced(helper, registry -> {
            Item legs = D4CAddon.SAINT_CORPSE_LEGS.get();
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-stand-breaker", OTHER);
            player.setGameMode(mode);
            ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, OWNER);
            try {
                ItemEntity drop = layDown(helper, stand, legs);
                UUID token = registry.entry(legs).token();
                stand.setItemSlot(EquipmentSlot.MAINHAND, drop.getItem());
                drop.discard();
                stand.tick();
                helper.assertTrue(isHeldBy(registry.entry(legs), HolderKind.NPC, stand), "setup: the part is not booked to the stand");
                end.of(stand, player);
                helper.assertTrue(stand.isRemoved(), "setup: the stand is still there");
                onTheGround(helper, stand, 1);
                helper.assertTrue(token.equals(registry.entry(legs).token()), "another part fell than the stand had");
            }
            finally {
                stand.discard();
                helper.getLevel().getEntitiesOfClass(ItemEntity.class, stand.getBoundingBox().inflate(3.0D)).forEach(Entity::discard);
            }
        });
    }

    /** For as long as this runs, the entry stands for a thing somewhere that is not loaded. */
    private static void silence(Entry entry, Runnable meanwhile) {
        UUID holder = entry.holder();
        BlockPos pos = entry.pos();
        entry.holder = UUID.randomUUID();
        entry.pos = NOT_LOADED;
        meanwhile.run();
        if (entry.holderKind() != HolderKind.ITEM_ENTITY) return;
        entry.holder = holder;
        entry.pos = pos;
    }

    private static void pickUp(ServerPlayer player, ItemEntity drop) {
        drop.setNoPickUpDelay();
        drop.playerTouch(player);
    }

    private static boolean isHeldBy(Entry entry, HolderKind kind, Entity holder) {
        return entry.holderKind() == kind && holder.getUUID().equals(entry.holder());
    }
}
