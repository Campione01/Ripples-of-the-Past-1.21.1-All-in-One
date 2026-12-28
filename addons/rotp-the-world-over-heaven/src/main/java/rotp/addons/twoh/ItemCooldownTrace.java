package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundCooldownPacket;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameType;

/** Records every cooldown start and end in order, including duplicate and zero-duration packets. */
final class ItemCooldownTrace {
    final TwohMockPlayer player;
    private final GameTestHelper helper;
    private final List<ClientboundCooldownPacket> packets = new ArrayList<>();

    ItemCooldownTrace(GameTestHelper helper) {
        this.helper = helper;
        player = player(helper, packets);
    }

    static TwohMockPlayer player(GameTestHelper helper, List<ClientboundCooldownPacket> packets) {
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCooldownPacket cooldown) {
                packets.add(cooldown);
            }
        });
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    void assertNone(Item item) {
        helper.assertTrue(!player.getCooldowns().isOnCooldown(item), "Unexpected server cooldown for " + item);
        assertPackets();
    }

    void assertPackets(ClientboundCooldownPacket... expected) {
        helper.assertValueEqual(packets, List.of(expected), "Cooldown packet sequence");
    }

    void assertMatches(ItemCooldownTrace ordinary, Item item) {
        helper.assertValueEqual(player.getCooldowns().getCooldownPercent(item, 0),
                ordinary.player.getCooldowns().getCooldownPercent(item, 0), "Server cooldown for " + item);
        helper.assertValueEqual(packets, ordinary.packets, "Cooldown packet sequence for " + item);
    }
}
