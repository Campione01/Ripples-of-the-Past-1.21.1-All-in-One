package rotp.core.client.ui.screen_jojomenu;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.core.api.rps.RpsCheatRegistrations;
import rotp.core.client.ClientProxy;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mixin.client.screen.ChatScreenSuggestionsAccessor;
import rotp.core.network.c2s.ClRPSGameInputPacket;
import rotp.core.network.c2s.ClRPSPickThoughtsPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.impl.npc.rps.RockPaperScissorsGame;
import rotp.core.impl.npc.rps.RockPaperScissorsGame.Pick;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The match in its 1.16 window (rock_paper_scissors.png) over the chat, as 1.16 drew it: the decided rounds' picks
 * with a mark for who won each, the three picks to press, the opponent's thought bubble, the score, and the cheat
 * button with the power's icon. The round stands over the window; the chat line stays open below, and each round's
 * result comes into the chat.
 */
public class RockPaperScissorsScreen extends ChatScreen {
    public static final ResourceLocation WINDOW = JojoMod.resLoc("textures/gui/rock_paper_scissors.png");
    private static final ClientGameState STATE = new ClientGameState();
    private static boolean closingFromServer = false;

    static final int WIDTH = 173;
    static final int HEIGHT = 129;
    static final int ROW = 18;
    static final int FIRST_ROW_Y = 26;
    // a round is played with at most this many decided rounds over it, as 1.16's window has room for
    static final int HISTORY_ROWS = 2 * (RockPaperScissorsGame.WINS_NEEDED - 1);
    static final int PICKS_X = 7;
    static final int MY_PICK_X = 66;
    static final int MARK_X = 84;
    static final int THEIR_PICK_X = 101;
    static final int BUBBLE_X = 121;
    static final int CHEAT_Y = 10;
    private static final int BUTTON = 18;
    private static final int ICON = 16;
    private static final int MARK = 15;
    private static final int THINKING_U = 102;
    private static final int ROUND_ABOVE = 12;
    private static final int THOUGHTS_BELOW = 4;
    private static final int THOUGHTS_COLOR = 0xFFFFAA00;
    // over the chat's lines (z 50), which ChatScreen draws after the window; 1.16 drew the chat under every screen
    private static final int WINDOW_Z = 100;

    @Nullable private Button cheatButton;
    @Nullable private Pick pickClicked;
    // the pick the arrow keys chose while the chat line is empty: the picks are drawn, not buttons Tab could reach
    @Nullable private Pick keyPick;
    private int windowX;
    private int windowY;

    public RockPaperScissorsScreen() {
        super("");
    }

    public static void open(int opponentId, List<Pick> playerPicks,
            List<Pick> opponentPicks, int round, long sessionEpoch) {
        STATE.enter(opponentId, playerPicks, opponentPicks, round,
                sessionEpoch);
        ClientProxy.openScreen(new RockPaperScissorsScreen());
    }

    public static void open() {
        open(-1, List.of(), List.of(), 1, 0L);
    }

    public static void updateState(List<Pick> playerPicks, List<Pick> opponentPicks, int round) {
        STATE.update(playerPicks, opponentPicks, round);
        Screen screen = Minecraft.getInstance().screen;
        if (!(screen instanceof RockPaperScissorsScreen)) {
            ClientProxy.openScreen(new RockPaperScissorsScreen());
        }
    }

    public static void setPick(boolean opponentPick, @Nullable Pick pick) {
        if (opponentPick) {
            STATE.opponentPick = pick;
        }
        else {
            STATE.playerPick = pick;
        }
    }

    public static void setMindRead(int opponentId) {
        if (STATE.opponentId == opponentId || STATE.opponentId < 0) {
            STATE.opponentCanReadThoughts = true;
            STATE.lastSentThoughtsPick = null;
        }
    }

    public static void applyOpponentThoughts(boolean visible, @Nullable Pick pick) {
        STATE.opponentThoughtsVisible = visible;
        STATE.opponentThoughtsPick = pick;
    }

    public static void gameOver(boolean playerWon) {
        STATE.active = false;
        STATE.playerWon = playerWon;
        ClientProxy.setOverlayMessage(Component.translatable(playerWon ? "jojo.rps.won" : "jojo.rps.lost"), false);
        closeFromServer();
    }

