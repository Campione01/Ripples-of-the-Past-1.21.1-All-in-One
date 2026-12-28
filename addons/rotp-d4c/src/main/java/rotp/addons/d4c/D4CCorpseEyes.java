package rotp.addons.d4c;

import java.lang.reflect.Method;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.core.api.stand.StandEffectResistanceEvent;
import rotp.core.powersystem.playerpower.PlayerPower;

@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CCorpseEyes {
    private static final ResourceLocation SPIN = ResourceLocation.fromNamespaceAndPath("rotp_spin", "spin");

    private D4CCorpseEyes() {}

    @SubscribeEvent
    public static void onStandEffectResistance(StandEffectResistanceEvent event) {
        LivingEntity target = event.target();
        if (target instanceof net.minecraft.world.entity.player.Player
                ? D4CSaintCorpse.hasPart(target, D4CAddon.SAINT_CORPSE_LEFT_EYE.getId())
                : D4CNpcCustody.hasPassive(target, D4CAddon.SAINT_CORPSE_LEFT_EYE.get())) {
            event.multiply(0.5D);
        }
    }

    static boolean hasRightEyeGuidance(ServerPlayer player) {
        return !usesSpin(player) && D4CSaintCorpse.hasPart(player, D4CAddon.SAINT_CORPSE_RIGHT_EYE.getId());
    }

    static void onAbsorbed(LivingEntity player, List<Item> parts) {
        if (parts.contains(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get()) && !usesSpin(player)
                && ModList.get().isLoaded("scary_monsters")) {
            ScaryInfectionAccess.cure(player);
        }
    }

    private static boolean usesSpin(LivingEntity player) {
        PlayerPower power = PlayerPower.get(player);
        return power != null && power.getDataForPowerType(SPIN) != null;
    }

    private static final class ScaryInfectionAccess {
        @Nullable private static final Method CANCEL = find();

        @Nullable
        private static Method find() {
            try {
                return Class.forName("rotp.addons.scarymonsters.ScaryInfections").getMethod("cancelTarget", LivingEntity.class);
            } catch (ClassNotFoundException | NoSuchMethodException olderScaryVersion) {
                return null;
            }
        }

        private static void cure(LivingEntity player) {
            if (CANCEL == null) return;
            try {
                CANCEL.invoke(null, player);
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Could not clear the dinosaur infection", exception);
            }
        }
    }
}
