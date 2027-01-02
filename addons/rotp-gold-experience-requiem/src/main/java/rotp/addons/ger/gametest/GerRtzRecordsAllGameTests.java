package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Client;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.TimeImmunities;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModItems;
import rotp.core.mechanics.clothes.EntityClothesInventory;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

/**
 * What a Return to Zero does with whom and what it finds: the user's things are where the user has them now, whoever came
 * into being since goes if they are hostile, nothing is there twice, and one thing with a fault of its own refuses nothing.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzRecordsAllGameTests {
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100;
    private static final Set<BlockPos> KEPT = new HashSet<>();
    private static boolean keepsPlaces;
    /** The fault of the two broken things shows only where a rewind looks: the game's own saving would log it as an error. */
    private static boolean faultShows;

    private GerRtzRecordsAllGameTests() {}

    /** The common course: a scene, the first use, what happens since, the second use, and the look at it one tick later. */
    abstract static class SinceSequence extends Sequence {
        Actor owner;
        GerRtzUses uses;
        private boolean changed;

        SinceSequence(GameTestHelper helper, String id) {
            super(helper, id, 80);
        }

        Vec3 firstUse() {
            return scene.origin;
        }

        boolean ready() {
            return true;
        }

        /** Before the first use. */
        abstract void prepare();

        abstract void change();

        abstract void look();

        /** Whether what happened since is over. */
        boolean settled() {
            return true;
        }

        @Override
        final boolean step() {
            if (owner == null) {
                owner = scene.listedActor(firstUse());
                prepare();
                return false;
            }
            if (uses == null) {
                if (!ready()) {
                    return false;
                }
                uses = new GerRtzUses(scene, owner);
            }
            if (!changed) {
                if (uses.begun()) {
                    changed = true;
                    change();
                }
                return false;
            }
            if (!settled() || !uses.zeroed()) {
                return false;
            }
            look();
            return true;
        }
    }

    /** The last block inside the square and its neighbour outside. */
    record Rim(BlockPos inside, BlockPos outside, Vec3 userStands, Vec3 strangerStands, Vec3 center) {
        static Rim of(GerMeleeGameTestScene scene) {
            BlockPos origin = BlockPos.containing(scene.origin);
            boolean east = SectionPos.sectionRelative(origin.getX()) >= 8;
            ChunkPos chunk = new ChunkPos(origin);
            BlockPos inside = new BlockPos(east ? chunk.getMaxBlockX() : chunk.getMinBlockX(), origin.getY(), origin.getZ());
            BlockPos outside = east ? inside.east() : inside.west();
            int south = SectionPos.sectionRelative(origin.getZ()) >= 8 ? -2 : 2;
            int offset = 16 * GerReturnToZeroAbility.CHUNK_RADIUS;
            return new Rim(inside, outside, Vec3.atBottomCenterOf(inside.south(south)),
                    Vec3.atBottomCenterOf(outside.south(south)), scene.origin.add(east ? -offset : offset, 0, 0));
        }
    }

    /** Make the first use a radius away, then come to the edge where the scene stands. */
    abstract static class RimSequence extends SinceSequence {
        final Rim rim;
        private final int steps;
        private int elapsed;

        RimSequence(GameTestHelper helper, String id, int steps) {
            super(helper, id);
            this.steps = steps;
            rim = Rim.of(scene);
            scene.force(rim.center());
            scene.force(rim.userStands());
            scene.force(rim.strangerStands());
        }

        @Override
        Vec3 firstUse() {
            return rim.center();
        }

        @Override
        final void change() {
            owner.user().setPos(rim.userStands());
            owner.stand().setPos(rim.userStands());
        }

        @Override
        final boolean settled() {
            if (elapsed == steps) {
                return true;
            }
            play(++elapsed);
            return false;
        }

        abstract void play(int step);

        Inventory bag() {
            return owner.user().getInventory();
        }
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_put_away")
    public static void whatTheUserPutAwayOrTookOutSinceStaysWhereItIsOnce(GameTestHelper helper) {
        new SinceSequence(helper, "rtz/put-away") {
            @Override
            void prepare() {
                bag().setItem(0, new ItemStack(Items.DIAMOND));
                bag().setItem(1, new ItemStack(Items.EMERALD));
                bag().setItem(2, new ItemStack(Items.GOLD_INGOT));
                enderChest().setItem(0, new ItemStack(Items.IRON_INGOT));
                owner.stand().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COPPER_INGOT));
                // a Stand that goes lets fall what it holds, and the next scene is in the same place
                scene.onClose(() -> List.of(InteractionHand.values())
                        .forEach(hand -> owner.stand().setItemInHand(hand, ItemStack.EMPTY)));
            }

            @Override
            void change() {
                enderChest().setItem(1, bag().removeItemNoUpdate(0));
                owner.user().inventoryMenu.setCarried(bag().removeItemNoUpdate(1));
                owner.stand().setItemInHand(InteractionHand.OFF_HAND, bag().removeItemNoUpdate(2));
                bag().setItem(3, enderChest().removeItemNoUpdate(0));
                bag().setItem(4, owner.stand().getMainHandItem());
                owner.stand().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }

            @Override
            void look() {
                assertWhere(Items.DIAMOND, 0, 1, 0, 0);
                assertWhere(Items.EMERALD, 0, 0, 0, 1);
                assertWhere(Items.GOLD_INGOT, 0, 0, 1, 0);
                assertWhere(Items.IRON_INGOT, 1, 0, 0, 0);
                assertWhere(Items.COPPER_INGOT, 1, 0, 0, 0);
            }

            private Container bag() {
                return owner.user().getInventory();
            }

            private Container enderChest() {
                return owner.user().getEnderChestInventory();
            }

            private void assertWhere(Item item, int inTheBag, int inTheEnderChest, int inTheStandsHands, int onTheCursor) {
                int bag = bag().countItem(item);
                int chest = enderChest().countItem(item);
                int hands = (int) List.of(owner.stand().getMainHandItem(), owner.stand().getOffhandItem()).stream()
                        .filter(stack -> stack.is(item)).count();
                int cursor = owner.user().containerMenu.getCarried().is(item) ? 1 : 0;
                int lies = lying(scene, item).size();
                helper.assertTrue(bag == inTheBag && chest == inTheEnderChest && hands == inTheStandsHands
                                && cursor == onTheCursor && lies == 0,
                        scene.id + ": " + item + " is not where the user had it at the press, once: in the bag " + bag
                                + ", in the ender chest " + chest + ", in the Stand's hands " + hands
                                + ", on the cursor " + cursor + ", on the ground " + lies);
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_who_goes")
    public static void ofWhoeverCameIntoBeingSinceOnlyTheHostileGoAndTheVanishedAreBack(GameTestHelper helper) {
        new SinceSequence(helper, "rtz/who-goes") {
            private Cow vanished;
            private Pig struck;
            private Cow newborn;
            private UUID newbornEnemy;

            @Override
            void prepare() {
                vanished = scene.cow(scene.origin.add(2, 0, 0));
                struck = new Pig(EntityType.PIG, scene.level);
                struck.setNoAi(true);
                scene.add(struck, scene.origin.add(-2, 0, 0));
            }

            @Override
            void change() {
                newborn = scene.cow(scene.origin.add(0, 0, 2));
                Zombie enemy = new Zombie(scene.level);
                enemy.setNoAi(true);
                newbornEnemy = scene.add(enemy, scene.origin.add(0, 0, -2)).getUUID();
                vanished.discard();
                struck.thunderHit(scene.level, EntityType.LIGHTNING_BOLT.create(scene.level));
                List<ZombifiedPiglin> piglins = piglins();
                scene.owned.addAll(piglins);
                scene.premise(struck.isRemoved() && piglins.size() == 1, "lightning turned the pig");
            }

            @Override
            void look() {
                helper.assertTrue(!newborn.isRemoved() && scene.bodyOf(newborn) == newborn
                                && scene.level.getEntity(newbornEnemy) == null,
                        scene.id + ": of those born since the friendly cow is " + newborn + " and the enemy "
                                + scene.level.getEntity(newbornEnemy));
                Entity cow = scene.bodyOf(vanished);
                Entity pig = scene.bodyOf(struck);
                helper.assertTrue(cow instanceof Cow && pig instanceof Pig && piglins().isEmpty(),
                        scene.id + ": the cow that vanished is " + cow + ", the pig " + pig + " and what it became "
                                + piglins());
            }

            private List<ZombifiedPiglin> piglins() {
                return scene.level.getEntitiesOfClass(ZombifiedPiglin.class,
                        new AABB(scene.origin, scene.origin).inflate(6));
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_unsavable")
    public static void aChestAndACowThatCannotBeSavedGoBackWithTheRest(GameTestHelper helper) {
        new SinceSequence(helper, "rtz/unsavable") {
            private BlockPos chest;
            private Cow cow;

            @Override
            void prepare() {
                Consumer<ServerTickEvent.Pre> hidden = event -> faultShows = false;
                Consumer<ServerTickEvent.Post> shown = event -> faultShows = true;
                NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, ServerTickEvent.Pre.class, hidden);
                NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, ServerTickEvent.Post.class, shown);
                scene.onClose(() -> {
                    NeoForge.EVENT_BUS.unregister(hidden);
                    NeoForge.EVENT_BUS.unregister(shown);
                    faultShows = false;
                });
                chest = BlockPos.containing(scene.origin.add(2, 0, 0));
                BlockState state = Blocks.CHEST.defaultBlockState();
                scene.level.setBlockAndUpdate(chest, state);
                scene.onClose(() -> {
                    scene.level.removeBlockEntity(chest);
                    scene.level.setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());
                    scene.level.setBlockAndUpdate(chest.above(), Blocks.AIR.defaultBlockState());
                });
                FaultyChest faulty = new FaultyChest(chest, state);
                faulty.setItem(0, new ItemStack(Items.DIAMOND));
                scene.level.setBlockEntity(faulty);
                cow = new FaultyCow(scene.level);
                cow.setNoAi(true);
                scene.add(cow, scene.origin.add(-2, 0, 0));
            }

            @Override
            void change() {
                // used up
                stored(scene, chest).removeItemNoUpdate(0);
                scene.level.setBlockAndUpdate(chest.above(), Blocks.GOLD_BLOCK.defaultBlockState());
                cow.setHealth(1);
                cow.setTarget(owner.user());
                cow.setPos(scene.origin.add(-3, 0, 0));
                scene.premise(cow.getTarget() == owner.user() && cow.getHealth() == 1,
                        "the wounded cow is after the user");
            }

            @Override
            void look() {
                Container stored = stored(scene, chest);
                helper.assertTrue(scene.level.getBlockState(chest.above()).isAir() && stored != null
                                && stored.countItem(Items.DIAMOND) == 1 && lying(scene, Items.DIAMOND).isEmpty(),
                        scene.id + ": the block above is " + scene.level.getBlockState(chest.above()) + ", in " + stored
                                + " are " + (stored == null ? "none" : stored.countItem(Items.DIAMOND) + " diamonds")
                                + ", and lying there " + lying(scene, Items.DIAMOND));
                List<Cow> cows = scene.level.getEntitiesOfClass(Cow.class, new AABB(cow.blockPosition()).inflate(4),
                        other -> other.getUUID().equals(cow.getUUID()));
                // the show has begun to lead it there; let go of, it is at its goal
                cows.forEach(one -> GoldExperienceRequiemAddon.livingState(one).clearReturnToZeroDisablesExcept(owner -> false, one));
                helper.assertTrue(cows.size() == 1 && cows.getFirst().getHealth() == 1
                                && cows.getFirst().position().distanceTo(scene.origin.add(-2, 0, 0)) < GerMeleeGameTestScene.EPS,
                        scene.id + ": the enemy that cannot be saved is there " + cows.size() + " times, with health "
                                + cows.stream().map(Cow::getHealth).toList());
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_dead_player")
    public static void aDeadPlayersSwordStaysWhereItFell(GameTestHelper helper) {
        new SinceSequence(helper, "rtz/dead-player") {
            private Client victim;
            private ItemEntity sword;
            private Vec3 fell;

            @Override
            void prepare() {
                victim = scene.listedClient(scene.origin.add(3, 0, 0));
                victim.player().getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
            }

            @Override
            void change() {
                ServerPlayer player = victim.player();
                player.moveTo(scene.origin.add(-3, 0, 0));
                player.hurt(scene.level.damageSources().genericKill(), Float.MAX_VALUE);
                List<ItemEntity> swords = lying(scene, Items.DIAMOND_SWORD);
                scene.owned.addAll(swords);
                scene.premise(player.isDeadOrDying() && swords.size() == 1, "the other player died and dropped the sword");
                sword = swords.getFirst();
                sword.setNoGravity(true);
                sword.setDeltaMovement(Vec3.ZERO);
                fell = sword.position();
            }

            @Override
            void look() {
                ServerPlayer dead = scene.bodyOf(victim);
                helper.assertTrue(dead.isDeadOrDying() && scene.bodyOf(sword) == sword && sword.position().equals(fell),
                        scene.id + ": the sword fell at " + fell + " and is now " + scene.bodyOf(sword));
                assertHolds(scene, "the dead player", dead.getInventory(), Map.of(Items.DIAMOND_SWORD, 0));
                assertHolds(scene, "the user", owner.user().getInventory(), Map.of(Items.DIAMOND_SWORD, 0));
                assertLies(scene, Map.of(Items.DIAMOND_SWORD, 1));
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_carried_out")
    public static void whatWasCarriedOutOfTheAreaIsThereOnce(GameTestHelper helper) {
        new RimSequence(helper, "rtz/carried-out", 4) {
            @Override
            void prepare() {
                Container inside = barrel(scene, rim.inside());
                inside.setItem(0, new ItemStack(Items.DIAMOND, 10));
                inside.setItem(1, new ItemStack(Items.EMERALD, 3));
                barrel(scene, rim.outside());
                bag().setItem(9, new ItemStack(Items.GOLD_INGOT, 5));
                bag().setItem(10, new ItemStack(Items.OAK_LOG));
                bag().setItem(11, new ItemStack(Items.IRON_INGOT, 4));
            }

            @Override
            void play(int step) {
                switch (step) {
                    case 1 -> carry(scene, owner.user(), rim.inside(), Items.DIAMOND);
                    case 2 -> {
                        click(owner.user(), 10, ClickType.PICKUP);
                        click(owner.user(), 1, ClickType.PICKUP);
                        click(owner.user(), 0, ClickType.QUICK_MOVE);
                        scene.premise(bag().countItem(Items.OAK_PLANKS) == 4 && bag().countItem(Items.OAK_LOG) == 0,
                                "the user made planks of the log");
                    }
                    case 3 -> bag().setItem(11, ItemStack.EMPTY);
                    case 4 -> carry(scene, owner.user(), rim.outside(), Items.DIAMOND, Items.GOLD_INGOT, Items.OAK_PLANKS);
                }
            }

            @Override
            void look() {
                assertHolds(scene, "the barrel outside", stored(scene, rim.outside()),
                        Map.of(Items.DIAMOND, 10, Items.GOLD_INGOT, 5, Items.OAK_PLANKS, 4));
                assertHolds(scene, "the barrel inside", stored(scene, rim.inside()),
                        Map.of(Items.DIAMOND, 0, Items.EMERALD, 3));
                assertHolds(scene, "the user", bag(), Map.of(Items.DIAMOND, 0, Items.GOLD_INGOT, 0,
                        Items.OAK_PLANKS, 0, Items.OAK_LOG, 0, Items.IRON_INGOT, 0));
                assertLies(scene, Map.of(Items.DIAMOND, 0, Items.GOLD_INGOT, 0, Items.OAK_PLANKS, 0,
                        Items.OAK_LOG, 0, Items.IRON_INGOT, 0));
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_stranger")
    public static void whatAStrangerTookOrBroughtIsThereOnce(GameTestHelper helper) {
        new RimSequence(helper, "rtz/stranger", 2) {
            private Client stranger;

            @Override
            void prepare() {
                stranger = scene.listedClient(rim.strangerStands());
                barrel(scene, rim.inside()).setItem(0, new ItemStack(Items.DIAMOND, 10));
                stranger.player().getInventory().setItem(0, new ItemStack(Items.COPPER_INGOT));
                stranger.player().getInventory().setItem(9, new ItemStack(Items.LAPIS_LAZULI, 7));
            }

            @Override
            void play(int step) {
                if (step == 1) {
                    carry(scene, stranger.player(), rim.inside(), Items.DIAMOND, Items.LAPIS_LAZULI);
                }
                else {
                    stranger.player().connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                            ServerboundPlayerActionPacket.Action.DROP_ITEM, BlockPos.ZERO, Direction.DOWN));
                    List<ItemEntity> thrown = lying(scene, Items.COPPER_INGOT);
                    scene.owned.addAll(thrown);
                    scene.premise(thrown.size() == 1, "the stranger threw the copper away");
                    thrown.getFirst().setNoGravity(true);
                    thrown.getFirst().setDeltaMovement(Vec3.ZERO);
                    thrown.getFirst().setPos(rim.userStands());
                }
            }

            @Override
            void look() {
                helper.assertTrue(scene.bodyOf(stranger) == stranger.player(), "The player outside was rewound");
                assertHolds(scene, "the stranger", scene.bodyOf(stranger).getInventory(),
                        Map.of(Items.DIAMOND, 10, Items.LAPIS_LAZULI, 0, Items.COPPER_INGOT, 0));
                assertHolds(scene, "the barrel inside", stored(scene, rim.inside()),
                        Map.of(Items.DIAMOND, 0, Items.LAPIS_LAZULI, 7));
                assertHolds(scene, "the user", bag(), Map.of(Items.DIAMOND, 0, Items.LAPIS_LAZULI, 0, Items.COPPER_INGOT, 0));
                assertLies(scene, Map.of(Items.DIAMOND, 0, Items.LAPIS_LAZULI, 0, Items.COPPER_INGOT, 1));
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_two_pickaxes")
    public static void aBrokenPickaxeStaysBrokenAndTheOtherTwoStayOutside(GameTestHelper helper) {
        new RimSequence(helper, "rtz/two-pickaxes", 3) {
            @Override
            void prepare() {
                bag().setItem(0, pickaxe("broken"));
                bag().setItem(1, pickaxe("plain"));
            }

            @Override
            void play(int step) {
                switch (step) {
                    case 1 -> {
                        bag().setItem(0, ItemStack.EMPTY);
                        bag().setItem(1, pickaxe("renamed"));
                    }
                    case 2 -> bag().setItem(2, pickaxe("found"));
                    case 3 -> {
                        throwOut(1);
                        throwOut(2);
                    }
                }
            }

            @Override
            void look() {
                List<String> kept = names(bag().items.stream());
                List<ItemEntity> outside = lying(scene, Items.DIAMOND_PICKAXE);
                scene.owned.addAll(outside);
                List<String> out = names(outside.stream().map(ItemEntity::getItem));
                helper.assertTrue(kept.isEmpty() && out.equals(List.of("found", "renamed"))
                                && outside.stream().allMatch(item -> item.chunkPosition().equals(new ChunkPos(rim.outside()))),
                        scene.id + ": the user has the pickaxes " + kept + ", and outside lie " + out);
            }

            private ItemStack pickaxe(String name) {
                ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
                pickaxe.set(DataComponents.CUSTOM_NAME, Component.literal(name));
                return pickaxe;
            }

            private List<String> names(Stream<ItemStack> stacks) {
                return stacks.filter(stack -> stack.is(Items.DIAMOND_PICKAXE))
                        .map(stack -> stack.getHoverName().getString()).sorted().toList();
            }

            private void throwOut(int slot) {
                bag().selected = slot;
                String name = bag().getSelected().getHoverName().getString();
                owner.user().connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.DROP_ITEM, BlockPos.ZERO, Direction.DOWN));
                ItemEntity thrown = lying(scene, Items.DIAMOND_PICKAXE).stream()
                        .filter(item -> item.getItem().getHoverName().getString().equals(name))
                        .findFirst().orElse(null);
                scene.premise(thrown != null, "the user threw the pickaxe " + name + " away");
                scene.owned.add(thrown);
                thrown.setNoGravity(true);
                thrown.setDeltaMovement(Vec3.ZERO);
                thrown.setPos(rim.strangerStands());
            }
        }.start();
    }

    /** The enemy stays dead, so its sword is nowhere else. The block is back, so its item must go. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_enemys_things")
    public static void whatADeadEnemyLetFallStaysAndWhatFellOutOfABlockGoes(GameTestHelper helper) {
        new SinceSequence(helper, "rtz/enemys-things") {
            private Zombie enemy;
            private BlockPos block;

            @Override
            void prepare() {
                block = BlockPos.containing(scene.origin.add(3, 0, 1));
                scene.level.setBlockAndUpdate(block, Blocks.GOLD_BLOCK.defaultBlockState());
                scene.onClose(() -> scene.level.setBlockAndUpdate(block, Blocks.AIR.defaultBlockState()));
                enemy = new Zombie(scene.level);
                enemy.setNoAi(true);
                enemy.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
                enemy.setGuaranteedDrop(EquipmentSlot.MAINHAND);
                scene.add(enemy, scene.origin.add(3, 0, 0));
            }

            @Override
            void change() {
                enemy.hurt(scene.level.damageSources().genericKill(), Float.MAX_VALUE);
                scene.level.destroyBlock(block, true);
                scene.premise(enemy.isDeadOrDying() && lying(scene, Items.DIAMOND_SWORD).size() == 1
                                && lying(scene, Items.GOLD_BLOCK).size() == 1,
                        "the enemy died, and its sword and the block beside it lie there");
                // they would fall out of the scene
                for (Item item : new Item[] {Items.DIAMOND_SWORD, Items.GOLD_BLOCK}) {
                    ItemEntity lies = lying(scene, item).getFirst();
                    lies.setNoGravity(true);
                    lies.setDeltaMovement(Vec3.ZERO);
                }
            }

            @Override
            void look() {
                helper.assertTrue(scene.bodyOf(enemy) == null && scene.level.getBlockState(block).is(Blocks.GOLD_BLOCK),
                        scene.id + ": the enemy is " + scene.bodyOf(enemy) + ", and the block is "
                                + scene.level.getBlockState(block));
                assertHolds(scene, "the user", owner.user().getInventory(),
                        Map.of(Items.DIAMOND_SWORD, 0, Items.GOLD_BLOCK, 0));
                assertLies(scene, Map.of(Items.DIAMOND_SWORD, 1, Items.GOLD_BLOCK, 0));
            }

            @Override
            boolean settled() {
                return scene.bodyOf(enemy) == null;
            }
        }.start();
    }

    /** Clothes stand for any slot that is not the game's. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_clothes")
    public static void whatTheUserPutOnOrTookOffIsThereOnce(GameTestHelper helper) {
        new SinceSequence(helper, "rtz/clothes") {
            private ItemStack takenOff;
            private ItemStack putOn;

            @Override
            void prepare() {
                takenOff = cap("jotaro_p3_anime");
                putOn = cap("jotaro_p3_manga");
                clothes().setItemSlot(ClothesSlotType.HEAD, takenOff.copy());
                owner.user().getInventory().setItem(0, putOn.copy());
            }

            @Override
            void change() {
                owner.user().connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 0, 0));
                scene.premise(ItemStack.matches(clothes().getClothingPiece(ClothesSlotType.HEAD), putOn)
                                && inTheBag(takenOff) == 1,
                        "a click exchanged the caps");
            }

            @Override
            void look() {
                ItemStack worn = clothes().getClothingPiece(ClothesSlotType.HEAD);
                helper.assertTrue(ItemStack.matches(worn, putOn) && inTheBag(putOn) == 0 && inTheBag(takenOff) == 1,
                        scene.id + ": the user wears " + worn + " and has " + inTheBag(putOn)
                                + " of the cap put on since and " + inTheBag(takenOff) + " of the one taken off");
            }

            private EntityClothesInventory clothes() {
                return owner.user().getData(ModDataAttachmentTypes.HUMANOID_CLOTHES.get());
            }

            private int inTheBag(ItemStack cap) {
                return (int) owner.user().getInventory().items.stream().filter(stack -> ItemStack.matches(stack, cap)).count();
            }

            private ItemStack cap(String set) {
                return ModItems.CLOTHES_BASE_ITEM.get().makeClothesPieceStack(scene.level.registryAccess()
                        .registryOrThrow(JojoRegistries.CLOTHES_SETS_REG_KEY).getHolderOrThrow(ResourceKey.create(
                                JojoRegistries.CLOTHES_SETS_REG_KEY, JojoMod.resLoc(set))), ClothesSlotType.HEAD);
            }
        }.start();
    }

    /** A writer takes the gold they had put into the user's bag back, and turns a barrel into gold. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_undone_first")
    public static void whatOthersUndoFirstIsPartOfWhatTheZeroFinds(GameTestHelper helper) {
        new SinceSequence(helper, "rtz/undone-first") {
            private final List<ZeroingStartEvent> begun = new ArrayList<>();
            private BlockPos barrel;
            private long point;

            @Override
            void prepare() {
                barrel = BlockPos.containing(scene.origin.add(2, 0, 0));
                barrel(scene, barrel).setItem(0, new ItemStack(Items.IRON_INGOT, 5));
                Consumer<ZeroingStartEvent> undo = this::undo;
                NeoForge.EVENT_BUS.addListener(ZeroingStartEvent.class, undo);
                scene.onClose(() -> NeoForge.EVENT_BUS.unregister(undo));
            }

            @Override
            void change() {
                // the chunks were noted at the end of the last tick
                point = scene.level.getGameTime() - 1L;
                owner.user().getInventory().setItem(10, new ItemStack(Items.GOLD_INGOT, 5));
            }

            private void undo(ZeroingStartEvent event) {
                begun.add(event);
                owner.user().getInventory().removeItemNoUpdate(10);
                scene.level.setBlockAndUpdate(barrel, Blocks.GOLD_BLOCK.defaultBlockState());
            }

            @Override
            void look() {
                Vec3 beyond = Vec3.atCenterOf(barrel).add(16.0D * (GerReturnToZeroAbility.CHUNK_RADIUS + 1), 0, 0);
                helper.assertTrue(begun.size() == 1 && begun.getFirst().getUser() == owner.user()
                                && begun.getFirst().getLevel() == scene.level
                                && begun.getFirst().getRewindPoint() == point
                                && begun.getFirst().getRegion().contains(Vec3.atCenterOf(barrel))
                                && !begun.getFirst().getRegion().contains(beyond),
                        scene.id + ": others heard of the zero " + begun.size() + " times, or of another one");
                BlockState changed = scene.level.getBlockState(barrel);
                helper.assertTrue(changed.is(Blocks.BARREL),
                        scene.id + ": the block changed by an undo is " + changed);
                assertHolds(scene, "the barrel", stored(scene, barrel), Map.of(Items.IRON_INGOT, 5));
                assertHolds(scene, "the user", owner.user().getInventory(), Map.of(Items.GOLD_INGOT, 0));
                assertLies(scene, Map.of(Items.GOLD_INGOT, 0, Items.IRON_INGOT, 0));
            }
        }.start();
    }

    /** A thief empties a double chest and a barrel that stay. The barrel is filled again before the zero. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_kept_places")
    public static void whatWentIntoOrOutOfAPlaceThatStaysIsThereOnce(GameTestHelper helper) {
        new RimSequence(helper, "rtz/kept-places", 3) {
            private BlockPos clicked;
            private BlockPos otherHalf;
            private BlockPos rewritten;
            private Client thief;

            @Override
            void prepare() {
                clicked = rim.inside();
                otherHalf = clicked.offset(clicked.subtract(rim.outside()));
                rewritten = clicked.above(2);
                keep(scene, clicked, otherHalf, rewritten);
                thief = scene.listedClient(rim.userStands());
                ChestType type = clicked.getX() < otherHalf.getX() ? ChestType.LEFT : ChestType.RIGHT;
                BlockState half = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
                container(scene, clicked, half.setValue(ChestBlock.TYPE, type));
                container(scene, otherHalf, half.setValue(ChestBlock.TYPE, type.getOpposite()))
                        .setItem(0, new ItemStack(Items.DIAMOND, 5));
                stored(scene, otherHalf).setItem(1, new ItemStack(Items.EMERALD, 3));
                barrel(scene, rewritten).setItem(0, new ItemStack(Items.COPPER_INGOT, 4));
                thief.player().getInventory().setItem(9, new ItemStack(Items.GOLD_INGOT, 2));
            }

            @Override
            void play(int step) {
                switch (step) {
                    case 1 -> carry(scene, thief.player(), clicked, Items.DIAMOND, Items.GOLD_INGOT);
                    case 2 -> carry(scene, thief.player(), rewritten, Items.COPPER_INGOT);
                    case 3 -> {
                        stored(scene, otherHalf).removeItemNoUpdate(1);
                        stored(scene, rewritten).setItem(5, new ItemStack(Items.COPPER_INGOT, 4));
                    }
                }
            }

            @Override
            void look() {
                ServerPlayer back = scene.bodyOf(thief);
                helper.assertTrue(back != thief.player(), "The thief did not go back");
                assertHolds(scene, "the thief", back.getInventory(), Map.of(Items.DIAMOND, 0,
                        Items.GOLD_INGOT, 0, Items.EMERALD, 0, Items.COPPER_INGOT, 0));
                assertHolds(scene, "the user", bag(), Map.of(Items.DIAMOND, 0,
                        Items.GOLD_INGOT, 0, Items.EMERALD, 0, Items.COPPER_INGOT, 0));
                assertHolds(scene, "the chest", new CompoundContainer(stored(scene, clicked), stored(scene, otherHalf)),
                        Map.of(Items.DIAMOND, 5, Items.GOLD_INGOT, 2, Items.EMERALD, 0));
                assertHolds(scene, "the barrel", stored(scene, rewritten), Map.of(Items.COPPER_INGOT, 4));
                // Nobody saw who took the emeralds. Dropping them here could duplicate what someone already holds.
                assertLies(scene, Map.of(Items.DIAMOND, 0, Items.GOLD_INGOT, 0, Items.EMERALD, 0, Items.COPPER_INGOT, 0));
            }
        }.start();
    }

    private static void keep(GerMeleeGameTestScene scene, BlockPos... places) {
        if (!keepsPlaces) {
            TimeImmunities.registerRewindBlocks(GoldExperienceRequiemAddon.id("gametest_kept_places"),
                    (level, pos, point, rewinder) -> KEPT.contains(pos));
            keepsPlaces = true;
        }
        KEPT.addAll(List.of(places));
        scene.onClose(KEPT::clear);
    }

    static Container barrel(GerMeleeGameTestScene scene, BlockPos pos) {
        return container(scene, pos, Blocks.BARREL.defaultBlockState());
    }

    private static Container container(GerMeleeGameTestScene scene, BlockPos pos, BlockState state) {
        scene.level.setBlockAndUpdate(pos, state);
        scene.onClose(() -> {
            scene.level.removeBlockEntity(pos);
            scene.level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        });
        return stored(scene, pos);
    }

    static Container stored(GerMeleeGameTestScene scene, BlockPos pos) {
        return (Container) scene.level.getBlockEntity(pos);
    }

    static void carry(GerMeleeGameTestScene scene, ServerPlayer player, BlockPos chest, Item... things) {
        clickOnTop(player, chest);
        AbstractContainerMenu menu = player.containerMenu;
        scene.premise(menu != player.inventoryMenu, player.getScoreboardName() + " opened the chest at " + chest);
        for (Item thing : things) {
            Slot from = menu.slots.stream().filter(slot -> slot.getItem().is(thing)).findFirst().orElse(null);
            scene.premise(from != null, thing + " is in the open chest or with the player");
            click(player, from.index, ClickType.QUICK_MOVE);
            scene.premise(!from.hasItem(), thing + " went to the other side");
        }
        player.connection.handleContainerClose(new ServerboundContainerClosePacket(menu.containerId));
    }

    static void clickOnTop(ServerPlayer player, BlockPos block) {
        player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(block).add(0, 0.5D, 0), Direction.UP, block, false));
    }

    static void click(ServerPlayer player, int slot, ClickType type) {
        AbstractContainerMenu menu = player.containerMenu;
        player.connection.handleContainerClick(new ServerboundContainerClickPacket(menu.containerId, menu.getStateId(),
                slot, 0, type, ItemStack.EMPTY, new Int2ObjectOpenHashMap<>()));
    }

    static void assertHolds(
            GerMeleeGameTestScene scene, String who, Container holder, Map<Item, Integer> counts) {
        counts.forEach((item, count) -> scene.helper.assertTrue(holder.countItem(item) == count,
                scene.id + ": " + who + " has " + holder.countItem(item) + " " + item + " after the zero, not " + count));
    }

    static void assertLies(GerMeleeGameTestScene scene, Map<Item, Integer> counts) {
        counts.forEach((item, count) -> {
            List<ItemEntity> there = lying(scene, item);
            scene.owned.addAll(there);
            int lies = there.stream().mapToInt(entity -> entity.getItem().getCount()).sum();
            scene.helper.assertTrue(lies == count,
                    scene.id + ": " + lies + " " + item + " lie there after the zero, not " + count);
        });
    }

    /** Stands for another mod's container with a fault of its own. */
    private static final class FaultyChest extends ChestBlockEntity {
        private FaultyChest(BlockPos pos, BlockState state) {
            super(pos, state);
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            if (faultShows) {
                throw new IllegalStateException("this chest cannot be written");
            }
            super.saveAdditional(tag, registries);
        }
    }

    /** Stands for another mod's creature with a fault of its own. */
    private static final class FaultyCow extends Cow {
        private FaultyCow(Level level) {
            super(EntityType.COW, level);
        }

        @Override
        public void addAdditionalSaveData(CompoundTag tag) {
            if (faultShows) {
                throw new IllegalStateException("this cow cannot be written");
            }
            super.addAdditionalSaveData(tag);
        }
    }

    static List<ItemEntity> lying(GerMeleeGameTestScene scene, Item item) {
        return scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(scene.origin, scene.origin).inflate(12),
                entity -> entity.getItem().is(item));
    }
}
