package rotp.addons.maidinheaven.compat.tlm;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidAndItemTransformEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.IEventBus;

import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.core.JojoModConfig;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/**
 * TLM uses readAdditionalSaveData to revive a maid from film. The film carries her fight switch and her Stand
 * (when the core keeps Stands on death). Photos already carry the full save, including the attachments.
 */
public final class MihMaidEvents {
    public static final String REVIVE_KEY = "rotp_maid_in_heaven:revive";

    private MihMaidEvents() {}

    static void register(IEventBus game) {
        game.addListener(MihMaidEvents::onToItem);
        game.addListener(MihMaidEvents::onToMaid);
    }

    private static void onToItem(MaidAndItemTransformEvent.ToItem event) {
        EntityMaid maid = event.getMaid();
        if (!maid.isDeadOrDying() || maid.level().isClientSide()) {
            return;
        }
        CompoundTag carried = new CompoundTag();
        carried.putBoolean("fight", DiscBackpack.fight(maid));
        StandPower power = StandPower.get(maid);
        if (power != null && power.hasPower() && keepStandOnDeath()) {
            carried.put("stand", power.serializeNBT(maid.registryAccess()));
        }
        event.getData().put(REVIVE_KEY, carried);
    }

    private static void onToMaid(MaidAndItemTransformEvent.ToMaid event) {
        CompoundTag data = event.getData();
        if (!data.contains(REVIVE_KEY)) {
            return;
        }
        CompoundTag carried = data.getCompound(REVIVE_KEY);
        data.remove(REVIVE_KEY);
        EntityMaid maid = event.getMaid();
        if (carried.contains("stand") && keepStandOnDeath()) {
            StandPower power = PowerClass.STAND.attachGet(maid);
            power.deserializeNBT(maid.registryAccess(), carried.getCompound("stand"));
            power.afterNbtRead();
        }
        if (carried.getBoolean("fight")) {
            DiscBackpack.setFight(maid, true);
            MihMaidFight.updateUse(maid);
        }
    }

    private static boolean keepStandOnDeath() {
        return JojoModConfig.getCommonConfigInstance(false).keepStandOnDeath.get();
    }
}
