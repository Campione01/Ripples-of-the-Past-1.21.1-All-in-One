package rotp.addons.lovers;

import java.util.List;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.lovers.state.LoversLinkService;
import rotp.addons.lovers.state.LoversLinkState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Lovers' row of the Disabler table (R773), on the core's Stand nullification.
 * <ul>
 * <li>LV1: the link of another Lovers user whose target is in range ends by the link's own clear, which empties the
 * owner's link state and the Stand's link data together. The target is the affected thing, so a link whose owner stands
 * in range with the target away stays, and one whose owner is away with the target in range ends. The caster's own link
 * stays.</li>
 * </ul>
 */
@EventBusSubscriber(modid = LoversAddon.MOD_ID)
public final class LoversNullification {
    private LoversNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        // a link holds only inside one level: its owner and its target share it
        for (ServerPlayer owner : List.copyOf(level.players())) {
            if (event.isCastersOwn(owner) || !owner.hasData(LoversAddon.LINK_STATE)) {
                continue;
            }
            LoversLinkState link = LoversAddon.linkState(owner);
            if (!link.isActive()) {
                continue;
            }
            Entity target = level.getEntity(link.targetUuid());
            if (event.isInRange(target)) {
                LoversLinkService.clearOwner(owner);
            }
        }
    }
}
