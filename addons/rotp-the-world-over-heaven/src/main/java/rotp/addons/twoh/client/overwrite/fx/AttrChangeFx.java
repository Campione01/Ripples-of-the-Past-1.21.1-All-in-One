package rotp.addons.twoh.client.overwrite.fx;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.AttributeEditorPayloads.Change;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The growth stage's and the Curios slots' change (overwrite_attribute_change v1): the flare of every write
 * ({@link OwFx#flare}) on the body it names. A frog and a tadpole become a new body: the flare waits a moment for it to
 * arrive.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class AttrChangeFx {
    /** Ticks a change waits for its body (a new entity after a frog or tadpole change). */
    static final int WAIT = 20;

    /** The bodies' ids, and how many ticks each may still take to arrive. */
    private static final Map<Integer, Integer> WAITING = new HashMap<>();

    private AttrChangeFx() {}

    public static void play(Change change) {
        if (change.before() != change.after()) {
            WAITING.put(change.targetEntityId(), WAIT);
            tick();
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!WAITING.isEmpty()) {
            tick();
        }
    }

    private static void tick() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            WAITING.clear();
            return;
        }
        for (Iterator<Map.Entry<Integer, Integer>> it = WAITING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Integer> waiting = it.next();
            Entity body = level.getEntity(waiting.getKey());
            if (body != null) {
                OwFx.flare(body);
                it.remove();
            }
            else if (waiting.setValue(waiting.getValue() - 1) <= 1) {
                it.remove();
            }
        }
    }
}
