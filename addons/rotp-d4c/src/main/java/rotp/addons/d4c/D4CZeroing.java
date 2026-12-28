package rotp.addons.d4c;

import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.ZeroingStartEvent;

/** The whole corpse stops the zero before any listener takes back a deed. */
final class D4CZeroing {
    private D4CZeroing() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ZeroingStartEvent.class, D4CZeroing::beforeZero);
    }

    private static void beforeZero(ZeroingStartEvent event) {
        var level = event.getLevel();
        var region = event.getRegion();
        var user = event.getUser();
        if (event.getPlayers().stream().anyMatch(id -> !id.equals(user.getUUID()) && whole(level.getServer(), id))
                || event.getBeingsAway().stream().anyMatch(entity -> goesBackWhole(user, entity))
                || !level.getEntitiesOfClass(Mob.class, region,
                        mob -> region.contains(mob.position()) && goesBackWhole(user, mob)).isEmpty()) {
            event.setCanceled(true);
        }
    }

    private static boolean whole(MinecraftServer server, UUID id) {
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player != null) return SaintCorpseHolders.isStandUserWithAll(player);

        // Offline, only confirmed custody counts. Parts in a wrapper follow the wrapper.
        var registry = D4CCorpseRegistry.existing(server);
        return registry != null && D4CSaintCorpse.parts().stream().allMatch(part -> registry.instances(part).stream()
                .map(registry::custody).anyMatch(place -> place != null && !place.pendingConfirmation()
                        && place.holderKind() == HolderKind.PLAYER && id.equals(place.holder())
                        && (place.state() == State.STACK || place.state() == State.ABSORBED || place.state() == State.LOVE_TRAIN)));
    }

    private static boolean goesBackWhole(LivingEntity user, Entity entity) {
        if (!(entity instanceof Mob mob) || mob == user || !mob.isAlive()
                || !SaintCorpseHolders.isStandUserWithAll(mob)) return false;
        // Requiem is optional. Ask it about this mark, including any change of body since it was made.
        if (!ModList.get().isLoaded("geraddon")) return false;
        try {
            return (boolean) Class.forName("rotp.addons.ger.state.GerRtzRewindService")
                    .getMethod("returnsCreature", LivingEntity.class, LivingEntity.class).invoke(null, user, mob);
        }
        catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not ask Return to Zero which creatures go back", error);
        }
    }
}
