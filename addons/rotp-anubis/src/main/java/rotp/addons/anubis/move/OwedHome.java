package rotp.addons.anubis.move;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.core.api.history.HistoryPreservation;

/**
 * Time was turned back to before the spirit went over, and its sword was nowhere to be seen: in a chest, far away, or with somebody
 * who is not here. As soon as a player has it, it turns into the sword it was then. Lies on the overworld, is saved with it, and no
 * rewind takes it back. Server thread only.
 *
 * @param sword the one the spirit lived in then, plain
 * @param carriedThen what those carried then who are not here: they are back at that moment when they return
 */
record OwedHome(ItemStack sword, Map<UUID, Carried> carriedThen) {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, AnubisAddon.MOD_ID);
    private static final Codec<OwedHome> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ItemStack.CODEC.fieldOf("sword").forGetter(OwedHome::sword),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Carried.CODEC).fieldOf("carried_then").forGetter(OwedHome::carriedThen)
    ).apply(instance, OwedHome::new));
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<OwedHome>> TYPE = TYPES.register("owed_home",
            () -> AttachmentType.<OwedHome>builder(OwedHome::noDefault).serialize(CODEC).build());

    private static OwedHome noDefault() {
        throw new IllegalStateException("There is one only while the spirit's sword is missing");
    }

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
        HistoryPreservation.keepWorldData(TYPE.getId().toString());
    }

    static void owe(MinecraftServer server, ItemStack sword, Map<UUID, Carried> carriedThen) {
        server.overworld().setData(TYPE.get(), new OwedHome(sword.copy(), Map.copyOf(carriedThen)));
    }

    static void forget(MinecraftServer server) {
        server.overworld().removeData(TYPE.get());
    }

    /** At the start of a server tick: whoever came in the tick before has been put back to that moment at the end of it. */
    static void look(MinecraftServer server) {
        ServerLevel level = server.overworld();
        OwedHome owed = level.getExistingDataOrNull(TYPE.get());
        if (owed == null) {
            return;
        }
        if (SpiritLedger.get(server).mayAppear()) {
            // It has left every sword, and the next one it comes with is another.
            forget(server);
            return;
        }
        Map<UUID, Carried> stillAway = new HashMap<>(owed.carriedThen());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Carried then = stillAway.remove(player.getUUID());
            int slot = Carried.slotOfHome(player);
            if (slot != Carried.NO_SLOT) {
                forget(server);
                Settling.turnBack(player, slot, owed.sword(), then);
                return;
            }
        }
        if (stillAway.size() < owed.carriedThen().size()) {
            owe(server, owed.sword(), stillAway);
        }
    }
}
