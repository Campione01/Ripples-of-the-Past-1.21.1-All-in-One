package rotp.addons.rokakaka;

import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.entity.LivingRevivalKind;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DeathAndPersistenceGameTests {
    private static void seed(ServerPlayer player) {
        var state = RokakakaState.get(player);
        state.zoneSeverities[6] = 2;
        state.neuroPetrification = 4;
        state.tempLimbZone = 1;
        state.tempLimbRemainingOnlineTicks = 42;
        state.disease(3);
        state.rockDiseaseOnlineTicks = 1500;
        state.exchangeCooldownDeadlineGameTime = 1000;
        state.lastUseGameTime = 400;
        var fusion = WallEyesFusionState.get(player);
        fusion.fused = true;
        fusion.fusedGameTime = 99;
    }

    @GameTest(template = "empty")
    public static void deathClearsStateKeepsFusion(GameTestHelper h) {
        try (var old = new PenaltyTestPlayer(h); var fresh = new PenaltyTestPlayer(h)) {
            seed(old);
            fresh.copyAttachmentsFrom(old, true);
            RokakakaState.clonePlayer(new PlayerEvent.Clone(fresh, old, true));
            h.assertTrue(RokakakaState.get(fresh).save().equals(new RokakakaState().save())
                    && WallEyesFusionState.get(fresh).fused && fresh.getMaxHealth() == 24, "Wrong death copy");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void fusedRespawnsWith24Hp(GameTestHelper h) {
        try (var player = new PenaltyTestPlayer(h)) {
            WallEyesFusionState.get(player).fused = true;
            player.setHealth(20);
            RokakakaState.respawn(new PlayerEvent.PlayerRespawnEvent(player, false));
            h.assertTrue(player.getMaxHealth() == 24 && player.getHealth() == 24, "Incomplete respawn");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void endReturnKeepsAll(GameTestHelper h) {
        try (var old = new PenaltyTestPlayer(h); var fresh = new PenaltyTestPlayer(h)) {
            seed(old);
            fresh.copyAttachmentsFrom(old, false);
            fresh.setHealth(12);
            RokakakaState.clonePlayer(new PlayerEvent.Clone(fresh, old, false));
            RokakakaState.respawn(new PlayerEvent.PlayerRespawnEvent(fresh, true));
            h.assertTrue(RokakakaState.get(fresh).save().equals(RokakakaState.get(old).save())
                    && fresh.getMaxHealth() == 24 && fresh.getHealth() == 12, "End return behaved as death");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void totemPopClearsNothing(GameTestHelper h) {
        try (var player = new PenaltyTestPlayer(h)) {
            player.allowDamage();
            seed(player);
            var before = RokakakaState.get(player).save();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            player.hurt(RokakakaAddon.damage(player, "rokakaka_petrification", null), 50);
            h.assertTrue(player.isAlive() && player.getMainHandItem().isEmpty()
                    && RokakakaState.get(player).save().equals(before), "Totem did not preserve the attachment");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void reconcileIdempotent(GameTestHelper h) {
        try (var player = new PenaltyTestPlayer(h)) {
            seed(player);
            WallEyesFusionState.reconcile(player);
            var attribute = player.getAttribute(Attributes.MAX_HEALTH);
            var first = attribute.getModifier(WallEyesFusionState.BONUS);
            WallEyesFusionState.reconcile(player);
            h.assertTrue(first != null && first == attribute.getModifier(WallEyesFusionState.BONUS)
                    && player.getMaxHealth() == 24, "Bonus was added twice");
            WallEyesFusionState.get(player).fused = false;
            WallEyesFusionState.reconcile(player);
            h.assertTrue(player.getMaxHealth() == 20, "Stale fusion bonus");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void logoutAndRestartKeepState(GameTestHelper h) {
        try (var player = new PenaltyTestPlayer(h); var restored = new PenaltyTestPlayer(h)) {
            seed(player);
            var state = RokakakaState.get(player);
            state.fusionDeathMarked = true;
            var saved = player.saveWithoutId(new CompoundTag());
            restored.load(saved);
            h.assertTrue(state.save().equals(RokakakaState.get(restored).save())
                    && !RokakakaState.get(restored).fusionDeathMarked
                    && WallEyesFusionState.get(restored).fusedGameTime == 99, "Attachment round trip");

            var data = new RokakakaWorldData();
            data.shrines.put(11L, 55L);
            data.grafts.put(12L, 23L);
            data.refunds.put(player.getUUID(), 2);
            data.sacrifices.put(UUID.randomUUID(), new RokakakaWorldData.Sacrifice(
                    EntityType.getKey(EntityType.WOLF), player.getUUID(), player.level().dimension(), 90));
            var tag = data.save(new CompoundTag(), player.registryAccess());
            var loaded = RokakakaWorldData.load(tag, player.registryAccess());
            h.assertTrue(tag.equals(loaded.save(new CompoundTag(), player.registryAccess())), "World data round trip");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void identityVetoEndsAtRespawn(GameTestHelper h) {
        try (var player = new PenaltyTestPlayer(h)) {
            var server = h.getLevel().getServer();
            var data = RokakakaWorldData.get(server);
            var id = player.getUUID();
            data.sacrifices.put(id, new RokakakaWorldData.Sacrifice(EntityType.getKey(EntityType.PLAYER),
                    UUID.randomUUID(), h.getLevel().dimension(), 100));
            try {
                h.assertTrue(LivingRevivalBlockers.isBlocked(server, id, EntityType.PLAYER, LivingRevivalKind.OTHER),
                        "Lost sacrifice record");
                RokakakaState.respawn(new PlayerEvent.PlayerRespawnEvent(player, false));
                h.assertTrue(server.isHardcore() == data.sacrifices.containsKey(id), "Wrong record lifetime");
            } finally {
                data.sacrifices.remove(id);
                data.setDirty();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void trackingPlayerReceivesState(GameTestHelper h) {
        try (var watcher = new PenaltyTestPlayer(h); var subject = new PenaltyTestPlayer(h)) {
            seed(subject);
            RokakakaStateSyncPayload[] packet = new RokakakaStateSyncPayload[1];
            watcher.connection = new ServerGamePacketListenerImpl(h.getLevel().getServer(),
                    watcher.connection.getConnection(), watcher,
                    CommonListenerCookie.createInitial(watcher.getGameProfile(), false)) {
                @Override public void send(Packet<?> sent) {
                    if (sent instanceof ClientboundCustomPayloadPacket custom
                            && custom.payload() instanceof RokakakaStateSyncPayload state) packet[0] = state;
                }
            };
            NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(watcher, subject));
            h.assertTrue(packet[0] != null && packet[0].entityId() == subject.getId(), "Missing tracking payload");
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), subject.registryAccess(), ConnectionType.NEOFORGE);
            try {
                RokakakaStateSyncPayload.CODEC.encode(buf, packet[0]);
                RokakakaStateSyncPayload.CODEC.decode(buf).applyTo(watcher);
                var copy = RokakakaState.get(watcher);
                h.assertTrue(copy.effective(6) == 2 && copy.tempLimbZone == 1 && copy.neuroPetrification == 4
                        && copy.rockDiseaseStage == 3 && WallEyesFusionState.get(watcher).fused, "Incomplete client state");
            } finally {
                buf.release();
            }
        }
        h.succeed();
    }
}
