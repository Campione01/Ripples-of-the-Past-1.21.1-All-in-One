package rotp.addons.kingcrimson.gametest;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.replay.EpitaphProtectedItems;

/**
 * Things in a prediction. While the bodies play what was foreseen, whoever is not held goes on taking and giving: that is
 * so afterwards too. What the vision itself moves is the very thing that is there. Whatever happens, each thing is there once.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphItemGameTests {
    private static final int PRESS_AT = 5;
    private static final int SADDLE_SLOT = 400;
    private static final int CHEST_SLOT = 499;
    private static final int FIRST_BAG_SLOT = 500;

    private KingCrimsonEpitaphItemGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_epitaph_item_hands")
    public static void whatChangesHandsDuringThePlaybackIsThereOnce(GameTestHelper helper) {
        KingCrimsonEpitaphFixture scene = scene(helper, "kc-item-hands");
        ServerPlayer user = scene.user;
        user.getInventory().setItem(1, new ItemStack(Items.BOOK));
        user.getInventory().setItem(2, new ItemStack(Items.SHEARS));
        user.getInventory().setItem(9, new ItemStack(Items.GOLD_INGOT, 3));
        user.getInventory().setItem(10, new ItemStack(Items.COPPER_INGOT, 3));
        MinecartChest cart = cart(scene, 4.5D, 1.2D, new ItemStack(Items.DIAMOND, 10), new ItemStack(Items.EMERALD, 5));
        Donkey donkey = donkey(scene, 4.5D, 4.8D, new ItemStack(Items.LAPIS_LAZULI, 10), new ItemStack(Items.COAL, 5));
        donkey.getSlot(SADDLE_SLOT).set(new ItemStack(Items.SADDLE));
        Allay full = still(scene, EntityType.ALLAY, 2.5D, 4.8D);
        full.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COOKIE));
        full.getInventory().addItem(new ItemStack(Items.STICK, 4));
        Allay empty = still(scene, EntityType.ALLAY, 1.2D, 4.8D);
        Sheep sheep = still(scene, EntityType.SHEEP, 1.0D, 0.6D);
        BooleanSupplier ended = scene.endStateReaches(donkey);
        helper.runAfterDelay(PRESS_AT, () -> scene.guarded(() -> {
            EpitaphSession session = scene.predict(cart, donkey, full, empty, sheep);
            session.foreseeAll();
            for (Entity body : List.of(cart, donkey, full, empty, sheep)) {
                var track = session.record().track(body.getId());
                helper.assertTrue(session.binder().of(body) != null && track != null && track.checkpoint() != null,
                        "Setup: the " + body.getType().toShortString() + " is not held on a track with an end state");
            }
            // An empty hand takes, a book is given, the sheep is shorn; then the chest of the cart and the one of the donkey.
            click(user, full, false);
            hold(user, 1);
            click(user, empty, false);
            hold(user, 2);
            click(user, sheep, false);
            click(user, cart, false);
            moveOver(scene, Items.DIAMOND, Items.GOLD_INGOT);
            click(user, donkey, true);
            moveOver(scene, Items.LAPIS_LAZULI, Items.SADDLE, Items.COPPER_INGOT);
            int wool = free(scene, Items.WHITE_WOOL);
            helper.assertTrue(sheep.isSheared() && wool > 0, "Setup: the sheep was not shorn");
            helper.runAfterDelay(65, () -> scene.guarded(() -> {
                helper.assertTrue(session.binder().isEmpty() && ended.getAsBoolean(),
                        "Setup: the end state of its track did not reach the donkey");
                once(scene, Items.DIAMOND, 10, cart, 0);
                once(scene, Items.EMERALD, 0, cart, 5);
                once(scene, Items.GOLD_INGOT, 0, cart, 3);
                once(scene, Items.LAPIS_LAZULI, 10, donkey, 0);
                once(scene, Items.COAL, 0, donkey, 5);
                once(scene, Items.COPPER_INGOT, 0, donkey, 3);
                once(scene, Items.SADDLE, 1, donkey, 0);
                once(scene, Items.COOKIE, 1, full, 0);
                once(scene, Items.STICK, 4, full, 0);
                once(scene, Items.BOOK, 0, empty, 1);
                scene.rule(sheep.isSheared() && free(scene, Items.WHITE_WOOL) == wool, "the sheep that was shorn during the playback has "
                        + (sheep.isSheared() ? "no" : "its") + " wool, and of " + wool + " there are " + free(scene, Items.WHITE_WOOL));
                scene.finish("What changes hands during the playback is there once");
            }));
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 150, batch = "kc_epitaph_item_pickup")
    public static void aForeseenPickUpTakesTheThingItself(GameTestHelper helper) {
        KingCrimsonEpitaphFixture scene = scene(helper, "kc-item-pick");
        // Six tenths of this are foreseen: the vision goes on for a while after the last thing in it is taken up.
        KingCrimsonConfig.EPITAPH_MAX_FORESIGHT_SECONDS.set(2);
        Zombie taker = armed(scene, 5.5D, Items.WOODEN_SWORD);
        Zombie late = armed(scene, 13.5D, Items.STONE_SWORD);
        // Too fresh for the first ten ticks of the vision.
        ItemEntity forTaker = lay(scene, 5.5D, new ItemStack(Items.IRON_SWORD), 10);
        ItemEntity forLate = lay(scene, 13.0D, new ItemStack(Items.DIAMOND_SWORD), 10);
        // Two heaps of one thing look for each other every 40 ticks of their life: in the eighth of the vision.
        ItemEntity heap = lay(scene, 9.0D, new ItemStack(Items.COBBLESTONE, 3), 100);
        ItemEntity another = lay(scene, 9.3D, new ItemStack(Items.COBBLESTONE, 4), 100);
        EpitaphSession[] running = new EpitaphSession[1];
        int[] all = new int[1];
        helper.runAfterDelay(PRESS_AT, () -> scene.guarded(() -> {
            heap.tickCount = 32;
            another.tickCount = 32;
            EpitaphSession session = scene.predict(taker, forTaker, late, forLate, heap, another);
            session.foreseeAll();
            List<RecordedOp.ItemMoves> moves = KingCrimsonEpitaphFixture.ops(session, RecordedOp.ItemMoves.class);
            for (Entity actor : List.of(taker, late)) {
                helper.assertTrue(moves.stream().filter(op -> op.actor().equals(ActorKey.of(actor))).count() == 1,
                        "Setup: in the vision a zombie did not take up the sword at its feet once: " + moves);
            }
            helper.assertTrue(moves.size() == 3 && KingCrimsonEpitaphFixture.ops(session, RecordedOp.Remove.class).stream()
                    .filter(op -> op.actor().equals(ActorKey.of(heap)) || op.actor().equals(ActorKey.of(another))).count() == 1,
                    "Setup: in the vision the two heaps did not become one: " + moves);
            all[0] = moves.stream().mapToInt(op -> KingCrimsonEpitaphFixture.tickOf(session, op)).max().orElseThrow();
            helper.assertTrue(all[0] + 1 < session.clock().foresight(), "Setup: the vision of " + session.clock().foresight()
                    + " ticks ends with the last thing that is taken up, in its tick " + all[0]);
            // The player comes by first, when the real sword may be taken.
            forLate.setNoPickUpDelay();
            Vec3 there = scene.spot(12.0D, 2.0D, 2.5D);
            scene.user.moveTo(there.x, there.y, there.z);
            running[0] = session;
        }));
        helper.onEachTick(() -> scene.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || session.passed() <= all[0]) {
                return;
            }
            running[0] = null;
            helper.assertTrue(!session.ended(), "Setup: the prediction is over already: " + session.endedAs());
            helper.assertTrue(scene.user.getInventory().countItem(Items.DIAMOND_SWORD) == 1,
                    "Setup: the player did not take the sword before the zombie");
            // Called off before its end: nothing is put on anybody after this.
            session.end(EpitaphEnd.CANCELLED);
            once(scene, Items.IRON_SWORD, 0, taker, 1);
            once(scene, Items.WOODEN_SWORD, 1, taker, 0);
            once(scene, Items.DIAMOND_SWORD, 1, late, 0);
            once(scene, Items.STONE_SWORD, 0, late, 1);
            scene.rule(free(scene, Items.COBBLESTONE) == 7 && heap.isRemoved() != another.isRemoved(), "of the two heaps with 3 and 4"
                    + " there are " + free(scene, Items.COBBLESTONE) + " left on the ground, "
                    + (heap.isRemoved() == another.isRemoved() ? "not " : "") + "in one heap");
            scene.finish("A foreseen pick-up takes the thing itself");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_epitaph_item_lost")
    public static void whatABrokenCartAndADeadDonkeyHeldFallsOnce(GameTestHelper helper) {
        KingCrimsonEpitaphFixture scene = scene(helper, "kc-item-lost");
        ServerPlayer user = scene.user;
        user.getInventory().setItem(9, new ItemStack(Items.GOLD_INGOT, 3));
        user.getInventory().setItem(10, new ItemStack(Items.COPPER_INGOT, 3));
        MinecartChest opened = cart(scene, 4.5D, 1.2D, new ItemStack(Items.DIAMOND, 10), new ItemStack(Items.EMERALD, 5));
        MinecartChest shut = cart(scene, 8.5D, 2.9D, new ItemStack(Items.QUARTZ, 7));
        Donkey donkey = donkey(scene, 4.5D, 5.0D, new ItemStack(Items.LAPIS_LAZULI, 10), new ItemStack(Items.COAL, 5));
        helper.runAfterDelay(PRESS_AT, () -> scene.guarded(() -> {
            EpitaphSession session = scene.predict(opened, shut, donkey, shotAt(scene, opened), shotAt(scene, shut), shotAt(scene, donkey));
            session.foreseeAll();
            for (Entity cart : List.of(opened, shut)) {
                helper.assertTrue(KingCrimsonEpitaphFixture.ops(session, RecordedOp.Remove.class).stream()
                        .anyMatch(op -> op.actor().equals(ActorKey.of(cart))), "Setup: in the vision an arrow did not break a cart");
            }
            helper.assertTrue(KingCrimsonEpitaphFixture.ops(session, RecordedOp.Death.class).stream()
                    .anyMatch(op -> op.victim().equals(ActorKey.of(donkey))), "Setup: in the vision an arrow did not kill the donkey");
            // Before the arrows come, something is taken out of one cart and of the donkey's chest, and something put in.
            click(user, opened, false);
            moveOver(scene, Items.EMERALD, Items.GOLD_INGOT);
            click(user, donkey, true);
            moveOver(scene, Items.COAL, Items.COPPER_INGOT);
            helper.runAfterDelay(65, () -> scene.guarded(() -> {
                helper.assertTrue(session.binder().isEmpty() && opened.isRemoved() && shut.isRemoved() && !donkey.isAlive(),
                        "Setup: what the vision broke and killed is still there");
                once(scene, Items.DIAMOND, 10, opened, 0);
                once(scene, Items.EMERALD, 5, opened, 0);
                once(scene, Items.GOLD_INGOT, 3, opened, 0);
                once(scene, Items.QUARTZ, 7, shut, 0);
                once(scene, Items.CHEST_MINECART, 2, shut, 0);
                once(scene, Items.LAPIS_LAZULI, 10, donkey, 0);
                once(scene, Items.COAL, 5, donkey, 0);
                once(scene, Items.COPPER_INGOT, 3, donkey, 0);
                once(scene, Items.CHEST, 1, donkey, 0);
                scene.finish("What a broken cart and a dead donkey held falls once");
            }));
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_epitaph_item_sword")
    public static void aSwordThatIsNoItemOnTheGroundIsThereOnceAfterThePlayback(GameTestHelper helper) {
        KingCrimsonEpitaphFixture scene = scene(helper, "kc-item-sword");
        scene.user.setItemInHand(InteractionHand.MAIN_HAND, scene.antiqueSword("thrown away"));
        Entity lay = scene.layDown(scene.antiqueSword("taken up"), 3.5D, 2.5D);
        Zombie zombie = armed(scene, 9.5D, Items.WOODEN_SWORD);
        zombie.setItemSlot(EquipmentSlot.MAINHAND, scene.antiqueSword("let fall"));
        ItemEntity better = lay(scene, 9.5D, new ItemStack(Items.NETHERITE_SWORD), 3);
        helper.runAfterDelay(PRESS_AT, () -> scene.guarded(() -> {
            EpitaphSession session = scene.predict(lay, zombie, better);
            session.foreseeAll();
            helper.assertTrue(session.binder().of(lay) != null, "Setup: the sword on the ground is not held on a track");
            helper.assertTrue(KingCrimsonEpitaphFixture.ops(session, RecordedOp.ItemMoves.class).size() == 1
                    && zombie.getMainHandItem().getHoverName().getString().equals("let fall"),
                    "Setup: the zombie does not let its sword fall for the better one in the vision first");
            scene.throwAwayAndTakeUp(scene.user, lay);
            helper.runAfterDelay(65, () -> scene.guarded(() -> {
                helper.assertTrue(session.binder().isEmpty(), "Setup: the prediction is not over");
                scene.swordsAre(scene.user, List.of("taken up"), List.of("let fall", "thrown away"));
                once(scene, Items.NETHERITE_SWORD, 0, zombie, 1);
                scene.finish("A sword that is no item on the ground is there once after the playback");
            }));
        }));
    }

    private static KingCrimsonEpitaphFixture scene(GameTestHelper helper, String name) {
        KingCrimsonEpitaphFixture scene = new KingCrimsonEpitaphFixture(helper, name, 3, 18, 7);
        scene.budget(0);
        scene.noReflexErase();
        int seconds = KingCrimsonConfig.EPITAPH_MAX_FORESIGHT_SECONDS.get();
        scene.base.onClose(() -> KingCrimsonConfig.EPITAPH_MAX_FORESIGHT_SECONDS.set(seconds));
        KingCrimsonConfig.EPITAPH_MAX_FORESIGHT_SECONDS.set(1);
        return scene;
    }

    private static MinecartChest cart(KingCrimsonEpitaphFixture scene, double x, double z, ItemStack... things) {
        Vec3 at = scene.spot(x, 2.0D, z);
        MinecartChest cart = new MinecartChest(scene.level, at.x, at.y, at.z);
        for (int slot = 0; slot < things.length; slot++) {
            cart.setItem(slot, things[slot]);
        }
        return scene.thing(cart);
    }

    // Tame, and nobody's: no creature of the player who foresees is taken along.
    private static Donkey donkey(KingCrimsonEpitaphFixture scene, double x, double z, ItemStack... things) {
        Donkey donkey = still(scene, EntityType.DONKEY, x, z);
        donkey.setTamed(true);
        donkey.getSlot(CHEST_SLOT).set(new ItemStack(Items.CHEST));
        for (int slot = 0; slot < things.length; slot++) {
            donkey.getSlot(FIRST_BAG_SLOT + slot).set(things[slot]);
        }
        return donkey;
    }

    private static <T extends Mob> T still(KingCrimsonEpitaphFixture scene, EntityType<T> type, double x, double z) {
        T mob = scene.mob(type, x, z);
        mob.setNoAi(true);
        return mob;
    }

    // It takes up a better sword, and lets its own fall for it.
    private static Zombie armed(KingCrimsonEpitaphFixture scene, double x, Item sword) {
        Zombie zombie = still(scene, EntityType.ZOMBIE, x, 2.5D);
        zombie.setCanPickUpLoot(true);
        zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(sword));
        zombie.setGuaranteedDrop(EquipmentSlot.MAINHAND);
        return zombie;
    }

    private static ItemEntity lay(KingCrimsonEpitaphFixture scene, double x, ItemStack stack, int pickUpDelayTicks) {
        Vec3 at = scene.spot(x, 2.0D, 2.5D);
        ItemEntity item = new ItemEntity(scene.level, at.x, at.y, at.z, stack, 0.0D, 0.0D, 0.0D);
        item.setPickUpDelay(pickUpDelayTicks + PRESS_AT);
        return scene.thing(item);
    }

    // A shot of nobody's that comes straight at it, a block each tick, and is more than it can take.
    private static AbstractArrow shotAt(KingCrimsonEpitaphFixture scene, Entity target) {
        Vec3 at = new Vec3(scene.spot(15.5D, 2.0D, 0.0D).x, target.getY(0.6D), target.getZ());
        Arrow arrow = new Arrow(scene.level, at.x, at.y, at.z, new ItemStack(Items.ARROW), null);
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(-1.0D, 0.0D, 0.0D);
        arrow.setBaseDamage(100.0D);
        return scene.thing(arrow);
    }

    // What the client of the player sends when they choose a place of the hotbar.
    private static void hold(ServerPlayer player, int slot) {
        player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(slot));
    }

    // And when they click an entity with the right button.
    private static void click(ServerPlayer player, Entity target, boolean sneaking) {
        player.connection.handleInteract(ServerboundInteractPacket.createInteractionPacket(target, sneaking, InteractionHand.MAIN_HAND));
    }

    // And when they shift-click the first stack of each of these in the chest that is open, and close it: it goes to the other side.
    private static void moveOver(KingCrimsonEpitaphFixture scene, Item... things) {
        ServerPlayer player = scene.user;
        var menu = player.containerMenu;
        scene.helper.assertTrue(menu != player.inventoryMenu, "Setup: a right click opened no chest");
        for (Item item : things) {
            Slot from = menu.slots.stream().filter(slot -> slot.getItem().is(item)).findFirst().orElse(null);
            scene.helper.assertTrue(from != null, "Setup: no " + item + " in the open chest or with the player");
            player.connection.handleContainerClick(new ServerboundContainerClickPacket(menu.containerId, menu.getStateId(), from.index, 0,
                    ClickType.QUICK_MOVE, ItemStack.EMPTY, new Int2ObjectOpenHashMap<>()));
            scene.helper.assertTrue(!from.hasItem(), "Setup: " + item + " did not go to the other side");
        }
        player.connection.handleContainerClose(new ServerboundContainerClosePacket(menu.containerId));
    }

    // So many are free, with the player or on the ground, and so many with whoever holds things.
    private static void once(KingCrimsonEpitaphFixture scene, Item item, int free, Entity holder, int held) {
        int freeNow = free(scene, item);
        int heldNow = holder.isRemoved() ? 0 : count(holder instanceof ContainerEntity chest ? chest.getItemStacks().stream()
                : EpitaphProtectedItems.nativeDropStacks((LivingEntity) holder).stream(), item);
        scene.rule(freeNow == free && heldNow == held, item + ": " + freeNow + " with the player or on the ground and " + heldNow
                + " with the " + holder.getType().toShortString() + ", not " + free + " and " + held);
    }

    private static int free(KingCrimsonEpitaphFixture scene, Item item) {
        AABB around = AABB.encapsulatingFullBlocks(scene.absolute(-6, 0, -6), scene.absolute(24, 10, 14));
        return scene.user.getInventory().countItem(item) + count(scene.level.getEntitiesOfClass(ItemEntity.class, around, Entity::isAlive)
                .stream().map(ItemEntity::getItem), item);
    }

    private static int count(Stream<ItemStack> stacks, Item item) {
        return stacks.filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }
}
