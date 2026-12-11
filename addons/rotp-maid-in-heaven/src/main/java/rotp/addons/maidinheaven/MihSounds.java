package rotp.addons.maidinheaven;

import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class MihSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, MaidInHeavenAddon.MOD_ID);

    /** The maid's monologue voice: mono, streamed, played at her only when a client turns the voice on. */
    public static final DeferredHolder<SoundEvent, SoundEvent> MONOLOGUE = SOUNDS.register("monologue",
            () -> SoundEvent.createVariableRangeEvent(MaidInHeavenAddon.id("monologue")));

    private MihSounds() {}
}
