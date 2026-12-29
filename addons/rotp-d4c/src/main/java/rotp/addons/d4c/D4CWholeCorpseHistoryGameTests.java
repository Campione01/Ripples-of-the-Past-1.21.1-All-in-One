package rotp.addons.d4c;

import static rotp.addons.d4c.D4CWholeCorpseGameTests.issued;
import static rotp.addons.d4c.D4CWholeCorpseGameTests.oneFell;
import static rotp.addons.d4c.D4CWholeCorpseGameTests.spendTheSpine;
import static rotp.addons.d4c.D4CWholeCorpseGameTests.strike;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.history.world.InMemoryEntities;
import rotp.core.subsystems.history.world.LoadedChunks;

/**
 * The finished corpse a blow has opened since the mark stays opened through a rewind of the world: one part on the ground,
 * nine with whoever it saved, those that wait for room in a bag and those in the body of a creature among them.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CWholeCorpseHistoryGameTests {
    private static final Vec3 HOLDER = new Vec3(2.5D, 2.0D, 2.5D);
    private static final int CORPSE_SLOT = 9;
    private static final float HEALTH_SINCE_THE_MARK = 3.0F;

    private D4CWholeCorpseHistoryGameTests() {}

    @GameTest(template = "empty", batch = "d4c_whole_corpse_history_train", timeoutTicks = 45)
    public static void loveTrainFollowsTheLoanAcrossBothMarks(GameTestHelper helper) {
        var scene = new Scene(helper);
        var user = scene.online("d4c-loan");
        D4CCorpseEvents.absorb(user, issued(helper, scene.registry, user));
        helper.assertTrue(D4CSaintCorpse.absorbedAll(user), "setup: the parts were not absorbed");
        scene.markWorld();
        helper.runAfterDelay(1, () -> helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN, scene.level, user),
                "setup: Love Train did not start"));
        scene.rewindWorld();
        helper.runAfterDelay(3, () -> {
            var back = (ServerPlayer) scene.holder();
            helper.assertTrue(scene.rewound && D4CPhase2BService.ownsLoveTrainCorpse(back)
                            && back.hasEffect(D4CAddon.LOVE_TRAIN) && back.hasEffect(D4CAddon.LUCKY_GODDESS)
                            && D4CSaintCorpse.absorbed(back).isEmpty(), "the active loan went back to the mark");
            scene.session.close();
            scene.markWorld();
            scene.rewound = false;
        });
        helper.runAfterDelay(4, () -> helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE,
                scene.level, scene.holder()), "the loan could not be returned"));
        helper.runAfterDelay(5, scene::queueRewind);
        helper.runAfterDelay(6, () -> {
            var back = (ServerPlayer) scene.holder();
            helper.assertTrue(scene.rewound && !D4CPhase2BService.ownsLoveTrainCorpse(back)
                            && !back.hasEffect(D4CAddon.LOVE_TRAIN) && !back.hasEffect(D4CAddon.LUCKY_GODDESS)
                            && D4CSaintCorpse.absorbedAll(back), "the returned loan came back");
            for (Item part : D4CSaintCorpse.parts()) {
                var entry = scene.registry.body(part, back.getUUID());
                helper.assertTrue(entry != null && entry.state() == D4CCorpseRegistry.State.ABSORBED
                                && scene.registry.instances(part).size() == 1, "the loan still holds " + part);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_history_bag", timeoutTicks = 45)
    public static void whatWaitsForRoomInABagSurvivesARewind(GameTestHelper helper) {
        var scene = new Scene(helper);
        ServerPlayer player = scene.online("d4c-whole-rewound");
        var bag = player.getInventory().items;
        bag.replaceAll(empty -> new ItemStack(Items.COBBLESTONE, 64));
        bag.set(CORPSE_SLOT, issued(helper, scene.registry, player));
        D4CCorpseEvents.scan(player);
        spendTheSpine(helper, player);
        scene.play(player, struck -> {
            int waiting = D4CCorpseEvents.corpseReturns((ServerPlayer) struck).size();
            helper.assertTrue(waiting == 8, "setup: not eight parts wait for room, but " + waiting);
        }, back -> {
            ServerPlayer rewound = (ServerPlayer) back;
            var stacks = rewound.getInventory().items;
            helper.assertTrue(stacks.stream().filter(stack -> stack.is(Items.COBBLESTONE)).count() == stacks.size() - 1,
                    "setup: the bag is not full after the rewind: " + stacks);
            stacks.replaceAll(stack -> stack.is(Items.COBBLESTONE) ? ItemStack.EMPTY : stack);
            D4CCorpseEvents.scan(rewound);
            helper.assertTrue(stacks.stream().filter(D4CSaintCorpse::isCorpse).count() == 9
                            && D4CCorpseEvents.corpseReturns(rewound).isEmpty(),
                    "not nine parts came into the bag, but " + stacks + "; waiting "
                            + D4CCorpseEvents.corpseReturns(rewound));
        });
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_history_body", timeoutTicks = 45)
    public static void whatIsInTheBodyOfACreatureSurvivesARewind(GameTestHelper helper) {
        var scene = new Scene(helper);
        var husk = helper.spawnWithNoFreeWill(EntityType.HUSK, HOLDER);
        scene.holder = husk.getUUID();
        husk.setPersistenceRequired();
        husk.setNoGravity(true);
        PowerClass.STAND.attachGet(husk).setStand(D4CAddon.D4C.get());
        ServerPlayer giver = D4CCorpseTestPlayers.silent(helper, "d4c-whole-giver", new Vec3(4.5D, 2.0D, 1.5D));
        husk.setItemInHand(InteractionHand.MAIN_HAND, issued(helper, scene.registry, giver));
        giver.discard();
        scene.play(husk, struck -> helper.assertTrue(!D4CSaintCorpse.absorbed(struck).isEmpty(),
                "setup: the husk took nothing into its body"), back -> {});
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_history_arrival", timeoutTicks = 45)
    public static void aCreatureThatCameSinceTheMarkLeavesItsPartsWhereItStood(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.markWorld();
        helper.runAfterDelay(1, scene::withParts);
        scene.rewindWorld();
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(scene.rewound && scene.holder() == null, "the rewind did not take the husk out");
            scene.allFell(true);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_history_death", timeoutTicks = 45)
    public static void aCreatureThatDiedComesBackWithoutThePartsItDropped(GameTestHelper helper) {
        var scene = new Scene(helper);
        LivingEntity husk = scene.withParts();
        var server = scene.level.getServer();
        var note = new AreaLabel(UUID.randomUUID(), D4CAddon.id("gametest_corpse_note"), null, new CompoundTag());
        var write = new AreaLabel(UUID.randomUUID(), note.source(), null, new CompoundTag());
        var refusal = AreaHistory.note(scene.level, AreaShape.around(husk.blockPosition(), 1), note);
        helper.assertTrue(refusal == AreaRefusal.NONE, "setup: could not mark the husk: " + refusal);
        scene.note = note.id();
        husk.setHealth(0.0F);
        husk.die(husk.damageSources().generic());
        helper.assertTrue(husk.isAlive() && husk.getHealth() == husk.getMaxHealth() / 2.0F,
                "A death without a blow must leave the Standless husk at half health");
        oneFell(helper, scene.registry, husk);
        strike(husk, husk.damageSources().generic());
        helper.assertTrue(husk.isDeadOrDying(), "Nine parts saved the husk a second time");
        husk.remove(Entity.RemovalReason.KILLED);
        scene.allFell(false);
        helper.assertTrue(WorldHistory.runAtSafePoint(server, () -> {
            var result = AreaHistory.planNote(server, note.id(), AreaRules.NONE).write(write);
            if (result.written()) scene.write = write.id();
        }), "setup: no area rewind was queued");
        helper.runAfterDelay(1, () -> {
            LivingEntity back = scene.holder();
            helper.assertTrue(scene.write != null && back != null && back.isAlive(), "the husk did not come back");
            helper.assertTrue(D4CSaintCorpse.absorbed(back).isEmpty(),
                    "the husk came back with parts it dropped: " + D4CSaintCorpse.absorbed(back));
            scene.allFell(false);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_history_chunk",
            timeoutTicks = 600 + GameTestChunkTickets.WAIT_TICKS)
    public static void aCompanionGoneWithItsChunkLeavesItsPartsWhenItLoads(GameTestHelper helper) {
        var scene = new Scene(helper);
        var level = scene.level;
        var server = level.getServer();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(origin.west(512));
        scene.place = chunk.getBlockAt(8, origin.getY() + 4, 8).getBottomCenter();
        scene.dropArea = new AABB(scene.place, scene.place).inflate(4.0D);
        var tickets = new GameTestChunkTickets(helper).cover(scene.place);
        tickets.whenTicking(() -> {}, () -> {
            scene.markWorld();
            helper.startSequence().thenExecuteAfter(1, () -> {
                var owner = D4CCorpseTestPlayers.silent(helper, "d4c-rewind-wolf", HOLDER);
                var wolf = EntityType.WOLF.create(level);
                wolf.setPos(scene.place);
                wolf.setNoGravity(true);
                wolf.setNoAi(true);
                wolf.tame(owner);
                scene.holder = wolf.getUUID();
                helper.assertTrue(level.addFreshEntity(wolf), "setup: the wolf did not join");
                ItemStack corpse = issued(helper, scene.registry, owner);
                owner.setItemInHand(InteractionHand.MAIN_HAND, corpse);
                helper.assertTrue(D4CCompanions.absorb(owner, wolf, corpse) && D4CSaintCorpse.absorbedAll(wolf),
                        "setup: the wolf did not absorb all ten parts");
                scene.rememberTokens();
                owner.discard();
                tickets.release();
            }).thenWaitUntil(() -> helper.assertTrue(LoadedChunks.find(level, chunk.toLong()) == null
                            && InMemoryEntities.find(server, scene.holder) == null, "the wolf's chunk has not unloaded"))
                    .thenExecute(scene::queueRewind)
                    .thenExecuteAfter(1, () -> {
                        var store = PendingStore.existingGlobal(server);
                        helper.assertTrue(scene.rewound && store != null && store.hasTombstone(scene.holder),
                                "the rewind did not mark the stored wolf for removal");
                        new GameTestChunkTickets(helper).cover(scene.place);
                    }).thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(chunk.getWorldPosition())
                            && !PendingStore.existingGlobal(server).hasTombstone(scene.holder),
                            "the stored wolf has not loaded"))
                    .thenExecuteAfter(1, () -> {
                        helper.assertTrue(scene.holder() == null, "the stored wolf came back");
                        scene.allFell(true);
                    }).thenSucceed();
        });
    }

    /** The rewind puts another object in the holder's place, so the holder is looked up again after it. */
    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final D4CCorpseRegistry registry;
        private final Map<Item, UUID> tokens = new HashMap<>();
        private Vec3 place;
        private AABB dropArea;
        private UUID holder;
        private UUID note;
        private UUID write;
        private WholeWorldSession session;
        private boolean rewound;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            place = helper.absoluteVec(HOLDER);
            dropArea = helper.getBounds().inflate(4.0D);
            helper.testInfo.addListener(this);
            registry = D4CCorpseRegistry.get(level.getServer());
            registry.resetForTest();
            D4CCorpseRegistry.setTestEnforcement(true);
        }

        ServerPlayer online(String name) {
            var seed = D4CCorpseTestPlayers.silent(helper, name, HOLDER);
            holder = seed.getUUID();
            var player = level.getServer().getPlayerList().respawn(seed, true, Entity.RemovalReason.CHANGED_DIMENSION);
            player.connection.player = player;
            Vec3 at = helper.absoluteVec(HOLDER);
            player.teleportTo(level, at.x, at.y, at.z, 0.0F, 0.0F);
            player.setNoGravity(true);
            D4CCorpseTestPlayers.unprotect(player);
            PowerClass.STAND.attachGet(player).setStand(D4CAddon.D4C.get());
            return player;
        }

        LivingEntity withParts() {
            var husk = helper.spawnWithNoFreeWill(EntityType.HUSK, HOLDER);
            holder = husk.getUUID();
            husk.setNoGravity(true);
            var giver = D4CCorpseTestPlayers.silent(helper, "d4c-rewind-giver", new Vec3(4.5D, 2.0D, 1.5D));
            ItemStack corpse = issued(helper, registry, giver);
            registry.moveOriginal(registry.completeEntry(), husk, corpse);
            husk.setItemInHand(InteractionHand.MAIN_HAND, corpse);
            giver.discard();
            helper.assertTrue(D4CNpcCustody.absorb(husk, husk.getMainHandItem()) && D4CSaintCorpse.absorbedAll(husk),
                    "setup: the husk did not absorb all ten parts");
            rememberTokens();
            return husk;
        }

        void rememberTokens() {
            for (Item part : D4CSaintCorpse.parts()) tokens.put(part, registry.body(part, holder).token());
        }

        void allFell(boolean straight) {
            var drops = level.getEntitiesOfClass(ItemEntity.class, dropArea,
                    drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
            helper.assertTrue(drops.size() == D4CSaintCorpse.parts().size(), "expected ten parts, found " + drops);
            for (var part : D4CSaintCorpse.parts()) {
                var entries = registry.instances(part);
                var found = drops.stream().filter(drop -> drop.getItem().is(part)).toList();
                helper.assertTrue(found.size() == 1 && entries.size() == 1 && registry.activeStack(found.getFirst().getItem())
                                && entries.getFirst().holderKind() == HolderKind.ITEM_ENTITY
                                && tokens.get(part).equals(entries.getFirst().token())
                                && found.getFirst().getUUID().equals(entries.getFirst().holder())
                                && !entries.getFirst().pendingConfirmation(),
                        "expected one registered drop of " + part + ", found " + found);
                if (straight) helper.assertTrue(found.getFirst().position().subtract(place)
                        .horizontalDistanceSqr() == 0.0D, "part moved away from its holder: " + part);
            }
        }

        void markWorld() {
            var mark = WorldHistory.openWholeWorld(level.getServer(),
                    WholeWorldRequest.of(D4CAddon.id("gametest_whole_corpse_history"), null));
            helper.assertTrue(mark.opened(), "setup: the mark was refused: " + mark.refusal());
            session = mark.session();
        }

        void rewindWorld() {
            helper.runAfterDelay(2, this::queueRewind);
        }

        void queueRewind() {
            helper.assertTrue(WorldHistory.runAtSafePoint(level.getServer(), () -> {
                var rewind = session.prepareRewind(RewindRequest.EVERYTHING);
                rewound = rewind.ready() && rewind.run();
            }), "setup: no rewind was queued");
        }

        /** Marks the world; the blow falls a tick later, and a tick after that the world goes back. */
        void play(LivingEntity body, Consumer<LivingEntity> opened, Consumer<LivingEntity> back) {
            float health = body.getHealth();
            markWorld();
            helper.runAfterDelay(1, () -> {
                LivingEntity struck = holder();
                strike(struck, struck.damageSources().generic());
                helper.assertTrue(struck.isAlive() && struck.getHealth() == health,
                        "setup: the corpse did not hold off the blow: health " + struck.getHealth());
                opened.accept(struck);
                struck.setHealth(HEALTH_SINCE_THE_MARK);
            });
            rewindWorld();
            helper.runAfterDelay(3, () -> {
                LivingEntity returned = holder();
                helper.assertTrue(rewound && returned != null && returned.getHealth() == health,
                        "setup: the holder did not go back to the mark: " + returned);
                helper.assertTrue(D4CWholeCorpse.wasJustSaved(returned),
                        "the part stayed on the ground, and the cooldown it began went back to the mark");
                back.accept(returned);
                oneFell(helper, registry, returned);
                helper.succeed();
            });
        }

        private LivingEntity holder() {
            var player = level.getServer().getPlayerList().getPlayer(holder);
            return player != null ? player : (LivingEntity) level.getEntity(holder);
        }

        private void cleanUp() {
            if (session != null) session.close();
            if (write != null) AreaHistory.forgetWrite(level.getServer(), write);
            if (note != null) AreaHistory.forgetNote(level.getServer(), note);
            D4CCorpseRegistry.setTestEnforcement(false);
            LivingEntity body = holder != null ? holder() : null;
            if (body instanceof ServerPlayer player) level.getServer().getPlayerList().remove(player);
            else if (body != null) body.discard();
            level.getEntitiesOfClass(ItemEntity.class, dropArea,
                    drop -> D4CSaintCorpse.isCorpse(drop.getItem())).forEach(Entity::discard);
            registry.resetForTest();
            D4CCorpseTestPlayers.discardCreated();
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanUp(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanUp(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { cleanUp(); }
    }
}
