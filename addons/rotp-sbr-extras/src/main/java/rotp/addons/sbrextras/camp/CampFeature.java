package rotp.addons.sbrextras.camp;

import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.sbrextras.ExtrasAddon;

public final class CampFeature {
    private static final DeferredRegister<StructureType<?>> STRUCTURES =
            DeferredRegister.create(Registries.STRUCTURE_TYPE, ExtrasAddon.MOD_ID);
    static final Supplier<StructureType<CampStructure>> CAMP =
            STRUCTURES.register("camp", () -> () -> CampStructure.CODEC);

    private CampFeature() {}

    public static void register(IEventBus modBus) {
        STRUCTURES.register(modBus);
        DeferredRegister<LootItemConditionType> conditions =
                DeferredRegister.create(Registries.LOOT_CONDITION_TYPE, ExtrasAddon.MOD_ID);
        for (CampLoot condition : CampLoot.values()) {
            conditions.register(condition.id, condition::getType);
        }
        conditions.register(modBus);
        NeoForge.EVENT_BUS.addListener(CampEvents::onJoin);
        NeoForge.EVENT_BUS.addListener(CampEvents::onTick);
    }
}
