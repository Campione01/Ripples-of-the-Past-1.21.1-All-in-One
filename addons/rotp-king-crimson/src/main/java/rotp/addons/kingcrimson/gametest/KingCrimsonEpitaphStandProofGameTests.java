package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp.ItemMove;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp.ItemPlace;
import rotp.addons.kingcrimson.epitaph.replay.OpExecutor;
import rotp.core.init.ModDataAttachmentTypes;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = KingCrimsonAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class KingCrimsonEpitaphStandProofGameTests {
    private static final TagKey<Item> STAND_PROOF =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final Item ORDINARY = Items.COBBLESTONE;
    private static final int REPLAY_TICK = 1;
    static Item protectedItem;

    private KingCrimsonEpitaphStandProofGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterEvent event) {
        if (GameTestHooks.isGametestServer()) {
            event.register(Registries.ITEM, KingCrimsonAddon.id("gametest_stand_proof"),
                    () -> protectedItem = new Item(new Item.Properties()));
        }
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_stand_proof_pickup")
    public static void replayLeavesTheCurrentProtectedPickupWhereItIs(GameTestHelper helper) {
        withReplay(helper, "kc-proof-pickup", scene -> {
            Zombie wearer = wearer(scene);
            EpitaphSession session = begin(scene, wearer);
            ItemEntity ordinary = scene.thing(drop(scene, 8.5D, new ItemStack(ORDINARY)));
            ItemStack current = named(protectedItem, 3, "current ground stack");
            ItemEntity original = scene.thing(drop(scene, 10.5D, current.copy()));
            Vec3 presentPosition = original.position();
            session.registerFree(ordinary);
            session.registerFree(original);

            // The room records the removal first and names the item in the moves that follow.
            recordPickup(session, wearer, original, EquipmentSlot.MAINHAND, new ItemStack(ORDINARY));
            session.record().add(REPLAY_TICK,
                    new RecordedOp.Remove(ActorKey.of(ordinary), ActorKey.of(wearer), Entity.RemovalReason.DISCARDED));
            OpExecutor.run(session, REPLAY_TICK);

            helper.assertTrue(ordinary.isRemoved(), "Setup: the untagged recorded removal did not run");
            scene.rule(isCurrentDrop(scene, original, current, presentPosition),
                    "the recorded pickup removed or moved the current protected ground stack");
            scene.rule(wearer.getMainHandItem().isEmpty(), "the recorded pickup equipped a result from a protected source");
            scene.finish("Replay leaves protected pickups in place");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_stand_proof_equipment")
    public static void replayKeepsCurrentProtectedSlotsAndOmitsHistoricalProtectedGear(GameTestHelper helper) {
        withReplay(helper, "kc-proof-gear", scene -> {
            Zombie wearer = wearer(scene);
            ItemStack current = named(protectedItem, 2, "current held stack");
            wearer.setItemSlot(EquipmentSlot.MAINHAND, current.copy());
            wearer.setItemSlot(EquipmentSlot.FEET, current.copy());
            EpitaphSession session = begin(scene, wearer);
            ActorKey actor = ActorKey.of(wearer);
            ItemStack helmet = new ItemStack(Items.IRON_HELMET);
            helper.assertTrue(!helmet.is(STAND_PROOF), "Setup: the ordinary helmet is tagged");
            recordMoves(session, wearer, new ItemMove(new ItemPlace.Worn(actor, EquipmentSlot.HEAD), ItemPlace.Nowhere.NOWHERE,
                    new ItemStack(Items.LEATHER_HELMET)),
                    new ItemMove(ItemPlace.Nowhere.NOWHERE, new ItemPlace.Worn(actor, EquipmentSlot.HEAD), helmet));
            recordMoves(session, wearer, new ItemMove(ItemPlace.Nowhere.NOWHERE, new ItemPlace.Worn(actor, EquipmentSlot.MAINHAND),
                    new ItemStack(ORDINARY)));
            recordMoves(session, wearer, new ItemMove(new ItemPlace.Worn(actor, EquipmentSlot.FEET), ItemPlace.Nowhere.NOWHERE,
                    new ItemStack(ORDINARY)));
            recordMoves(session, wearer, new ItemMove(ItemPlace.Nowhere.NOWHERE, new ItemPlace.Worn(actor, EquipmentSlot.OFFHAND),
                    new ItemStack(protectedItem)));
            OpExecutor.run(session, REPLAY_TICK);

            helper.assertTrue(ItemStack.matches(wearer.getItemBySlot(EquipmentSlot.HEAD), helmet),
                    "Setup: the untagged recorded equipment operation did not run");
            scene.rule(ItemStack.matches(wearer.getMainHandItem(), current),
                    "recorded equipment replaced the current protected hand stack");
            scene.rule(ItemStack.matches(wearer.getItemBySlot(EquipmentSlot.FEET), current),
                    "an empty recorded slot cleared the current protected stack");
            scene.rule(wearer.getOffhandItem().isEmpty(), "recorded equipment synthesized a historical protected stack");
            scene.finish("Replay respects current and historical protected gear");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_stand_proof_pickup_outputs")
    public static void replayKeepsPickupSourcesWhenTheEquipWouldTouchAProtectedStack(GameTestHelper helper) {
        withReplay(helper, "kc-proof-pickup-out", scene -> {
            Zombie wearer = wearer(scene);
            ItemStack current = named(protectedItem, 1, "current offhand stack");
            wearer.setItemSlot(EquipmentSlot.OFFHAND, current.copy());
            EpitaphSession session = begin(scene, wearer);
            ItemStack input = new ItemStack(ORDINARY, 2);
            ItemEntity forHistorical = scene.thing(drop(scene, 8.5D, input.copy()));
            ItemEntity forCurrent = scene.thing(drop(scene, 10.5D, input.copy()));
            Vec3 historicalInputPosition = forHistorical.position();
            Vec3 currentInputPosition = forCurrent.position();
            session.registerFree(forHistorical);
            session.registerFree(forCurrent);

            recordPickup(session, wearer, forHistorical, EquipmentSlot.MAINHAND, new ItemStack(protectedItem));
            recordPickup(session, wearer, forCurrent, EquipmentSlot.OFFHAND, input.copy());
            OpExecutor.run(session, REPLAY_TICK);

            scene.rule(isCurrentDrop(scene, forHistorical, input, historicalInputPosition),
                    "the recorded pickup consumed an ordinary source for a protected historical result");
            scene.rule(isCurrentDrop(scene, forCurrent, input, currentInputPosition),
                    "the recorded pickup consumed an ordinary source for a protected current slot");
            scene.rule(wearer.getMainHandItem().isEmpty() && ItemStack.matches(wearer.getOffhandItem(), current),
                    "the recorded pickup changed a slot involved in a protected equipment operation");
            scene.finish("A refused recorded pickup preserves its sources");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_stand_proof_spawn")
    public static void replaySpawnsOrdinaryDropsAndCarriersWithoutHistoricalProtectedStacks(GameTestHelper helper) {
        withReplay(helper, "kc-proof-spawn", scene -> {
            Zombie wearer = wearer(scene);
            EpitaphSession session = begin(scene, wearer);
            ItemStack ordinary = new ItemStack(ORDINARY, 4);
            ItemEntity ordinaryDrop = drop(scene, 8.5D, ordinary);
            ItemEntity protectedDrop = drop(scene, 10.5D, new ItemStack(protectedItem));
            Zombie recordedCarrier = EntityType.ZOMBIE.create(scene.level);
            helper.assertTrue(recordedCarrier != null, "Setup: no historical carrier");
            recordedCarrier.setPos(scene.spot(12.5D, 2.0D, 2.5D));
            recordedCarrier.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(protectedItem));
            recordedCarrier.setItemSlot(EquipmentSlot.OFFHAND, ordinary.copy());
            recordSpawn(session, wearer, ordinaryDrop);
            recordSpawn(session, wearer, protectedDrop);
            recordSpawn(session, wearer, recordedCarrier);
            OpExecutor.run(session, REPLAY_TICK);

            Entity ordinaryBody = session.bodyOf(ActorKey.of(ordinaryDrop));
            helper.assertTrue(ordinaryBody instanceof ItemEntity item && ItemStack.matches(item.getItem(), ordinary),
                    "Setup: the ordinary recorded drop did not spawn");
            Entity carrierBody = session.bodyOf(ActorKey.of(recordedCarrier));
            if (carrierBody != null) {
                scene.base.track(carrierBody);
            }
            helper.assertTrue(carrierBody instanceof Zombie
                    && ItemStack.matches(((Zombie) carrierBody).getOffhandItem(), ordinary),
                    "Setup: the recorded carrier lost its ordinary gear");
            scene.rule(scene.level.getEntity(protectedDrop.getId()) == null,
                    "the replay spawned a historical protected dropped stack");
            scene.rule(((Zombie) carrierBody).getMainHandItem().isEmpty(),
                    "the replay spawned a carrier with historical protected gear");
            scene.finish("Replay excludes protected stacks from historical spawns");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_stand_proof_trade")
    public static void replayedMerchantRetainsOrdinaryOffersWithoutHistoricalProtectedTrades(GameTestHelper helper) {
        withReplay(helper, "kc-proof-trade", scene -> {
            Zombie actor = wearer(scene);
            EpitaphSession session = begin(scene, actor);
            Villager merchant = EntityType.VILLAGER.create(scene.level);
            helper.assertTrue(merchant != null, "Setup: no historical merchant");
            merchant.setPos(scene.spot(11.5D, 2.0D, 2.5D));
            MerchantOffers offers = new MerchantOffers();
            offers.add(new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(ORDINARY), 8, 1, 0.05F));
            offers.add(new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(protectedItem), 8, 1, 0.05F));
            offers.add(new MerchantOffer(new ItemCost(protectedItem), new ItemStack(Items.EMERALD), 8, 1, 0.05F));
            merchant.setOffers(offers);
            recordSpawn(session, actor, merchant);
            OpExecutor.run(session, REPLAY_TICK);

            Entity body = session.bodyOf(ActorKey.of(merchant));
            if (body != null) {
                scene.base.track(body);
            }
            helper.assertTrue(body instanceof Villager, "Setup: the recorded merchant did not spawn");
            MerchantOffers actual = ((Villager) body).getOffers();
            helper.assertTrue(actual.stream().anyMatch(offer -> offer.getCostA().is(Items.EMERALD)
                    && offer.getResult().is(ORDINARY)), "Setup: the merchant lost its ordinary trade");
            scene.rule(actual.stream().noneMatch(offer -> offer.getCostA().is(STAND_PROOF)
                    || offer.getResult().is(STAND_PROOF)),
                    "the replay synthesized a historical trade with a protected input or output");
            scene.finish("A replayed merchant keeps only eligible historical trades");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_stand_proof_foreseen_loot")
    public static void replayedDeathOmitsHistoricalProtectedLoot(GameTestHelper helper) {
        withReplay(helper, "kc-proof-old-loot", scene -> {
            Zombie victim = wearer(scene);
            EpitaphSession session = begin(scene, victim);
            ItemStack ordinary = named(ORDINARY, 4, "recorded ordinary loot");
            ItemStack historical = named(protectedItem, 5, "historical protected loot");
            RecordedOp.Drop ordinaryDrop = recordDrop(scene, 8.5D, ordinary);
            RecordedOp.Drop protectedDrop = recordDrop(scene, 10.5D, historical);
            List<List<ItemEntity>> events = watchDeath(scene, victim);
            replayDeath(session, victim, List.of(ordinaryDrop, protectedDrop));

            helper.assertTrue(!victim.isAlive() && events.size() == 1, "Setup: the foreseen death did not post one drops event");
            helper.assertTrue(scene.level.getEntity(ordinaryDrop.child().id()) instanceof ItemEntity drop
                    && ItemStack.matches(drop.getItem(), ordinary),
                    "Setup: the foreseen death did not replay ordinary loot");
            scene.rule(scene.level.getEntity(protectedDrop.child().id()) == null
                    && events.getFirst().stream().noneMatch(item -> item.getItem().is(STAND_PROOF)),
                    "the foreseen death reconstructed historical protected loot");
            scene.finish("Replay excludes historical protected death loot");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "kc_stand_proof_native_loot")
    public static void replayedDeathDropsCurrentProtectedGearAtTheVictimsPosition(GameTestHelper helper) {
        withReplay(helper, "kc-proof-live-loot", scene -> {
            Zombie victim = wearer(scene);
            EpitaphSession session = begin(scene, victim);
            ItemStack current = named(protectedItem, 3, "current guaranteed drop");
            ItemStack noDrop = named(protectedItem, 1, "current zero drop chance");
            victim.setItemSlot(EquipmentSlot.MAINHAND, current.copy());
            victim.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
            victim.setItemSlot(EquipmentSlot.OFFHAND, noDrop.copy());
            victim.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
            Vec3 presentPosition = scene.spot(11.5D, 2.0D, 2.5D);
            victim.setPos(presentPosition);
            ItemStack ordinary = named(ORDINARY, 4, "recorded ordinary loot");
            RecordedOp.Drop ordinaryDrop = recordDrop(scene, 8.5D, ordinary);
            List<List<ItemEntity>> events = watchDeath(scene, victim);
            replayDeath(session, victim, List.of(ordinaryDrop));

            helper.assertTrue(!victim.isAlive() && events.size() == 1, "Setup: the foreseen death did not post one drops event");
            helper.assertTrue(scene.level.getEntity(ordinaryDrop.child().id()) instanceof ItemEntity drop
                    && ItemStack.matches(drop.getItem(), ordinary),
                    "Setup: the foreseen death did not replay ordinary loot");
            List<ItemEntity> presentDrops = events.getFirst().stream().filter(item -> item.getItem().is(STAND_PROOF)).toList();
            scene.rule(presentDrops.size() == 1 && isCurrentDrop(scene, presentDrops.getFirst(), current, presentPosition)
                    && victim.getMainHandItem().isEmpty(),
                    "the foreseen death suppressed or relocated the victim's native protected equipment drop");
            scene.rule(ItemStack.matches(victim.getOffhandItem(), noDrop),
                    "the foreseen death cleared protected equipment whose native drop chance was zero");
            scene.finish("A foreseen death preserves the victim's native protected drops");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 90, batch = "kc_stand_proof_checkpoint")
    public static void replayCheckpointPreservesCurrentProtectedSlots(GameTestHelper helper) {
        withReplay(helper, "kc-proof-close", scene -> {
            foreseeOneSecond(scene);
            Zombie wearer = wearer(scene);
            ItemStack ordinary = new ItemStack(Items.IRON_HELMET);
            ItemStack historical = named(protectedItem, 1, "historical offhand");
            wearer.setItemSlot(EquipmentSlot.HEAD, ordinary.copy());
            wearer.setItemSlot(EquipmentSlot.OFFHAND, historical);
            BooleanSupplier ended = scene.endStateReaches(wearer);
            EpitaphSession session = scene.pressAtFriend(wearer);
            session.foreseeAll();
            var track = session.record().track(wearer.getId());
            helper.assertTrue(session.binder().of(wearer) != null && track != null && track.checkpoint() != null,
                    "Setup: the actual prediction did not capture a checkpoint for the wearer");
            helper.assertTrue(!ordinary.is(STAND_PROOF) && KingCrimsonEpitaphFixture.ops(session, RecordedOp.ItemMoves.class)
                            .stream().noneMatch(op -> op.owners().anyMatch(ActorKey.of(wearer)::equals)),
                    "Setup: the vision moved something of the wearer's, and nobody but the player should");
            ItemStack current = named(protectedItem, 2, "current main hand");
            wearer.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            wearer.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            wearer.setItemSlot(EquipmentSlot.MAINHAND, current.copy());

            helper.runAfterDelay(65, () -> scene.guarded(() -> {
                helper.assertTrue(session.passed() >= track.lastTick() && session.binder().of(wearer) == null && ended.getAsBoolean(),
                        "Setup: the actual end-of-track checkpoint did not reach the wearer");
                scene.rule(wearer.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                        "the end-of-track checkpoint gave back the helmet that was taken off the wearer during the playback");
                scene.rule(ItemStack.matches(wearer.getMainHandItem(), current),
                        "the end-of-track checkpoint cleared a current protected slot");
                scene.rule(wearer.getOffhandItem().isEmpty(),
                        "the end-of-track checkpoint synthesized historical protected gear");
                scene.finish("The final checkpoint respects protected slots");
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 90, batch = "kc_stand_proof_changed_places")
    public static void replayCheckpointKeepsWhatLayWhereAProtectedStackLiesNow(GameTestHelper helper) {
        withReplay(helper, "kc-proof-swap", scene -> {
            foreseeOneSecond(scene);
            Zombie wearer = wearer(scene);
            ItemStack helmet = new ItemStack(Items.IRON_HELMET);
            ItemStack held = named(protectedItem, 1, "changed hands");
            ItemStack shield = named(Items.SHIELD, 1, "changed hands with it");
            wearer.setItemSlot(EquipmentSlot.HEAD, helmet.copy());
            wearer.setItemSlot(EquipmentSlot.MAINHAND, held.copy());
            wearer.setItemSlot(EquipmentSlot.OFFHAND, shield.copy());
            BooleanSupplier ended = scene.endStateReaches(wearer);
            EpitaphSession session = scene.pressAtFriend(wearer);
            session.foreseeAll();
            var track = session.record().track(wearer.getId());
            helper.assertTrue(session.binder().of(wearer) != null && track != null && track.checkpoint() != null,
                    "Setup: the actual prediction did not capture a checkpoint for the wearer");
            ItemStack packed = named(protectedItem, 1, "in the backpack");
            ItemStack bread = new ItemStack(Items.BREAD, 3);
            wearer.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            wearer.setItemSlot(EquipmentSlot.MAINHAND, shield.copy());
            wearer.setItemSlot(EquipmentSlot.OFFHAND, held.copy());
            var backpack = wearer.getData(ModDataAttachmentTypes.CREATURE_BACKPACK);
            backpack.resize(wearer, 9);
            backpack.items().setItem(0, packed.copy());
            backpack.items().setItem(4, bread.copy());

            helper.runAfterDelay(65, () -> scene.guarded(() -> {
                helper.assertTrue(session.passed() >= track.lastTick() && session.binder().of(wearer) == null && ended.getAsBoolean(),
                        "Setup: the actual end-of-track checkpoint did not reach the wearer");
                scene.rule(wearer.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                        "the end-of-track checkpoint gave back the helmet that was taken off the wearer during the playback");
                scene.rule(ItemStack.matches(wearer.getOffhandItem(), held),
                        "the end-of-track checkpoint moved or changed a current protected stack");
                scene.rule(ItemStack.matches(wearer.getMainHandItem(), shield),
                        "the end-of-track checkpoint lost the ordinary stack a protected one changed places with");
                var carried = wearer.getData(ModDataAttachmentTypes.CREATURE_BACKPACK).items();
                scene.rule(ItemStack.matches(carried.getItem(0), packed) && ItemStack.matches(carried.getItem(4), bread),
                        "the end-of-track checkpoint emptied a backpack with a protected stack in it");
                scene.finish("The final checkpoint keeps what lay where a protected stack lies now");
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_stand_proof_item_root")
    public static void crosshairItemReplayLeavesAProtectedRootAtItsCurrentPosition(GameTestHelper helper) {
        withReplay(helper, "kc-proof-root", scene -> {
            ItemEntity ordinary = scene.thing(drop(scene, 6.5D, new ItemStack(ORDINARY)));
            Vec3 recordedPosition = ordinary.position();
            EpitaphSession ordinarySession = scene.pressAtFriend(ordinary);
            helper.assertTrue(ordinarySession.binder().of(ordinary) != null, "Setup: the untagged item was not targeted");
            ordinary.setPos(scene.spot(8.5D, 2.0D, 2.5D));
            helper.runAfterDelay(6, () -> scene.guarded(() -> {
                helper.assertTrue(ordinarySession.passed() >= 1 && ordinary.position().equals(recordedPosition),
                        "Setup: the ordinary item did not follow its playback track");
                ordinarySession.end(EpitaphEnd.CANCELLED);

                ItemEntity original = scene.thing(drop(scene, 10.5D, new ItemStack(ORDINARY)));
                EpitaphSession session = scene.pressAtFriend(original);
                helper.assertTrue(session.binder().of(original) != null, "Setup: the root was untagged at the crosshair press");
                ItemStack current = named(protectedItem, 2, "current crosshair root");
                Vec3 presentPosition = scene.spot(13.5D, 2.0D, 2.5D);
                original.setItem(current.copy());
                original.setPos(presentPosition);
                helper.runAfterDelay(6, () -> scene.guarded(() -> {
                    helper.assertTrue(session.passed() >= 1, "Setup: the second prediction did not reach playback");
                    scene.rule(isCurrentDrop(scene, original, current, presentPosition),
                            "the crosshair playback track moved or overwrote a newly protected dropped root");
                    scene.finish("A protected dropped root stays in place while its prediction plays");
                }));
            }));
        });
    }

    private static void withReplay(GameTestHelper helper, String name, Consumer<KingCrimsonEpitaphFixture> check) {
        var scene = new KingCrimsonEpitaphFixture(helper, name, 3, 16, 7);
        scene.budget(0);
        scene.noReflexErase();
        helper.runAfterDelay(5, () -> scene.guarded(() -> {
            bindTestTag(scene);
            check.accept(scene);
        }));
    }

    private static void foreseeOneSecond(KingCrimsonEpitaphFixture scene) {
        int seconds = KingCrimsonConfig.EPITAPH_MAX_FORESIGHT_SECONDS.get();
        scene.base.onClose(() -> KingCrimsonConfig.EPITAPH_MAX_FORESIGHT_SECONDS.set(seconds));
        KingCrimsonConfig.EPITAPH_MAX_FORESIGHT_SECONDS.set(1);
    }

    private static Zombie wearer(KingCrimsonEpitaphFixture scene) {
        Zombie wearer = scene.hunter(EntityType.ZOMBIE, 6.5D, 2.5D);
        wearer.setNoAi(true);
        return wearer;
    }

    private static EpitaphSession begin(KingCrimsonEpitaphFixture scene, Zombie actor) {
        EpitaphSession session = scene.predict(actor);
        scene.helper.assertTrue(session.binder().of(actor) != null, "Setup: the replay actor was not bound");
        return session;
    }

    private static ItemStack named(Item item, int count, String name) {
        ItemStack stack = new ItemStack(item, count);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }

    private static ItemEntity drop(KingCrimsonEpitaphFixture scene, double x, ItemStack stack) {
        Vec3 at = scene.spot(x, 2.0D, 2.5D);
        ItemEntity drop = new ItemEntity(scene.level, at.x, at.y, at.z, stack);
        drop.setNeverPickUp();
        drop.setNoGravity(true);
        drop.setDeltaMovement(Vec3.ZERO);
        return drop;
    }

    private static boolean isCurrentDrop(KingCrimsonEpitaphFixture scene, ItemEntity drop, ItemStack stack, Vec3 position) {
        return !drop.isRemoved() && scene.level.getEntity(drop.getUUID()) == drop
                && drop.position().equals(position) && ItemStack.matches(drop.getItem(), stack);
    }

    private static void recordPickup(EpitaphSession session, Zombie wearer, ItemEntity ground, EquipmentSlot slot,
            ItemStack historical) {
        ActorKey source = ActorKey.of(ground);
        ActorKey actor = ActorKey.of(wearer);
        session.record().add(REPLAY_TICK, new RecordedOp.Remove(source, actor, Entity.RemovalReason.DISCARDED));
        recordMoves(session, wearer, new ItemMove(new ItemPlace.Lying(source), new ItemPlace.Worn(actor, slot), historical));
    }

    private static void recordMoves(EpitaphSession session, Zombie actor, ItemMove... moves) {
        session.record().add(REPLAY_TICK, new RecordedOp.ItemMoves(ActorKey.of(actor), List.of(moves)));
    }

    private static void recordSpawn(EpitaphSession session, Zombie actor, Entity historical) {
        session.record().add(REPLAY_TICK, new RecordedOp.Spawn(ActorKey.of(actor), ActorKey.of(historical),
                historical.getType(), historical.saveWithoutId(new CompoundTag()), true));
    }

    private static RecordedOp.Drop recordDrop(KingCrimsonEpitaphFixture scene, double x, ItemStack stack) {
        ItemEntity item = drop(scene, x, stack);
        return new RecordedOp.Drop(ActorKey.of(item), stack.copy(), item.saveWithoutId(new CompoundTag()));
    }

    private static List<List<ItemEntity>> watchDeath(KingCrimsonEpitaphFixture scene, Zombie victim) {
        List<List<ItemEntity>> events = new ArrayList<>();
        scene.listen(LivingDropsEvent.class, event -> {
            if (event.getEntity() == victim) {
                events.add(List.copyOf(event.getDrops()));
            }
        });
        return events;
    }

    private static void replayDeath(EpitaphSession session, Zombie victim, List<RecordedOp.Drop> drops) {
        session.record().add(REPLAY_TICK, new RecordedOp.Death(ActorKey.NONE, ActorKey.of(victim),
                victim.damageSources().genericKill(), drops, 0));
        OpExecutor.run(session, REPLAY_TICK);
    }

    static void bindTestTag(KingCrimsonEpitaphFixture scene) {
        scene.helper.assertTrue(protectedItem != null, "Setup: the GameTest dummy item was not registered");
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags()
                .forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        Map<TagKey<Item>, List<Holder<Item>>> modified = new IdentityHashMap<>(original);
        List<Holder<Item>> members = new ArrayList<>(modified.getOrDefault(STAND_PROOF, List.of()));
        members.add(protectedItem.builtInRegistryHolder());
        modified.put(STAND_PROOF, members);
        scene.base.onClose(() -> BuiltInRegistries.ITEM.bindTags(original));
        BuiltInRegistries.ITEM.bindTags(modified);
        scene.helper.assertTrue(new ItemStack(protectedItem).is(STAND_PROOF)
                && !new ItemStack(ORDINARY).is(STAND_PROOF) && !new ItemStack(Items.EMERALD).is(STAND_PROOF),
                "Setup: the canonical item tag did not distinguish the fixture inputs");
    }
}
