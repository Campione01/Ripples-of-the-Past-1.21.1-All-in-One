package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DisplacedPlayersGameTests {
    private DisplacedPlayersGameTests() {}

    @GameTest(template = "empty", batch = "twohDisplacedPlayers")
    public static void o61FreeSpectatorPreservesPossessionsAndRestoresAcrossDimensions(GameTestHelper helper) {
        try (var settings = new Settings(); var holder = new Client(helper); var victim = new Client(helper);
                var outsider = new Client(helper); var observed = new DeathObservation(victim.player)) {
            ServerPlayer player = victim.player;
            ServerLevel originalLevel = player.serverLevel();
            Vec3 originalPosition = helper.absoluteVec(new Vec3(1.5, 2.125, 1.75));
            player.setGameMode(GameType.ADVENTURE);
            player.moveTo(originalPosition, 73, -12);
            ItemStack possessions = new ItemStack(Items.DIAMOND, 3);
            player.getInventory().setItem(0, possessions.copy());
            player.giveExperiencePoints(46);
            int experience = player.totalExperience;
            float health = player.getHealth();
            TwohConfig.ALLOW_PLAYER_ERASE.set(false);
            helper.assertFalse(DisplacedPlayers.canErase(holder.player, player)
                    || DisplacedPlayers.erase(holder.player, player, 1600), "The disabled player erasure was accepted");
            TwohConfig.ALLOW_PLAYER_ERASE.set(true);
            giveTwoh(holder.player);
            helper.assertTrue(OverwriteMarks.contact(holder.player, player), "The holder could not mark the player");
            holder.packets.clear();
            victim.packets.clear();
            outsider.packets.clear();
            helper.assertTrue(DisplacedPlayers.erase(holder.player, player, 1600), "The player was not erased");

            helper.assertTrue(player.isAlive() && player.isSpectator() && player.getHealth() == health
                    && player.getAbilities().flying && player.getCamera() == player,
                    "Erasure did not leave a healthy free spectator");
            assertReturnPoint(helper, player, originalLevel, originalPosition);
            helper.assertTrue(ItemStack.matches(possessions, player.getInventory().getItem(0))
                    && player.totalExperience == experience, "Erasure removed inventory or experience");
            observed.assertNone(helper);
            helper.assertTrue(holder.packets.stream().noneMatch(DisplacedPlayersGameTests::deathPacket)
                    && victim.packets.stream().noneMatch(DisplacedPlayersGameTests::deathPacket)
                    && outsider.packets.stream().noneMatch(DisplacedPlayersGameTests::deathPacket),
                    "Erasure sent a death screen or announcement");
            helper.assertValueEqual(TwohSoulEnergy.get(holder.player), 0L, "Player erasure awarded souls");
            helper.assertTrue(ReviveRecords.get(player.server).deadFor(holder.player.getUUID()).isEmpty()
                    && !OverwriteMarks.hasMark(holder.player, player), "The erased player was a revive target or live mark");

            var row = DisplacedPlayers.rows(holder.player).getFirst();
            helper.assertTrue(row.targetId().equals(player.getUUID())
                    && row.targetName().equals(player.getGameProfile().getName())
                    && row.dimension().equals(originalLevel.dimension().location()) && row.position().equals(originalPosition)
                    && row.paidSouls() == 1600 && !DisplacedPlayers.canErase(holder.player, player),
                    "The erasure record lost its identity, origin or price");
            helper.assertTrue(DisplacedPlayers.rows(outsider.player).isEmpty()
                    && !DisplacedPlayers.canRestore(outsider.player, row.id())
                    && !DisplacedPlayers.restore(outsider.player, row.id()), "An outsider could restore an erased player");

            ServerLevel nether = player.server.getLevel(Level.NETHER);
            helper.assertTrue(nether != null, "This test needs a second dimension");
            player.teleportTo(nether, 0.5, 100, 0.5, -45, 18);
            helper.assertTrue(player.serverLevel() == nether, "The spectator could not leave the original dimension");
            helper.assertTrue(DisplacedPlayers.restore(holder.player, row.id()), "The online restore failed");
            helper.assertTrue(player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                    && ItemStack.matches(possessions, player.getInventory().getItem(0))
                    && player.totalExperience == experience, "Restore lost the saved mode or possessions");
            assertReturnPoint(helper, player, originalLevel, originalPosition);
            helper.assertTrue(DisplacedPlayers.rows(holder.player).isEmpty()
                    && !DisplacedPlayers.restore(holder.player, row.id()), "A consumed restore remained usable");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohDisplacedPlayers")
    public static void o61ActiveAndQueuedRestoreSurviveSaveAndLogin(GameTestHelper helper) {
        try (var settings = new Settings(); var holder = new Client(helper); var victim = new Client(helper)) {
            MinecraftServer server = helper.getLevel().getServer();
            Vec3 originalPosition = helper.absoluteVec(new Vec3(1.5, 2.125, 1.75));
            victim.player.setGameMode(GameType.ADVENTURE);
            victim.player.moveTo(originalPosition, 73, -12);
            victim.player.getInventory().setItem(0, new ItemStack(Items.TOTEM_OF_UNDYING));
            helper.assertTrue(DisplacedPlayers.erase(holder.player, victim.player, 1600), "The player was not erased");
            var row = DisplacedPlayers.rows(holder.player).getFirst();
            victim.player.moveTo(originalPosition.add(2, 0, 0), -45, 15);
            victim.logout();

            reload(server, saved(server));
            helper.assertValueEqual(DisplacedPlayers.rows(holder.player), List.of(row), "The active record survived storage");
            victim.login();
            helper.assertTrue(victim.player.isSpectator(), "An active record was lost on login");
            var suppliedMode = new CompoundTag();
            suppliedMode.putInt("playerGameType", GameType.SURVIVAL.getId());
            victim.player.loadGameTypes(suppliedMode);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(victim.player));
            helper.assertTrue(victim.player.isSpectator(), "Login did not enforce an active erasure over the loaded mode");
            victim.logout();
            helper.assertTrue(DisplacedPlayers.canRestore(holder.player, row.id())
                    && DisplacedPlayers.restore(holder.player, row.id()), "The offline restore was not queued");
            helper.assertTrue(DisplacedPlayers.rows(holder.player).isEmpty()
                    && !DisplacedPlayers.restore(holder.player, row.id()), "The queued restore was offered twice");

            reload(server, saved(server));
            victim.login();
            helper.assertTrue(victim.player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                    && victim.player.getInventory().getItem(0).is(Items.TOTEM_OF_UNDYING),
                    "The queued login restore lost the mode or consumed the player's totem");
            assertReturnPoint(helper, victim.player, helper.getLevel(), originalPosition);
            helper.assertTrue(saved(server).getList("records", CompoundTag.TAG_COMPOUND).stream().noneMatch(tag ->
                    tag instanceof CompoundTag entry && entry.getUUID("target").equals(victim.player.getUUID())),
                    "Pending restoration was not removed after successful login");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohDisplacedPlayers")
    public static void o61OperatorChangeAndAutoEnd(GameTestHelper helper) {
        try (var settings = new Settings(); var holder = new Client(helper); var victim = new Client(helper)) {
            var player = victim.player;
            var server = player.server;
            player.setGameMode(GameType.ADVENTURE);
            Vec3 originalPosition = helper.absoluteVec(new Vec3(1.5, 2.125, 1.75));
            player.moveTo(originalPosition, 73, -12);
            helper.assertTrue(DisplacedPlayers.erase(holder.player, player, 1600), "The player was not erased");
            var previousId = DisplacedPlayers.rows(holder.player).getFirst().id();
            Consumer<PlayerEvent.PlayerChangeGameModeEvent> veto = event -> {
                if (event.getEntity() == player && event.getNewGameMode() == GameType.CREATIVE) {
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, veto);
            try {
                setModeByCommand(server, player, GameType.CREATIVE);
                helper.assertTrue(player.isSpectator() && DisplacedPlayers.canRestore(holder.player, previousId),
                        "A vetoed operator command removed the erasure");
            } finally {
                NeoForge.EVENT_BUS.unregister(veto);
            }
            setModeByCommand(server, player, GameType.CREATIVE);
            helper.assertTrue(player.isCreative(), "The actual gamemode command did not run");
            setModeByCommand(server, player, GameType.SPECTATOR);
            helper.assertTrue(player.isSpectator() && DisplacedPlayers.rows(holder.player).isEmpty(),
                    "An operator departure and return in one tick kept the erasure");

            player.setGameMode(GameType.ADVENTURE);
            helper.assertTrue(DisplacedPlayers.erase(holder.player, player, 1600), "The first erasure left a stale record");
            var nextId = DisplacedPlayers.rows(holder.player).getFirst().id();
            helper.assertFalse(nextId.equals(previousId) || DisplacedPlayers.restore(holder.player, previousId),
                    "An old row could restore a new erasure");
            TwohConfig.PLAYER_STATE_AUTO_END_SECONDS.set(30);
            age(server, player, 599);
            NeoForge.EVENT_BUS.post(new ServerTickEvent.Post(() -> true, server));
            helper.assertTrue(player.isSpectator() && DisplacedPlayers.canRestore(holder.player, nextId),
                    "The 30-second auto-end expired early");
            age(server, player, 600);
            player.moveTo(originalPosition.add(2, 1, 2), 0, 0);
            NeoForge.EVENT_BUS.post(new ServerTickEvent.Post(() -> true, server));
            helper.assertTrue(player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                    && DisplacedPlayers.rows(holder.player).isEmpty(), "The 30-second auto-end did not restore the player");
            assertReturnPoint(helper, player, helper.getLevel(), originalPosition);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohDisplacedPlayers")
    public static void o15LivingDiscardDismountsAndSkipsDeath(GameTestHelper helper) {
        var erased = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 1, 1));
        var passenger = helper.spawn(EntityType.CHICKEN, new BlockPos(1, 1, 2));
        try (var settings = new Settings(); var holder = new Client(helper); var observed = new DeathObservation(erased)) {
            helper.assertTrue(holder.player.startRiding(erased, true), "The player passenger fixture could not mount");
            helper.assertFalse(DisplacedPlayers.canErase(holder.player, erased)
                    || DisplacedPlayers.erase(holder.player, erased, 600), "Erase removed a vehicle carrying a player");
            holder.player.stopRiding();
            helper.assertTrue(passenger.startRiding(erased, true), "The non-player passenger fixture could not mount");
            erased.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            giveTwoh(holder.player);
            helper.assertTrue(OverwriteMarks.contact(holder.player, erased), "The holder could not mark the mob");
            var stat = Stats.ENTITY_KILLED.get(EntityType.ZOMBIE);
            int kills = holder.player.getStats().getValue(stat);
            int items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, erased.getBoundingBox().inflate(4)).size();

            helper.assertTrue(DisplacedPlayers.erase(holder.player, erased, 600), "The mob was not erased");
            helper.assertTrue(erased.getRemovalReason() == Entity.RemovalReason.DISCARDED
                    && passenger.isAlive() && !passenger.isPassenger(), "Erase killed the mob or removed its passenger");
            observed.assertNone(helper);
            helper.assertValueEqual(helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                    erased.getBoundingBox().inflate(4)).size(), items, "Erase created items");
            helper.assertValueEqual(holder.player.getStats().getValue(stat), kills, "Erase credited a kill statistic");
            helper.assertValueEqual(TwohSoulEnergy.get(holder.player), 0L, "Erase credited souls");
            helper.assertTrue(ReviveRecords.get(holder.player.server).deadFor(holder.player.getUUID()).isEmpty()
                    && !OverwriteMarks.hasMark(holder.player, erased), "Erase produced a revive record or left a live mark");
        } finally {
            erased.discard();
            passenger.discard();
        }
        helper.succeed();
    }

    private static void setModeByCommand(MinecraftServer server, ServerPlayer player, GameType mode) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPermission(4),
                "gamemode " + mode.getName() + " " + player.getScoreboardName());
    }

    @GameTest(template = "empty", batch = "twohDisplacedPlayers")
    public static void o78ErasedUserAloneCanRestoreTheirDisplacement(GameTestHelper helper) {
        try (var settings = new Settings(); var holder = new Client(helper); var victim = new Client(helper);
                var outsider = new Client(helper)) {
            TwohConfig.ALLOW_PLAYER_ERASE.set(true);
            giveTwoh(holder.player);
            victim.player.setGameMode(GameType.ADVENTURE);
            outsider.player.setGameMode(GameType.SPECTATOR);
            var origin = victim.player.position();
            helper.assertTrue(OverwriteMarks.contact(holder.player, victim.player)
                    && DisplacedPlayers.erase(holder.player, victim.player, 1600), "Fixture erasure did not land");
            helper.assertTrue(DisplacedPlayers.hasActiveErasure(victim.player)
                    && !DisplacedPlayers.hasActiveErasure(outsider.player)
                    && DisplacedPlayers.restoreAfterZeroing(outsider.player).isEmpty(),
                    "Erasure admission accepted an ordinary spectator");
            var souls = TwohSoulEnergy.get(holder.player);
            helper.assertTrue(DisplacedPlayers.restoreAfterZeroing(victim.player).orElseThrow().equals(holder.player.getUUID())
                    && victim.player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                    && victim.player.position().distanceToSqr(origin) < 0.001
                    && !DisplacedPlayers.hasActiveErasure(victim.player) && DisplacedPlayers.rows(holder.player).isEmpty()
                    && TwohSoulEnergy.get(holder.player) == souls, "Own erasure did not restore the exact prior state without a refund");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohDisplacedPlayers")
    public static void o78LivingSealsMatchTheActualZeroingAbility(GameTestHelper helper) {
        try (var writer = new Client(helper); var user = new Client(helper)) {
            var target = user.player;
            var single = OverwriteOperationDefinition.Handler.SEAL_ABILITY;
            String zeroing = "ger_return_to_zero";
            helper.assertFalse(LivingOverwriteHandlers.blocksZeroing(target, zeroing), "Unsealed zeroing fixture was blocked");
            try {
                helper.assertTrue(OverwriteStates.write(writer.player, target, TheWorldOverHeavenAddon.id("seal_ability"),
                        single, "ger_life_shot", 0, 0, true, List.of()), "Unrelated seal fixture did not land");
                helper.assertFalse(LivingOverwriteHandlers.blocksZeroing(target, zeroing), "An unrelated single seal refused zeroing");
                helper.assertTrue(OverwriteStates.write(writer.player, target, TheWorldOverHeavenAddon.id("seal_ability"),
                        single, zeroing, 0, 0, true, List.of()), "Exact seal fixture did not land");
                helper.assertTrue(LivingOverwriteHandlers.blocksZeroing(target, zeroing), "An exact seal allowed zeroing");
                for (var record : OverwriteStates.records(target)) {
                    OverwriteStates.restore(target, record.id());
                }
                helper.assertTrue(OverwriteStates.write(writer.player, target, TheWorldOverHeavenAddon.id("will_forbid"),
                        OverwriteOperationDefinition.Handler.WILL_FORBID, "stand", 0, 0, true, List.of()),
                        "Stand prohibition fixture did not land");
                helper.assertTrue(LivingOverwriteHandlers.blocksZeroing(target, zeroing), "The Stand prohibition allowed zeroing");
            } finally {
                for (var record : OverwriteStates.records(target)) {
                    OverwriteStates.restore(target, record.id());
                }
            }
        }
        helper.succeed();
    }

    private static void giveTwoh(ServerPlayer player) {
        PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
    }

    private static void assertReturnPoint(GameTestHelper helper, ServerPlayer player, ServerLevel level, Vec3 position) {
        helper.assertTrue(player.serverLevel() == level && player.position().equals(position)
                && player.getYRot() == 73 && player.getXRot() == -12, "The recorded dimension, position or rotation changed");
    }

    private static boolean deathPacket(Packet<?> packet) {
        return packet instanceof ClientboundPlayerCombatKillPacket || packet instanceof ClientboundSystemChatPacket;
    }

    private static CompoundTag saved(MinecraftServer server) {
        return DisplacedPlayers.Ledger.get(server).save(new CompoundTag(), server.registryAccess());
    }

    private static void reload(MinecraftServer server, CompoundTag tag) {
        var ledger = DisplacedPlayers.Ledger.load(tag, server.registryAccess());
        ledger.setDirty();
        server.overworld().getDataStorage().set(DisplacedPlayers.Ledger.FILE, ledger);
    }

    private static void age(MinecraftServer server, ServerPlayer player, long ticks) {
        CompoundTag tag = saved(server);
        for (var child : tag.getList("records", CompoundTag.TAG_COMPOUND)) {
            if (child instanceof CompoundTag row && row.getUUID("target").equals(player.getUUID())) {
                row.putLong("created_at", server.overworld().getGameTime() - ticks);
            }
        }
        reload(server, tag);
    }

    private static final class DeathObservation implements AutoCloseable {
        private final AtomicInteger events = new AtomicInteger();
        private final Consumer<LivingDeathEvent> death;
        private final Consumer<LivingDropsEvent> drops;
        private final Consumer<LivingExperienceDropEvent> experience;

        DeathObservation(LivingEntity target) {
            death = event -> observe(target, event.getEntity());
            drops = event -> observe(target, event.getEntity());
            experience = event -> observe(target, event.getEntity());
            var bus = NeoForge.EVENT_BUS;
            bus.addListener(EventPriority.HIGHEST, true, LivingDeathEvent.class, death);
            bus.addListener(EventPriority.HIGHEST, true, LivingDropsEvent.class, drops);
            bus.addListener(EventPriority.HIGHEST, true, LivingExperienceDropEvent.class, experience);
        }

        private void observe(LivingEntity target, LivingEntity entity) {
            if (target == entity) {
                events.incrementAndGet();
            }
        }

        void assertNone(GameTestHelper helper) {
            helper.assertValueEqual(events.get(), 0, "Erasure fired a death, loot or experience event");
        }

        @Override
        public void close() {
            var bus = NeoForge.EVENT_BUS;
            bus.unregister(death);
            bus.unregister(drops);
            bus.unregister(experience);
        }
    }

    private static final class Settings implements AutoCloseable {
        private final boolean enabled = TwohConfig.enabled();
        private final boolean playerErase = TwohConfig.allowPlayerErase();
        private final int autoEnd = TwohConfig.playerStateAutoEndSeconds();

        Settings() {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(true);
            TwohConfig.ALLOW_PLAYER_ERASE.set(true);
            TwohConfig.PLAYER_STATE_AUTO_END_SECONDS.set(0);
        }

        @Override
        public void close() {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(enabled);
            TwohConfig.ALLOW_PLAYER_ERASE.set(playerErase);
            TwohConfig.PLAYER_STATE_AUTO_END_SECONDS.set(autoEnd);
        }
    }

    private static final class Client implements AutoCloseable {
        private final ServerLevel level;
        private final GameProfile profile;
        private final List<Packet<?>> packets = new ArrayList<>();
        private ServerPlayer player;
        private EmbeddedChannel channel;

        Client(GameTestHelper helper) {
            level = helper.getLevel();
            UUID uuid = UUID.randomUUID();
            profile = new GameProfile(uuid, "erase" + uuid.toString().substring(0, 8));
            login();
            player.moveTo(helper.absoluteVec(new Vec3(0.5, 2, 0.5)), 0, 0);
        }

        void login() {
            var clientInfo = ClientInformation.createDefault();
            var server = level.getServer();
            player = new ServerPlayer(server, level, profile, clientInfo);
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
                @Override
                public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                    if (message instanceof Packet<?> packet) {
                        packets.add(packet);
                    }
                    super.write(context, message, promise);
                }
            }, transport);
            var cookie = new CommonListenerCookie(profile, 0, clientInfo, false, ConnectionType.NEOFORGE);
            NetworkRegistry.configureMockConnection(transport);
            server.getPlayerList().placeNewPlayer(transport, player, cookie);
        }

        void logout() {
            level.getServer().getPlayerList().remove(player);
            channel.finishAndReleaseAll();
            player = null;
        }

        @Override
        public void close() {
            if (player != null) {
                PowerClass.STAND.attachGet(player).setStand(null);
                logout();
            }
        }
    }
}
