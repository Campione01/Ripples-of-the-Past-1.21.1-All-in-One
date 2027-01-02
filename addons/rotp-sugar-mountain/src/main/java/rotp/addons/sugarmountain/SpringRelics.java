package rotp.addons.sugarmountain;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CCorpseEvents;
import rotp.addons.d4c.D4CCorpseRegistry;
import rotp.addons.d4c.D4CSaintCorpse;

/** D4C owns delivery, including delayed delivery when a visitor has no free slots. */
final class SpringRelics {
    private SpringRelics() {}

    static boolean loaded() {
        return ModList.get().isLoaded("rotp_d4c");
    }

    static void award(ServerPlayer visitor, GlobalPos source, UUID trial) {
        if (!loaded()) return;
        if (!D4CCorpseRegistry.enforced(visitor.server)) {
            for (Item part : parts()) SunsetLedger.award(visitor, trial, new ItemStack(part));
            return;
        }
        var registry = D4CCorpseRegistry.get(visitor.server);
        boolean unavailable = false;
        for (Item part : parts()) {
            UUID token = registry.claimReturned(source, part, visitor, trial);
            if (token == null) token = registry.issueAtSpring(source, part, visitor, trial);
            if (token != null) SunsetLedger.bind(visitor, trial, token);
            else unavailable = true;
        }
        if (unavailable) visitor.sendSystemMessage(Component.translatable("message.rotp_sugarmountain.relic_elsewhere"));
        refresh(visitor);
    }

    static boolean settleTrade(MinecraftServer server, UUID token, UUID trial) {
        return loaded() && D4CCorpseRegistry.get(server).settleTrade(token, trial);
    }

    static boolean returnToSource(MinecraftServer server, UUID token, UUID trial) {
        return loaded() && D4CCorpseRegistry.get(server).returnToSource(server, token, trial);
    }

    /** Whether D4C has the relic with this player, in the inventory or taken into the body. */
    static boolean heldBy(ServerPlayer player, UUID token) {
        if (!loaded()) return false;
        var registry = D4CCorpseRegistry.get(player.server);
        return parts().stream().flatMap(part -> registry.instances(part).stream())
                .anyMatch(entry -> token.equals(entry.token()) && player.getUUID().equals(entry.holder())
                        && entry.holderKind() == D4CCorpseRegistry.HolderKind.PLAYER);
    }

    static void transferred(ServerPlayer seller, ServerPlayer buyer) {
        D4CCorpseEvents.reconcileGivenCorpse(seller);
        D4CCorpseEvents.reconcileGivenCorpse(buyer);
    }

    private static List<Item> parts() {
        return List.of(D4CAddon.SAINT_CORPSE_EARS.get(), D4CAddon.SAINT_CORPSE_RIGHT_ARM.get());
    }

    /** Recover an already delivered token from D4C after a partial save. Never issue on login. */
    static void reconcile(ServerPlayer player) {
        if (!loaded() || !D4CCorpseRegistry.enforced(player.server)) return;
        var ledger = SunsetLedger.get(player.server);
        var registry = D4CCorpseRegistry.get(player.server);
        ledger.eachTrial(player, (trial, source) -> {
            for (Item part : parts()) {
                for (var entry : registry.instances(part)) {
                    if (trial.equals(entry.trial()) && source.equals(entry.spring())) {
                        SunsetLedger.bind(player, trial, entry.token());
                    }
                }
            }
        });
        refresh(player);
    }

    static void refresh(ServerPlayer player) {
        if (!loaded() || !SunsetLedger.get(player.server).nextRelic(player.getUUID())) return;
        for (var stack : player.getInventory().items) mark(player, stack);
        mark(player, player.getOffhandItem());
    }

    static void mark(ServerPlayer player, ItemStack stack) {
        if (!loaded() || SunsetLedger.stamped(stack)) return;
        UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
        if (token != null) SunsetLedger.get(player.server).markRelic(player, token, stack);
    }
}
