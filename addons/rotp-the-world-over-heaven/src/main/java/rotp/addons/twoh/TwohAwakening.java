package rotp.addons.twoh;

import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandAwakeningOverrides;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standarrow.StandVirusActualEffect;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohAwakening {
    private static final String REFUSAL = "message.rotp_twoh.awakening_refused";
    private static final String PENDING_SHADOW = "rotp_twoh:pending_shadow_awakening";
    private static final ResourceLocation SHADOW = ResourceLocation.fromNamespaceAndPath(
            "rotp_shadowtheworld", "shadowtheworld");
    private static final Map<ServerPlayer, Integer> SHADOW_ROLLS = new WeakHashMap<>();

    private TwohAwakening() {}

    static void register() {
        StandAwakeningOverrides.register(TheWorldOverHeavenAddon.id("diary"), REFUSAL, TwohAwakening::claimPlayerRoll);
    }

    @Nullable
    private static StandType claimPlayerRoll(Player player, @Nullable StandType rolled) {
        StandType chosen = playerRoll(player, rolled);
        if (chosen != null && SHADOW.equals(chosen.getId()) && player instanceof ServerPlayer serverPlayer
                && !serverPlayer.hasEffect(ModStatusEffects.STAND_VIRUS)) {
            SHADOW_ROLLS.put(serverPlayer, StandVirusActualEffect.getStandsGotFromArrow(serverPlayer));
        }
        return chosen;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        var data = player.getPersistentData();
        Integer arrowGrants = SHADOW_ROLLS.remove(player);
        if (arrowGrants == null && data.contains(PENDING_SHADOW, Tag.TAG_INT)) {
            arrowGrants = data.getInt(PENDING_SHADOW);
        }
        if (arrowGrants == null) {
            return;
        }

        // A roll can be refused by core eligibility. Wait for the Arrow's actual grant.
        if (StandVirusActualEffect.getStandsGotFromArrow(player) > arrowGrants) {
            data.remove(PENDING_SHADOW);
            StandPower power = StandPower.get(player);
            if (power != null && power.getStandInstance().filter(stand -> SHADOW.equals(stand.getStandId())).isPresent()) {
                player.displayClientMessage(Component.translatable("message.rotp_twoh.awakening.shadow"), true);
            }
        } else if (player.hasEffect(ModStatusEffects.STAND_VIRUS)) {
            // The survived infection can award the Stand after a logout and rejoin.
            data.putInt(PENDING_SHADOW, arrowGrants);
        } else {
            data.remove(PENDING_SHADOW);
        }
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

    public static boolean carriesDiary(Player player) {
        return player.getInventory().contains(stack -> stack.is(TwohItems.DIO_DIARY.get()));
    }

    public static StandType diaryStand() {
        StandType shadow = JojoRegistries.DEFAULT_STANDS_REG.get(SHADOW);
        return shadow != null ? shadow : ModStands.THE_WORLD.get();
    }
}
