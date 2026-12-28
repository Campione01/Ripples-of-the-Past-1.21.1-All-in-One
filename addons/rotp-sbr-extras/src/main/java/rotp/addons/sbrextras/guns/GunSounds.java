package rotp.addons.sbrextras.guns;

import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.sbrextras.ExtrasAddon;

final class GunSounds {
    private static final DeferredRegister<SoundEvent> EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, ExtrasAddon.MOD_ID);

    static final Set REVOLVER = new Set(sound("revolver_shot"), sound("revolver_no_ammo"),
            sound("revolver_reload"), sound("revolver_round_load"), sound("revolver_reload_close"));
    static final Set SHOTGUN = new Set(sound("shotgun_shot"), sound("shotgun_no_ammo"),
            null, sound("shotgun_reload"), null);
    static final Set WINCHESTER = new Set(sound("winchester_shot"), sound("winchester_no_ammo"),
            null, sound("winchester_round_load"), sound("winchester_reload"));

    record Set(Supplier<SoundEvent> shot, Supplier<SoundEvent> empty, Supplier<SoundEvent> start,
               Supplier<SoundEvent> round, Supplier<SoundEvent> close) {}

    private GunSounds() {}

    static void register(IEventBus bus) {
        sound("gun_shot");
        sound("gun_no_ammo");
        sound("gun_reload");
        EVENTS.register(bus);
    }

    private static Supplier<SoundEvent> sound(String id) {
        return EVENTS.register(id, () -> SoundEvent.createVariableRangeEvent(ExtrasAddon.id(id)));
    }
}
