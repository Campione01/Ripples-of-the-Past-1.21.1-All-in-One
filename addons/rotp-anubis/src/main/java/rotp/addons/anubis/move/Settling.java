package rotp.addons.anubis.move;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.ground.GroundKeeper;
import rotp.addons.anubis.ground.LooseBlade;
import rotp.addons.anubis.host.Hosts;
import rotp.core.subsystems.history.image.StandProofHistory;

/**
 * Time has just been turned back to before the spirit went from one sword into another. Whoever turns it back leaves a stand-proof
 * stack with whoever has it now and takes everything else from the mark. Across a move that loses one sword and doubles another: the
 * one it lived in then is ordinary now, and the one it lives in now was ordinary then. So whoever has the spirit keeps it, but in
 * the sword it lived in at the mark, and the later one is what the mark has brought back. The hold on its holder goes on. Whether
 * that sword was whole then or broken, it is as it was when the spirit left it. Made for one rewind.
 */
final class Settling {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final MinecraftServer server;
    private final HostTrail trail;
    private final Map<UUID, Carried> back;
    private final Map<UUID, Carried> absent;

    /**
     * @param back whoever is back at the mark, with what they carried then
     * @param absent whoever is not here and will be back at it when they return, likewise
     */
    Settling(MinecraftServer server, HostTrail trail, Map<UUID, Carried> back, Map<UUID, Carried> absent) {
        this.server = server;
        this.trail = trail;
        this.back = back;
        this.absent = absent;
    }

    void run() {
        OptionalInt mark = Stream.of(back, absent).map(Map::values).flatMap(Collection::stream).mapToInt(Carried::mark).min();
        List<HostTrail.Move> since = mark.isEmpty() ? List.of() : trail.since(mark.getAsInt());
        HostTrail.Move first = since.stream().filter(this::isUndone).findFirst().orElse(null);
        if (first == null || StandProofHistory.keepsStack(first.from())) {
            // It has not moved, or whoever let it go over still has both: they are left as they are, or a pack calls that sword stand-proof.
            return;
        }
        HostTrail.Move last = since.getLast();
        if (isUndone(last) && !StandProofHistory.keepsStack(last.into()) && Dwellings.keepsTheSpirit(first.from())) {
            changeHome(first, last);
        } else {
            // It stays where it is, with somebody who is left as they are for example: only the sword it left first is missing.
            giveBackSteel(first);
        }
    }

    private boolean isUndone(HostTrail.Move move) {
        Carried then = back.getOrDefault(move.by(), absent.get(move.by()));
        return then != null && then.mark() <= move.number();
    }

    // -- The sword it lives in now becomes the one it lived in then -------------------------------------------------------

    private void changeHome(HostTrail.Move first, HostTrail.Move last) {
        OwedHome.forget(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            int slot = Carried.slotOfHome(player);
            if (slot != Carried.NO_SLOT) {
                trail.undone(first, player.getInventory().getItem(slot));
                turnBack(player, slot, first.from(), back.get(player.getUUID()));
                return;
            }
        }
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof LooseBlade lying && Carried.isHome(server, lying.sword())) {
                    trail.undone(first, lying.sword());
                    ItemStack sword = first.from().copy();
                    Hosts.kindOf(sword).setBare(sword, lying.isBare());
                    GroundKeeper.goOverWhereItLies(lying, sword);
                    return;
                }
            }
        }
        trail.undone(first, last.into());
        OwedHome.owe(server, first.from(), absent);
    }

    /**
     * The spirit's sword, which this player has in this slot, turns into another.
     *
     * @param sword plain; a copy of it is used
     * @param then what they carried at the mark, if they have just been put back to it; null for everybody else
     */
    static void turnBack(ServerPlayer player, int slot, ItemStack sword, @Nullable Carried then) {
        Inventory inventory = player.getInventory();
        ItemStack now = inventory.getItem(slot);
        SwordIdentity before = SwordStacks.identity(now);
        boolean lent = SwordStacks.isLent(now);
        boolean bare = Grips.holdsBare(player, now);
        ItemStack home = sword.copy();
        Grips.becomes(player, before, Dwellings.goOver(player.server, now, home));
        SwordStacks.setLent(home, lent);
        Hosts.kindOf(home).setBare(home, bare);
        if (then == null) {
            inventory.setItem(slot, home);
            return;
        }
        // What lay here at the mark had to make room for the sword; it may be the very sword the spirit went into.
        ItemStack underneath = then.in(slot, player);
        if (StandProofHistory.keepsStack(underneath)) {
            underneath = ItemStack.EMPTY;
        } else if (!underneath.isEmpty()) {
            takeFromWhereItWasPut(player, underneath, slot, then);
        }
        inventory.setItem(slot, underneath);
        put(player, home, then.homeSlot(), slot);
    }

    /** Whoever turned time back has laid it into another slot, mostly the one the sword left, or has let it go. */
    private static void takeFromWhereItWasPut(ServerPlayer player, ItemStack displaced, int from, Carried then) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (slot != from && ItemStack.matches(inventory.getItem(slot), displaced) && !ItemStack.matches(then.in(slot, player), displaced)) {
                inventory.setItem(slot, ItemStack.EMPTY);
                return;
            }
        }
    }

    // -- It stays where it is ---------------------------------------------------------------------------------------------

    private void giveBackSteel(HostTrail.Move first) {
        ServerPlayer owner = server.getPlayerList().getPlayer(first.by());
        if (owner == null) {
            LOGGER.warn("{} is not here to get back what the spirit lived in before time was turned back: {}", first.by(), first.from());
            return;
        }
        ItemStack steel = first.from().copy();
        Hosts.kindOf(steel).setBare(steel, false);
        put(owner, steel, back.get(first.by()).homeSlot());
    }

    /** Into the first of these slots that is free, or any other; otherwise on the ground at their feet. */
    private static void put(ServerPlayer player, ItemStack sword, int... wanted) {
        Inventory inventory = player.getInventory();
        for (int slot : wanted) {
            if (slot != Carried.NO_SLOT && inventory.getItem(slot).isEmpty()) {
                inventory.setItem(slot, sword);
                return;
            }
        }
        int free = inventory.getFreeSlot();
        if (free != Inventory.NOT_FOUND_INDEX) {
            inventory.setItem(free, sword);
        } else {
            player.serverLevel().addFreshEntity(new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), sword));
        }
    }
}
