package rotp.core.client.ui.screen_jojomenu;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.core.api.rps.RpsCheatRegistrations;
import rotp.core.client.ClientProxy;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.network.c2s.ClRPSGameInputPacket;
import rotp.core.network.c2s.ClRPSPickThoughtsPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.impl.npc.rps.RockPaperScissorsGame.Pick;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The match on a paper card: the title, the round and score, the decided rounds (at most five, first to three wins), the
 * picks of this round, the mind-read lines, the three picks, then the cheat. Each has its own band, so nothing overlaps.
 */
public class RockPaperScissorsScreen extends Screen {
    private static final ClientGameState STATE = new ClientGameState();
    private static boolean closingFromServer = false;

    static final int CARD_WIDTH = 248;
    static final int CARD_HEIGHT = 190;
    static final int LINE = 11;
    static final int TITLE_Y = 8;
    static final int SCORE_Y = 20;
    static final int HISTORY_Y = 34;
    static final int HISTORY_ROWS = 5;
    static final int SEPARATOR_Y = HISTORY_Y + HISTORY_ROWS * LINE + 3;
    static final int CURRENT_Y = SEPARATOR_Y + 6;
    static final int THOUGHTS_Y = CURRENT_Y + 12;
    static final int PICKS_Y = THOUGHTS_Y + 2 * LINE + 6;
    static final int CHEAT_Y = PICKS_Y + PaperKit.CONTROL_HEIGHT + 6;
    static final int PICK_GAP = 6;

    private final List<Button> pickButtons = new ArrayList<>();
    private final Map<Pick, Button> pickButtonsByPick = new EnumMap<>(Pick.class);
    @Nullable private Button cheatButton;
    private final HoverTip hoverTip = HoverTip.onPaper();
    private int cardX;
    private int cardY;

    public RockPaperScissorsScreen() {
        super(Component.translatable("jojo.rps.title"));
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
        pickButtons.clear();
        pickButtonsByPick.clear();
        int cardWidth = Math.min(CARD_WIDTH, width - 16);
        cardX = (width - cardWidth) / 2;
        cardY = Math.max(4, (height - CARD_HEIGHT) / 2);
        int centerX = width / 2;
        Pick[] picks = Pick.values();
        int[] widths = new int[picks.length];
        for (int i = 0; i < picks.length; i++) {
            widths[i] = Math.max(56, font.width(pickName(picks[i])) + 12);
        }
        int[] xs = pickRowXs(centerX, widths, PICK_GAP);
        for (int i = 0; i < picks.length; i++) {
            addPickButton(picks[i], xs[i], cardY + PICKS_Y, widths[i]);
        }
        Component cheat = Component.translatable("jojo.rps.cheat_button");
        int cheatWidth = Math.max(84, font.width(cheat) + 12);
        cheatButton = new PaperKit.Action(centerX - cheatWidth / 2, cardY + CHEAT_Y, cheatWidth, PaperKit.CONTROL_HEIGHT,
                cheat, this::sendCheat);
        addRenderableWidget(cheatButton);
    }

    /** The left edges of a row of buttons of these widths with this gap, the row centred on centerX by its whole width. */
    static int[] pickRowXs(int centerX, int[] widths, int gap) {
        int total = gap * Math.max(0, widths.length - 1);
        for (int width : widths) {
            total += width;
        }
        int[] xs = new int[widths.length];
        int x = centerX - total / 2;
        for (int i = 0; i < widths.length; i++) {
            xs[i] = x;
            x += widths[i] + gap;
        }
        return xs;
    }

    /** The decided rounds shown: the last {@link #HISTORY_ROWS}, as the first index into the list. */
    static int firstShownRound(int rows) {
        return Math.max(0, rows - HISTORY_ROWS);
    }

    private void addPickButton(Pick pick, int x, int y, int width) {
        Button button = new PaperKit.Action(x, y, width, PaperKit.CONTROL_HEIGHT, pickName(pick), () -> sendPick(pick));
        pickButtons.add(button);
        pickButtonsByPick.put(pick, button);
        addRenderableWidget(button);
    }

