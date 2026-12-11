package rotp.addons.twoh.blackhole;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.net.BlackHoleFxPayload;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModGamerules;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleRewindGameTests {
    private static final String MANDOM = "rotp_mandom";
    private static final String REQUIRE_MANDOM = "rotp.twoh.gametest.requireMandom";
    private static final BlockState PIT_AT_MARK = Blocks.GRANITE.defaultBlockState();
    private static final BlockState PIT_AFTER_EDIT = Blocks.DIRT.defaultBlockState();
    private static final BlockState CONTROL_AT_MARK = Blocks.STONE.defaultBlockState();
    private static final BlockState CONTROL_AFTER_EDIT = Blocks.GOLD_BLOCK.defaultBlockState();

    private BlackHoleRewindGameTests() {}

    @GameTest(template = "empty", batch = "twohBlackHoleWholeWorldRewind", timeoutTicks = 60)
    public static void wholeWorldRewindKeepsThePitAndRevertsSurroundingTerrain(GameTestHelper helper) {
        Scene scene = new Scene(helper, new BlockPos(1, 5, 1));
        var opened = WorldHistory.openWholeWorld(scene.level.getServer(),
                WholeWorldRequest.of(TheWorldOverHeavenAddon.id("gametest_black_hole_rewind"), null));
        helper.assertTrue(opened.opened(), "The black hole's whole-world history was refused: " + opened.refusal());
        scene.session = opened.session();
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(scene.session.state() == HistorySession.State.OPEN
                            && scene.level.getGameTime() > scene.session.markGameTime(),
                    "The whole-world mark must finish sampling before either block changes");
            scene.editBothAfterMark();
            scene.openHole();
        });
        var applied = new RewindTransaction[1];
        helper.runAfterDelay(16, () -> {
            scene.assertTornOnce();
            helper.assertTrue(WorldHistory.runAtSafePoint(scene.level.getServer(), () -> {
                // BTD honors the mark's time immunities. Leave the live hole to its own rewind listener.
                var request = RewindRequest.EVERYTHING.respectingTimeImmunities()
                        .leaving(scene.owner.getUUID(), scene.hole.getUUID(),
                                StandPower.get(scene.owner).getSummonedStandEntity().getUUID());
                applied[0] = scene.session.prepareRewind(request);
                applied[0].run();
            }), "Could not queue the whole-world rewind");
        });
        helper.runAfterDelay(17, () -> {
            helper.assertTrue(applied[0] != null && applied[0].committed()
                            && applied[0].summary().blocksRestored() > 0,
                    "The whole-world rewind did not commit an ordinary block restoration");
            helper.assertTrue(scene.holeWasOpenAtPre, "The hole was already gone at the pre-commit event");
            scene.verifyRewind("Whole-world rewind");
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleMandomRewind", timeoutTicks = 190)
    public static void mandomRewindKeepsThePitAndRevertsSurroundingTerrain(GameTestHelper helper) {
        if (!ModList.get().isLoaded(MANDOM)) {
            helper.assertTrue(!Boolean.getBoolean(REQUIRE_MANDOM), "Native Mandom fixture requires rotp_mandom");
            helper.succeed();
            return;
        }
        Scene scene = new Scene(helper, new BlockPos(3, 5, 1));
        scene.addMandomUser();
        // At ordinary speed, the caster and world rewind 120 ticks. Both fixture edits are later than that cutoff.
        helper.runAfterDelay(70, scene::editBothAfterMark);
        helper.runAfterDelay(132, scene::openHole);
        helper.runAfterDelay(148, () -> {
            scene.assertTornOnce();
            invokeMandom(helper, scene);
            scene.verifyRewind("Mandom");
        });
    }

    private static void invokeMandom(GameTestHelper helper, Scene scene) {
        Object result;
        try {
            // Mandom is optional in the normal TWOH suite. With the real addon loaded, use its production entry point.
            Class<?> service = Class.forName("rotp.addons.mandom.state.MandomRewindService");
            Class<?> resultType = Class.forName(service.getName() + "$Result");
            var descriptor = MethodType.methodType(resultType, ServerLevel.class, LivingEntity.class, LivingEntity.class);
            var rewind = MethodHandles.publicLookup().findStatic(service, "rewind", descriptor);
            result = rewind.invoke(scene.level, scene.mandomUser, (LivingEntity) null);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Could not invoke the native Mandom rewind", failure);
        }
        helper.assertTrue(result instanceof Enum<?> outcome && outcome.name().equals("SUCCESS"),
                "Mandom's native rewind failed: " + result);
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos pit;
        private final BlockPos control;
        private final AABB lootArea;
        private final BlockState previousPit;
        private final BlockState previousControl;
        private final DimensionDataStorage storage;
        private final TwohRewindJournal previousJournal;
        private final Consumer<BlockEvent.NeighborNotifyEvent> onNeighbors = this::onNeighbors;
        private final Consumer<EntityJoinLevelEvent> onEntityJoin = this::onEntityJoin;
        private final Consumer<WorldRewindEvent.Pre> onPre = this::onPre;
        private final RecordingPlayer owner;
        private WholeWorldSession session;
        private FakePlayer mandomUser;
        private BlackHoleEntity hole;
        private int airNotifications;
        private int spawnedLootOrDebris;
        private boolean holeWasOpenAtPre;

        private Scene(GameTestHelper helper, BlockPos relativePit) {
            this.helper = helper;
            level = helper.getLevel();
            pit = helper.absolutePos(relativePit);
            control = pit.above(8);
            lootArea = new AABB(pit).inflate(5);
            previousPit = level.getBlockState(pit);
            previousControl = level.getBlockState(control);
            storage = level.getServer().overworld().getDataStorage();
            previousJournal = storage.get(TwohRewindJournal.FACTORY, TwohRewindJournal.DATA_NAME);
            owner = new RecordingPlayer(level);
            owner.setPos(Vec3.atCenterOf(pit).add(0, 1, 0));
            helper.testInfo.addListener(this);
            NeoForge.EVENT_BUS.addListener(onNeighbors);
            NeoForge.EVENT_BUS.addListener(onEntityJoin);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, onPre);
            storage.set(TwohRewindJournal.DATA_NAME, TwohRewindJournal.FACTORY.constructor().get());
            helper.assertTrue(level.getGameRules().getBoolean(ModGamerules.BREAK_BLOCKS),
                    "The fixture requires stand block breaking");
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, lootArea).isEmpty()
                            && level.getEntitiesOfClass(FallingBlockEntity.class, lootArea).isEmpty(),
                    "The fixture volume already contains loot or falling blocks");
            helper.assertTrue(level.setBlock(pit, PIT_AT_MARK, Block.UPDATE_ALL)
                            && level.setBlock(control, CONTROL_AT_MARK, Block.UPDATE_ALL),
                    "The fixture's mark states did not change both positions");
        }

        private void addMandomUser() {
            mandomUser = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "hole-mandom"));
            mandomUser.setNoGravity(true);
            mandomUser.setInvulnerable(true);
            mandomUser.setPos(Vec3.atCenterOf(pit).add(8, 0, 0));
            level.addNewPlayer(mandomUser);
            var type = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.fromNamespaceAndPath(MANDOM, "mandom"));
            helper.assertTrue(type != null, "The native Mandom stand type is missing");
            PowerClass.STAND.attachGet(mandomUser).setStand(type);
            helper.assertTrue(StandPower.get(mandomUser).getPowerType() == type,
                    "The native sampler needs an in-world Mandom user");
        }

        private void editBothAfterMark() {
            // This ordinary edit creates a preimage at the pit even if the rip itself skips history capture.
            helper.assertTrue(level.setBlock(pit, PIT_AFTER_EDIT, Block.UPDATE_ALL)
                            && level.setBlock(control, CONTROL_AFTER_EDIT, Block.UPDATE_ALL),
                    "Both positions need a normal post-mark edit before the rip");
        }

        private void openHole() {
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(owner);
            power.setStand(type);
            helper.assertTrue(type.summon(owner, power), "The fixture could not summon TWOH");
            TwohSoulEnergy.set(owner, 2_000);
            var target = new BlackHoleAim.Target(Vec3.atCenterOf(pit.west()), true, 40);
            var refusal = BlackHoleRuntime.open(owner, power.getSummonedStandEntity(), target, 0);
            helper.assertTrue(refusal == null, "The fixture could not open the black hole: " + refusal);
            var open = owner.packets.stream().filter(packet -> packet.phase().equals("OPEN")).findFirst().orElseThrow();
            var entity = level.getEntity(open.holeId());
            helper.assertTrue(entity instanceof BlackHoleEntity, "The OPEN packet must identify the live hole");
            hole = (BlackHoleEntity) entity;
        }

        private void assertTornOnce() {
            helper.assertTrue(hole != null && !hole.isRemoved() && BlackHoleRuntime.find(owner) != null,
                    "The black hole must still be active when the rewind starts");
            helper.assertTrue(level.getBlockState(pit).isAir() && level.getBlockState(control) == CONTROL_AFTER_EDIT,
                    "The hole must rip the ordinary dirt and leave the surrounding control edit in place");
            helper.assertTrue(debrisAtPit() == 1, "The initial rip must send exactly one block debris cue at the pit");
            assertNoLootOrWorldDebris();
        }

        private void verifyRewind(String source) {
            helper.assertTrue(level.getBlockState(control) == CONTROL_AT_MARK,
                    source + " did not restore the surrounding ordinary block");
            helper.assertTrue(level.getBlockState(pit).isAir(),
                    source + " restored the exempt black hole pit to " + level.getBlockState(pit));
            helper.assertTrue(airNotifications > 0, "The rip bypassed the normal block neighbor update");
            helper.assertTrue(hole.isRemoved() && BlackHoleRuntime.find(owner) == null,
                    source + " did not end the intersecting black hole after commit");
            helper.assertTrue(owner.packets.stream().anyMatch(packet -> packet.holeId() == hole.getId()
                            && packet.phase().equals("END") && packet.endKind().equals("FIZZLE")),
                    source + " did not send a FIZZLE end for the intersecting hole");
            helper.runAfterDelay(5, () -> {
                helper.assertTrue(level.getBlockState(pit).isAir() && level.getBlockState(control) == CONTROL_AT_MARK,
                        "An old terrain task changed the pit or its surroundings after rewind");
                helper.assertTrue(debrisAtPit() == 1, "The rewind emitted a second block debris cue");
                assertNoLootOrWorldDebris();
                helper.succeed();
            });
        }

        private long debrisAtPit() {
            return owner.packets.stream().filter(packet -> packet.holeId() == hole.getId())
                    .flatMap(packet -> packet.swallowed().stream())
                    .filter(debris -> debris.kind().equals("block") && debris.pos().equals(Vec3.atCenterOf(pit)))
                    .count();
        }

        private void assertNoLootOrWorldDebris() {
            helper.assertTrue(spawnedLootOrDebris == 0 && level.getEntitiesOfClass(ItemEntity.class, lootArea).isEmpty()
                            && level.getEntitiesOfClass(FallingBlockEntity.class, lootArea).isEmpty(),
                    "Ripping or rewinding the pit spawned an item or a real falling-block entity");
        }

        private void onNeighbors(BlockEvent.NeighborNotifyEvent event) {
            if (event.getLevel() == level && event.getPos().equals(pit) && event.getState().isAir()) {
                airNotifications++;
            }
        }

        private void onEntityJoin(EntityJoinLevelEvent event) {
            if (event.getLevel() == level && lootArea.contains(event.getEntity().position())
                    && (event.getEntity() instanceof ItemEntity || event.getEntity() instanceof FallingBlockEntity)) {
                spawnedLootOrDebris++;
            }
        }

        private void onPre(WorldRewindEvent.Pre event) {
            if (event.getSession() == session && hole != null) {
                holeWasOpenAtPre = !hole.isRemoved() && BlackHoleRuntime.find(owner) != null;
            }
        }

        private void close() {
            NeoForge.EVENT_BUS.unregister(onNeighbors);
            NeoForge.EVENT_BUS.unregister(onEntityJoin);
            NeoForge.EVENT_BUS.unregister(onPre);
            if (session != null) session.close();
            if (hole != null) BlackHoleRuntime.zero(hole);
            if (mandomUser != null) mandomUser.discard();
            var power = StandPower.get(owner);
            if (power != null && power.isSummoned()) power.getPowerType().forceUnsummon(owner, power);
            owner.discard();
            owner.channel.finishAndReleaseAll();
            storage.set(TwohRewindJournal.DATA_NAME, previousJournal);
            level.setBlock(pit, previousPit, Block.UPDATE_ALL);
            level.setBlock(control, previousControl, Block.UPDATE_ALL);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }

    private static final class RecordingPlayer extends ServerPlayer {
        private final EmbeddedChannel channel;
        private final List<BlackHoleFxPayload> packets = new ArrayList<>();

        private RecordingPlayer(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "hole-rewind"),
                    ClientInformation.createDefault());
            Connection transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    if (packet instanceof ClientboundCustomPayloadPacket custom
                            && custom.payload() instanceof BlackHoleFxPayload cue) {
                        packets.add(cue);
                    }
                }
            };
        }
    }
}
