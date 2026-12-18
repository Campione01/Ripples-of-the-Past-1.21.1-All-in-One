package rotp.core.mechanics.jojopose.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import rotp.core.client.ui.ClassicLook;
import rotp.core.core.JojoMod;
import rotp.core.mechanics.jojopose.ClJojoPosePacket;
import rotp.core.mechanics.jojopose.JojoPoseAction;
import rotp.core.mechanics.jojopose.JojoPoseSets.PoseRef;
import rotp.core.mixin.client.screen.ChatScreenSuggestionsAccessor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The pose list beside the chat (official ClientJojoPoseChatUI): a column at the right edge of the chat screen with the
 * poses the worn character may strike, scrolled with the mouse wheel; and the pose key (JojoPoseKey), which opens the
 * same list on its own screen, or ends the pose being held.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class JojoPoseChatUI {
	private static final int GAP = 2;
	// the chat's input box along the bottom
	private static final int CHAT_INPUT_HEIGHT = 16;
	private static final Map<Screen, Column> COLUMNS = new WeakHashMap<>();
	private static final Map<Screen, ClassicColumn> CLASSIC_COLUMNS = new WeakHashMap<>();
	private static final String UP = "\u25B2";
	private static final String DOWN = "\u25BC";

	private JojoPoseChatUI() {}

	@SubscribeEvent
	public static void addPoseList(ScreenEvent.Init.Post event) {
		Screen screen = event.getScreen();
		Minecraft mc = Minecraft.getInstance();
		COLUMNS.remove(screen);
		CLASSIC_COLUMNS.remove(screen);
		if (screen.getClass() != ChatScreen.class || mc.player == null) {
			return;
		}
		List<PoseRef> poses = ClientJojoPoseLoader.posesFor(mc.player);
		if (poses.isEmpty()) {
			return;
		}
		ChatScreen chat = (ChatScreen) screen;
		Runnable afterPress = () -> {
			sendTypedLine(chat);
			if (mc.screen == chat) {
				mc.setScreen(null);
			}
		};
		if (ClassicLook.on()) {
			ClassicColumn classic = ClassicColumn.of(mc, screen, poses, afterPress);
			event.addListener(classic);
			CLASSIC_COLUMNS.put(screen, classic);
			return;
		}
		Column column = new Column(screen, poses, afterPress);
		column.widgets.forEach(event::addListener);
		COLUMNS.put(screen, column);
	}

	// a column holds its screen, so its weak key alone would keep every chat ever opened
	@SubscribeEvent
	public static void forgetClosedScreen(ScreenEvent.Closing event) {
		COLUMNS.remove(event.getScreen());
		CLASSIC_COLUMNS.remove(event.getScreen());
	}

	/** As the official ChatScreenMixin: striking a pose sends what was typed, as Enter would, so the line is not lost. */
	private static void sendTypedLine(ChatScreen chat) {
		for (var child : chat.children()) {
			if (child instanceof EditBox input) {
				chat.handleChatInput(input.getValue(), true);
				return;
			}
		}
	}

	@SubscribeEvent
	public static void scrollPoseList(ScreenEvent.MouseScrolled.Pre event) {
		ClassicColumn classic = CLASSIC_COLUMNS.get(event.getScreen());
		Column column = COLUMNS.get(event.getScreen());
		boolean overClassic = classic != null && classic.isMouseOver(event.getMouseX(), event.getMouseY());
		boolean overColumn = column != null && column.isMouseOver(event.getMouseX(), event.getMouseY());
		if (!overClassic && !overColumn) {
			return;
		}
		event.setCanceled(true);
		if (suggestionsTakeWheel(event.getScreen(), event.getScrollDeltaY())) {
			return;
		}
		if (overClassic) {
			classic.mouseScrolled(event.getMouseX(), event.getMouseY(), event.getScrollDeltaX(), event.getScrollDeltaY());
		}
		else {
			column.scroll(event.getScrollDeltaY());
		}
	}

	/**
	 * As vanilla's ChatScreen#mouseScrolled, which the official ChatScreenMixin hooks after: open command suggestions under
	 * the wheel scroll before the pose list does.
	 */
	static boolean suggestionsTakeWheel(Screen screen, double scrollY) {
		if (!(screen instanceof ChatScreen chat)) {
			return false;
		}
		CommandSuggestions suggestions = ((ChatScreenSuggestionsAccessor) chat).jojo_ripples$commandSuggestions();
		return suggestions != null && suggestions.mouseScrolled(scrollY);
	}

	/** The cue that the column scrolls: vanilla arrows with shadow at its top and bottom, only on the side with more poses. */
	@SubscribeEvent
	public static void drawScrollCue(ScreenEvent.Render.Post event) {
		Column column = COLUMNS.get(event.getScreen());
		if (column == null) {
			return;
		}
		boolean[] cues = scrollCues(column.first, column.shown, column.widgets.size());
		GuiGraphics graphics = event.getGuiGraphics();
		var font = Minecraft.getInstance().font;
		int right = column.x() + JojoPoseWidget.SIZE - 2;
		graphics.pose().pushPose();
		graphics.pose().translate(0, 0, 200);
		if (cues[0]) {
			graphics.drawString(font, UP, right - font.width(UP), column.top() + 2, 0xFFFFFF, true);
		}
		if (cues[1]) {
			graphics.drawString(font, DOWN, right - font.width(DOWN), column.top() + column.shown * (JojoPoseWidget.SIZE + GAP) - GAP - 10,
					0xFFFFFF, true);
		}
		graphics.pose().popPose();
	}

	/** Whether poses are hidden above and below the shown ones: {above, below}. */
	static boolean[] scrollCues(int first, int shown, int total) {
		return new boolean[] { first > 0, first + shown < total };
	}

	@SubscribeEvent
	public static void onPoseKey(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		while (JojoPoseKey.KEY.consumeClick()) {
			if (mc.player == null) {
				continue;
			}
			if (JojoPoseAction.getPose(mc.player) != null) {
				PacketDistributor.sendToServer(ClJojoPosePacket.stop());
			}
			else if (mc.screen == null) {
				mc.setScreen(new JojoPoseScreen());
			}
		}
	}

	/** The poses stacked up from the chat's input box; as many as fit show, the wheel moves through the rest. */
	private static final class Column {
		final Screen screen;
		final List<JojoPoseWidget> widgets = new ArrayList<>();
		final int shown;
		int first;

		Column(Screen screen, List<PoseRef> poses, Runnable afterPress) {
			this.screen = screen;
			for (PoseRef pose : poses) {
				widgets.add(new JojoPoseWidget(0, 0, pose, afterPress));
			}
			int room = (screen.height - CHAT_INPUT_HEIGHT) / (JojoPoseWidget.SIZE + GAP);
			this.shown = Mth.clamp(room, 1, widgets.size());
			layout();
		}

		int x() {
			return screen.width - JojoPoseWidget.SIZE - GAP;
		}

		int top() {
			return screen.height - CHAT_INPUT_HEIGHT - shown * (JojoPoseWidget.SIZE + GAP);
		}

		boolean isMouseOver(double mouseX, double mouseY) {
			return mouseX >= x() && mouseX < x() + JojoPoseWidget.SIZE
					&& mouseY >= top() && mouseY < screen.height - CHAT_INPUT_HEIGHT;
		}

		void scroll(double delta) {
			int moved = Mth.clamp(first - (int) Math.signum(delta), 0, widgets.size() - shown);
			if (moved != first) {
				first = moved;
				layout();
			}
		}

		void layout() {
			for (int i = 0; i < widgets.size(); i++) {
				JojoPoseWidget widget = widgets.get(i);
				int row = i - first;
				widget.visible = row >= 0 && row < shown;
				widget.active = widget.visible;
				widget.setPosition(x(), top() + Math.max(row, 0) * (JojoPoseWidget.SIZE + GAP));
			}
		}
	}

	/**
	 * The classic look's list, as the official 0.4 one (its ScrolleableButtonList in ClientJojoPoseChatUI): 74 wide at the
	 * screen's right edge, a pose every 68 down to the screen's bottom, and vanilla's scroll bar when they do not all fit.
	 */
	static final class ClassicColumn extends ContainerObjectSelectionList<ClassicColumn.Row> {
		static final int WIDTH = 74;
		static final int ROW_HEIGHT = 68;

		private ClassicColumn(Minecraft mc, int x, int height) {
			super(mc, WIDTH, height, 0, ROW_HEIGHT);
			setX(x);
		}

		static ClassicColumn of(Minecraft mc, Screen screen, List<PoseRef> poses, Runnable afterPress) {
			ClassicColumn column = new ClassicColumn(mc, screen.width - WIDTH, screen.height);
			for (PoseRef pose : poses) {
				column.addEntry(new Row(new JojoPoseWidget(0, 0, pose, afterPress)));
			}
			// the official list hangs from the screen's bottom when its poses fit
			int listHeight = column.getMaxPosition() + 4;
			if (listHeight < column.getHeight()) {
				column.setY(screen.height - listHeight);
				column.setHeight(listHeight);
			}
			return column;
		}

		@Override
		public int getRowWidth() {
			return width;
		}

		@Override
		protected int getScrollbarPosition() {
			return getX() + getRowWidth() - 6;
		}

		// the arrow keys move the chat's cursor, not the focus through the poses
		@Override
		public ComponentPath nextFocusPath(FocusNavigationEvent event) {
			return null;
		}

		@Override
		protected void renderListBackground(GuiGraphics guiGraphics) {}

		@Override
		protected void renderListSeparators(GuiGraphics guiGraphics) {}

		static final class Row extends ContainerObjectSelectionList.Entry<Row> {
			private final JojoPoseWidget widget;

			Row(JojoPoseWidget widget) {
				this.widget = widget;
			}

			@Override
			public void render(GuiGraphics guiGraphics, int index, int top, int left, int width, int height,
					int mouseX, int mouseY, boolean hovering, float partialTick) {
				widget.setPosition(left, top);
				widget.render(guiGraphics, mouseX, mouseY, partialTick);
			}

			@Override
			public List<? extends GuiEventListener> children() {
				return List.of(widget);
			}

			@Override
			public List<? extends NarratableEntry> narratables() {
				return List.of(widget);
			}
		}
	}
}