    private void sendPick(Pick pick) {
        if (STATE.active && STATE.playerPick == null) {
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
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(gui, mouseX, mouseY, partialTick);
        gui.blitSprite(PaperKit.WINDOW, cardX, cardY, Math.min(CARD_WIDTH, width - 16), CARD_HEIGHT);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        updateButtonState();
        sendThoughtsIfNeeded(mouseX, mouseY);
        super.render(gui, mouseX, mouseY, partialTick);

        int centerX = width / 2;
        int cardWidth = Math.min(CARD_WIDTH, width - 16);
        centered(gui, title.copy().withStyle(ChatFormatting.BOLD), centerX, cardY + TITLE_Y, PaperKit.INK);
        centered(gui, Component.translatable("jojo.rps.round", Math.max(1, STATE.round)).append("   " + scoreText()),
                centerX, cardY + SCORE_Y, PaperKit.INK_SOFT);

        int rows = Math.min(STATE.playerPicks.size(), STATE.opponentPicks.size());
        if (rows == 0) {
            centered(gui, Component.translatable("jojo.rps.no_resolved_rounds"), centerX,
                    cardY + HISTORY_Y + (HISTORY_ROWS * LINE - 8) / 2, PaperKit.INK_FAINT);
        }
        int first = firstShownRound(rows);
        for (int i = first; i < rows; i++) {
            Pick playerPick = STATE.playerPicks.get(i);
            Pick opponentPick = STATE.opponentPicks.get(i);
            Component result = playerPick.beats(opponentPick)
                    ? Component.translatable("jojo.rps.result.win").withStyle(ChatFormatting.DARK_GREEN)
                    : opponentPick.beats(playerPick)
                            ? Component.translatable("jojo.rps.result.lose").withStyle(ChatFormatting.DARK_RED)
                            : Component.translatable("jojo.rps.result.draw").withStyle(ChatFormatting.DARK_GRAY);
            centered(gui, Component.translatable("jojo.rps.history_row", i + 1, pickName(playerPick), pickName(opponentPick), result),
                    centerX, cardY + HISTORY_Y + (i - first) * LINE, PaperKit.INK);
        }
        gui.fill(cardX + 10, cardY + SEPARATOR_Y, cardX + cardWidth - 10, cardY + SEPARATOR_Y + 1, PaperKit.LINE_SOFT);

        centered(gui, Component.translatable("jojo.rps.current_picks", pickName(STATE.playerPick), pickName(currentOpponentPick())),
                centerX, cardY + CURRENT_Y, PaperKit.INK);
        if (STATE.opponentThoughtsVisible && STATE.opponentThoughtsPick != null) {
            centered(gui, Component.translatable("jojo.rps.opponent_leaning", pickName(STATE.opponentThoughtsPick)),
                    centerX, cardY + THOUGHTS_Y, PaperKit.PENDING);
            centered(gui, Component.translatable("jojo.rps.mind_read_available"), centerX, cardY + THOUGHTS_Y + LINE, PaperKit.PENDING);
        }
        else if (STATE.opponentCanReadThoughts) {
            centered(gui, Component.translatable("jojo.rps.your_thoughts_visible"), centerX, cardY + THOUGHTS_Y, PaperKit.PENDING);
        }
        if (cheatButton != null && cheatButton.visible) {
            hoverTip.offer(cheatButton, mouseX, mouseY, () -> List.of(Component.translatable(cheatHoverKey())));
        }
        hoverTip.render(gui, font, mouseX, mouseY);
    }

    private void centered(GuiGraphics gui, Component text, int centerX, int y, int color) {
        int room = Math.min(CARD_WIDTH, width - 16) - 16;
        String shown = PaperKit.oneLine(font, text.getString(), room);
        Component line = shown.equals(text.getString()) ? text : Component.literal(shown);
        PaperKit.text(gui, font, line, centerX - font.width(line) / 2, y, color);
    }

    /** What the cheat of the player's power does: a Vampire's makes the opponent play Rock, every other reads them. */
    private String cheatHoverKey() {
        if (minecraft != null && minecraft.player != null && currentCheatPower() == PowerClass.PLAYER_POWER) {
            PlayerPower playerPower = PlayerPower.get(minecraft.player);
            if (playerPower != null && RpsCheatRegistrations.findPlayerPower(playerPower).isEmpty()
                    && playerPower.getPowerType() == ModPlayerPowers.VAMPIRISM.get()) {
                return "jojo.rps.cheat_button.force_rock";
            }
        }
        return "jojo.rps.cheat_button.mind_read";
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hoverTip.cancel();
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void updateButtonState() {
        boolean enabled = STATE.active && STATE.playerPick == null;
        for (Button button : pickButtons) {
            button.active = enabled;
        }
        if (cheatButton != null) {
            PowerClass<?> cheatPower = currentCheatPower();
            cheatButton.visible = STATE.active && cheatPower != null;
            cheatButton.active = cheatButton.visible && !STATE.cheatedThisRound;
        }
    }

    private void sendThoughtsIfNeeded(int mouseX, int mouseY) {
        if (!STATE.active || !STATE.opponentCanReadThoughts) {
            return;
        }
        Pick hoveredPick = hoveredPick(mouseX, mouseY);
        if (hoveredPick != STATE.lastSentThoughtsPick) {
            STATE.lastSentThoughtsPick = hoveredPick;
            PacketDistributor.sendToServer(
                    new ClRPSPickThoughtsPacket(
                            STATE.sessionEpoch, hoveredPick));
        }
    }

    @Nullable
    private Pick hoveredPick(int mouseX, int mouseY) {
        for (var entry : pickButtonsByPick.entrySet()) {
            if (entry.getValue().isMouseOver(mouseX, mouseY)) {
                return entry.getKey();
            }
        }
        return null;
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
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && STATE.active) {
            PacketDistributor.sendToServer(ClRPSGameInputPacket.quitGame());
            STATE.active = false;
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
