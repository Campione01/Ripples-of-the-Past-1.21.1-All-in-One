package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Mock players for the Saint Corpse game tests: in the level, out of the player list, ticked only by doTick. */
final class D4CCorpseTestPlayers {
    private static final java.util.List<ServerPlayer> CREATED = new java.util.ArrayList<>();

    private D4CCorpseTestPlayers() {}

    /** Discards every mock player made since the last call, those a failed assertion skipped too. */
    static void discardCreated() {
        CREATED.forEach(player -> {
            if (!player.isRemoved()) {
                player.discard();
            }
        });
        CREATED.clear();
    }

    static ServerPlayer silent(GameTestHelper helper, String name, Vec3 relative) {
        return silent(helper, new GameProfile(UUID.randomUUID(), name), relative);
    }

    /** The same person once more, as after a login or a respawn; whoever they were before has to be out of the level. */
    static ServerPlayer silent(GameTestHelper helper, GameProfile profile, Vec3 relative) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        new SilentListener(server, connection, player, CommonListenerCookie.createInitial(profile, false));
        Vec3 at = helper.absoluteVec(relative);
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        level.addNewPlayer(player);
        CREATED.add(player);
        player.setGameMode(GameType.SURVIVAL);
        unprotect(player);
        return player;
    }

    /** The whole Corpse in the bag: every part, one a slot from this slot on. */
    static void giveWhole(ServerPlayer player, int firstSlot) {
        var parts = D4CSaintCorpse.parts();
        for (int i = 0; i < parts.size(); i++) {
            player.getInventory().setItem(firstSlot + i, new ItemStack(parts.get(i)));
        }
    }

    /** The same with the original of every part, by the registry; gives the token of each. */
    static Map<Item, UUID> issueWhole(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player, int firstSlot) {
        Map<Item, UUID> tokens = new LinkedHashMap<>();
        for (Item part : D4CSaintCorpse.parts()) {
            ItemStack stack = new ItemStack(part);
            helper.assertTrue(registry.allocateForIssue(stack, false, player), "Fixture: no original of " + part);
            player.getInventory().setItem(firstSlot + tokens.size(), stack);
            tokens.put(part, stack.get(D4CSaintCorpse.TOKEN.get()));
        }
        // Books them to the player. A scan would also awaken a Stand.
        D4CCorpseEvents.reconcileGivenCorpse(player);
        return tokens;
    }

    /** Every part in this creature's body, but this one in its hand (none for null); originals while the registry is in force. */
    static void giveWhole(GameTestHelper helper, Mob creature, @Nullable Item inHand) {
        boolean enforced = D4CCorpseRegistry.enforced(helper.getLevel().getServer());
        var registry = D4CCorpseRegistry.get(helper.getLevel().getServer());
        var parts = new ArrayList<>(D4CSaintCorpse.parts());
        if (inHand != null) {
            parts.remove(inHand);
            parts.add(inHand);
        }
        for (Item part : parts) {
            ItemStack stack = enforced ? registry.issueArchaeology(part, helper.getLevel(), creature.blockPosition())
                    : new ItemStack(part);
            creature.setItemInHand(InteractionHand.MAIN_HAND, stack);
            if (part != inHand) {
                helper.assertTrue(D4CNpcCustody.absorb(creature, stack), "Fixture: the creature did not take in " + part);
            }
            else if (enforced) registry.moveOriginal(registry.entry(part), creature, stack);
        }
    }

    /** How many parts lie in the bag, spare ones too. */
    static int carriedParts(ServerPlayer player) {
        int parts = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (D4CSaintCorpse.isCorpse(player.getInventory().getItem(slot))) parts++;
        }
        return parts;
    }

    // natural regeneration needs 18 food; these tests measure only what effects heal
    static void hungry(ServerPlayer player) {
        player.getFoodData().setFoodLevel(10);
        player.getFoodData().setSaturation(0.0F);
    }

    static void ticks(ServerPlayer player, int count) {
        for (int i = 0; i < count; i++) {
            player.doTick();
        }
    }

    static void unprotect(ServerPlayer player) {
        try {
            // a real player loses this join protection in his connection's tick, which this player does not run
            java.lang.reflect.Field protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            protection.setAccessible(true);
            protection.setInt(player, 0);
        }
        catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not reach ServerPlayer.spawnInvulnerableTime", error);
        }
    }

    private static final class SilentListener extends ServerGamePacketListenerImpl {
        private final java.util.List<String> told = new java.util.ArrayList<>();

        private SilentListener(MinecraftServer server, Connection connection, ServerPlayer player, CommonListenerCookie cookie) {
            super(server, connection, player, cookie);
        }

        @Override
        public void send(Packet<?> packet) {
            if (packet instanceof ClientboundSystemChatPacket line && line.overlay()
                    && line.content().getContents() instanceof TranslatableContents words) told.add(words.getKey());
        }

        @Override
        public void send(Packet<?> packet, PacketSendListener sendListener) {
            send(packet);
        }
    }

    /** The keys of all that stood on this mock player's action bar, the oldest first. */
    static java.util.List<String> told(ServerPlayer player) {
        return ((SilentListener) player.connection).told;
    }
}
