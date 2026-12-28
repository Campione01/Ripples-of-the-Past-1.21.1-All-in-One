package rotp.addons.anubis.flight;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Dwelling;
import rotp.core.api.stand.StandDamageAuthorizers;

/** Blades in the air. */
public final class FlightSetup {
    public static final String NAME = "flying_blade";
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, AnubisAddon.MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<FlyingBlade>> FLYING_BLADE = TYPES.register(NAME,
            () -> EntityType.Builder.<FlyingBlade>of(FlyingBlade::new, MobCategory.MISC).sized(0.5F, 0.5F).fireImmune()
                    .clientTrackingRange(4).updateInterval(20).build(AnubisAddon.id(NAME).toString()));

    private FlightSetup() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        modBus.addListener(FlightSetup::commonSetup);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        // The spirit is a Stand itself: thrown, its blade can hurt Stands.
        StandDamageAuthorizers.register(AnubisAddon.id(NAME), query ->
                query.source().getDirectEntity() instanceof FlyingBlade blade && Dwelling.of(blade.getItem()) != null);
    }
}
