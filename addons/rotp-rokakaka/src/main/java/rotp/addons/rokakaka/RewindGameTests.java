package rotp.addons.rokakaka;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.gametest.GameTestChunkSending;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RewindGameTests {
    private RewindGameTests() {}

    @GameTest(template = "empty", batch = "rok_rewind_later_pair", timeoutTicks = 90)
    public static void row6RewindDropsNoRefund(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer eater = scene.pair(true, 1);
        scene.mark();
        helper.runAfterDelay(1, () -> scene.open(eater));
        scene.rewind(2, () -> {
            ServerPlayer restored = scene.current(eater);
            helper.assertTrue(!Pairings.open(restored) && scene.fruits(restored) == 1,
                    "A pairing opened after the mark must vanish with no extra refund");
            scene.verifyClosedAfterTimeout(restored, 1);
        });
    }

    @GameTest(template = "empty", batch = "rok_rewind_earlier_pair", timeoutTicks = 90)
    public static void row6PairingOpenAtMarkStillRefunds(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer eater = scene.pair(true, 2);
        scene.open(eater);
        long deadline = RokakakaState.get(eater).pairingDeadlineGameTime;
        scene.mark();
        helper.runAfterDelay(1, () -> scene.complete(eater));
        scene.rewind(2, () -> {
            ServerPlayer restored = scene.current(eater);
            helper.assertTrue(RokakakaState.get(restored).pairingDeadlineGameTime == deadline
                            && scene.fruits(restored) == 1 && !WallEyesFusionState.get(restored).fused
                            && restored.getMaxHealth() == 20 && !scene.recorded(),
                    "Rewind must restore the original paid pairing, its deadline and the unfused survivor");
            scene.verifyClosedAfterTimeout(restored, 2);
        });
    }

    @GameTest(template = "empty", batch = "rok_rewind_deadline", timeoutTicks = 240)
    public static void rewindKeepsAbsoluteDeadlines(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        BlockPos log = scene.feet;
        BlockPos graft = log.east();
        scene.place(log, Blocks.OAK_LOG.defaultBlockState());
        scene.place(log.above(), Blocks.OAK_LEAVES.defaultBlockState());
        scene.place(graft, Content.block(PlantBlock.GRAFT).defaultBlockState()
                .setValue(PlantBlock.FACING, Direction.EAST));
        PlantEntity branch = (PlantEntity) scene.level.getBlockEntity(graft);
        long deadline = scene.level.getGameTime() + 1000;
        branch.harvestDeadlineGameTime = deadline;
        branch.setChanged();
        branch.refresh(scene.level);
        scene.mark();
        helper.runAfterDelay(1, () -> {
            branch.harvestDeadlineGameTime += 500;
            branch.setChanged();
        });
        scene.rewind(200, () -> {
            PlantEntity restored = (PlantEntity) scene.level.getBlockEntity(graft);
            helper.assertTrue(restored != null && restored.harvestDeadlineGameTime == deadline
                            && restored.harvestDeadlineGameTime - scene.rewoundAt == 800,
                    "The graft must have 800 ticks left at commit after 200 ticks elapsed");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "rok_mandom_pair", timeoutTicks = 230)
    public static void mandomRewindDropsPairingNoRefund(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer eater = scene.pair(false, 1);
        double initialSpeed = scene.wolf.getAttributeValue(Attributes.MOVEMENT_SPEED);
        scene.mandom(eater, () -> {
            scene.open(eater);
            RokakakaState.get(scene.wolf).zoneSeverities[2] = 2;
            RokakakaState.sync(scene.wolf);
            helper.assertTrue(scene.wolf.getAttributeValue(Attributes.MOVEMENT_SPEED) < initialSpeed,
                    "The new leg stone must slow the wolf before rewind");
        }, () -> {
            helper.assertTrue(scene.fruits(eater) == 1 && !Pairings.open(eater),
                    "Mandom must restore the fruit and cancel the later pairing");
            helper.assertTrue(scene.wolf.getAttributeValue(Attributes.MOVEMENT_SPEED) == initialSpeed,
                    "Removing the wolf's stone must clear its transient speed penalty");
            scene.verifyClosedAfterTimeout(eater, 1);
        });
    }

    // King Crimson's pull-back goes by EntityStateRestore and posts no RewindAppliedEvent.
    @GameTest(template = "empty", batch = "rok_body_put_back")
    public static void aBodyPutBackToBeforeItsFirstStoneWalksFreely(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.pair(true, 1);
        for (LivingEntity target : List.of(scene.wolf, player)) {
            target.removeData(RokakakaState.STATE);
            double speed = target.getAttributeValue(Attributes.MOVEMENT_SPEED);
            EntityStateRestore.Snapshot before = EntityStateRestore.capture(target);
            RokakakaState.get(target).zoneSeverities[2] = 2;
            RokakakaState.sync(target);
            helper.assertTrue(target.getAttributeValue(Attributes.MOVEMENT_SPEED) < speed,
                    "Fixture: the leg of stone must slow " + target);
            EntityStateRestore.restore(target, before, ProofItems.STAY);
            helper.assertTrue(RokakakaState.peek(target) == null, target + " put back still has its stone");
            helper.assertTrue(target.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed,
                    target + " put back to before its first stone walks at " + target.getAttributeValue(Attributes.MOVEMENT_SPEED)
                            + " instead of " + speed);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "rok_body_put_back_lesser")
    public static void aBodyPutBackToALesserStoneWalksAndLooksAsThen(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.pair(true, 1);
        helper.runAfterDelay(2, () -> {
            scene.level.getChunkSource().move(player);
            GameTestChunkSending.markSentAround(player);
            scene.level.getChunkSource().move(player);
            GameTestChunkSending.assertTracks(helper, player, scene.wolf, "the wolf");
            for (LivingEntity target : List.of(scene.wolf, player)) {
                for (byte then : new byte[] { 1, 0 }) {
                    RokakakaState.get(target).zoneSeverities[2] = then;
                    RokakakaState.sync(target);
                    double speed = target.getAttributeValue(Attributes.MOVEMENT_SPEED);
                    EntityStateRestore.Snapshot before = EntityStateRestore.capture(target);
                    scene.sent.clear();
                    // the head of a player has no attribute, so it is a matter of looks alone
                    RokakakaState.get(target).zoneSeverities[2] = 2;
                    RokakakaState.get(target).zoneSeverities[4] = 2;
                    RokakakaState.sync(target);
                    helper.assertTrue(target.getAttributeValue(Attributes.MOVEMENT_SPEED) < speed
                            && scene.told(target).equals(List.of("2 2")), "Fixture: the leg and head of stone of " + target);

                    EntityStateRestore.restore(target, before, ProofItems.STAY);
                    scene.sent.clear();
                    for (int tick = 0; tick < 3; tick++) {
                        if (target == player) EventHooks.firePlayerTickPost(player);
                        else EventHooks.fireEntityTickPost(target);
                    }
                    helper.assertValueEqual(target.getAttributeValue(Attributes.MOVEMENT_SPEED), speed,
                            "The speed of " + target + " put back to a leg of stage " + then);
                    helper.assertValueEqual(scene.told(target), List.of(then + " 0"),
                            "The stages of leg and head told of " + target);
                }
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "rok_mandom_fusion", timeoutTicks = 210)
    public static void mandomRewindReconcilesFusionBonus(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer eater = scene.pair(false, 2);
        scene.mandom(eater, () -> {
            scene.open(eater);
            scene.complete(eater);
        }, () -> {
            helper.assertTrue(!WallEyesFusionState.get(eater).fused && eater.getMaxHealth() == 20
                            && !scene.recorded() && scene.fruits(eater) == 2,
                    "Mandom must remove the later fusion, its bonus and the sacrifice record");
            helper.succeed();
        });
    }

    // Of two hosts that only this test server loads together: the mask of Aja makes a Pillar Man the Ultimate Lifeform.
    @GameTest(template = "empty", batch = "rok_mandom_ultimate", timeoutTicks = 210)
    public static void mandomRewindLeavesNothingOfALaterUltimateLifeform(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer user = scene.player(scene.feet, false);
        var ultimate = PlayerPowerType.fromId(ResourceLocation.parse("rotp_ul:ultimate_lifeform"));
        var mask = BuiltInRegistries.ITEM.get(ResourceLocation.parse("rotp_ul:stone_mask_ul_with_stone"));
        helper.assertTrue(ultimate != null && mask != Items.AIR, "Fixture: the Ultimate Lifeform or its mask is missing");
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
        power.givePower(ModPlayerPowers.PILLAR_MAN.get());
        power.tick();
        List<Double> pillarMan = body(user);
        // the mask works in full daylight alone, which weakens a Pillar Man
        long dayTime = scene.level.getDayTime();
        scene.level.setDayTime(18000);
        scene.cleanup.add(() -> scene.level.setDayTime(dayTime));
        scene.mandom(user, () -> {
            helper.assertTrue(body(user).equals(pillarMan), "Fixture: the Pillar Man has changed by himself: " + body(user));
            scene.level.setDayTime(6000);
            helper.runAfterDelay(2, () -> {
                user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(mask));
                EventHooks.firePlayerTickPost(user);
                helper.assertTrue(PlayerPower.get(user).heldTypes().contains(ultimate)
                                && !PlayerPower.get(user).holds(ModPlayerPowers.PILLAR_MAN.get()),
                        "Fixture: the mask made no Ultimate Lifeform, " + PlayerPower.get(user).heldTypes() + ", day "
                                + scene.level.isDay() + ", sky " + scene.level.canSeeSky(user.blockPosition()));
                // the mask's stun and the sun's weakness lie over its strength and speed
                for (var attribute : List.of(Attributes.ATTACK_DAMAGE, Attributes.MOVEMENT_SPEED)) {
                    helper.assertTrue(user.getAttribute(attribute).getModifiers().stream()
                                    .anyMatch(modifier -> modifier.id().getNamespace().equals("rotp_ul")),
                            "Fixture: it has no " + attribute.getRegisteredName() + " of its own");
                }
                scene.level.setDayTime(18000);
            });
        }, () -> helper.runAfterDelay(2, () -> {
            helper.assertTrue(PlayerPower.get(user).heldTypes().equals(List.of(ModPlayerPowers.PILLAR_MAN.get()))
                            && user.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                    "Mandom must give the Pillar Man of six seconds ago back: " + PlayerPower.get(user).heldTypes());
            helper.assertTrue(body(user).equals(pillarMan), "The Pillar Man of six seconds ago is " + body(user)
                    + " instead of " + pillarMan);
            helper.succeed();
        }));
    }

    private static List<Double> body(ServerPlayer player) {
        return Stream.of(Attributes.ATTACK_DAMAGE, Attributes.MOVEMENT_SPEED, Attributes.MAX_HEALTH)
                .map(player::getAttributeValue).toList();
    }

    // Whoever returns the square to zero stays as they are; every other player in it goes back.
    @GameTest(template = "empty", batch = "rok_zero_fusion", timeoutTicks = 90)
    public static void returnToZeroUndoesAFusionAndItsHealing(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer eater = scene.pair(true, 2);
        eater.setHealth(10);
        RokakakaState.get(eater).zoneSeverities[0] = 1;
        ServerPlayer zeroer = scene.markSquare();
        helper.runAfterDelay(1, () -> {
            scene.open(eater);
            scene.complete(eater);
            helper.assertTrue(eater.getHealth() == 24 && RokakakaState.get(eater).effective(0) == 0
                            && RokakakaState.get(eater).exchangeCooldownDeadlineGameTime > scene.level.getGameTime(),
                    "Fixture: the fusion must heal, clear the stone and start the cooldown");
        });
        scene.returnToZero(2, zeroer, () -> {
            ServerPlayer restored = scene.current(eater);
            RokakakaState state = RokakakaState.get(restored);
            helper.assertTrue(!WallEyesFusionState.get(restored).fused && restored.getMaxHealth() == 20
                            && restored.getHealth() == 10 && state.effective(0) == 1
                            && state.exchangeCooldownDeadlineGameTime == 0 && scene.fruits(restored) == 2,
                    "The later fusion, its healing, its cooldown and its price must be gone and the stone back");
            helper.assertTrue(!scene.recorded() && scene.wolfLives(),
                    "The sacrificed wolf must live again and its record must be gone");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "rok_zero_fusion_left", timeoutTicks = 90)
    public static void returnToZeroGivesTheSacrificeBackAlsoIfItsSurvivorHasLeft(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer eater = scene.pair(true, 2);
        ServerPlayer zeroer = scene.markSquare();
        helper.runAfterDelay(1, () -> {
            scene.open(eater);
            scene.complete(eater);
            scene.level.getServer().getPlayerList().remove(eater);
        });
        scene.returnToZero(2, zeroer, () -> {
            helper.assertTrue(!scene.recorded() && scene.wolfLives(),
                    "Whoever has left loses the fusion too, so the wolf must live again and its record must be gone");
            helper.succeed();
        });
    }

    // The core replaces online players, whereas Mandom restores players in place.
    static final class Scene implements GameTestListener {
        static final String NEW_FRUIT = "new_rokakaka_fruit";
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos feet;
        final List<Runnable> cleanup = new ArrayList<>();
        private final List<RokakakaStateSyncPayload> sent = new ArrayList<>();
        Wolf wolf;
        private WholeWorldSession session;
        private long rewoundAt = -1;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            feet = helper.absolutePos(new BlockPos(1, 2, 1));
            helper.testInfo.addListener(this);
        }

        void place(BlockPos pos, BlockState state) {
            BlockState previous = level.getBlockState(pos);
            level.setBlockAndUpdate(pos, state);
            cleanup.add(() -> level.setBlock(pos, previous, Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS));
        }

        ServerPlayer player(BlockPos pos, boolean online) {
            var server = level.getServer();
            UUID id = UUID.randomUUID();
            GameProfile profile = new GameProfile(id, "rok-" + id.toString().substring(0, 8));
            ServerPlayer seed = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            EmbeddedChannel channel = new EmbeddedChannel(connection);
            cleanup.add(channel::finishAndReleaseAll);
            seed.connection = new ServerGamePacketListenerImpl(server, connection, seed,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override public void send(Packet<?> packet) { record(packet); }
                @Override public void send(Packet<?> packet, PacketSendListener listener) { record(packet); }
            };
            seed.setPos(Vec3.atBottomCenterOf(pos));
            level.addNewPlayer(seed);
            cleanup.add(() -> {
                ServerPlayer current = server.getPlayerList().getPlayer(profile.getId());
                if (current != null) server.getPlayerList().remove(current);
                else seed.discard();
            });
            ServerPlayer player = online ? server.getPlayerList().respawn(seed, true,
                    Entity.RemovalReason.CHANGED_DIMENSION) : seed;
            player.connection.player = player;
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.teleportTo(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
            player.setNoGravity(true);
            return player;
        }

        private void record(Packet<?> packet) {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof RokakakaStateSyncPayload payload) sent.add(payload);
        }

        /** The stages of left leg and head in every packet about the body since the last look. */
        private List<String> told(LivingEntity body) {
            List<String> stages = sent.stream().filter(payload -> payload.entityId() == body.getId())
                    .map(payload -> payload.zoneSeverities()[2] + " " + payload.zoneSeverities()[4]).toList();
            sent.clear();
            return stages;
        }

        ServerPlayer current(ServerPlayer old) {
            ServerPlayer restored = level.getServer().getPlayerList().getPlayer(old.getUUID());
            helper.assertTrue(restored != null && restored != old, "The whole-world rewind must replace the player");
            return restored;
        }

        ServerPlayer pair(boolean online, int fruit) {
            BlockState soil = Plants.bless(Content.block(PlantBlock.SOIL).defaultBlockState());
            place(feet.below(), soil);
            place(feet.east().below(), soil);
            ServerPlayer owner = player(feet, online);
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Content.item(NEW_FRUIT), fruit));
            wolf = EntityType.WOLF.create(level);
            wolf.setNoAi(true);
            wolf.setNoGravity(true);
            wolf.setPos(Vec3.atBottomCenterOf(feet.east()));
            wolf.tame(owner);
            add(wolf);
            return owner;
        }

        void add(LivingEntity mob) {
            helper.assertTrue(level.addFreshEntity(mob), "Could not add the rewind subject");
            cleanup.add(() -> {
                Entity restored = level.getEntity(mob.getUUID());
                if (restored != null) restored.discard();
                var data = RokakakaWorldData.get(level.getServer());
                if (data.sacrifices.remove(mob.getUUID()) != null) data.setDirty();
            });
        }

        int fruits(ServerPlayer player) {
            return player.getInventory().countItem(Content.item(NEW_FRUIT));
        }

        boolean recorded() {
            return RokakakaWorldData.get(level.getServer()).sacrifices.containsKey(wolf.getUUID());
        }

        void open(ServerPlayer eater) {
            int before = fruits(eater);
            Pairings.enqueue(eater, eater, InteractionHand.MAIN_HAND, eater.getMainHandItem());
            Pairings.flush(level.getServer());
            helper.assertTrue(Pairings.open(eater) && fruits(eater) == before - 1, "Expected one paid open pairing");
        }

        void complete(ServerPlayer eater) {
            Pairings.enqueue(wolf, eater, InteractionHand.MAIN_HAND, eater.getMainHandItem());
            Pairings.flush(level.getServer());
            helper.assertTrue(WallEyesFusionState.get(eater).fused && eater.getMaxHealth() == 24
                            && !wolf.isAlive() && recorded() && fruits(eater) == 0,
                    "Both fruits must be spent in a confirmed fusion with the wolf");
        }

        void verifyClosedAfterTimeout(ServerPlayer player, int count) {
            helper.runAfterDelay(44, () -> {
                helper.assertTrue(!Pairings.open(player) && fruits(player) == count,
                        "Expected " + count + " fruits after the original pairing window");
                helper.succeed();
            });
        }

        private void mark() {
            mark(WholeWorldRequest.of(RokakakaAddon.id("test_history"), null));
        }

        private void mark(WholeWorldRequest request) {
            var result = WorldHistory.openWholeWorld(level.getServer(), request);
            helper.assertTrue(result.opened(), "Mark refused: " + result.refusal());
            session = result.session();
            cleanup.add(session::close);
        }

        /** @return whoever returns the square around the scene to zero */
        private ServerPlayer markSquare() {
            ServerPlayer zeroer = player(feet.west(), true);
            mark(WholeWorldRequest.of(RokakakaHistoryParticipant.RETURN_TO_ZERO, zeroer.getUUID(),
                    new WholeWorldRequest.Square(level.dimension(), new ChunkPos(feet), 1)));
            return zeroer;
        }

        private void returnToZero(int ticks, ServerPlayer zeroer, Runnable check) {
            Set<UUID> stays = Set.of(zeroer.getUUID());
            rewind(ticks, RewindRequest.by(zeroer.getUUID()).respectingTimeImmunities().leaving(zeroer.getUUID()),
                    () -> RewindAppliedEvent.post(zeroer, level, session.markGameTime(), new AABB(feet).inflate(16),
                            RokakakaHistoryParticipant.RETURN_TO_ZERO, stays), check);
        }

        private boolean wolfLives() {
            return level.getEntity(wolf.getUUID()) instanceof Wolf restored && restored.isAlive();
        }

        private void rewind(int ticks, Runnable check) {
            rewind(ticks, RewindRequest.EVERYTHING, () -> {}, check);
        }

        // applied runs right after the commit, in the same safe point.
        private void rewind(int ticks, RewindRequest request, Runnable applied, Runnable check) {
            helper.runAfterDelay(ticks, () -> {
                boolean queued = WorldHistory.runAtSafePoint(level.getServer(), () -> {
                    var transaction = session.prepareRewind(request);
                    if (transaction.ready() && transaction.run()) {
                        rewoundAt = level.getGameTime();
                        applied.run();
                    }
                });
                helper.assertTrue(queued, "Could not enqueue the rewind");
            });
            helper.runAfterDelay(ticks + 1, () -> {
                helper.assertTrue(rewoundAt >= 0, "The rewind did not commit");
                session.close();
                check.run();
            });
        }

        StandPower grant(ServerPlayer player, String id) {
            var type = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.parse(id));
            helper.assertTrue(type != null, "Missing test host stand " + id);
            StandPower power = PowerClass.STAND.attachGet(player);
            power.setStand(type);
            helper.assertTrue(power.getPowerType() == type, "Could not grant " + id);
            power.setStamina(power.getMaxStamina());
            return power;
        }

        private void mandom(ServerPlayer user, Runnable change, Runnable verify) {
            grant(user, "rotp_mandom:mandom");
            // Mutate inside the pairing window. The target is the next 20-tick base sample.
            long sample = 20 - level.getGameTime() % 20;
            helper.runAfterDelay(sample + 90, change);
            helper.runAfterDelay(sample + 120, () -> {
                Object result = invoke("rotp.addons.mandom.state.MandomRewindService", "rewind",
                        new Class<?>[] { ServerLevel.class, LivingEntity.class, LivingEntity.class },
                        level, user, null);
                helper.assertTrue("SUCCESS".equals(result.toString()), "Mandom failed: " + result);
                verify.run();
            });
        }

        // Test the hosts' actual public services without linking either optional add-on in production.
        static Object invoke(String service, String method, Class<?>[] signature, Object... args) {
            try {
                return Class.forName(service).getMethod(method, signature).invoke(null, args);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Could not invoke " + service + "." + method, failure);
            }
        }

        private void close() {
            for (Runnable action : cleanup.reversed()) action.run();
            cleanup.clear();
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
    }
}
