package rotp.addons.sbrextras.explosives;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.sbrextras.ExtrasAddon;

public final class ExplosivesFeature {
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, ExtrasAddon.MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<ExplosiveEntity>> EXPLOSIVE =
            ENTITIES.register("explosive", id -> EntityType.Builder.<ExplosiveEntity>of(ExplosiveEntity::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10).build(id.toString()));

    private ExplosivesFeature() {}

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ExtrasComponents.TYPES.register(modBus);
        ExtrasItems.ITEMS.register(modBus);
        BeltHistory.register(modBus);
        ExplosiveRecipes.register(modBus);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ExtrasEvents::onDeath);
        NeoForge.EVENT_BUS.addListener(ExtrasEvents::onLeave);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ExtrasEvents::includeWearer);
        ScaryMountBridge.register();
        BeltSlot.register();
    }
}
