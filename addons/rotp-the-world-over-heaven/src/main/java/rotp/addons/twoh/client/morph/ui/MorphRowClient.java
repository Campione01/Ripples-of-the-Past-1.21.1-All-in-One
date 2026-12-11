package rotp.addons.twoh.client.morph.ui;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.morph.MorphClientState;
import rotp.addons.twoh.net.MorphAbilityPayload;
import rotp.core.api.skillbar.SkillBarExtraRows;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The morph row on this client: registered with the core's skill bar at client setup (owner rotp_twoh:morph, the
 * default priority), shown for the local player while the effects lane's synced form (MorphClientState) and the
 * server's ability state say he has one, and a press sent as rotp_twoh:morph_ability. Leaving the server forgets the
 * state.
 */
public final class MorphRowClient {
    static final String OWNER = "morph";

    private MorphRowClient() {}

    /** A slot pressed: its wire index to the server, on a server that has the channel (its version is optional). */
    static void use(int slot) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null && connection.hasChannel(MorphAbilityPayload.Use.TYPE)) {
            PacketDistributor.sendToServer(new MorphAbilityPayload.Use(slot));
        }
    }

    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void clientSetup(FMLClientSetupEvent event) {
            SkillBarExtraRows.register(TheWorldOverHeavenAddon.id(OWNER), player -> {
                if (!(player instanceof LocalPlayer) || player.level() == null) {
                    return null;
                }
                MorphClientState.Form form = MorphClientState.form(player);
                return MorphRow.row(form != null ? form.species() : null, MorphRowState.snapshot(),
                        player.level().getGameTime(), MorphRowClient::use);
            });
        }
    }

    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            MorphRowState.reset();
        }
    }
}
