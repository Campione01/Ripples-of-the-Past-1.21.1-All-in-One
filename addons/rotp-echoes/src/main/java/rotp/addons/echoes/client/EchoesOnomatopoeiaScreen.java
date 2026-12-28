package rotp.addons.echoes.client;

import java.util.ArrayList;
import java.util.List;

import org.lwjgl.glfw.GLFW;

import rotp.addons.echoes.network.EchoesOnomatopoeiaPayloads;
import rotp.addons.echoes.state.EchoesOnomatopoeia;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.config.client.screen.PaperKit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * R772 F11: ACT2's word picker (the master's OnomatopoeiaSelectScreen) in the Hamon window: the 27 words under their
 * four kinds, each in its colour; one click chooses the word the tail carries next.
 */
public final class EchoesOnomatopoeiaScreen extends Screen {
    private static final EchoesOnomatopoeia.Type[] TYPES = EchoesOnomatopoeia.Type.values();
    /** The words of each kind, in the master's order. */
    private static final List<List<EchoesOnomatopoeia>> COLUMNS = columns();
    private static final float[] HEAVY_SHADOW = {0.5F, 1.0F};

    private HamonTheme theme = HamonThemes.neutral();
    private EchoesWordLayout layout = EchoesWordLayout.of(0, 0, counts());
    private EchoesWordColors.Shown shown =
            new EchoesWordColors.Shown(new int[EchoesOnomatopoeia.values().length], new boolean[TYPES.length]);
    private int cursorColumn = -1;
    private int cursorRow = -1;
    private int lastMouseX = Integer.MIN_VALUE;
    private int lastMouseY = Integer.MIN_VALUE;

    private EchoesOnomatopoeiaScreen() {
        super(Component.translatable("rotp_echoes.ability.onomatopoeia_select"));
    }

    public static void openWindowOnClick(LivingEntity user) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null && mc.player != null && user == mc.player) {
            mc.setScreen(new EchoesOnomatopoeiaScreen());
        }
    }

    private static List<List<EchoesOnomatopoeia>> columns() {
        List<List<EchoesOnomatopoeia>> columns = new ArrayList<>();
        for (int i = 0; i < TYPES.length; i++) {
            columns.add(new ArrayList<>());
        }
        for (EchoesOnomatopoeia word : EchoesOnomatopoeia.values()) {
            columns.get(word.type().ordinal()).add(word);
        }
        return columns.stream().map(List::copyOf).toList();
    }

    private static int[] counts() {
        return COLUMNS.stream().mapToInt(List::size).toArray();
    }

    @Override
    protected void init() {
        theme = HamonThemes.current();
        layout = EchoesWordLayout.of(width, height, counts());
        shown = EchoesWordColors.shown(theme);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // the box follows the mouse when it moves, the arrow keys between
        if (mouseX != lastMouseX || mouseY != lastMouseY) {
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            int[] at = layout.at(mouseX, mouseY);
            cursorColumn = at != null ? at[0] : -1;
            cursorRow = at != null ? at[1] : -1;
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        HamonWindow.inside(graphics, theme, layout.inside());
        int room = layout.boxWidth() - 4;
        for (int column = 0; column < COLUMNS.size(); column++) {
            int center = layout.columnX(column) + layout.columnWidth() / 2;
            String kind = PaperKit.oneLine(font,
                    Component.translatable(EchoesNarration.kindKey(TYPES[column])).getString(), room);
            HamonWindow.text(graphics, font, theme, Component.literal(kind), center - font.width(kind) / 2,
                    layout.headingY(), theme.heading);
            List<EchoesOnomatopoeia> words = COLUMNS.get(column);
            for (int row = 0; row < words.size(); row++) {
                EchoesOnomatopoeia word = words.get(row);
                int y = layout.rowY(row);
                if (column == cursorColumn && row == cursorRow) {
                    int x = layout.boxX(column);
                    graphics.fill(x, y, x + layout.boxWidth(), y + layout.boxHeight(), 0xFF000000 | theme.selectionOutline);
                    graphics.fill(x + 1, y + 1, x + layout.boxWidth() - 1, y + layout.boxHeight() - 1,
                            0xFF000000 | theme.selectionFill);
                }
                String name = PaperKit.oneLine(font, Component.translatable(word.translationKey()).getString(), room);
                int x = center - font.width(name) / 2;
                int color = shown.colors()[word.ordinal()];
                if (shown.heavyKinds()[column]) {
                    heavyShadow(graphics, name, x, layout.textY(row));
                    graphics.drawString(font, name, x, layout.textY(row), 0xFF000000 | color, false);
                }
                else {
                    HamonWindow.text(graphics, font, theme, Component.literal(name), x, layout.textY(row), color);
                }
            }
        }
        HamonWindow.frame(graphics, theme, layout.window());
        HamonWindow.title(graphics, font, title, layout.window());
    }

    /** Black at half a unit (a CJK glyph's pixel) and at a whole one: a deeper drop shadow, not a backing. */
    private void heavyShadow(GuiGraphics graphics, String text, int x, int y) {
        for (float offset : HEAVY_SHADOW) {
            graphics.pose().pushPose();
            graphics.pose().translate(offset, offset, 0);
            graphics.drawString(font, text, x, y, 0xFF000000, false);
            graphics.pose().popPose();
        }
    }

    @Override
    protected void updateNarrationState(NarrationElementOutput output) {
        super.updateNarrationState(output);
        if (cursorColumn >= 0 && cursorRow >= 0) {
            List<EchoesOnomatopoeia> words = COLUMNS.get(cursorColumn);
            NarrationElementOutput word = output.nest();
            word.add(NarratedElementType.TITLE, EchoesNarration.word(words.get(cursorRow)));
            word.add(NarratedElementType.POSITION, EchoesNarration.position(cursorRow, words.size()));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int[] at = layout.at(mouseX, mouseY);
        if (at != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            playClick();
            choose(COLUMNS.get(at[0]).get(at[1]));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean vertical = keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN;
        boolean across = keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT;
        if (vertical || across) {
            if (cursorColumn < 0) {
                cursorColumn = 0;
                cursorRow = 0;
            }
            else if (vertical) {
                int size = COLUMNS.get(cursorColumn).size();
                cursorRow = Math.floorMod(cursorRow + (keyCode == GLFW.GLFW_KEY_DOWN ? 1 : -1), size);
            }
            else {
                cursorColumn = Math.floorMod(cursorColumn + (keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : -1), COLUMNS.size());
                cursorRow = Math.min(cursorRow, COLUMNS.get(cursorColumn).size() - 1);
            }
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && cursorColumn >= 0) {
            playClick();
            choose(COLUMNS.get(cursorColumn).get(cursorRow));
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void playClick() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    private void choose(EchoesOnomatopoeia word) {
        PacketDistributor.sendToServer(new EchoesOnomatopoeiaPayloads.Select(word.id()));
        onClose();
    }
}
