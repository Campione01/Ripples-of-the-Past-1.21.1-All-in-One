package rotp.addons.spin.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen.Context;
import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen.Element;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.breaker.BallBreakerClient;
import rotp.addons.spin.client.render.SteelBallRenderer;
import rotp.addons.spin.client.render.SpunBlockRenderer;
import rotp.addons.spin.command.SpinCommands;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.entity.GyroTeacherEntity;
import rotp.addons.spin.entity.SpinIllusionEntity;
import rotp.addons.spin.entity.WreckingBall;
import rotp.addons.spin.equipment.SpinEquipmentClient;
import rotp.addons.spin.power.SpinData;
import rotp.addons.spin.power.SpinPage;
import rotp.addons.spin.power.SpinPage.SkillStatus;
import rotp.addons.spin.power.SpinSkill;
import rotp.core.client.input.controlscheme.VariationKeyName;
import rotp.core.client.ui.hud_power.HudElement;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.powersystem.PowerClass;

@EventBusSubscriber(modid = SpinAddon.MOD_ID, value = Dist.CLIENT)
public final class SpinClient {
    private SpinClient() {}

    public static void register(IEventBus bus, ModContainer container) {
        SpinEquipmentClient.register(bus);
        bus.addListener(SpinClient::registerStudyMenu);
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (mod, parent) -> new ConfigurationScreen(mod, parent, SpinClient::withConfigKeyNames));
    }

    private static void registerStudyMenu(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            var category = new TabCategory(PowerClass.PLAYER_POWER, SpinAddon.SPIN) {
                @Override
                public void renderIcon(GuiGraphics graphics, int x, int y) {
                    graphics.renderItem(new ItemStack(SpinAddon.STEEL_BALL.get()), x, y);
                }
            }.withName(Component.translatable("non_stand.rotp_spin.spin"));
            studyTab(category, "lessons", Items.BOOK, false);
            studyTab(category, "skills", SpinAddon.STEEL_BALL.get(), true);
        });
    }

    private static void studyTab(TabCategory category, String title, Item tabItem, boolean skills) {
        new Tab(category) {
            @Override
            public void renderIcon(GuiGraphics graphics, int x, int y) {
                graphics.renderItem(new ItemStack(tabItem), x, y);
            }
        }.withName(Component.translatable("rotp_spin.page." + title))
                .withScreen(tab -> new StudyScreen(tab, skills));
    }

    private static Element withConfigKeyNames(Context context, String key, Element row) {
        if (row == null || row.tooltip() == null) {
            return row;
        }
        Component keyNames = switch (String.join(".", context.keylist()) + "." + key) {
            case "zeppeli_healing.targetReach", "rope.enabled" -> VariationKeyName.get();
            case "spin_leap.strength" -> Component.keybind("key.sneak").append(" + ").append(Component.keybind("key.jump"));
            default -> null;
        };
        if (keyNames == null) {
            return row;
        }
        Component tooltip = row.tooltip().copy().append("\n\n")
                .append(Component.translatable("rotp_spin.configuration.current_key", keyNames));
        return row.widget() != null
                ? new Element(row.name(), tooltip, row.widget(), row.undoable())
                : new Element(row.name(), tooltip, row.option(), row.undoable());
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SpinAddon.GYRO_TEACHER.get(), GyroRenderer::new);
        event.registerEntityRenderer(SpinAddon.STEEL_BALL_ENTITY.get(), SteelBallRenderer::new);
        event.registerEntityRenderer(SpinAddon.SPUN_ITEM.get(), SpunBlockRenderer.SpunItemRenderer::new);
        event.registerEntityRenderer(SpinAddon.SPUN_BLOCK.get(), SpunBlockRenderer::new);
        event.registerEntityRenderer(SpinAddon.ILLUSION.get(), IllusionRenderer::new);
        BallBreakerClient.registerRenderers(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void registerHud(RegisterGuiLayersEvent event) {
        event.registerBelowAll(SpinAddon.id("hemispatial_neglect"), SpinClient::neglect);
        PowerHud.abilityHUDInstance.addElement(new EnergyHud());
    }

    private static final class EnergyHud extends HudElement {
        private static final ResourceLocation BAR = SpinAddon.id(SpinEnergyBar.TEXTURE);
        private static final ResourceLocation PROGRESS_BACK = ResourceLocation.withDefaultNamespace("hud/experience_bar_background");
        private static final ResourceLocation PROGRESS_FILL = ResourceLocation.withDefaultNamespace("hud/experience_bar_progress");
        private static final int PROGRESS_HEIGHT = 5;

        private EnergyHud() {
            super("rotp_spin_energy", 81, 28, SpinEnergyBar.WIDTH, SpinEnergyBar.HEIGHT);
        }

        @Override
        public boolean shouldRender() {
            var mc = Minecraft.getInstance();
            return mc.player != null && mc.level != null && mc.gameMode != null
                    && !mc.options.hideGui && !hud.forContainerMenu.isTrue()
                    && SpinData.of(mc.player).map(data -> data.displayMax() > 0).orElse(false);
        }

        @Override
        public void renderElement(GuiGraphics graphics, DeltaTracker delta) {
            var mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null || mc.gameMode == null) return;
            var data = SpinData.of(mc.player).orElse(null);
            if (data == null || data.displayMax() <= 0.0F) return;
            int x = getX(), y = getY(), width = getWidth(), height = getHeight();
            float current = SpinData.energy(mc.player);
            graphics.blit(BAR, x, y, 0, SpinEnergyBar.V_EMPTY, width, height,
                    SpinEnergyBar.TEXTURE_WIDTH, SpinEnergyBar.TEXTURE_HEIGHT);
            int fill = SpinEnergyBar.fillWidth(current, data.displayMax());
            if (fill > 0) {
                graphics.blit(BAR, x + 1, y, 1, SpinEnergyBar.V_FILL, fill, height,
                        SpinEnergyBar.TEXTURE_WIDTH, SpinEnergyBar.TEXTURE_HEIGHT);
            }
            graphics.drawString(mc.font, Math.round(current) + " / " + Math.round(data.displayMax()),
                    x + width + SpinEnergyBar.LABEL_GAP, y + 1, 0xFFFFFFFF, true);

            SpinData.Progress progress = data.displayProgress();
            long time = mc.level.getGameTime();
            int row = y + height + SpinEnergyBar.PROGRESS_GAP;
            row = drawProgress(graphics, "gallop", progress.gallop(), x, row, width);
            row = drawProgress(graphics, "calibration", progress.calibration(time), x, row, width);
            drawProgress(graphics, "detour", progress.detour(time), x, row, width);
        }

        private int drawProgress(GuiGraphics graphics, String name, float fraction, int x, int y, int width) {
            if (fraction <= 0) return y;
            var font = Minecraft.getInstance().font;
            graphics.drawString(font, Component.translatable("rotp_spin.hud." + name), x, y, 0xFFFFFFFF, true);
            int top = y + font.lineHeight + 1;
            graphics.blitSprite(PROGRESS_BACK, x, top, width, PROGRESS_HEIGHT);
            int fill = SpinEnergyBar.progressFillWidth(width, fraction);
            if (fill > 0) {
                graphics.blitSprite(PROGRESS_FILL, width, PROGRESS_HEIGHT, 0, 0, x, top, fill, PROGRESS_HEIGHT);
            }
            return top + PROGRESS_HEIGHT + 2;
        }
    }

    private static void neglect(GuiGraphics graphics, DeltaTracker delta) {
        var player = Minecraft.getInstance().player;
        if (player == null || player.isSpectator()) return;
        var effect = player.getEffect(SpinAddon.NEGLECT);
        if (effect == null) return;
        float opacity = WreckingBall.neglectVeilOpacity(effect.getDuration(),
                SpinConfig.WRECKING_NEGLECT_VEIL_FADE_OUT_TICKS.get(), SpinConfig.WRECKING_NEGLECT_VEIL_OPACITY.get());
        if (opacity <= 0.0F) return;
        int width = graphics.guiWidth(), height = graphics.guiHeight(), center = width / 2;
        int fade = Math.max(0, center - (int) (width * SpinConfig.WRECKING_NEGLECT_VEIL_FADE_WIDTH.get()));
        graphics.fill(0, 0, fade, height, (int) (255 * opacity) << 24);
        for (int x = fade; x < center; ++x) {
            int alpha = (int) (255 * opacity * (center - x - 0.5F) / (center - fade));
            graphics.fill(x, 0, x + 1, height, alpha << 24);
        }
    }

    private static final class StudyScreen extends Screen implements IJojoMenuScreen {
        private static final int ROW_HEIGHT = 26;
        private static final String PREFIX = "rotp_spin.page.";
        private static final List<String> ROMAN = List.of("", "I", "II", "III", "IV", "V");
        private final Tab tab;
        private final boolean skills;
        private final HoverTip hoverTip = HoverTip.onPaper();
        private List<StudyRow> rows = List.of();
        private double scroll;
        private final ScrollGrip scrollBar = new ScrollGrip(new ScrollGrip.Target() {
            @Override public double amount() { return scroll; }
            @Override public double max() { return maxScroll(); }
            @Override public double viewport() { return listBottom() - listTop(); }
            @Override public void scrollTo(double amount) { scroll = Mth.clamp(amount, 0, maxScroll()); }
        }, 12);
        @Nullable private SpinPage page;
        @Nullable private SpinSkill selected;
        private PaperKit.Field search;
        private PaperKit.Action learn;
        private PaperKit.Action learnAll;

        private StudyScreen(Tab tab, boolean skills) {
            super(tab.getName());
            this.tab = tab;
            this.skills = skills;
        }

        @Override public TabCategory getTabCategory() { return tab.getCategory(); }
        @Override public Tab getTab() { return tab; }
        @Override public boolean isPauseScreen() { return false; }

        private int left() { return getWindowX(this); }
        private int top() { return getWindowY(this); }
        private int listLeft() { return left() + 12; }
        private int listRight() { return left() + getWindowWidth() - 18; }
        private int listTop() { return top() + (skills ? 71 : 49); }
        private int listBottom() { return top() + getWindowHeight() - (skills ? 30 : 12); }
        private double maxScroll() { return Math.max(0, rows.size() * ROW_HEIGHT - (listBottom() - listTop())); }

        @Override
        protected void init() {
            if (skills) {
                String previous = search == null ? "" : search.getValue();
                Component searchName = Component.translatable(PREFIX + "search");
                search = new PaperKit.Field(font, searchName);
                search.place(listLeft(), top() + 47, listRight() - listLeft(), PaperKit.CONTROL_HEIGHT);
                search.setHint(searchName);
                search.setValue(previous);
                search.setResponder(query -> {
                    scroll = 0;
                    rebuildRows();
                });
                addRenderableWidget(search);
                int buttonY = listBottom() + 5;
                learn = addRenderableWidget(new PaperKit.Action(listLeft(), buttonY, 54, 18,
                        Component.translatable(PREFIX + "learn"), this::learnSelected));
                learnAll = addRenderableWidget(new PaperKit.Action(listLeft() + 60, buttonY, 148, 18,
                        Component.translatable("rotp_spin.message.gyro_learn_all"),
                        () -> sendCommand(SpinCommands.LEARN_ALL_COMMAND.substring(1))));
            }
            tick();
        }

        @Override
        public void tick() {
            if (minecraft == null || minecraft.player == null || minecraft.level == null || minecraft.gameMode == null) {
                onClose();
                return;
            }
            page = SpinData.of(minecraft.player).map(data -> data.page(minecraft.player)).orElse(null);
            if (page == null) {
                onClose();
                return;
            }
            rebuildRows();
        }

        private void rebuildRows() {
            if (page == null) return;
            var result = new ArrayList<StudyRow>();
            if (skills) {
                String query = search.getValue().strip().toLowerCase(Locale.ROOT);
                for (var entry : page.skills()) {
                    SpinSkill skill = entry.skill();
                    Component name = skill.title();
                    if (!name.getString().toLowerCase(Locale.ROOT).contains(query) && !skill.id().contains(query)) continue;
                    Component title = skill.lesson() > 0
                            ? Component.translatable(PREFIX + "skill_title", ROMAN.get(skill.lesson()), name) : name;
                    Component detail = entry.readyToClaim()
                            ? Component.translatable(PREFIX + "claim_at_teacher") : entry.statusText();
                    result.add(new StudyRow(skill, title, detail, skill.hint(), entry.status(), entry.readyToClaim()));
                }
                learn.active = result.stream().anyMatch(row -> row.key == selected && row.status == SkillStatus.READY);
                learnAll.active = page.teacher().isPresent() && page.skills().stream().anyMatch(row -> row.status() == SkillStatus.READY);
            } else {
                for (var lesson : page.lessons()) {
                    Component title = Component.translatable(PREFIX + "lesson_title", ROMAN.get(lesson.lesson()), lesson.title());
                    Component detail = lesson.lesson() > page.effectiveLesson()
                            ? Component.translatable(SkillStatus.LESSON_REQUIRED.translationKey(), lesson.lesson())
                            : lesson.target() > 0 ? Component.translatable("commands.rotp_spin.spinskills.practice",
                                    lesson.practice().title(), Math.min(lesson.progress(), lesson.target()), lesson.target())
                                    : lesson.practice().title();
                    result.add(new StudyRow(lesson.lesson(), title, detail, lesson.hint(), null, false));
                }
            }
            rows = List.copyOf(result);
            scroll = Mth.clamp(scroll, 0, maxScroll());
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (page == null) return;
            renderBackground(graphics, mouseX, mouseY, partialTick);
            graphics.blitSprite(PaperKit.WINDOW, left(), top(), getWindowWidth(), getWindowHeight());
            PaperKit.text(graphics, font, title, listLeft(), top() + 9, PaperKit.INK);
            line(graphics, Component.translatable(PREFIX + "mastery", page.mastery(), SpinData.MAX_MASTERY),
                    listLeft(), top() + 23, PaperKit.INK_SOFT);
            if (skills) {
                Component teacher = page.teacher().<Component>map(near -> Component.translatable("commands.rotp_spin.spinskills.teacher",
                        near.name(), String.format(Locale.ROOT, "%.1f", near.distance())))
                        .orElseGet(() -> Component.translatable(SkillStatus.TEACHER_REQUIRED.translationKey()));
                line(graphics, teacher, listLeft(), top() + 35, PaperKit.INK_SOFT);
            }
            renderRows(graphics, mouseX, mouseY);
            super.render(graphics, mouseX, mouseY, partialTick);
            renderTabs(graphics, this);
            renderTabTooltip(graphics, this, mouseX, mouseY);
            hoverTip.render(graphics, font, mouseX, mouseY);
        }

        private void renderRows(GuiGraphics graphics, int mouseX, int mouseY) {
            int left = listLeft(), right = listRight(), top = listTop(), bottom = listBottom();
            graphics.enableScissor(left, top, right, bottom);
            if (rows.isEmpty()) line(graphics, Component.translatable(PREFIX + "empty"), left + 4, top + 4, PaperKit.INK_SOFT);
            for (int i = 0; i < rows.size(); i++) {
                int y = top + i * ROW_HEIGHT - (int) scroll;
                if (y >= bottom || y + ROW_HEIGHT <= top) continue;
                StudyRow row = rows.get(i);
                boolean hot = mouseX >= left && mouseX < right && mouseY >= Math.max(top, y)
                        && mouseY < Math.min(bottom, y + ROW_HEIGHT);
                if (hot || row.key == selected) graphics.fill(left, y, right, y + ROW_HEIGHT, PaperKit.HOVER);
                int detailColor = row.status == SkillStatus.LEARNED ? PaperKit.ON
                        : row.claimable ? PaperKit.PENDING : PaperKit.INK_SOFT;
                line(graphics, row.title, left + 4, y + 3, PaperKit.INK);
                line(graphics, row.detail, left + 4, y + 14, detailColor);
                if (hot) {
                    hoverTip.offer(row.key, left, Math.max(top, y), right - left,
                            Math.min(bottom, y + ROW_HEIGHT) - Math.max(top, y), mouseX, mouseY,
                            () -> List.of(row.title, row.hint));
                }
            }
            graphics.disableScissor();
            PaperKit.scrollShadows(graphics, left, top, right, bottom, scroll > 0, scroll < maxScroll());
            scrollBar.bar(right + 4, top, PaperKit.SCROLL_BAR_WIDTH, bottom - top)
                    .area(left, top, right, bottom).renderPaper(graphics, mouseX, mouseY);
        }

        private void line(GuiGraphics graphics, Component text, int x, int y, int color) {
            var fitted = PaperKit.fit(font, text.getString(), listRight() - x - 3, 1);
            if (!fitted.isEmpty()) PaperKit.text(graphics, font, fitted.getFirst(), x, y, color);
        }

        private void learnSelected() {
            if (selected != null) sendCommand("spinskills learn " + selected.id());
        }

        private void sendCommand(String command) {
            if (minecraft.player != null) minecraft.player.connection.sendCommand(command);
        }

        @Override
        public boolean mouseClicked(double x, double y, int button) {
            hoverTip.cancel();
            if (clickTab(x, y, button, this) || scrollBar.mouseClicked(x, y, button) || super.mouseClicked(x, y, button)) return true;
            if (skills && button == 0 && x >= listLeft() && x < listRight() && y >= listTop() && y < listBottom()) {
                int index = ((int) y - listTop() + (int) scroll) / ROW_HEIGHT;
                if (index < rows.size() && rows.get(index).key instanceof SpinSkill skill) {
                    selected = skill;
                    rebuildRows();
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
            if (!scrollBar.over(x, y)) return super.mouseScrolled(x, y, horizontal, vertical);
            hoverTip.cancel();
            scroll = Mth.clamp(scroll - vertical * ROW_HEIGHT, 0, maxScroll());
            return true;
        }

        @Override
        public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
            hoverTip.cancel();
            return scrollBar.mouseDragged(y, button) || super.mouseDragged(x, y, button, dx, dy);
        }

        @Override
        public boolean mouseReleased(double x, double y, int button) {
            return scrollBar.mouseReleased(button) || super.mouseReleased(x, y, button);
        }

        @Override
        public boolean keyPressed(int key, int scanCode, int modifiers) {
            return scrollBar.pageKey(key, getFocused() != search) || super.keyPressed(key, scanCode, modifiers);
        }

        private record StudyRow(Object key, Component title, Component detail, Component hint,
                @Nullable SkillStatus status, boolean claimable) {}
    }

    private static final class IllusionRenderer extends MobRenderer<SpinIllusionEntity, PlayerModel<SpinIllusionEntity>> {
        private IllusionRenderer(EntityRendererProvider.Context context) {
            super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0);
        }

        @Override
        public ResourceLocation getTextureLocation(SpinIllusionEntity entity) {
            if (entity.level().getPlayerByUUID(entity.ownerId()) instanceof AbstractClientPlayer owner) {
                return owner.getSkin().texture();
            }
            return DefaultPlayerSkin.get(entity.ownerId()).texture();
        }
    }

    private static final class GyroRenderer extends MobRenderer<GyroTeacherEntity, PlayerModel<GyroTeacherEntity>> {
        private static final ResourceLocation TEXTURE = SpinAddon.id("textures/entity/gyro_teacher.png");

        private GyroRenderer(EntityRendererProvider.Context context) {
            super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        }

        @Override
        public ResourceLocation getTextureLocation(GyroTeacherEntity entity) {
            return TEXTURE;
        }
    }
}
