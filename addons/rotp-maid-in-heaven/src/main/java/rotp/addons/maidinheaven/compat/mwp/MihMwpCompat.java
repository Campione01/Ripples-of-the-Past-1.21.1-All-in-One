package rotp.addons.maidinheaven.compat.mwp;

import javax.annotation.Nullable;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.compat.tlm.MihAwakening;
import rotp.addons.maidinheaven.compat.tlm.MihTask;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.ops.MihCombatTake;
import rotp.addons.stand_bearing_creatures.api.MobStandRollAdjusters;
import rotp.addons.stand_bearing_creatures.api.MobStandRollQuery;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.api.MobSupportInventories;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.items.IItemHandler;

public final class MihMwpCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ResourceLocation ADJUSTER = MaidInHeavenAddon.id("the_world_whitesnake");
    public static final MobStandTactic TACTIC = context -> {
        var maid = context.mob();
        if (!TlmHooks.ready("maid-task") || !MihTask.isMihJob(maid)) {
            return false;
        }
        return context.power() == StandPower.get(maid)
                && MihCombatTake.think(maid, context.target(), context.power(), context.inCombat());
    };

    private MihMwpCompat() {}

    public static void register() {
        MobStandRollAdjusters.register(ADJUSTER, MihMwpCompat::adjust);
        if (!MobStandTactics.register(MihCombatTake.WHITESNAKE, TACTIC)) {
            LOGGER.warn("Whitesnake's mob tactic is already registered; Maid in Heaven combat disc taking is unavailable");
        }
    }

    public static void registerSupportInventory() {
        if (TlmHooks.ready("support-backpack")) {
            MobSupportInventories.register(MaidInHeavenAddon.id("support_backpack"), MihMwpCompat::supportBackpack);
        }
    }

    @Nullable
    private static IItemHandler supportBackpack(Mob mob) {
        return mob instanceof EntityMaid maid ? maid.getAvailableBackpackInv() : null;
    }

    @Nullable
    static StandType adjust(MobStandRollQuery query) {
        StandType answer = MihAwakening.adjust(query.mob(), query.rolled(), query.source(), query.random());
        return answer != query.rolled() ? answer : null;
    }
}