    public static void closeFromServer() {
        closingFromServer = true;
        try {
            if (Minecraft.getInstance().screen instanceof RockPaperScissorsScreen) {
                ClientProxy.openScreen(null);
            }
        }
        finally {
            closingFromServer = false;
        }
        STATE.reset();
    }

    @Override
    protected void init() {
        super.init();
        windowX = (width - WIDTH) / 2;
        windowY = (height - HEIGHT) / 2;
        cheatButton = addWidget(Button.builder(Component.empty(), button -> sendCheat())
                .bounds(windowX + WIDTH - 25, windowY + CHEAT_Y, 20, 20).build());
    }

    /** The decided rounds the window shows: the last {@link #HISTORY_ROWS}, as the first index into the list. */
    static int firstShownRound(int rows) {
        return Math.max(0, rows - HISTORY_ROWS);
    }

    /** The pick whose 18 pixel button is under the mouse, in the row that starts at this corner; none between them. */
    @Nullable
    static Pick pickAt(int x0, int y0, int mouseX, int mouseY) {
        if (mouseY < y0 || mouseY >= y0 + BUTTON || mouseX < x0) {
            return null;
        }
        int index = (mouseX - x0) / BUTTON;
        return index < Pick.values().length ? Pick.values()[index] : null;
    }

    /** Left and Right step through the picks, round the row; null for any other key. */
    @Nullable
    static Pick keyStep(@Nullable Pick current, int keyCode) {
        int step = keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 0;
        if (step == 0) {
            return null;
        }
        Pick[] picks = Pick.values();
        if (current == null) {
            return step > 0 ? picks[0] : picks[picks.length - 1];
        }
        return picks[Math.floorMod(current.ordinal() + step, picks.length)];
    }

    /** Whether the point is on the window, which lies over the chat's lines. */
    static boolean onWindow(int windowX, int windowY, double mouseX, double mouseY) {
        return mouseX >= windowX && mouseX < windowX + WIDTH && mouseY >= windowY && mouseY < windowY + HEIGHT;
    }

    /** The pick's icon in rock_paper_scissors.png; the player's row at v 129, the opponent's at v 145. */
    static int iconU(@Nullable Pick pick) {
        if (pick == null) {
            return THINKING_U;
        }
        return switch (pick) {
            case ROCK -> 54;
            case PAPER -> 70;
            case SCISSORS -> 86;
        };
    }

    private int shownRows() {
        int rows = Math.min(STATE.playerPicks.size(), STATE.opponentPicks.size());
        return rows - firstShownRound(rows);
    }

    private int currentRowY() {
        return windowY + FIRST_ROW_Y + shownRows() * ROW;
    }

    private boolean picking() {
        return STATE.active && STATE.playerPick == null;
    }

    @Nullable
    private Pick hoveredPick(int mouseX, int mouseY) {
        return picking() ? pickAt(windowX + PICKS_X, currentRowY() - 1, mouseX, mouseY) : null;
    }

    private void sendPick(Pick pick) {
        if (picking()) {
            STATE.playerPick = pick;
            PacketDistributor.sendToServer(ClRPSGameInputPacket.pick(pick));
        }
    }

    private void sendCheat() {
        PowerClass<?> cheatPower = currentCheatPower();
        if (STATE.active && cheatPower != null && !STATE.cheatedThisRound) {
            STATE.cheatedThisRound = true;
            PacketDistributor.sendToServer(ClRPSGameInputPacket.cheat(
                    cheatPower, STATE.sessionEpoch));
        }
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        updateCheatButton();
        sendThoughtsIfNeeded(mouseX, mouseY);
        gui.pose().pushPose();
        gui.pose().translate(0, 0, WINDOW_Z);
        gui.drawCenteredString(font, Component.translatable("jojo.rps.round", Math.max(1, STATE.round)),
                width / 2, windowY - ROUND_ABOVE, 0xFFFFFF);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        gui.blit(WINDOW, windowX, windowY, 0, 0, WIDTH, HEIGHT);
        renderRounds(gui, mouseX, mouseY);
        RenderSystem.disableBlend();
        gui.drawString(font, scoreText(), windowX + 78, windowY + 117, 0xFFFFFF);
        if (STATE.opponentCanReadThoughts) {
            gui.drawCenteredString(font, Component.translatable("jojo.rps.your_thoughts_visible"), width / 2,
                    windowY + HEIGHT + THOUGHTS_BELOW, THOUGHTS_COLOR);
        }
        gui.pose().popPose();
        super.render(gui, mouseX, mouseY, partialTick);
        gui.pose().pushPose();
        gui.pose().translate(0, 0, WINDOW_Z);
        renderCheat(gui, mouseX, mouseY, partialTick);
        gui.pose().popPose();
        renderTooltip(gui, mouseX, mouseY);
    }

