package rotp.addons.spin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import rotp.addons.spin.entity.SpinMasterEntity;
import rotp.addons.spin.world.SpinMasterSpawns;
import rotp.core.api.creature.LifeformKindRule;
import rotp.core.api.creature.LifeformKindRules;
import rotp.core.init.ModItems;

public final class SpinModEvents {
    private SpinModEvents() {}

    public static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(SpinAddon.SPIN_MASTER.get(), SpinMasterEntity.createAttributes().build());
        event.put(SpinAddon.ILLUSION.get(), Mob.createMobAttributes().build());
        LifeformKindRules.register(SpinAddon.SPIN_MASTER.get(), new LifeformKindRule() {
            @Override
            public boolean bornWithAbility() {
                return true;
            }
        });
    }

    public static void spawnPlacement(RegisterSpawnPlacementsEvent event) {
        event.register(SpinAddon.SPIN_MASTER.get(), SpawnPlacementTypes.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, SpinMasterSpawns::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    public static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == ModItems.MAIN_TAB.getKey()) {
            SpinAddon.ITEMS.getEntries().forEach(item -> event.accept(item.get()));
        }
    }
}
