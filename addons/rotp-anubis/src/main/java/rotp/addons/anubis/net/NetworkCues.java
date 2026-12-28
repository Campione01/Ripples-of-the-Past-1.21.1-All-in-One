package rotp.addons.anubis.net;

import java.util.Optional;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.Cues;

/** Cues as packets; the voice in the line above the hotbar. */
public final class NetworkCues implements Cues {
    @Override
    public void send(LivingEntity body, Cue cue) {
        AnubisPackets.send(body, cue, Optional.empty());
    }

    @Override
    public void send(LivingEntity body, Cue cue, Vec3 at) {
        AnubisPackets.send(body, cue, Optional.of(at));
    }

    @Override
    public void speak(LivingEntity holder, Component line) {
        if (holder instanceof ServerPlayer player) {
            player.displayClientMessage(line, true);
        }
    }
}