    private void renderRounds(GuiGraphics gui, int mouseX, int mouseY) {
        int rows = Math.min(STATE.playerPicks.size(), STATE.opponentPicks.size());
        int y = windowY + FIRST_ROW_Y;
        for (int i = firstShownRound(rows); i < rows; i++) {
            Pick mine = STATE.playerPicks.get(i);
            Pick theirs = STATE.opponentPicks.get(i);
            gui.blit(WINDOW, windowX + MY_PICK_X, y, iconU(mine), HEIGHT, ICON, ICON);
            gui.blit(WINDOW, windowX + THEIR_PICK_X, y, iconU(theirs), HEIGHT + ICON, ICON, ICON);
            if (mine.beats(theirs)) {
                gui.blit(WINDOW, windowX + MARK_X, y, MARK, HEIGHT + BUTTON, MARK, MARK);
            }
            else if (theirs.beats(mine)) {
                gui.blit(WINDOW, windowX + MARK_X, y, 0, HEIGHT + BUTTON, MARK, MARK);
            }
            y += ROW;
        }
        if (picking()) {
            Pick hovered = hoveredPick(mouseX, mouseY);
            Pick lit = hovered != null ? hovered : keyPick;
            for (Pick pick : Pick.values()) {
                int x = windowX + PICKS_X + pick.ordinal() * BUTTON;
                int u = pickClicked != null ? (pick == pickClicked ? BUTTON : 0) : pick == lit ? 2 * BUTTON : 0;
                gui.blit(WINDOW, x, y - 1, u, HEIGHT, BUTTON, BUTTON);
                gui.blit(WINDOW, x + 1, y, iconU(pick), HEIGHT, ICON, ICON);
            }
        }
        else if (STATE.playerPick != null) {
            gui.blit(WINDOW, windowX + MY_PICK_X, y, iconU(STATE.playerPick), HEIGHT, ICON, ICON);
        }
        if (STATE.opponentPick != null) {
            gui.blit(WINDOW, windowX + THEIR_PICK_X, y, iconU(STATE.opponentPick), HEIGHT + ICON, ICON, ICON);
        }
        gui.blit(WINDOW, windowX + BUBBLE_X, y - 15, WIDTH, 0, 24, 26);
        gui.blit(WINDOW, windowX + BUBBLE_X + 7, y - 14, iconU(currentOpponentPick()), HEIGHT + ICON, ICON, ICON);
    }

