package rotp.addons.ultimate_lifeform;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import rotp.addons.ultimate_lifeform.power.UltimateHamonForm;
import rotp.core.impl.powers.hamon.EntityHamonChargeState;

/**
 * Worlds saved while the Ultimate Lifeform's Hamon was the add-on's own (up to R777): the charges it left on bodies
 * and blocks are handed to the core's as they load, and nothing writes them any more.
 */
@EventBusSubscriber(modid = UltimateLifeformAddon.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class OldUltimateHamonCharges {
    private static final String CHARGE = "HamonCharge";

    private OldUltimateHamonCharges() {}

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (event.getLevel().isClientSide()) {
            return;
        }
        CompoundTag saved = entity.getExistingData(UltimateLifeformAddon.OLD_ENTITY_HAMON_CHARGE).orElse(null);
        if (saved == null) {
            return;
        }
        entity.removeData(UltimateLifeformAddon.OLD_ENTITY_HAMON_CHARGE);
        EntityHamonChargeState core = EntityHamonChargeState.get(entity);
        if (saved.contains(CHARGE, Tag.TAG_COMPOUND) && !core.hasHamonCharge()) {
            CompoundTag charge = new CompoundTag();
            charge.put(CHARGE, asCoreCharge(saved.getCompound(CHARGE)));
            core.deserializeNBT(entity.registryAccess(), charge);
        }
    }

    /** The add-on's saved charge as the core's HamonCharge saves one that the raised form gave. */
    public static CompoundTag asCoreCharge(CompoundTag old) {
        CompoundTag charge = new CompoundTag();
        charge.putFloat("Charge", old.getFloat("ULFCharge"));
        charge.putInt("ChargeTicksInitial", old.getInt("ULFChargeTicksInitial"));
        charge.putInt("ChargeTicks", old.getInt("ULFChargeTicks"));
        if (old.hasUUID("ULFUser")) {
            charge.putUUID("HamonUser", old.getUUID("ULFUser"));
        }
        charge.putFloat("EnergySpent", old.getFloat("ULFEnergySpent"));
        charge.putBoolean("LargeDmg", old.getBoolean("ULFLargeDmg"));
        return raised(charge);
    }

    /** What HamonForm gives a core charge beyond its damage and time. */
    public static CompoundTag raised(CompoundTag coreCharge) {
        coreCharge.putInt("ShockTicks", UltimateHamonForm.INFUSION_SHOCK_TICKS);
        coreCharge.putString("Spark", UltimateLifeformAddon.RAINBOW_SPARK.getId().toString());
        return coreCharge;
    }
}
