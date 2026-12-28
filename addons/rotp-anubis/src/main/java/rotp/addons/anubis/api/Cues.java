package rotp.addons.anubis.api;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Tells the clients near a wielder what has just happened and what they could not see for themselves. Server only. */
public interface Cues {
    /** At the wielder's body, to everybody who sees it and to the holder. */
    void send(LivingEntity body, Cue cue);

    /** At a place, for a blow that met something there. */
    void send(LivingEntity body, Cue cue, Vec3 at);

    /** One short line in the sword's own voice, for the holder alone; nothing for a mob. */
    void speak(LivingEntity holder, Component line);
}
