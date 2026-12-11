package rotp.addons.twoh.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.item.PrimedTnt;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.ProjectileStasisPayload;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class ProjectileStasisClient {
    private static final Map<ClientLevel, Map<Integer, UUID>> FROZEN = new WeakHashMap<>();

    private ProjectileStasisClient() {}

    static void accept(ProjectileStasisPayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(payload.dimension())) {
            return;
        }
        if (payload.frozen()) {
            var entity = level.getEntity(payload.entityId());
            if (entity == null || entity instanceof PrimedTnt && entity.getUUID().equals(payload.entityUuid())) {
                FROZEN.computeIfAbsent(level, ignored -> new HashMap<>()).put(payload.entityId(), payload.entityUuid());
            }
        } else {
            var rows = FROZEN.get(level);
            if (rows != null) rows.remove(payload.entityId(), payload.entityUuid());
        }
    }

    @SubscribeEvent
    public static void pauseTnt(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof PrimedTnt tnt && tnt.level() instanceof ClientLevel level) {
            var rows = FROZEN.get(level);
            if (rows != null && tnt.getUUID().equals(rows.get(tnt.getId()))) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void forgetTnt(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ClientLevel level && event.getEntity() instanceof PrimedTnt tnt) {
            var rows = FROZEN.get(level);
            if (rows != null) rows.remove(tnt.getId(), tnt.getUUID());
        }
    }

    @SubscribeEvent
    public static void clear(ClientPlayerNetworkEvent.LoggingOut event) {
        FROZEN.clear();
    }
}
