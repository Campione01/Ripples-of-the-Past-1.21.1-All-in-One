package rotp.addons.twoh;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandAwakeningOverrides;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class TwohAwakening {
    private static final String REFUSAL = "message.rotp_twoh.awakening_refused";
    private static final ResourceLocation SHADOW = ResourceLocation.fromNamespaceAndPath(
            "rotp_shadowtheworld", "shadowtheworld");

    private TwohAwakening() {}

    static void register() {
        StandAwakeningOverrides.register(TheWorldOverHeavenAddon.id("diary"), REFUSAL, TwohAwakening::playerRoll);
    }

    @Nullable
    public static StandType playerRoll(Player player, @Nullable StandType rolled) {
        StandType shadow = JojoRegistries.DEFAULT_STANDS_REG.get(SHADOW);
        return choose(carriesDiary(player), rolled, shadow, TwohConfig.THE_WORLD_ONLY_THROUGH_SHADOW.get());
    }

    @Nullable
    static StandType choose(boolean carries, @Nullable StandType rolled, @Nullable StandType shadow,
            boolean onlyThroughShadow) {
        StandType world = ModStands.THE_WORLD.get();
        if (carries) {
            return shadow != null ? shadow : world;
        }
        return onlyThroughShadow && rolled == world ? shadow : null;
    }

    public static boolean carriesDiary(LivingEntity entity) {
        if (entity instanceof Player player) {
            return player.getInventory().contains(stack -> stack.is(TwohItems.DIO_DIARY.get()));
        }
        return entity.getMainHandItem().is(TwohItems.DIO_DIARY.get())
                || entity.getOffhandItem().is(TwohItems.DIO_DIARY.get());
    }

    public static StandType diaryStand() {
        StandType shadow = JojoRegistries.DEFAULT_STANDS_REG.get(SHADOW);
        return shadow != null ? shadow : ModStands.THE_WORLD.get();
    }
}
