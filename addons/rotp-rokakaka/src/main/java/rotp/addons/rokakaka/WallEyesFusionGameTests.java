package rotp.addons.rokakaka;

import java.util.Arrays;
import java.util.function.Consumer;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.entity.LivingRevivalKind;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WallEyesFusionGameTests {
    private WallEyesFusionGameTests() {}

    @GameTest(template = "empty")
    public static void row2And3OpenAndMatch(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var owner = scene.player(0, 1);
            var other = scene.player(1, 1);
            owner.setHealth(4);
            scene.open(owner);
            var state = RokakakaState.get(owner);
            long now = scene.level.getGameTime();
            test.assertTrue(state.pairingDeadlineGameTime == now + 40 && state.lastUseGameTime == now
                    && owner.getHealth() == 4 && state.exchangeCooldownDeadlineGameTime <= now,
                    "The paid pairing must remain open for 40 ticks without healing or cooldown");
            state.pairingDeadlineGameTime = now;
            scene.eat(other);
            scene.matched(owner, other);
            test.assertTrue(state.exchangeCooldownDeadlineGameTime == now + 600 && FusionScene.count(other) == 0,
                    "The final tick should accept payment and start a 600 tick cooldown");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row4TimeoutRefunds(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var owner = scene.player(0, 1);
            owner.getFoodData().setFoodLevel(12);
            scene.player(1, 0);
            scene.open(owner);
            var state = RokakakaState.get(owner);
            state.pairingDeadlineGameTime = scene.level.getGameTime();
            scene.flush();
            test.assertTrue(Pairings.open(owner) && FusionScene.count(owner) == 0, "Refunded on the last valid tick");
            state.pairingDeadlineGameTime--;
            scene.flush();
            scene.flush();
            test.assertTrue(!Pairings.open(owner) && FusionScene.count(owner) == 1 && owner.getFoodData().getFoodLevel() == 12,
                    "Timeout must return exactly one fruit without giving free food");

            scene.open(owner);
            for (int slot = 0; slot < owner.getInventory().items.size(); slot++) {
                owner.getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
            }
            state.pairingDeadlineGameTime = scene.level.getGameTime() - 1;
            scene.flush();
            var drops = scene.level.getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(2),
                    item -> item.getItem().is(Content.item("new_rokakaka_fruit")));
            test.assertTrue(drops.size() == 1 && drops.getFirst().getItem().getCount() == 1,
                    "A full inventory must drop the refund at the owner's feet");
            drops.getFirst().discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void stalePairingCannotRefundRestoredInventory(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var owner = scene.player(0, 1);
            scene.player(1, 0);
            var mark = RokakakaState.get(owner).save();
            scene.open(owner);
            RokakakaState.get(owner).load(mark);
            owner.setItemInHand(InteractionHand.MAIN_HAND, FusionScene.stack(1));
            scene.flush();
            test.assertTrue(FusionScene.count(owner) == 1 && !Pairings.open(owner),
                    "A stale index entry paid a second fruit after inventory restoration");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row5LogoutDeathDimRefund(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var owner = scene.player(0, 1);
            scene.player(1, 0);
            scene.open(owner);
            NeoForge.EVENT_BUS.post(new EntityTravelToDimensionEvent(owner, Level.NETHER));
            test.assertTrue(!Pairings.open(owner) && FusionScene.count(owner) == 1, "Missing pre-travel refund");
            scene.open(owner);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
            test.assertTrue(!Pairings.open(owner) && FusionScene.count(owner) == 1, "Missing pre-save refund");
            scene.open(owner);
            owner.kill();
            var drops = scene.level.getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(3),
                    item -> item.getItem().is(Content.item("new_rokakaka_fruit")));
            int dropped = drops.stream().mapToInt(item -> item.getItem().getCount()).sum();
            drops.forEach(ItemEntity::discard);
            test.assertTrue(owner.isDeadOrDying() && !Pairings.open(owner) && FusionScene.count(owner) + dropped == 1,
                    "Death should pay one refund subject to keepInventory");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row4And5MobOwnerRefundsFeeder(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var player = scene.player(0, 1);
            var wolf = scene.wolf(player, 1);
            scene.queue(player, wolf);
            scene.flush();
            test.assertTrue(Pairings.open(wolf) && FusionScene.count(player) == 0, "The feeding did not pay for a pairing");
            wolf.kill();
            test.assertTrue(!Pairings.open(wolf) && FusionScene.count(player) == 1, "The feeder did not get the fruit");

            var second = scene.wolf(player, 1);
            scene.queue(player, second);
            scene.flush();
            var id = player.getUUID();
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(player));
            player.discard();
            test.assertTrue(Pairings.open(second), "The feeder's logout closed the wolf's pairing");
            second.kill();
            test.assertTrue(scene.data.refunds.getOrDefault(id, 0) == 1, "Missing offline refund");
            var back = scene.player(0, 0, id);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(back));
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(back));
            test.assertTrue(!scene.data.refunds.containsKey(id) && FusionScene.count(back) == 1,
                    "A pending refund must be paid once on login");
        }
        test.succeed();
    }

    // A world that is played alone is loaded by its host under another name; a game test server has no host of its own.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aRefundWaitsForTheHostUnderAnotherName(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var before = scene.player(0, 2);
            var named = FusionScene.stack(1);
            named.set(DataComponents.CUSTOM_NAME, Component.literal("Named"));
            var items = new ListTag();
            items.add(named.save(before.registryAccess()));
            var wolf = scene.wolf(before, 1);
            scene.queue(before, wolf);
            scene.flush();
            before.getInventory().clearContent();
            var world = before.saveWithoutId(new CompoundTag());
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(before));
            before.discard();
            wolf.kill();
            scene.data.refundItems.put(before.getUUID(), items);
            test.assertTrue(scene.data.refunds.getOrDefault(before.getUUID(), 0) == 1, "Missing offline refund");

            var host = scene.player(0, 0);
            StandUniqueness.hostGoesOn(host, world);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(host));
            test.assertTrue(FusionScene.count(host) == 2 && !scene.data.refunds.containsKey(before.getUUID())
                            && !scene.data.refundItems.containsKey(before.getUUID()),
                    "The refunds still wait for the name the host had before: they have " + FusionScene.count(host));
        }
        test.succeed();
    }

    // A fed pet waits long enough for its owner to eat his own fruit afterwards, even slowed by a cracked offhand.
    @GameTest(template = "empty", timeoutTicks = 140)
    public static void aPetFedFirstWaitsForItsOwnersMeal(GameTestHelper test) {
        var scene = new FusionScene(test);
        try {
            var player = scene.player(0, 2);
            var wolf = scene.wolf(player, 1);
            scene.queue(player, wolf);
            scene.flush();
            test.assertTrue(Pairings.open(wolf) && FusionScene.count(player) == 1, "The feeding did not pay for a pairing");
            test.runAfterDelay(Pairings.PET_WINDOW - 1, () -> {
                try (scene) {
                    test.assertTrue(Pairings.open(wolf), "The pet's pairing closed before its owner could finish eating");
                    scene.eat(player);
                    scene.matched(player, wolf);
                }
                test.succeed();
            });
        } catch (RuntimeException | Error failure) {
            scene.close();
            throw failure;
        }
    }

    // An unmatched pairing returns the fruit that was paid, with its anvil name, online or through the offline queue.
    @GameTest(template = "empty")
    public static void aRefundReturnsThePaidFruitWithItsName(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var player = scene.player(0, 0);
            player.setItemInHand(InteractionHand.MAIN_HAND, named());
            var wolf = scene.wolf(player, 1);
            scene.queue(player, wolf);
            scene.flush();
            test.assertTrue(Pairings.open(wolf) && FusionScene.count(player) == 0, "The feeding did not pay for a pairing");
            wolf.kill();
            test.assertTrue(FusionScene.count(player) == 1 && hasNamed(player), "The online refund lost the fruit's name");

            player.getInventory().clearContent();
            player.setItemInHand(InteractionHand.MAIN_HAND, named());
            var second = scene.wolf(player, 1);
            scene.queue(player, second);
            scene.flush();
            var id = player.getUUID();
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(player));
            player.discard();
            second.kill();
            test.assertTrue(!scene.data.refunds.containsKey(id) && scene.data.refundItems.get(id) != null
                    && scene.data.refundItems.get(id).size() == 1, "The offline refund did not keep the paid stack");
            var registries = scene.level.registryAccess();
            var reloaded = RokakakaWorldData.load(scene.data.save(new CompoundTag(), registries), registries);
            test.assertTrue(reloaded.refundItems.get(id) != null && reloaded.refundItems.get(id).size() == 1,
                    "Saving the world lost the queued stack");
            var back = scene.player(0, 0, id);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(back));
            test.assertTrue(FusionScene.count(back) == 1 && hasNamed(back) && !scene.data.refundItems.containsKey(id),
                    "The queued refund lost the fruit's name");
        }
        test.succeed();
    }

    private static ItemStack named() {
        var stack = FusionScene.stack(1);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Wall Eyes keepsake"));
        return stack;
    }

    private static boolean hasNamed(net.minecraft.server.level.ServerPlayer player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.is(Content.item("new_rokakaka_fruit")) && stack.has(DataComponents.CUSTOM_NAME)
                    && "Wall Eyes keepsake".equals(stack.getHoverName().getString())) return true;
        }
        return false;
    }

    // A small rewind elsewhere in the level must not cancel a feeding queued for this tick.
    @GameTest(template = "empty")
    public static void aDistantRegionalRewindKeepsQueuedFeedings(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var player = scene.player(0, 1);
            var wolf = scene.wolf(player, 1);
            scene.queue(player, wolf);
            var far = new AABB(player.blockPosition().offset(5_000, 0, 5_000)).inflate(8);
            NeoForge.EVENT_BUS.post(new RewindAppliedEvent(null, scene.level, scene.level.getGameTime() - 20, far,
                    RokakakaAddon.id("test_rewind")));
            scene.flush();
            test.assertTrue(Pairings.open(wolf) && FusionScene.count(player) == 0,
                    "A distant regional rewind discarded an unrelated queued feeding");

            var second = scene.wolf(player, 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, FusionScene.stack(1));
            scene.queue(player, second);
            NeoForge.EVENT_BUS.post(new RewindAppliedEvent(null, scene.level, scene.level.getGameTime() - 20,
                    second.getBoundingBox().inflate(1), RokakakaAddon.id("test_rewind")));
            scene.flush();
            test.assertTrue(!Pairings.open(second) && FusionScene.count(player) == 1,
                    "A queued feeding inside the rewound region must not be paid");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void aDeadFeedersRefundWaitsForHisRespawn(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var player = scene.player(0, 1);
            var wolf = scene.wolf(player, 1);
            scene.queue(player, wolf);
            scene.flush();
            test.assertTrue(Pairings.open(wolf) && FusionScene.count(player) == 0, "The feeding did not pay for a pairing");
            // Dead but not yet respawned: the body keeps its place in the level until the new one replaces it.
            player.setHealth(0.0F);
            wolf.kill();
            test.assertTrue(FusionScene.count(player) == 0 && scene.data.refunds.getOrDefault(player.getUUID(), 0) == 1,
                    "The refund went into a dead feeder's discarded inventory");
            player.setHealth(player.getMaxHealth());
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(player, false));
            test.assertTrue(FusionScene.count(player) == 1 && !scene.data.refunds.containsKey(player.getUUID()),
                    "The queued refund was not paid on respawn");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void reloadedPetRefundsExpiredPairingOnce(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var player = scene.player(0, 1);
            var wolf = scene.wolf(player, 1);
            scene.queue(player, wolf);
            scene.flush();
            test.assertTrue(Pairings.open(wolf), "Missing paid pet pairing");
            RokakakaState.get(wolf).pairingDeadlineGameTime = scene.level.getGameTime() - 1;
            var saved = wolf.saveWithoutId(new CompoundTag());
            wolf.discard();
            scene.flush();
            test.assertTrue(FusionScene.count(player) == 0, "An unloaded pet must keep its paid pairing");
            var loaded = EntityType.WOLF.create(scene.level);
            loaded.load(saved);
            try {
                test.assertTrue(scene.level.addFreshEntity(loaded) && Pairings.open(loaded),
                        "The saved pet did not retain its pairing");
                scene.flush();
                scene.flush();
                test.assertTrue(!Pairings.open(loaded) && FusionScene.count(player) == 1,
                        "A reloaded pet missed its deadline or refunded twice");
            }
            finally {
                loaded.discard();
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row7BystanderLeavesPairingStays(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var owner = scene.player(0, 1);
            var bystander = scene.player(1, 0);
            scene.open(owner);
            bystander.kill();
            scene.flush();
            test.assertTrue(Pairings.open(owner) && FusionScene.count(owner) == 0,
                    "A bystander's death changed the owner's pairing");
            var replacement = scene.player(1, 1);
            scene.eat(replacement);
            scene.matched(owner, replacement);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row8And9SameTickRatioWinner(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var lowId = scene.player(0, 1);
            var highId = scene.player(1, 1);
            lowId.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
            lowId.setHealth(20);
            highId.setHealth(15);
            scene.queue(highId, highId);
            scene.queue(lowId, lowId);
            scene.flush();
            scene.matched(highId, lowId);
        }
        try (var scene = new FusionScene(test)) {
            var lowId = scene.player(0, 1);
            var highId = scene.player(1, 1);
            scene.queue(highId, highId);
            scene.queue(lowId, lowId);
            scene.flush();
            scene.matched(lowId, highId);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row11ThreeFinishersPairTwo(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var first = scene.player(0, 1);
            var second = scene.player(1, 1);
            var third = scene.player(1, 1);
            scene.queue(third, third);
            scene.queue(second, second);
            scene.queue(first, first);
            scene.flush();
            scene.matched(first, second);
            test.assertTrue(third.isAlive() && !WallEyesFusionState.get(third).fused,
                    "A later UUID took one of the first two places");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void changedHandCannotPayForQueuedFinish(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var player = scene.player(0, 1);
            scene.player(1, 0);
            scene.queue(player, player);
            var replacement = FusionScene.stack(1);
            player.setItemInHand(InteractionHand.MAIN_HAND, replacement);
            scene.flush();
            test.assertTrue(!Pairings.open(player) && replacement.getCount() == 1,
                    "The pending finish took a replacement stack");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row10TamedMobFusion(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var player = scene.player(0, 2);
            var wolf = scene.wolf(player, 1);
            player.setHealth(1);
            scene.queue(player, wolf);
            scene.queue(player, player);
            scene.flush();
            scene.matched(player, wolf);
            test.assertTrue(FusionScene.count(player) == 0, "Two separate portions must be consumed");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row10PlayerFirstThenMob(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var player = scene.player(0, 2);
            var wolf = scene.wolf(player, 1);
            scene.open(player);
            var event = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, wolf);
            NeoForge.EVENT_BUS.post(event);
            scene.flush();
            test.assertTrue(event.isCanceled() && FusionScene.count(player) == 0, "The paid owner could not feed the wolf");
            scene.matched(player, wolf);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row11OnlyOldestPairMatches(GameTestHelper test) {
        for (boolean tied : new boolean[] { false, true }) {
            try (var scene = new FusionScene(test)) {
                var low = scene.player(0, 1);
                var high = scene.player(2, 1);
                var middle = scene.player(1, 1);
                low.setPos(low.getX() - 0.2, low.getY(), low.getZ());
                high.setPos(high.getX() + 0.2, high.getY(), high.getZ());
                scene.open(low);
                scene.open(high);
                if (!tied) RokakakaState.get(high).pairingDeadlineGameTime--;
                scene.eat(middle);
                scene.matched(tied ? low : high, middle);
                test.assertTrue(Pairings.open(tied ? high : low), "A match closed another player's pairing");
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row12FusedSurvivorDoesNotStack(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var player = scene.player(0, 2);
            var wolf = scene.wolf(player, 1);
            WallEyesFusionState.get(player).fused = true;
            WallEyesFusionState.reconcile(player);
            player.setHealth(4);
            var state = RokakakaState.get(player);
            Arrays.fill(state.zoneSeverities, (byte) 2);
            state.tempLimbZone = 2;
            state.tempLimbRemainingOnlineTicks = 500;
            state.neuroPetrification = 5;
            state.disease(3);
            state.rockDiseaseOnlineTicks = 10;
            scene.open(player);
            scene.queue(player, wolf);
            scene.flush();
            scene.matched(player, wolf);
            test.assertTrue(Arrays.equals(state.zoneSeverities, new byte[7]) && state.neuroPetrification == 0
                    && state.tempLimbZone == -1 && state.tempLimbRemainingOnlineTicks == 0
                    && state.rockDiseaseStage == 0 && state.rockDiseaseOnlineTicks == 0,
                    "A repeated fusion left stone or disease behind");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row13FatalBlocksTotemHamonCDWoU(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var owner = scene.player(0, 1);
            var donor = scene.player(1, 1);
            donor.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            scene.open(owner);
            boolean[] witnessed = {false};
            Consumer<LivingDeathEvent> death = event -> {
                if (event.getEntity() != donor) return;
                var source = event.getSource();
                witnessed[0] = donor.getOffhandItem().is(Items.TOTEM_OF_UNDYING)
                        && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                        && source.typeHolder().equals(RokakakaAddon.damage(donor, "rokakaka_fusion", null).typeHolder())
                        && source.getEntity() == null && source.getDirectEntity() == null;
                for (var kind : LivingRevivalKind.values()) {
                    witnessed[0] &= LivingRevivalBlockers.isBlocked(donor, kind);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingDeathEvent.class, death);
            try {
                scene.eat(donor);
            }
            finally {
                NeoForge.EVENT_BUS.unregister(death);
            }
            scene.matched(owner, donor);
            test.assertTrue(witnessed[0], "Death must see an intact totem, attackerless fusion and all revival vetoes");
            var record = scene.data.sacrifices.get(donor.getUUID());
            test.assertTrue(record != null && record.survivor().equals(owner.getUUID())
                    && record.dimension().equals(scene.level.dimension()) && record.fusedGameTime() == scene.level.getGameTime()
                    && LivingRevivalBlockers.isBlocked(scene.level.getServer(), donor.getUUID(), donor.getType(),
                    LivingRevivalKind.OTHER), "The dead identity lost its revival block");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row13FallbackKillsWhenHitCancelled(GameTestHelper test) {
        protectedDonor(test, false);
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row13NoBonusUntilDeathConfirmed(GameTestHelper test) {
        protectedDonor(test, true);
        test.succeed();
    }

    private static void protectedDonor(GameTestHelper test, boolean rescue) {
        try (var scene = new FusionScene(test)) {
            var owner = scene.player(0, 1);
            var donor = scene.player(1, 1);
            scene.open(owner);
            RokakakaState.get(owner).pairingDeadlineGameTime--;
            owner.setHealth(5);
            RokakakaState.get(owner).disease(2);
            int[] hits = {0, 0};
            Consumer<LivingIncomingDamageEvent> hit = event -> {
                if (event.getEntity() != donor) return;
                if (event.getSource().is(DamageTypes.GENERIC_KILL)) hits[1]++;
                else {
                    hits[0]++;
                    event.setCanceled(true);
                }
            };
            Consumer<LivingDeathEvent> death = event -> {
                if (rescue && event.getEntity() == donor) {
                    donor.setHealth(1);
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingIncomingDamageEvent.class, hit);
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingDeathEvent.class, death);
            try {
                scene.eat(donor);
            }
            finally {
                NeoForge.EVENT_BUS.unregister(hit);
                NeoForge.EVENT_BUS.unregister(death);
            }
            test.assertTrue(hits[0] == 1 && hits[1] == 1, "Expected one fusion hit and one fallback");
            if (rescue) {
                test.assertTrue(owner.getHealth() == 5 && owner.getMaxHealth() == 20 && RokakakaState.get(owner).rockDiseaseStage == 2
                        && !WallEyesFusionState.get(owner).fused && donor.isAlive() && !RokakakaState.get(donor).fusionDeathMarked
                        && !scene.data.sacrifices.containsKey(donor.getUUID()) && FusionScene.count(owner) + FusionScene.count(donor) == 0
                        && !Pairings.open(owner), "A failed sacrifice granted a reward, left a mark or refunded a fruit");
            }
            else scene.matched(owner, donor);
        }
    }

    // The fusion's extra health is saved with the player, so his health above 20 survives a relog.
    @GameTest(template = "empty")
    public static void aFusedPlayerKeepsHisHealthAcrossARelog(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var player = scene.player(0, 0);
            WallEyesFusionState.get(player).fused = true;
            WallEyesFusionState.reconcile(player);
            player.setHealth(player.getMaxHealth());
            test.assertTrue(player.getHealth() == 24, "The fusion bonus was not applied");
            var saved = player.saveWithoutId(new CompoundTag());
            var copy = new net.minecraft.server.level.ServerPlayer(scene.level.getServer(), scene.level,
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "rok_relog"),
                    net.minecraft.server.level.ClientInformation.createDefault());
            copy.load(saved);
            test.assertTrue(copy.getHealth() == 24 && copy.getMaxHealth() == 24,
                    "A relog cut the fused player's health to " + copy.getHealth());
            WallEyesFusionState.get(copy).fused = false;
            WallEyesFusionState.reconcile(copy);
            test.assertTrue(copy.getMaxHealth() == 20 && copy.getHealth() == 20, "Unfusing kept the bonus");
        }
        test.succeed();
    }

    // A listener that moves the donor away instead of letting it die must not count as the sacrifice.
    @GameTest(template = "empty")
    public static void aDonorRemovedWithoutDyingIsNoSacrifice(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var owner = scene.player(0, 2);
            var wolf = scene.wolf(owner, 1);
            scene.open(owner);
            Consumer<LivingIncomingDamageEvent> hit = event -> {
                if (event.getEntity() != wolf) return;
                event.setCanceled(true);
                wolf.remove(net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION);
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingIncomingDamageEvent.class, hit);
            try {
                scene.queue(owner, wolf);
                scene.flush();
            }
            finally {
                NeoForge.EVENT_BUS.unregister(hit);
            }
            test.assertTrue(wolf.isRemoved() && !WallEyesFusionState.get(owner).fused && owner.getMaxHealth() == 20
                    && !scene.data.sacrifices.containsKey(wolf.getUUID()),
                    "A donor moved away without dying was taken for a sacrifice");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row14BothSurviveNoHeart(GameTestHelper test) {
        var previous = Pairings.fusionDonorMode.get();
        try (var scene = new FusionScene(test)) {
            Pairings.fusionDonorMode.set(Pairings.DonorMode.BOTH_SURVIVE);
            var owner = scene.player(0, 1);
            var donor = scene.player(1, 1);
            var state = RokakakaState.get(donor);
            state.zoneSeverities[6] = 1;
            scene.open(owner);
            scene.eat(donor);
            test.assertTrue(owner.getHealth() == 24 && donor.getHealth() == 1 && !state.fusionDeathMarked
                    && !scene.data.sacrifices.containsKey(donor.getUUID())
                    && Arrays.equals(state.zoneSeverities, new byte[] {2, 2, 2, 2, 2, 2, 1}),
                    "Both-survive must leave the heart untouched and only the donor at one health");
        }
        finally {
            Pairings.fusionDonorMode.set(previous);
        }
        test.succeed();
    }
}
