package rotp.addons.justice;

import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * Justice's rows of the Disabler table (R773), on the core's Stand nullification.
 * <ul>
 * <li>JU1: the fog of every other caster with a puppet in range ends and the puppets are let go alive, not killed as
 * Fog off kills them.</li>
 * <li>JU2: the Illusion house of another owner with a block in range is taken down, restoring the blocks; the discount
 * of a villager in range that another caster is trading with ends.</li>
 * <li>JU3: the disguise of another caster standing in range ends.</li>
 * </ul>
 */
@EventBusSubscriber(modid = JusticeAddon.MOD_ID)
public final class JusticeNullification {
    private JusticeNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        MinecraftServer server = level.getServer();
        JusticeFogPuppet fog = JusticeGameEvents.fogOf(server);
        if (event.isTargetMode()) {
            LivingEntity target = event.getTarget();
            if (fog != null) fog.releaseTarget(target, event::isProtectedOwner);
            JusticeDisguise.releaseTarget(target, event::isProtectedOwner);
            return;
        }
        if (fog != null) {
            for (UUID casterId : fog.castersWithPuppetsIn(event::isInRange)) {
                if (!event.isCaster(casterId)) {
                    JusticeGameEvents.releaseFog(server, casterId);
                }
            }
        }
        for (UUID owner : JusticeIllusion.ownersWithBlocksIn(level, event::isInRange)) {
            if (!event.isCaster(owner)) {
                JusticeIllusion.dismiss(server, owner);
            }
        }
        for (Villager villager : level.getEntitiesOfClass(Villager.class, event.getRegion())) {
            UUID customer = JusticeDisguise.tradeCasterOf(villager);
            if (customer != null && !event.isCaster(customer)) {
                JusticeDisguise.endTrade(villager);
            }
        }
        for (ServerPlayer disguised : level.getEntitiesOfClass(ServerPlayer.class, event.getRegion(),
                player -> !event.isCaster(player) && JusticeDisguise.getMode(player) != JusticeDisguise.Mode.NONE)) {
            JusticeGameEvents.endDisguise(disguised);
        }
    }
}