    private void renderCheat(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        if (cheatButton == null || !cheatButton.visible || minecraft == null || minecraft.player == null) {
            return;
        }
        cheatButton.render(gui, mouseX, mouseY, partialTick);
        GuiIcon icon = currentCheatPower() == PowerClass.STAND
                ? PowerHud.getStandIcon(StandPower.get(minecraft.player))
                : PowerHud.getPowerIcon(PlayerPower.get(minecraft.player).getPowerType());
        if (icon != null) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            icon.render(gui.pose(), cheatButton.getX() + 2, cheatButton.getY() + 2, ICON, ICON, 0xFFFFFFFF);
            RenderSystem.disableBlend();
        }
    }

    private void renderTooltip(GuiGraphics gui, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>(2);
        Pick hovered = hoveredPick(mouseX, mouseY);
        int rows = Math.min(STATE.playerPicks.size(), STATE.opponentPicks.size());
        int first = firstShownRound(rows);
        int row = mouseY - (windowY + FIRST_ROW_Y);
        boolean onPicks = mouseX >= windowX + MY_PICK_X && mouseX < windowX + THEIR_PICK_X + ICON && row >= 0;
        if (hovered != null) {
            lines.add(pickName(hovered));
        }
        else if (cheatButton != null && cheatButton.visible && cheatButton.isMouseOver(mouseX, mouseY)) {
            lines.add(Component.translatable("jojo.rps.cheat_button"));
            lines.add(Component.translatable(cheatHoverKey()).withStyle(ChatFormatting.GRAY));
        }
        else if (onPicks && row / ROW < rows - first) {
            int round = first + row / ROW;
            Pick mine = STATE.playerPicks.get(round);
            Pick theirs = STATE.opponentPicks.get(round);
            Component result = mine.beats(theirs)
                    ? Component.translatable("jojo.rps.result.win").withStyle(ChatFormatting.GREEN)
                    : Component.translatable("jojo.rps.result.lose").withStyle(ChatFormatting.RED);
            lines.add(Component.translatable("jojo.rps.history_row", round + 1, pickName(mine), pickName(theirs),
                    result));
        }
        else if (onPicks && row / ROW == rows - first) {
            lines.add(Component.translatable("jojo.rps.current_picks", pickName(STATE.playerPick),
                    pickName(currentOpponentPick())));
        }
        else if (STATE.opponentThoughtsVisible && STATE.opponentThoughtsPick != null && overBubble(mouseX, mouseY)) {
            lines.add(Component.translatable("jojo.rps.opponent_leaning", pickName(STATE.opponentThoughtsPick)));
            lines.add(Component.translatable("jojo.rps.mind_read_available").withStyle(ChatFormatting.GRAY));
        }
        if (!lines.isEmpty()) {
            gui.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    private boolean overBubble(int mouseX, int mouseY) {
        int top = currentRowY() - 15;
        return mouseX >= windowX + BUBBLE_X && mouseX < windowX + BUBBLE_X + 24 && mouseY >= top && mouseY < top + 26;
    }

    /** What the cheat of the player's power does: a Vampire's makes the opponent play Rock, every other reads them. */
    private String cheatHoverKey() {
        if (minecraft != null && minecraft.player != null && currentCheatPower() == PowerClass.PLAYER_POWER) {
            PlayerPower power = PlayerPower.get(minecraft.player);
            if (power != null && RpsCheatRegistrations.findPlayerPower(power).isEmpty()
                    && power.getPowerType() == ModPlayerPowers.VAMPIRISM.get()) {
                return "jojo.rps.cheat_button.force_rock";
            }
        }
        return "jojo.rps.cheat_button.mind_read";
    }

    // 1.16: a pick is made when the button pressed is the one released over
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // a click on the window is the window's, never a chat link's under it; only the command suggestions lie over it
        if (!onWindow(windowX, windowY, mouseX, mouseY)) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (((ChatScreenSuggestionsAccessor) this).jojo_ripples$commandSuggestions().mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        Pick pick = button == 0 ? hoveredPick((int) mouseX, (int) mouseY) : null;
        if (pick != null) {
            pickClicked = pick;
        }
        else if (cheatButton != null) {
            cheatButton.mouseClicked(mouseX, mouseY, button);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseReleased(mouseX, mouseY, button);
        }
        Pick clicked = pickClicked;
        pickClicked = null;
        if (clicked != null && clicked == hoveredPick((int) mouseX, (int) mouseY)) {
            sendPick(clicked);
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void updateCheatButton() {
        if (!picking()) {
            keyPick = null;
        }
        if (cheatButton != null) {
            PowerClass<?> cheatPower = currentCheatPower();
            cheatButton.visible = STATE.active && cheatPower != null;
            cheatButton.active = cheatButton.visible && !STATE.cheatedThisRound;
            cheatButton.setY(windowY + CHEAT_Y + shownRows() * ROW);
        }
    }

    private void sendThoughtsIfNeeded(int mouseX, int mouseY) {
        if (!STATE.active || !STATE.opponentCanReadThoughts) {
            return;
        }
        Pick hovered = hoveredPick(mouseX, mouseY);
        Pick thought = pickClicked != null ? pickClicked : hovered != null ? hovered : keyPick;
        if (thought != STATE.lastSentThoughtsPick) {
            STATE.lastSentThoughtsPick = thought;
            PacketDistributor.sendToServer(
                    new ClRPSPickThoughtsPacket(
                            STATE.sessionEpoch, thought));
        }
    }

    @Nullable
    private PowerClass<?> currentCheatPower() {
        if (minecraft == null || minecraft.player == null) {
            return null;
        }
        StandPower standPower = StandPower.get(minecraft.player);
        if (RpsCheatRegistrations.find(standPower).isPresent()) {
            return PowerClass.STAND;
        }
        PlayerPower playerPower = PlayerPower.get(minecraft.player);
        if (playerPower == null || !playerPower.hasPower()) {
            return null;
        }
        if (RpsCheatRegistrations.findPlayerPower(playerPower).isPresent()
                || playerPower.getPowerType() == ModPlayerPowers.HAMON.get()
                || playerPower.getPowerType() == ModPlayerPowers.VAMPIRISM.get()) {
            return PowerClass.PLAYER_POWER;
        }
        return null;
    }

    @Nullable
    private Pick currentOpponentPick() {
        return STATE.opponentPick != null ? STATE.opponentPick : STATE.opponentThoughtsPick;
    }

    private String scoreText() {
        int playerWins = 0;
        int opponentWins = 0;
        int rows = Math.min(STATE.playerPicks.size(), STATE.opponentPicks.size());
        for (int i = 0; i < rows; i++) {
            Pick playerPick = STATE.playerPicks.get(i);
            Pick opponentPick = STATE.opponentPicks.get(i);
            if (playerPick.beats(opponentPick)) {
                playerWins++;
            }
            else if (opponentPick.beats(playerPick)) {
                opponentWins++;
            }
        }
        return playerWins + " - " + opponentWins;
    }

    private static Component pickName(@Nullable Pick pick) {
        if (pick == null) {
            return Component.literal("?");
        }
        return switch (pick) {
            case ROCK -> Component.translatable("jojo.rps.rock");
            case PAPER -> Component.translatable("jojo.rps.paper");
            case SCISSORS -> Component.translatable("jojo.rps.scissors");
        };
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 1.16: Escape leaves the match, even with the chat's suggestions open
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        boolean enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
        // with the chat line empty, Left and Right choose a pick and Enter makes it
        if (picking() && input.getValue().isEmpty()) {
            Pick stepped = keyStep(keyPick, keyCode);
            if (stepped != null) {
                keyPick = stepped;
                if (minecraft != null) {
                    minecraft.getNarrator().sayNow(pickName(stepped));
                }
                return true;
            }
            if (enter && keyPick != null) {
                sendPick(keyPick);
                keyPick = null;
                return true;
            }
        }
        // 1.16: Enter sends the chat line and the match stays open
        if (enter) {
            handleChatInput(input.getValue(), true);
            if (minecraft != null) {
                // as a chat screen opened anew: Up brings back the line just sent
                moveInHistory(minecraft.gui.getChat().getRecentChat().size());
                minecraft.gui.getChat().resetChatScroll();
            }
            input.setValue("");
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (!closingFromServer && STATE.active) {
            PacketDistributor.sendToServer(ClRPSGameInputPacket.quitGame());
        }
        STATE.reset();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static class ClientGameState {
        private boolean active = false;
        private int opponentId = -1;
        private long sessionEpoch;
        private int round = 1;
        private List<Pick> playerPicks = List.of();
        private List<Pick> opponentPicks = List.of();
        @Nullable private Pick playerPick;
        @Nullable private Pick opponentPick;
        private boolean opponentCanReadThoughts = false;
        private boolean opponentThoughtsVisible = false;
        @Nullable private Pick opponentThoughtsPick;
        @Nullable private Boolean playerWon;
        private boolean cheatedThisRound = false;
        @Nullable private Pick lastSentThoughtsPick;

        private void enter(int opponentId, List<Pick> playerPicks,
                List<Pick> opponentPicks, int round, long sessionEpoch) {
            this.active = true;
            this.opponentId = opponentId;
            this.sessionEpoch = sessionEpoch;
            update(playerPicks, opponentPicks, round);
            this.playerWon = null;
        }

        private void update(List<Pick> playerPicks, List<Pick> opponentPicks, int round) {
            this.active = true;
            this.round = round;
            this.playerPicks = List.copyOf(playerPicks);
            this.opponentPicks = List.copyOf(opponentPicks);
            this.playerPick = null;
            this.opponentPick = null;
            this.opponentCanReadThoughts = false;
            this.opponentThoughtsVisible = false;
            this.opponentThoughtsPick = null;
            this.cheatedThisRound = false;
            this.lastSentThoughtsPick = null;
        }

        private void reset() {
            this.active = false;
            this.opponentId = -1;
            this.sessionEpoch = 0L;
            this.round = 1;
            this.playerPicks = List.of();
            this.opponentPicks = List.of();
            this.playerPick = null;
            this.opponentPick = null;
            this.opponentCanReadThoughts = false;
            this.opponentThoughtsVisible = false;
            this.opponentThoughtsPick = null;
            this.playerWon = null;
            this.cheatedThisRound = false;
            this.lastSentThoughtsPick = null;
        }
    }
}
