package rotp.addons.anubis.client;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.client.fx.EffectSetup;
import rotp.addons.anubis.grip.SwordFacts;
import rotp.addons.anubis.net.AnubisPackets;

/** What this client has been told of the spirit, if its own player has ever drawn it. Forgotten when they leave the world. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
public final class ClientSword implements AnubisPackets.Receiver {
    private static final Map<UUID, SwordFacts> FACTS = new HashMap<>();

    ClientSword() {}

    /** What the player knows of the spirit with this token; null as long as they have never drawn it. */
    @Nullable
    public static SwordFacts facts(UUID token) {
        return FACTS.get(token);
    }

    @Override
    public void facts(SwordFacts facts) {
        FACTS.put(facts.token(), facts);
    }

    @Override
    public void cue(int bodyId, Cue cue, Optional<Vec3> at) {
        LivingEntity body = body(bodyId);
        if (body != null) {
            EffectSetup.play(body, cue, at);
        }
    }

    /** Null for one that this client no longer sees. */
    @Nullable
    private static LivingEntity body(int id) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level.getEntity(id) instanceof LivingEntity body ? body : null;
    }

    @SubscribeEvent
    static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        FACTS.clear();
    }
}
