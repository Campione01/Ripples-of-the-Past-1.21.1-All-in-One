package rotp.addons.rokakaka;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;

@Mod(value = RokakakaAddon.MOD_ID, dist = Dist.CLIENT)
public final class RokakakaClient {
    private static ModConfigSpec.BooleanValue splitIris;

    public RokakakaClient(IEventBus bus, ModContainer container) {
        var builder = new ModConfigSpec.Builder();
        splitIris = builder.define("splitIrisCosmetic", true);
        container.registerConfig(ModConfig.Type.CLIENT, builder.build());
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        bus.addListener(RokakakaClient::setup);
        bus.addListener(RokakakaParticleRender::register);
        bus.addListener(RokakakaHud::register);
        NeoForge.EVENT_BUS.addListener(RokakakaClient::tooltip);
        NeoForge.EVENT_BUS.addListener(RokakakaMoments::cue);
        NeoForge.EVENT_BUS.addListener(RokakakaMoments::stage);
        NeoForge.EVENT_BUS.addListener(RokakakaMoments::tick);
        NeoForge.EVENT_BUS.addListener(RokakakaMoments::hand);
    }

    private static void tooltip(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) {
        if (!(event.getItemStack().getItem() instanceof ExchangeItem item)) return;
        event.getToolTip().add(ExchangeFeedback.tooltip(item.kind));
        if (item.kind == ExchangeItem.Kind.ORIGINAL && event.getEntity() != null) {
            var player = event.getEntity();
            event.getToolTip().add(!Exchange.needsOriginal(player)
                    ? Component.translatable("message.rotp_rokakaka.exchange.healthy")
                    : ExchangeFeedback.riskText(ExchangeFeedback.risk(player)));
        }
    }

    /** Josuke's split iris on a fused player, unless this client turned the cosmetic off. */
    static boolean showSplitIris(Player player) {
        return Presentation.splitIris(player, splitIris.get());
    }

    private static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(PetrificationLayers::register);
        event.enqueueWork(RokakakaClient::registerStatusTab);
    }

    // a category of its own: the fruit's eater may have no Stand
    private static void registerStatusTab() {
        Component name = Component.translatable("screen.rotp_rokakaka.status");
        TabCategory category = new TabCategory() {
            @Override
            public void renderIcon(GuiGraphics graphics, int x, int y) {
                graphics.renderItem(new ItemStack(Content.item("rokakaka_fruit")), x, y);
            }
        }.withName(name);
        new Tab(category) {
            @Override
            public boolean isActive() {
                var player = Minecraft.getInstance().player;
                return super.isActive() && player != null && Presentation.anyStatus(player);
            }
        }.withName(name).withScreen(tab -> new StatusScreen());
    }
}
