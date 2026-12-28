package rotp.addons.d4c.client;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CCorpseFinderService;
import rotp.addons.d4c.D4CSaintCorpse;
import rotp.addons.d4c.network.AbsorbCompanionCorpsePayload;
import rotp.addons.d4c.network.AllowCompanionVesselPayload;
import rotp.addons.d4c.network.D4CPayloads;
import rotp.addons.d4c.network.ExtractCompanionCorpsePartPayload;
import rotp.addons.d4c.network.ExtractCorpsePartPayload;
import rotp.addons.d4c.network.OpenCompanionCorpsePayload;
import rotp.addons.d4c.network.OpenCorpsePanelRequestPayload;
import rotp.core.client.ui.screen_jojomenu.PaperButton;
import rotp.core.client.ui.screen_jojomenu.PlaceholderScreen;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.config.client.screen.PaperKit;

/** A holder may not have a Stand. The companion's body opens independently of the holder's tab. */
public final class D4CCorpseTab {
    static final int MARGIN = 12;
    // PlaceholderScreen's own window (empty2) is the unfinished-tab frame with a see-through interior
    private static final ResourceLocation PAPER = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "textures/gui/paper_style/empty3.png");
    @Nullable
    private static Tab tab;

    private D4CCorpseTab() {}

    static void register() {
        if (tab != null) return;
        D4CPayloads.installClientOwnCorpseHandler(D4CCorpseTab::openOwn);
        D4CPayloads.installClientCompanionCorpseHandler(D4CCorpseTab::openCompanion);
        TabCategory category = new TabCategory() {
            @Override
            public void renderIcon(GuiGraphics graphics, int x, int y) {
                graphics.renderItem(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()), x, y);
            }
        }.withName(Component.translatable("effect.rotp_d4c.saints_corpse"));
        tab = new Tab(category) {
            @Override
            public boolean isActive() {
                Minecraft mc = Minecraft.getInstance();
                return super.isActive() && D4CCorpseInfoBlock.visible() && (holdsCorpse(mc.player)
                        || mc.screen instanceof Page page && page.block.figure.companionId == null);
            }

            @Override
            public void renderIcon(GuiGraphics graphics, int x, int y) {
                graphics.renderItem(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()), x, y);
            }
        }.withName(Component.translatable("effect.rotp_d4c.saints_corpse"))
                .withScreen(t -> new Page(t, new D4CCorpseInfoBlock()));
        new Tab(category) {
            @Override
            public boolean isActive() {
                return super.isActive() && companionToAskFor() != null;
            }

            @Override
            public Component getName() {
                LivingEntity companion = companionToAskFor();
                return companion == null ? super.getName()
                        : Component.translatable("screen.rotp_d4c.corpse.companion", companion.getDisplayName());
            }

            @Override
            public void renderIcon(GuiGraphics graphics, int x, int y) {
                graphics.renderItem(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()), x, y);
            }
        }.withScreen(t -> {
            // only the server knows the companion's body: its answer opens the page (openCompanion)
            LivingEntity companion = companionToAskFor();
            if (companion != null) PacketDistributor.sendToServer(new OpenCorpsePanelRequestPayload(companion.getId()));
            return null;
        });
    }

    @Nullable
    private static LivingEntity companionToAskFor() {
        Minecraft mc = Minecraft.getInstance();
        var connection = mc.getConnection();
        return mc.player != null && mc.player.isAlive() && !mc.player.isSpectator() && connection != null
                && connection.hasChannel(OpenCorpsePanelRequestPayload.TYPE) ? D4CCorpsePanelKey.companionInSight(mc) : null;
    }

    static boolean holdsCorpse(@Nullable Player player) {
        return player != null && (D4CCorpsePartsClient.absorbedMask(player) != 0
                || D4CCorpseFinderService.hasAnyPart(player));
    }

    private static void openOwn() {
        Minecraft mc = Minecraft.getInstance();
        if (tab != null && mc.player != null) tab.onTabClick(mc, mc.screen);
    }

    private static void openCompanion(OpenCompanionCorpsePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (tab == null || mc.player == null) return;
        if (payload.refresh() && (!(mc.screen instanceof Page page)
                || !page.block.figure.matchesCompanion(payload.entityId(), payload.petId()))) return;
        D4CCorpseInfoBlock block = new D4CCorpseInfoBlock(payload);
        if (present(block.figure)) mc.setScreen(new Page(tab, block));
    }

    private static boolean present(D4CCorpseFigure figure) {
        var level = Minecraft.getInstance().level;
        return level != null && level.getEntity(figure.entityId) instanceof LivingEntity companion
                && companion.isAlive() && figure.matchesCompanion(companion.getId(), companion.getUUID());
    }

    static final class Page extends PlaceholderScreen {
        private final D4CCorpseInfoBlock block;
        private final HoverTip hint = HoverTip.onPaper();
        private PaperButton action;
        @Nullable
        private VesselBox vessel;

        Page(Tab tab, D4CCorpseInfoBlock block) {
            super(block.title, tab.getCategory(), tab, PAPER);
            this.block = block;
        }

        @Override
        protected void init() {
            super.init();
            // PlaceholderScreen paints the paper after its renderables, so draw this widget on top ourselves.
            action = addWidget(new PaperButton(getWindowX(this) + MARGIN, getWindowY(this) + getWindowHeight() - MARGIN - 20,
                    getWindowWidth() - 2 * MARGIN, 20, Component.empty(), button -> applySelection()));
            action.active = false;
            vessel = block.vesselAllowed.map(allowed -> addWidget(new VesselBox(action.getX(),
                    action.getY() - PaperKit.CONTROL_HEIGHT, action.getWidth(), allowed))).orElse(null);
        }

        @Override
        public List<TabCategory> activeCategories() {
            return block.figure.companionId == null ? super.activeCategories() : List.of();
        }

        @Override
        public boolean rightSideTabsEnabled() {
            return block.figure.companionId == null;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void tick() {
            super.tick();
            if (block.figure.companionId != null && !present(block.figure)) onClose();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            hint.cancel();
            if (super.mouseClicked(mouseX, mouseY, button)) return true;
            return button == 0 && block.select((int) mouseX, (int) mouseY);
        }

        private boolean canSend(CustomPacketPayload.Type<?> request) {
            Minecraft mc = Minecraft.getInstance();
            var connection = mc.getConnection();
            return connection != null && mc.player != null && mc.player.isAlive() && !mc.player.isSpectator()
                    && (block.figure.companionId == null || present(block.figure)) && connection.hasChannel(request);
        }

        private boolean canApply() {
            D4CCorpseFigure figure = block.figure;
            if (figure.selectedStack() != null) return canSend(AbsorbCompanionCorpsePayload.TYPE);
            return figure.selected() >= 0 && canSend(figure.companionId == null
                    ? ExtractCorpsePartPayload.TYPE : ExtractCompanionCorpsePartPayload.TYPE);
        }

        private void applySelection() {
            block.syncOwner();
            if (!canApply()) return;
            D4CCorpseFigure figure = block.figure;
            var stack = figure.selectedStack();
            if (stack != null) {
                PacketDistributor.sendToServer(new AbsorbCompanionCorpsePayload(figure.companionId, stack.slot(), stack.itemId()));
            }
            else {
                var partId = D4CSaintCorpse.id(D4CSaintCorpse.parts().get(figure.selected()));
                if (figure.companionId == null) {
                    PacketDistributor.sendToServer(new ExtractCorpsePartPayload(partId));
                }
                else {
                    PacketDistributor.sendToServer(new ExtractCompanionCorpsePartPayload(figure.companionId, partId));
                }
            }
            figure.clearSelection();
            action.active = false;
            hint.cancel();
        }

        private Component actionLabel() {
            var stack = block.figure.selectedStack();
            Player player = Minecraft.getInstance().player;
            if (stack != null && player != null) {
                return Component.translatable("screen.rotp_d4c.corpse.absorb",
                        player.getInventory().items.get(stack.slot()).getHoverName());
            }
            int selected = block.figure.selected();
            if (selected >= 0) {
                return Component.translatable("screen.rotp_d4c.corpse.peel", D4CSaintCorpse.parts().get(selected).getDescription());
            }
            return Component.translatable(block.figure.companionId == null
                    ? "screen.rotp_d4c.corpse.select" : "screen.rotp_d4c.corpse.select_companion");
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.render(graphics, mouseX, mouseY, partialTick);
            int x = getWindowX(this) + MARGIN;
            int y = getWindowY(this) + MARGIN;
            int width = getWindowWidth() - 2 * MARGIN;
            block.render(graphics, font, x, y, width, mouseX, mouseY);
            action.active = canApply();
            action.setMessage(actionLabel());
            action.render(graphics, mouseX, mouseY, partialTick);
            hint.offer(block.hoverTarget(mouseX, mouseY), x, y, width, block.height(width), mouseX, mouseY,
                    () -> block.hover(mouseX, mouseY));
            if (vessel != null) {
                vessel.active = canSend(AllowCompanionVesselPayload.TYPE);
                vessel.render(graphics, mouseX, mouseY, partialTick);
            }
            hint.render(graphics, font, mouseX, mouseY);
        }

        /** Shows the server's answer: a click asks for the other state, and the reply reopens the page with it. */
        private final class VesselBox extends AbstractWidget {
            private final boolean allowed;

            private VesselBox(int x, int y, int width, boolean allowed) {
                super(x, y, width, PaperKit.CONTROL_HEIGHT, Component.translatable("screen.rotp_d4c.corpse.vessel"));
                this.allowed = allowed;
            }

            @Override
            public void onClick(double mouseX, double mouseY) {
                if (canSend(AllowCompanionVesselPayload.TYPE)) {
                    PacketDistributor.sendToServer(new AllowCompanionVesselPayload(block.figure.companionId, !allowed));
                }
            }

            @Override
            protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                int boxY = getY() + (height - PaperKit.TICK_BOX) / 2;
                PaperKit.tickBox(graphics, getX(), boxY, allowed, active, isHoveredOrFocused());
                String label = PaperKit.oneLine(font, getMessage().getString(), width - PaperKit.TICK_BOX - 4);
                PaperKit.text(graphics, font, Component.literal(label), getX() + PaperKit.TICK_BOX + 4,
                        getY() + (height - 8) / 2, PaperKit.INK);
            }

            @Override
            protected void updateWidgetNarration(NarrationElementOutput output) {
                defaultButtonNarrationText(output);
            }
        }
    }

    @EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        private Setup() {}

        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(D4CCorpseTab::register);
        }
    }
}
