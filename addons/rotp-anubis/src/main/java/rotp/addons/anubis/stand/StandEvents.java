package rotp.addons.anubis.stand;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.net.AnubisActs;
import rotp.core.api.stand.StandItemSwapEvent;
import rotp.core.init.ModSoundEvents;

/** The ways of the sword into a Stand's hand and back that begin outside our own buttons. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class StandEvents {
    private StandEvents() {}

    /** The core's key that swaps items with the Stand gives the sword and takes it back; with other things in hand it stays the core's. */
    @SubscribeEvent
    static void onSwapKey(StandItemSwapEvent event) {
        if (!(event.getUser() instanceof ServerPlayer player)) {
            return;
        }
        Wielder wielder = Wielders.of(player);
        boolean lent = wielder != null && wielder.grip().loan() != null;
        if (lent || Grips.handWithSpirit(player) != null) {
            event.setCanceled(true);
            AnubisActs.press(player, lent ? HolderAct.TAKE_BACK : HolderAct.LEND).tell(player);
        }
    }

    /** Before anybody else changes the line. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onNameCalled(PlayLevelSoundEvent.AtPosition event) {
        if (event.getLevel() instanceof ServerLevel level && event.getSource() == SoundSource.VOICE && event.getSound() != null
                && event.getSound().value() == ModSoundEvents.POLNAREFF_SILVER_CHARIOT.get()) {
            TwoSwordStyle.onNameCalled(event, level);
        }
    }

    /** After the grips have lived through this tick. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void afterTheGrips(ServerTickEvent.Pre event) {
        for (ServerPlayer player : List.copyOf(event.getServer().getPlayerList().getPlayers())) {
            HandedOver.tick(player);
            OpenLoan.tick(player);
        }
    }

    /** Before the grips let go of whoever leaves. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Wielder wielder = Wielders.of(event.getEntity());
        if (wielder == null || wielder.grip().loan() == null) {
            return;
        }
        if (FitLoan.isRunning(wielder.grip())) {
            Grips.endLoan(wielder.holder(), EndReason.TAKEN_BACK);
        } else {
            OpenLoan.leave(wielder.holder(), SwordStacks.identity(wielder.sword()));
        }
    }
}
