package rotp.addons.beachboy.gametest;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.WritableLevelData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.ticks.LevelTickAccess;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.beachboy.BeachBoyAddon;
import rotp.addons.beachboy.entity.BeachBoyHookEntity;
import rotp.addons.beachboy.entity.BeachBoyStandEntity;
import rotp.addons.beachboy.network.BeachBoySwimPosePayload;
import rotp.addons.beachboy.util.BeachBoyPathSwim;
import rotp.addons.beachboy.util.BeachBoyStandUtil;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.subsystems.itemtracking.ItemTracking;

@GameTestHolder(BeachBoyAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BeachBoyLanRegressionGameTests {
    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void clientDoesNotReattachAfterDetach(GameTestHelper helper) {
        ServerLevel server = helper.getLevel();
        var target = helper.spawn(EntityType.PIG, new BlockPos(2, 3, 2));
        var serverHook = new BeachBoyHookEntity(BeachBoyAddon.BEACH_BOY_HOOK.get(), server);
        serverHook.embedIn(target, false);
        var client = new ReplicaLevel(server);
        var clientTarget = EntityType.PIG.create(client);
        clientTarget.setId(target.getId());
        clientTarget.setPos(target.position());
        client.track(clientTarget);
        var clientHook = new BeachBoyHookEntity(BeachBoyAddon.BEACH_BOY_HOOK.get(), client);

        clientHook.getEntityData().assignValues(serverHook.getEntityData().packDirty());
        helper.assertTrue(clientHook.getHookedEntity() == clientTarget && clientHook.isEmbedded(),
                "Fixture did not attach the client hook");
        clientHook.snapToHost();
        serverHook.detachFromHost();
        helper.assertTrue(serverHook.getHookedEntity() == null && !serverHook.isEmbedded(), "Server did not detach");
        clientHook.getEntityData().assignValues(serverHook.getEntityData().packDirty());
        helper.assertTrue(clientHook.getHookedEntity() == null && !clientHook.isEmbedded(),
                "Client did not receive the detach metadata");
        helper.assertTrue(clientTarget.getBoundingBox().intersects(clientHook.getBoundingBox()),
                "Fixture lost the overlap before the next client tick");
        clientHook.tick();
        helper.assertTrue(clientHook.getHookedEntity() == null && !clientHook.isEmbedded(),
                "D1: A client collision reattached the detached hook to the old target");
        target.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void swimClearsInSharedJvm(GameTestHelper helper) {
        try (var connection = new TestConnection(helper)) {
            ServerPlayer serverPlayer = connection.player;
            ReplicaLevel client = new ReplicaLevel(helper.getLevel());
            Player replica = new Player(client, serverPlayer.blockPosition(), 0.0F, serverPlayer.getGameProfile()) {
                @Override public boolean isSpectator() { return false; }
                @Override public boolean isCreative() { return false; }
            };
            replica.setId(serverPlayer.getId());
            client.track(replica);
            double standingHeight = replica.getBoundingBox().getYsize();

            BeachBoyPathSwim.set(serverPlayer, true);
            BeachBoySwimPosePayload entered = connection.takePose();
            helper.assertTrue(entered != null && entered.remainingTicks() > 0,
                    "The server did not send the active swim state");
            BeachBoyPathSwim.applyFromPacket(client.getEntity(entered.entityId()), entered.remainingTicks());
            helper.assertTrue(serverPlayer.getForcedPose() == Pose.SWIMMING && replica.getForcedPose() == Pose.SWIMMING
                            && replica.getBoundingBox().getYsize() < standingHeight,
                    "Fixture did not establish the pose and shorter hitbox on both logical sides");

            BeachBoyPathSwim.clear(serverPlayer);
            helper.assertTrue(!BeachBoyPathSwim.isActive(serverPlayer) && serverPlayer.getForcedPose() == null,
                    "The server did not release its own swim state");
            helper.assertTrue(BeachBoyPathSwim.isActive(replica),
                    "D2: Clearing the server state removed the same-UUID client state before its packet arrived");
            BeachBoySwimPosePayload exited = connection.takePose();
            helper.assertTrue(exited != null && exited.remainingTicks() == 0, "The server did not send the end state");
            BeachBoyPathSwim.applyFromPacket(client.getEntity(exited.entityId()), exited.remainingTicks());
            BeachBoyPathSwim.set(replica, true);
            BeachBoyPathSwim.keep(replica);
            helper.assertTrue(!BeachBoyPathSwim.isActive(replica) && replica.getForcedPose() == null
                            && replica.getPose() == Pose.STANDING && replica.getBoundingBox().getYsize() == standingHeight,
                    "The client did not release the forced pose and restore the standing hitbox");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void remoteCameraClearsPlayerModel(GameTestHelper helper) {
        try (var connection = new TestConnection(helper)) {
            ServerPlayer target = connection.player;
            Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
            owner.setPos(target.position().add(0, 0, 3));
            var hook = new BeachBoyHookEntity(helper.getLevel(), owner);
            hook.embedIn(target, false);
            helper.assertTrue(helper.getLevel().addFreshEntity(hook) && hook.getHookedEntity() == target,
                    "Fixture did not establish a hook in the player");
            try {
                BeachBoyStandEntity camera = makeStand(owner);
                camera.setManuallyControlled(true);
                camera.tick();
                Vec3 eye = camera.getEyePosition();
                double modelTop = target.getBoundingBox().maxY;
                helper.assertTrue(eye.x == target.getX() && eye.z == target.getZ() && eye.y > modelTop,
                        "D3: Remote camera eye " + eye.y + " is not over the hooked player's model at " + modelTop);
            }
            finally {
                hook.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void simulatedUserGetsRodWithoutSavedTracking(GameTestHelper helper) {
        try (var connection = new TestConnection(helper)) {
            ServerPlayer phantom = connection.player;
            BeachBoyStandEntity stand = makeStand(phantom);
            ItemTracking tracking = ItemTracking.getItemTracking(helper.getLevel());
            int trackers = tracking.values().size();
            ResourceLocation rule = BeachBoyAddon.id("rod_tracking_regression");
            EntitySimulations.register(rule, entity -> entity == phantom);
            try {
                stand.tick();
                var rod = BeachBoyStandUtil.getHeldRod(phantom);
                helper.assertTrue(BeachBoyStandUtil.isRodItem(rod), "The phantom did not receive a usable rod");
                helper.assertTrue(ItemTracking.getTrackerId(rod) == null && tracking.values().size() == trackers,
                        "D4: A simulated rod registered a persistent item tracker (" + trackers + " -> "
                                + tracking.values().size() + ")");
            }
            finally {
                EntitySimulations.unregister(rule);
                stand.onRemovedFromLevel();
            }
        }
        helper.succeed();
    }

    private static BeachBoyStandEntity makeStand(Player owner) {
        var stand = BeachBoyAddon.BEACH_BOY_ENTITY.get().create(owner.level());
        stand.withStandType(BeachBoyAddon.BEACH_BOY.get());
        stand.setUserAndPower(owner, null);
        stand.setPos(owner.position());
        return stand;
    }

    private static final class TestConnection extends Connection implements AutoCloseable {
        private final EmbeddedChannel channel;
        private final ServerPlayer player;
        private BeachBoySwimPosePayload pose;

        TestConnection(GameTestHelper helper) {
            super(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(this);
            NetworkRegistry.configureMockConnection(this);
            ServerLevel level = helper.getLevel();
            GameProfile profile = new GameProfile(UUID.randomUUID(), "bb-lan-regression");
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            level.getServer().getPlayerList().placeNewPlayer(this, player, cookie);
            player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 3, 2))));
            player.setDeltaMovement(Vec3.ZERO);
        }

        BeachBoySwimPosePayload takePose() {
            BeachBoySwimPosePayload result = pose;
            pose = null;
            return result;
        }

        @Override
        public void send(Packet<?> packet, @Nullable PacketSendListener listener, boolean flush) {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof BeachBoySwimPosePayload swim) {
                pose = swim;
            }
            super.send(packet, listener, flush);
        }

        @Override
        public void close() {
            try {
                player.connection.disconnect(Component.empty());
            }
            finally {
                channel.finishAndReleaseAll();
            }
        }
    }

    /** A logical client with its own entities and a read-only view of the GameTest cell's terrain. */
    private static final class ReplicaLevel extends Level {
        private final ServerLevel terrain;
        private final EntityLookup<Entity> byId = new EntityLookup<>();
        private final EntitySectionStorage<Entity> sections =
                new EntitySectionStorage<>(Entity.class, key -> Visibility.TRACKED);
        private final LevelEntityGetter<Entity> entities = new LevelEntityGetterAdapter<>(byId, sections);

        ReplicaLevel(ServerLevel terrain) {
            super((WritableLevelData) terrain.getLevelData(), terrain.dimension(), terrain.registryAccess(),
                    terrain.dimensionTypeRegistration(), terrain.getProfilerSupplier(), true, false, 0L, 0);
            this.terrain = terrain;
        }

        void track(Entity entity) {
            byId.add(entity);
            sections.getOrCreateSection(SectionPos.asLong(entity.blockPosition())).add(entity);
        }

        @Override public Entity getEntity(int id) { return entities.get(id); }
        @Override protected LevelEntityGetter<Entity> getEntities() { return entities; }
        @Override public List<? extends Player> players() { return List.of(); }
        @Override public ChunkSource getChunkSource() { return terrain.getChunkSource(); }
        @Override public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
            return terrain.getUncachedNoiseBiome(x, y, z);
        }
        @Override public float getShade(Direction direction, boolean shade) { return terrain.getShade(direction, shade); }
        @Override public LevelTickAccess<Block> getBlockTicks() { throw new UnsupportedOperationException(); }
        @Override public LevelTickAccess<Fluid> getFluidTicks() { throw new UnsupportedOperationException(); }
        @Override public TickRateManager tickRateManager() { return terrain.tickRateManager(); }
        @Override public PotionBrewing potionBrewing() { return terrain.potionBrewing(); }
        @Override public FeatureFlagSet enabledFeatures() { return terrain.enabledFeatures(); }
        @Override public RecipeManager getRecipeManager() { return terrain.getRecipeManager(); }
        @Override public Scoreboard getScoreboard() { return terrain.getScoreboard(); }
        @Override public String gatherChunkSourceStats() { return terrain.gatherChunkSourceStats(); }
        @Override public float getDayTimeFraction() { return terrain.getDayTimeFraction(); }
        @Override public float getDayTimePerTick() { return terrain.getDayTimePerTick(); }

        @Override public void setDayTimeFraction(float value) { throw new UnsupportedOperationException(); }
        @Override public void setDayTimePerTick(float value) { throw new UnsupportedOperationException(); }
        @Override public MapItemSavedData getMapData(MapId id) { throw new UnsupportedOperationException(); }
        @Override public void setMapData(MapId id, MapItemSavedData data) { throw new UnsupportedOperationException(); }
        @Override public MapId getFreeMapId() { throw new UnsupportedOperationException(); }
        @Override public void sendBlockUpdated(BlockPos pos, BlockState old, BlockState block, int flags) {}
        @Override public void destroyBlockProgress(int id, BlockPos pos, int progress) {}
        @Override public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {}
        @Override public void levelEvent(@Nullable Player player, int type, BlockPos pos, int data) {}
        @Override public void playSeededSound(@Nullable Player player, double x, double y, double z,
                Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {}
        @Override public void playSeededSound(@Nullable Player player, Entity entity,
                Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {}
    }
}
