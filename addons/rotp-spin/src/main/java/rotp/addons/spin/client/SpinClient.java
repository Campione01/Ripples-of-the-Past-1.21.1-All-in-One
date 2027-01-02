package rotp.addons.spin.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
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
import rotp.addons.spin.cholla.ChollaContent;
import rotp.addons.spin.client.render.ChollaNeedleRenderer;
import rotp.addons.spin.client.render.SpinMasterRenderer;
import rotp.addons.spin.client.render.SteelBallRenderer;
import rotp.addons.spin.client.render.SpunBlockRenderer;
import rotp.addons.spin.command.SpinCommands;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.entity.SpinIllusionEntity;
import rotp.addons.spin.entity.WreckingBall;
import rotp.addons.spin.equipment.SpinEquipmentClient;
import rotp.addons.spin.power.SpinData;
import rotp.addons.spin.power.SpinPage;
import rotp.addons.spin.power.SpinPage.SkillStatus;
import rotp.addons.spin.power.SpinPowerType;
import rotp.addons.spin.power.SpinSkill;
import rotp.core.client.input.controlscheme.VariationKeyName;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_layout.HudTier;
import rotp.core.client.ui.hud_power.AbilityBars;
import rotp.core.client.ui.hud_power.BarLook;
import rotp.core.client.ui.hud_power.BarMotion;
import rotp.core.client.ui.hud_power.BarReadout;
import rotp.core.client.ui.hud_power.BarSprites;
import rotp.core.client.ui.hud_power.Bars;
import rotp.core.client.ui.hud_power.HeldEnergy;
import rotp.core.client.ui.hud_power.HudElement;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;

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
        event.registerEntityRenderer(ChollaContent.NEEDLE.get(), ChollaNeedleRenderer::new);
        event.registerEntityRenderer(SpinAddon.SPIN_MASTER.get(), SpinMasterRenderer::new);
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
        PowerHud.abilityHUDInstance.addHeldEnergy(new HeldEnergy(SpinAddon.SPIN, BarSprites.Kind.SPIN, BarSprites.ROUND_SPIN,
                null, null, SpinPowerType.COLOR, SpinData::energy,
                player -> SpinData.of(player).map(SpinData::displayMax).orElse(0.0F)));
    }

    /** Whether this player has Spin's energy at all: the HUD layout editor shows Spin's bar to them only. */
    private static boolean hasSpin() {
        var player = Minecraft.getInstance().player;
        return player != null && SpinData.of(player).map(data -> data.displayMax() > 0).orElse(false);
    }

    /** Moves the energy number's motion on: once per unpaused client tick (SpinClientGameEvents). */
    static void tickEnergyNumber() {
        EnergyHud.tickNumber();
    }

    /** An element whose default place depends on the look and on the screen's width. */
    private abstract static class PlacedHud extends HudElement {
        @Nullable private HudBox placed;

        private PlacedHud(String name, HudBox start) {
            super(name, start.x(), start.y(), start.w(), start.h());
        }

        // asked for before anything else in a frame: the layout packs by it, the drawing follows
        protected final void placeAt(HudBox place) {
            if (!place.equals(placed)) {
                placed = place;
                xOffsetL = place.x();
                yOffsetU = place.y();
                updateRectangle(place.w(), place.h());
            }
        }
    }

    private static final class EnergyHud extends PlacedHud {
        private static final float PREVIEW_MAX = 100;
        private static final BarMotion MOTION = new BarMotion();
        private static final BarLook LOOK = new BarLook(BarSprites.Kind.SPIN);

        private EnergyHud() {
            super("rotp_spin_energy", SpinEnergyBar.place(true, 0, 0));
        }

        private static void tickNumber() {
            var player = Minecraft.getInstance().player;
            var data = player != null ? SpinData.of(player).orElse(null) : null;
            if (data == null || data.displayMax() <= 0.0F) {
                MOTION.reset();
                return;
            }
            MOTION.tick(Math.min(1.0F, Math.max(0.0F, SpinData.energy(player) / data.displayMax())), false);
        }

        @Override
        public boolean shouldRender() {
            var mc = Minecraft.getInstance();
            return mc.player != null && mc.level != null && mc.gameMode != null
                    && !mc.options.hideGui && !hud.forContainerMenu.isTrue()
                    && SpinData.of(mc.player).map(data -> data.displayMax() > 0).orElse(false)
                    // the powers' big bars share one place: the chosen power's stands there
                    && PlayerPower.get(mc.player).getPowerType() == SpinAddon.SPIN.get();
        }

        @Override
        public String layoutId() {
            return "rotp_spin:energy";
        }

        @Override
        public HudBox occupiedBox() {
            placeAt(SpinEnergyBar.place(UiLook.classic(), screenWidth(), hud.energyRowY()));
            return SpinEnergyBar.bar(getX(), getY(), UiLook.classic(), screenWidth());
        }

        // the number comes and goes: packing keeps its room, as wide as the widest number for this most
        @Override
        public HudBox reservedBox() {
            var mc = Minecraft.getInstance();
            var data = mc.player != null ? SpinData.of(mc.player).orElse(null) : null;
            float max = data != null && data.displayMax() > 0.0F ? data.displayMax() : PREVIEW_MAX;
            placeAt(SpinEnergyBar.place(UiLook.classic(), screenWidth(), hud.energyRowY()));
            return SpinEnergyBar.reserved(getX(), getY(), UiLook.classic(), screenWidth(), BarReadout.visibility(),
                    BarReadout.width(mc.font, max), mc.font.lineHeight);
        }

        @Override
        protected void layoutSpec(HudSpec.Builder spec) {
            spec.anchor(HudAnchor.TOP_LEFT).stack(HudStack.TOP_LEFT, HudTier.PERSISTENT).tags("power:spin")
                    .relevant(SpinClient::hasSpin).aliases("rotp_spin:rotp_spin_energy");
        }

        /** The bar at 70 of 100, for the HUD layout editor; its number unless the player turned the numbers off. */
        @Override
        public void renderPreview(GuiGraphics graphics, DeltaTracker delta) {
            drawBar(graphics, getX(), getY(), 70, PREVIEW_MAX);
            if (BarReadout.visibility() != BarReadout.Visibility.OFF) {
                drawNumber(graphics, getX(), getY(), BarReadout.Tone.NORMAL, 70, PREVIEW_MAX, 255);
            }
        }

        @Override
        public void renderElement(GuiGraphics graphics, DeltaTracker delta) {
            var mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null || mc.gameMode == null) return;
            var data = SpinData.of(mc.player).orElse(null);
            if (data == null || data.displayMax() <= 0.0F) return;
            float current = SpinData.energy(mc.player), max = data.displayMax();
            drawBar(graphics, getX(), getY(), current, max);
            int alpha = BarReadout.alpha(BarReadout.visibility(), current >= max, MOTION.stillTicks());
            BarReadout.Tone tone = BarReadout.tone(current, max, SpinEnergyBar.LOW_SHARE, MOTION);
            drawNumber(graphics, getX(), getY(), tone, current, max, alpha);
        }

        private static void drawNumber(GuiGraphics graphics, int x, int y, BarReadout.Tone tone, float current, float max,
                int alpha) {
            var font = Minecraft.getInstance().font;
            HudBox at = SpinEnergyBar.number(x, y, UiLook.classic(), screenWidth(), 0, font.lineHeight);
            BarReadout.render(graphics, font, at.x(), at.y(), tone, current, max, BarReadout.REGEN_SPIN, alpha);
        }

        private static void drawBar(GuiGraphics graphics, int x, int y, float current, float max) {
            float share = Mth.clamp(current / max, 0.0F, 1.0F);
            if (!UiLook.classic()) {
                AbilityBars.render(graphics.pose(), x + CoreHudLayout.SHAFT_X, y, BarSprites.wide(screenWidth()),
                        LOOK.fill(share));
                return;
            }
            HudBox bar = SpinEnergyBar.bar(x, y, true, screenWidth());
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            Bars.renderHorizontalBar(graphics.pose(), bar.x(), bar.y(), share, SpinPowerType.COLOR, 1.0F);
            RenderSystem.disableBlend();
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

    /**
     * The Spin pages of the JoJo menu, lessons and techniques, in the 1.16 Hamon window as the Hamon skills page has it,
     * neutral as Spin is no Stand. A slot is gold once learned or passed, light while it can be learned, dark otherwise;
     * a technique shows its ability's icon, a lesson its number. A click picks a technique, which keeps the highlight, and
     * the button learns it; the missing prerequisites of the picked one (else of the one under the mouse) ring red, as
     * 1.16 marked them green and red.
     */
    private static final class StudyScreen extends Screen implements IJojoMenuScreen {
        private static final String PREFIX = "rotp_spin.page.";
        private static final List<String> ROMAN = List.of("", "I", "II", "III", "IV", "V");
        private static final int PITCH = SpinStudyLayout.PITCH;
        private static final int SLOT = SpinStudyLayout.SLOT;
        private static final int ICON = SpinStudyLayout.ICON;
        private static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
        private static final ResourceLocation TEXT_FIELD_FOCUSED =
                ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");
        /** The core's 1.16 lifeform window art, for the clear cross as Gold Experience's picker draws it. */
        private static final ResourceLocation LIFEFORM_CHOOSE = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
                "textures/gui/lifeform_choose.png");
        private static final ResourceLocation SPIN_ICON = SpinAddon.id("textures/power/spin.png");
        private final Tab tab;
        private final boolean skills;
        private final HoverTip hoverTip = new HoverTip(0x100010, 0x5000FF, 0xFFFFFF);
        private List<StudyRow> rows = List.of();
        private double scroll;
        private final ScrollGrip scrollBar = new ScrollGrip(new ScrollGrip.Target() {
            @Override public double amount() { return scroll; }
            @Override public double max() { return maxScroll(); }
            @Override public double viewport() { return layout.viewport(); }
            @Override public void scrollTo(double amount) { scroll = Mth.clamp(amount, 0, maxScroll()); }
        }, HamonLayout.MIN_THUMB);
        @Nullable private SpinPage page;
        @Nullable private SpinSkill selected;
        private HamonTheme theme;
        private SpinStudyLayout layout = SpinStudyLayout.forScreen(0, 0, false, 0, 0);
        @Nullable private EditBox search;
        private Button learn;
        private Button learnAll;

        private StudyScreen(Tab tab, boolean skills) {
            super(tab.getName());
            this.tab = tab;
            this.skills = skills;
        }

        @Override public TabCategory getTabCategory() { return tab.getCategory(); }
        @Override public Tab getTab() { return tab; }
        @Override public boolean isPauseScreen() { return false; }
        @Override public int getWindowX(Screen screen) { return layout.window().x(); }
        @Override public int getWindowY(Screen screen) { return layout.window().y(); }
        @Override public int getWindowWidth() { return layout.window().width(); }
        @Override public int getWindowHeight() { return layout.window().height(); }

        private double maxScroll() { return layout.maxScroll(rows.size()); }

        @Override
        protected void init() {
            theme = HamonThemes.neutral();
            Component learnText = Component.translatable(PREFIX + "learn");
            Component learnAllText = Component.translatable("rotp_spin.message.master_learn_all");
            layout = SpinStudyLayout.forScreen(width, height, skills, font.width(learnText), font.width(learnAllText));
            if (skills) {
                String previous = search == null ? "" : search.getValue();
                Component searchName = Component.translatable(PREFIX + "search");
                search = new EditBox(font, layout.left() + 4, layout.bottomY() + 6, layout.searchWidth() - 18, 12, searchName);
                search.setBordered(false);
                search.setHint(searchName.copy().withStyle(ChatFormatting.DARK_GRAY));
                search.setValue(previous);
                search.setResponder(query -> {
                    scroll = 0;
                    rebuildRows();
                });
                addRenderableWidget(search);
                learn = addRenderableWidget(Button.builder(learnText, button -> learnSelected())
                        .bounds(layout.learnX(), layout.bottomY(), layout.learnWidth(), SpinStudyLayout.CONTROL).build());
                learnAll = addRenderableWidget(Button.builder(learnAllText,
                        button -> sendCommand(SpinCommands.LEARN_ALL_COMMAND.substring(1)))
                        .bounds(layout.allX(), layout.bottomY(), layout.allWidth(), SpinStudyLayout.CONTROL).build());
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
                    result.add(new StudyRow(skill, title, detail, skill.hint(), entry.status(), entry.readyToClaim(),
                            entry.missingPrerequisites(), skillLook(entry.status(), entry.readyToClaim())));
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
                    result.add(new StudyRow(lesson.lesson(), title, detail, lesson.hint(), null, false, List.of(),
                            lessonLook(lesson.lesson(), page.effectiveLesson(), lesson.target())));
                }
            }
            rows = List.copyOf(result);
            scroll = Mth.clamp(scroll, 0, maxScroll());
        }

        // 1.16's skill squares: gold once learned, light while every requirement but the teacher is met, else its padlock
        private static HamonWindow.Slot skillLook(SkillStatus status, boolean claimable) {
            if (status == SkillStatus.LEARNED) return HamonWindow.Slot.CHOSEN;
            return status == SkillStatus.READY || status == SkillStatus.TEACHER_REQUIRED || claimable
                    ? HamonWindow.Slot.OPEN : HamonWindow.Slot.LOCKED;
        }

        // a lesson is passed below the one in force, and the one in force is passed when it has no practice left
        private static HamonWindow.Slot lessonLook(int lesson, int effective, int target) {
            if (lesson > effective) return HamonWindow.Slot.LOCKED;
            return lesson < effective || target <= 0 ? HamonWindow.Slot.CHOSEN : HamonWindow.Slot.OPEN;
        }

        /** A technique's ability icon where it has one, Ball Breaker's own, else Spin's. */
        private static ResourceLocation icon(SpinSkill skill) {
            return switch (skill) {
                case CHARGE_SPIN -> ability("spin_ball_charge");
                case SPIN_BALL_THROW -> ability("spin_ball_throw");
                case SPIN_BALL_STRIKE -> ability("spin_ball_strike");
                case SPIN_BODY_BRACE -> ability("spin_body_brace");
                case SPIN_MUSCLE_HIJACK -> ability("spin_muscle_hijack");
                case SPIN_HEALING -> ability("spin_healing");
                case SPIN_BALL_STEER -> ability("spin_ball_steer");
                case SPIN_ITEM_THROW -> ability("spin_item_throw");
                case SPIN_BLOCK_THROW -> ability("spin_block_throw");
                case GOLDEN_RECTANGLE -> ability("spin_golden_frame");
                case BALL_BREAKER -> SpinAddon.id("textures/power/ball_breaker.png");
                default -> SPIN_ICON;
            };
        }

        private static ResourceLocation ability(String name) {
            return SpinAddon.id("textures/ability/" + name + ".png");
        }

        // -- drawing: the inside, the page, then the frame, the menu's tabs and the title; the widgets over them

        @Override
        public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.renderBackground(graphics, mouseX, mouseY, partialTick);
            Box window = layout.window();
            HamonWindow.inside(graphics, theme, layout.inside());
            if (page != null) renderPage(graphics, page, mouseX, mouseY);
            HamonWindow.frame(graphics, theme, window);
            renderMenuTabs(graphics, window);
            HamonWindow.title(graphics, font, title, window);
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (page == null) return;
            super.render(graphics, mouseX, mouseY, partialTick);
            renderHamonTabTooltip(graphics, this, mouseX, mouseY);
            hoverTip.render(graphics, font, mouseX, mouseY);
        }

        // the mastery and, on the techniques page, the nearest teacher at the line's end; the mastery's long bar under them
        private void renderPage(GuiGraphics graphics, SpinPage page, int mouseX, int mouseY) {
            int left = layout.left();
            int y = layout.textY();
            int end = HamonWindow.text(graphics, font, theme, Component.translatable(PREFIX + "mastery", page.mastery(),
                    SpinData.MAX_MASTERY), left, y, theme.text);
            if (skills) {
                Component teacher = page.teacher().<Component>map(near -> Component.translatable("commands.rotp_spin.spinskills.teacher",
                        near.name(), String.format(Locale.ROOT, "%.1f", near.distance())))
                        .orElseGet(() -> Component.translatable(SkillStatus.TEACHER_REQUIRED.translationKey()));
                int room = layout.right() - end - 8;
                if (room > 16) {
                    String line = PaperKit.oneLine(font, teacher.getString(), room);
                    int x = layout.right() - font.width(line);
                    HamonWindow.text(graphics, font, theme, Component.literal(line), x, y, theme.soft);
                    if (!line.equals(teacher.getString())) {
                        hoverTip.offer(teacher, x, y - 2, font.width(line), 12, mouseX, mouseY, () -> List.of(teacher));
                    }
                }
            }
            HamonWindow.longBar(graphics, theme, left, layout.barY(), layout.barUnits(),
                    (float) page.mastery() / SpinData.MAX_MASTERY, 0F);
            if (skills) renderSearch(graphics, mouseX, mouseY);
            renderRows(graphics, mouseX, mouseY);
        }

        private void renderRows(GuiGraphics graphics, int mouseX, int mouseY) {
            int left = layout.left(), top = layout.listTop(), bottom = layout.listBottom();
            int over = scrollBar.held() ? -1 : layout.rowAt(mouseX, mouseY, scroll, rows.size());
            Set<SpinSkill> missing = missingPrerequisites(over);
            // three pixels above the list for the marks of the first row
            graphics.enableScissor(left - 3, top - 3, layout.rowRight(), bottom);
            for (int i = 0; i < rows.size(); i++) {
                int y = top + i * PITCH - (int) Math.round(scroll);
                if (y + PITCH <= top - 3 || y >= bottom) continue;
                renderRow(graphics, rows.get(i), left, y, i == over, missing, mouseX, mouseY);
            }
            graphics.disableScissor();
            scrollBar.bar(layout.scrollX(), top, HamonLayout.SCROLL_BAR_WIDTH, layout.viewport())
                    .area(left, top, layout.rowRight(), bottom);
            scrollBar.renderHamon(graphics, theme);
        }

        private Set<SpinSkill> missingPrerequisites(int over) {
            if (selected != null) {
                for (StudyRow row : rows) {
                    if (row.key == selected) return Set.copyOf(row.missing);
                }
            }
            return over >= 0 ? Set.copyOf(rows.get(over).missing) : Set.of();
        }

        // the slot with the technique's icon or the lesson's number, the title and the status under it; a locked slot
        // shows 1.16's padlock alone, the title beside it names the entry
        private void renderRow(GuiGraphics graphics, StudyRow row, int x, int y, boolean over, Set<SpinSkill> missing,
                int mouseX, int mouseY) {
            HamonWindow.slot(graphics, theme, x, y, row.look);
            boolean locked = row.look == HamonWindow.Slot.LOCKED;
            if (!locked && row.key instanceof SpinSkill skill) {
                RenderSystem.enableBlend();
                graphics.blit(icon(skill), x + (SLOT - ICON) / 2, y + (SLOT - ICON) / 2, 0F, 0F, ICON, ICON, ICON, ICON);
                RenderSystem.disableBlend();
            } else if (!locked && row.key instanceof Integer lesson) {
                String numeral = ROMAN.get(lesson);
                graphics.drawString(font, numeral, x + (SLOT - font.width(numeral)) / 2, y + (SLOT - 8) / 2,
                        0xFF000000 | HamonTheme.TITLE, false);
            }
            // as Gold Experience's picker: a red ring warns, the highlight follows the mouse and stays on the picked one
            if (missing.contains(row.key)) HamonWindow.slotRing(graphics, x, y, theme.bad);
            else if (over || row.key == selected) HamonWindow.slotHover(graphics, theme, x, y);
            if (row.claimable) HamonWindow.mark(graphics, x - 2, y - 2, HamonWindow.Mark.YELLOW);
            int textX = layout.textX();
            int room = layout.rowRight() - textX;
            int detailColor = row.status == SkillStatus.LEARNED ? theme.good : row.claimable ? theme.wait : theme.soft;
            HamonWindow.text(graphics, font, theme, Component.literal(PaperKit.oneLine(font, row.title.getString(), room)),
                    textX, y + 4, theme.text);
            HamonWindow.text(graphics, font, theme, Component.literal(PaperKit.oneLine(font, row.detail.getString(), room)),
                    textX, y + 15, detailColor);
            if (over) {
                int top = Math.max(layout.listTop(), y);
                hoverTip.offer(row.key, x, top, layout.rowRight() - x, Math.min(layout.listBottom(), y + PITCH) - top,
                        mouseX, mouseY, () -> List.of(row.title, row.hint));
            }
        }

        // vanilla's text field drawn whole, the borderless field inside it, and 1.16's clear cross once something is typed
        private void renderSearch(GuiGraphics graphics, int mouseX, int mouseY) {
            if (search == null) return;
            graphics.blitSprite(search.isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, layout.left(), layout.bottomY(),
                    layout.searchWidth(), SpinStudyLayout.CONTROL);
            if (!search.getValue().isEmpty()) {
                RenderSystem.enableBlend();
                graphics.blit(LIFEFORM_CHOOSE, layout.clearX(), layout.bottomY() + 6, 40, overClear(mouseX, mouseY) ? 120 : 112,
                        8, 7, 128, 128);
                RenderSystem.disableBlend();
            }
        }

        private boolean overClear(double mouseX, double mouseY) {
            return search != null && !search.getValue().isEmpty() && mouseX >= layout.clearX() && mouseX < layout.clearX() + 8
                    && mouseY >= layout.bottomY() + 6 && mouseY < layout.bottomY() + 13;
        }

        // the JoJo menu's tabs as 1.16 drew them beside this window: the powers on the left, this power's pages on the right
        private void renderMenuTabs(GuiGraphics graphics, Box window) {
            List<TabCategory> categories = activeCategories();
            List<Tab> pages = getTabCategory().getActiveTabs();
            int pageX = window.right() - 4;
            for (int i = 0; i < categories.size(); i++) {
                HamonWindow.leftTab(graphics, theme, window, i, categories.get(i) == getTabCategory());
            }
            for (int i = 0; i < pages.size(); i++) {
                HamonWindow.tab(graphics, theme, pageX, window.y() + i * HamonLayout.TAB_HEIGHT,
                        3 * HamonLayout.TAB_LENGTH + (i > 0 ? HamonLayout.TAB_LENGTH : 0),
                        2 * HamonLayout.TAB_LENGTH + (pages.get(i) == tab ? HamonLayout.TAB_HEIGHT : 0));
            }
            for (int i = 0; i < categories.size(); i++) {
                categories.get(i).renderIcon(graphics, HamonWindow.leftTabX(window) + 10, HamonWindow.leftTabY(window, i) + 6);
            }
            for (int i = 0; i < pages.size(); i++) {
                pages.get(i).renderIcon(graphics, pageX + 6, window.y() + i * HamonLayout.TAB_HEIGHT + 6);
            }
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
            if (button == 0 && overClear(x, y)) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                search.setValue("");
                return true;
            }
            if (clickTab(x, y, button, this) || scrollBar.mouseClicked(x, y, button) || super.mouseClicked(x, y, button)) return true;
            if (skills && button == 0) {
                int index = layout.rowAt(x, y, scroll, rows.size());
                if (index >= 0 && rows.get(index).key instanceof SpinSkill skill) {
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
            scroll = Mth.clamp(scroll - vertical * PITCH, 0, maxScroll());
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
                @Nullable SkillStatus status, boolean claimable, List<SpinSkill> missing, HamonWindow.Slot look) {}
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
}
