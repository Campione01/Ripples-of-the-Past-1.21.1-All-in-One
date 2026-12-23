package rotp.core.config.client.screen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;

import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrame;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudLayoutHistory;
import rotp.core.client.ui.hud_layout.HudLayoutPreviews;
import rotp.core.client.ui.hud_layout.HudLayoutText;
import rotp.core.client.ui.hud_layout.HudPlacementMath;
import rotp.core.client.ui.hud_layout.HudPreview;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSnapping;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.ClientModSettings.HudLayoutSettings;
import rotp.core.config.client.ClientModSettings.HudPlacement;
import rotp.core.config.client.screen.ConfigControls.PaperAction;
import rotp.core.util.mod.LogOnce;

/**
 * The HUD layout editor, over the running game in first person with the HUD on. The HUD draws from a draft of the layout
 * while it is open: what shows now is the real element, in a thin frame; what does not is drawn with sample values in a
 * dotted one. Drag moves (snapping unless Alt is held), the wheel or a corner sizes; Done, Enter and Esc save the draft,
 * Cancel drops it. With one element to edit only that one is framed; the others stay in sight to snap to.
 */
public final class HudLayoutEditScreen extends Screen {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final String TEXT = "jojo_ripples.hud_layout.";
	private static final int LIVE_FRAME = 0x59FFFFFF;
	private static final int PREVIEW_FRAME = 0xB3FFFFFF;
	private static final int HOVER_FRAME = 0xB3FFFFFF;
	private static final int SELECTED_FRAME = 0xFFFFFFFF;
	private static final int OVERLAP_FRAME = 0xFFE04040;
	private static final int GUIDE = 0x80FFFFFF;
	private static final int LABEL = 0xFFFFFFFF;
	private static final int HINT = 0xE0E0E0E0;
	private static final int HANDLE = 4;
	private static final int HANDLE_REACH = 3;
	private static final int MARGIN = 4;
	private static final int GAP = 2;
	private static final int NUDGE = 1;
	private static final int NUDGE_FAR = 10;
	private static final long MERGE_MILLIS = 1000;
	private static final long SCALE_LABEL_MILLIS = 1000;
	private static final long STATUS_MILLIS = 6000;
	// above the previews' items (vanilla draws them about 150 to 250 up), under the hover box's 400
	private static final float FRAMES_Z = 300F;
	private static final float TOOLBAR_Z = 350F;
	private static final Set<String> FAILED_PREVIEWS = new HashSet<>();

	private final HudLayoutScreen list;
	@Nullable private final String focusId;
	private final Map<String, HudPlacement> draft;
	private final HudLayoutHistory history = new HudLayoutHistory();
	private final HoverTip hoverTip = HoverTip.onPaper();
	private boolean started;
	private boolean restored;
	private CameraType cameraBefore = CameraType.FIRST_PERSON;
	private boolean hideGuiBefore;
	private boolean showAll;
	@Nullable private String selected;
	@Nullable private String hovered;
	private List<Shown> shown = List.of();
	// a reset or an undo moves elements this screen sees again only at the next frame: input that starts from where they are
	// waits for it
	private boolean relayout;
	@Nullable private Drag drag;
	private int guideX = -1;
	private int guideY = -1;
	@Nullable private String scaling;
	private long scalingUntil;
	@Nullable private String lastMerge;
	private long lastMergeAt;
	@Nullable private Component status;
	private long statusUntil;
	private PaperAction doneButton;
	private PaperAction cancelButton;
	private PaperAction resetButton;
	@Nullable private PaperAction allButton;
	private int toolbarX;
	private int toolbarRight;
	private int toolbarY;

	/** An element on the screen this frame: its own drawing ({@code live}), or the editor's preview of it. */
	private record Shown(HudSpec spec, HudBox box, boolean live) {}

	/** A drag in hand: a move keeps the grab point; a corner sizes from the opposite corner. */
	private static final class Drag {
		final String id;
		final boolean corner;
		final double grabX;
		final double grabY;
		final HudBox startBox;
		final HudBox baseBox;
		final boolean right;
		final boolean bottom;
		boolean recorded;

		Drag(String id, boolean corner, double grabX, double grabY, HudBox startBox, HudBox baseBox, boolean right, boolean bottom) {
			this.id = id;
			this.corner = corner;
			this.grabX = grabX;
			this.grabY = grabY;
			this.startBox = startBox;
			this.baseBox = baseBox;
			this.right = right;
			this.bottom = bottom;
		}
	}

	/** {@code focusId}: the one element to edit, or null for all of them. */
	public HudLayoutEditScreen(HudLayoutScreen list, @Nullable String focusId) {
		super(Component.translatable(TEXT + "title"));
		this.list = list;
		this.focusId = focusId;
		this.selected = focusId;
		this.draft = ClientModSettings.getSettingsReadOnly().hudLayout.copyElements();
	}

	@Override
	protected void init() {
		if (!started) {
			started = true;
			Options options = minecraft.options;
			cameraBefore = options.getCameraType();
			hideGuiBefore = options.hideGui;
			options.setCameraType(CameraType.FIRST_PERSON);
			options.hideGui = false;
			HudLayout.beginEdit(draft);
		}
		doneButton = addRenderableWidget(toolbarButton(CommonComponents.GUI_DONE, button -> done()));
		cancelButton = addRenderableWidget(toolbarButton(CommonComponents.GUI_CANCEL, button -> cancel()));
		resetButton = addRenderableWidget(toolbarButton(Component.translatable(TEXT + "reset"), button -> resetSelected()));
		allButton = focusId == null ? addRenderableWidget(toolbarButton(Component.translatable(TEXT + "all"), button -> {
			showAll = !showAll;
			button.setPressed(showAll);
		})) : null;
		if (allButton != null) {
			allButton.setPressed(showAll);
		}
	}

	private PaperAction toolbarButton(Component text, Consumer<PaperAction> press) {
		return new PaperAction(0, 0, Math.max(40, font.width(text) + 12), PaperUi.CONTROL_HEIGHT, text, press);
	}

	// the camera, F1 and the HUD's own layout come back however the editor goes: Done, Cancel, or a lost connection
	@Override
	public void removed() {
		if (started && !restored) {
			restored = true;
			minecraft.options.setCameraType(cameraBefore);
			minecraft.options.hideGui = hideGuiBefore;
			HudLayout.endEdit();
		}
	}

	private void done() {
		Map<String, HudPlacement> saved = HudLayoutHistory.copy(draft);
		ClientModSettings settings = ClientModSettings.getInstance();
		if (settings != null && !settings.tryEditSettings(edit -> edit.hudLayout.elements = HudLayoutHistory.copy(saved))) {
			status = Component.translatable(TEXT + "save_failed");
			statusUntil = Util.getMillis() + STATUS_MILLIS;
			return;
		}
		minecraft.setScreen(list);
	}

	private void cancel() {
		minecraft.setScreen(list);
	}

	@Override
	public void onClose() {
		done();
	}

	@Override
	public boolean isPauseScreen() {
		return true;
	}

	// the game itself is the background: no dimming, no blur
	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
	}

	// what is on the screen

	private boolean selectable(Shown element) {
		return focusId == null || focusId.equals(element.spec().id());
	}

	@Nullable
	private Shown find(@Nullable String id) {
		if (id == null) {
			return null;
		}
		for (Shown element : shown) {
			if (element.spec().id().equals(id)) {
				return element;
			}
		}
		return null;
	}

	/** The selectable element under the pointer; of nested ones, the smallest. */
	@Nullable
	private Shown hit(double mouseX, double mouseY) {
		Shown best = null;
		for (Shown element : shown) {
			if (selectable(element) && element.box().contains(mouseX, mouseY)
					&& (best == null || area(element.box()) < area(best.box()))) {
				best = element;
			}
		}
		return best;
	}

	private static long area(HudBox box) {
		return (long) box.w() * box.h();
	}

	/** The selected element's corner handle under the pointer, as {right, bottom}; null for none. */
	@Nullable
	private boolean[] cornerAt(double mouseX, double mouseY) {
		Shown element = find(selected);
		if (element == null || !element.spec().scalable()) {
			return null;
		}
		HudBox box = element.box();
		for (int corner = 0; corner < 4; corner++) {
			boolean right = (corner & 1) != 0;
			boolean bottom = (corner & 2) != 0;
			int cornerX = right ? box.right() : box.x();
			int cornerY = bottom ? box.bottom() : box.y();
			if (Math.abs(mouseX - cornerX) <= HANDLE_REACH && Math.abs(mouseY - cornerY) <= HANDLE_REACH) {
				return new boolean[] {right, bottom};
			}
		}
		return null;
	}

	/** Whether the editor draws this element itself: it does not show now, and the mode wants it. */
	private boolean wantsPreview(HudSpec spec) {
		String id = spec.id();
		if (focusId != null) {
			return id.equals(focusId);
		}
		if (id.equals(selected)) {
			return true;
		}
		if (!showAll && !relevant(spec)) {
			return false;
		}
		// the XP slot holds one bar: the others show there only when edited alone, or once moved out of it
		return spec.xpSlot() == 0 || HudLayout.moved(id);
	}

	private static boolean relevant(HudSpec spec) {
		try {
			return spec.relevant();
		}
		catch (RuntimeException exception) {
			LogOnce.warn(LOGGER, spec.id(), "HUD element {} failed to say whether it is relevant", spec.id(), exception);
			return false;
		}
	}

	/** Elements whose boxes share a pixel, where the player placed at least one of the two. */
	private Set<String> overlapping() {
		Set<String> found = new HashSet<>();
		for (int i = 0; i < shown.size(); i++) {
			for (int j = i + 1; j < shown.size(); j++) {
				Shown first = shown.get(i);
				Shown second = shown.get(j);
				if (first.box().overlaps(second.box())
						&& (HudLayout.moved(first.spec().id()) || HudLayout.moved(second.spec().id()))) {
					found.add(first.spec().id());
					found.add(second.spec().id());
				}
			}
		}
		return found;
	}

	private List<Component> overlapNames(Shown element) {
		List<Component> names = new ArrayList<>();
		for (Shown other : shown) {
			if (other != element && other.box().overlaps(element.box())) {
				names.add(HudLayoutText.name(other.spec()));
			}
		}
		return names;
	}

	// drawing

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		HudFrame frame = HudLayout.frame();
		List<HudSpec> specs = HudLayoutRows.ordered(HudLayout.specs());
		Set<String> live = new HashSet<>();
		Set<String> previews = new LinkedHashSet<>();
		for (HudSpec spec : specs) {
			if (HudLayout.drawnThisFrame(spec.id())) {
				live.add(spec.id());
			}
			else if (wantsPreview(spec)) {
				previews.add(spec.id());
			}
		}
		HudLayout.setPreviewed(previews);
		List<Shown> now = new ArrayList<>();
		for (HudSpec spec : specs) {
			HudBox box = live.contains(spec.id()) ? HudLayout.screenBox(spec.id())
					: previews.contains(spec.id()) ? drawPreview(graphics, frame, spec) : null;
			if (box != null && !box.isEmpty()) {
				now.add(new Shown(spec, box, live.contains(spec.id())));
			}
		}
		shown = now;
		relayout = false;
		if (selected != null && focusId == null && find(selected) == null && drag == null) {
			selected = null;
		}
		Shown hover = drag != null ? find(drag.id) : hit(mouseX, mouseY);
		hovered = hover != null ? hover.spec().id() : null;

		graphics.pose().pushPose();
		graphics.pose().translate(0F, 0F, FRAMES_Z);
		renderGuides(graphics);
		Set<String> overlaps = overlapping();
		renderFrames(graphics, overlaps);
		renderLabels(graphics);
		placeToolbar();
		renderHint(graphics);
		graphics.pose().popPose();

		graphics.pose().pushPose();
		graphics.pose().translate(0F, 0F, TOOLBAR_Z);
		super.render(graphics, mouseX, mouseY, partialTick);
		graphics.pose().popPose();

		if (drag == null && hover != null) {
			Shown target = hover;
			boolean red = overlaps.contains(target.spec().id());
			hoverTip.offer(target.spec().id(), target.box().x(), target.box().y(), target.box().w(), target.box().h(), mouseX, mouseY,
					() -> hoverLines(target, red));
		}
		if (allButton != null) {
			hoverTip.offer(allButton, mouseX, mouseY, () -> List.of(Component.translatable(TEXT + "all.hint")));
		}
		hoverTip.render(graphics, font, mouseX, mouseY);
	}

	private List<Component> hoverLines(Shown element, boolean red) {
		List<Component> lines = new ArrayList<>();
		if (red) {
			List<Component> names = overlapNames(element);
			if (!names.isEmpty()) {
				MutableComponent joined = Component.empty();
				for (int i = 0; i < names.size(); i++) {
					if (i > 0) {
						joined.append(", ");
					}
					joined.append(names.get(i));
				}
				lines.add(Component.translatable(TEXT + "hint.overlap", joined));
			}
		}
		Component hint = HudLayoutText.hint(element.spec());
		if (hint != null) {
			lines.add(hint);
		}
		return lines;
	}

	/** The element with its sample values, through the same placement its own drawing uses; where it went, or null. */
	@Nullable
	private HudBox drawPreview(GuiGraphics graphics, HudFrame frame, HudSpec spec) {
		try {
			HudBox box = spec.box(frame);
			if (box.isEmpty()) {
				return null;
			}
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			try (Placement placement = HudLayout.place(graphics, spec.id(), box)) {
				if (!placement.shown()) {
					return null;
				}
				HudPreview preview = spec.preview();
				if (preview != null) {
					preview.render(graphics, frame, box);
				}
				else {
					HudLayoutPreviews.namedBox(graphics, box, HudLayoutText.name(spec));
				}
				return placement.screenBox();
			}
			finally {
				RenderSystem.disableBlend();
			}
		}
		catch (RuntimeException exception) {
			if (FAILED_PREVIEWS.add(spec.id())) {
				LOGGER.error("The HUD layout editor could not draw a preview of {}", spec.id(), exception);
			}
			return null;
		}
	}

	private void renderGuides(GuiGraphics graphics) {
		if (drag == null || drag.corner) {
			return;
		}
		if (guideX >= 0) {
			graphics.fill(guideX, 0, guideX + 1, height, GUIDE);
		}
		if (guideY >= 0) {
			graphics.fill(0, guideY, width, guideY + 1, GUIDE);
		}
	}

	private void renderFrames(GuiGraphics graphics, Set<String> overlaps) {
		Shown chosen = null;
		for (Shown element : shown) {
			if (!selectable(element)) {
				continue;
			}
			String id = element.spec().id();
			if (id.equals(selected)) {
				chosen = element;
				continue;
			}
			HudBox frame = around(element.box());
			if (overlaps.contains(id)) {
				HudLayoutPreviews.outline(graphics, frame, OVERLAP_FRAME);
			}
			else if (id.equals(hovered)) {
				HudLayoutPreviews.outline(graphics, frame, HOVER_FRAME);
			}
			else if (element.live()) {
				HudLayoutPreviews.outline(graphics, frame, LIVE_FRAME);
			}
			else {
				dotted(graphics, frame, PREVIEW_FRAME);
			}
		}
		// the selected one last, its handles over its neighbours' frames
		if (chosen != null) {
			HudBox box = chosen.box();
			HudLayoutPreviews.outline(graphics, around(box), overlaps.contains(chosen.spec().id()) ? OVERLAP_FRAME : SELECTED_FRAME);
			if (chosen.spec().scalable()) {
				for (int corner = 0; corner < 4; corner++) {
					int x = (corner & 1) != 0 ? box.right() : box.x();
					int y = (corner & 2) != 0 ? box.bottom() : box.y();
					graphics.fill(x - HANDLE / 2, y - HANDLE / 2, x + HANDLE / 2, y + HANDLE / 2, SELECTED_FRAME);
				}
			}
		}
	}

	/** The frame goes round the element, one pixel out, so it covers none of its pixels. */
	private static HudBox around(HudBox box) {
		return new HudBox(box.x() - 1, box.y() - 1, box.w() + 2, box.h() + 2);
	}

	/** A frame of every second pixel. */
	private static void dotted(GuiGraphics graphics, HudBox box, int color) {
		for (int x = box.x(); x < box.right(); x += 2) {
			graphics.fill(x, box.y(), x + 1, box.y() + 1, color);
			graphics.fill(x, box.bottom() - 1, x + 1, box.bottom(), color);
		}
		for (int y = box.y() + 2; y < box.bottom() - 1; y += 2) {
			graphics.fill(box.x(), y, box.x() + 1, y + 1, color);
			graphics.fill(box.right() - 1, y, box.right(), y + 1, color);
		}
	}

	/** The name of the hovered and the selected element, over its frame (under it with no room), with its size while sizing. */
	private void renderLabels(GuiGraphics graphics) {
		Shown chosen = find(selected);
		Shown pointed = find(hovered);
		if (pointed != null && pointed != chosen && selectable(pointed)) {
			renderLabel(graphics, pointed);
		}
		if (chosen != null) {
			renderLabel(graphics, chosen);
		}
	}

	private void renderLabel(GuiGraphics graphics, Shown element) {
		String id = element.spec().id();
		MutableComponent text = HudLayoutText.name(element.spec()).copy();
		boolean sizing = drag != null && drag.corner && drag.id.equals(id) || id.equals(scaling) && Util.getMillis() < scalingUntil;
		if (sizing) {
			int g = Math.max(1, HudLayout.frame().guiScale());
			text.append(" ").append(Component.translatable(TEXT + "scale", HudLayoutText.percent(currentSteps(element.spec(), g), g)));
		}
		int textWidth = font.width(text);
		HudBox box = element.box();
		int x = Math.max(1, Math.min(width - textWidth - 1, box.x()));
		int y = box.y() - 3 - font.lineHeight;
		if (y < 1) {
			y = box.bottom() + 3;
		}
		graphics.drawString(font, text, x, y, LABEL, true);
	}

	/** Done, Cancel, Reset (and All) at the bottom right; at the bottom left while the selection is under them; gone while dragging. */
	private void placeToolbar() {
		List<PaperAction> buttons = new ArrayList<>(List.of(doneButton, cancelButton, resetButton));
		if (allButton != null) {
			buttons.add(allButton);
		}
		int total = -GAP;
		for (PaperAction button : buttons) {
			total += button.getWidth() + GAP;
		}
		toolbarY = height - MARGIN - PaperUi.CONTROL_HEIGHT;
		toolbarX = width - MARGIN - total;
		Shown chosen = find(selected);
		HudBox bar = new HudBox(toolbarX - GAP, toolbarY - GAP - font.lineHeight - GAP, total + 2 * GAP,
				PaperUi.CONTROL_HEIGHT + 2 * GAP + font.lineHeight + GAP);
		if (chosen != null && chosen.box().overlaps(bar)) {
			toolbarX = MARGIN;
		}
		toolbarRight = toolbarX + total;
		int x = toolbarX;
		for (PaperAction button : buttons) {
			button.setPosition(x, toolbarY);
			button.visible = drag == null;
			x += button.getWidth() + GAP;
		}
		String id = selected;
		resetButton.active = id != null && HudLayout.moved(id);
	}

	/** Over the toolbar: how to drag and size, or why Done did not save. */
	private void renderHint(GuiGraphics graphics) {
		if (drag != null) {
			return;
		}
		boolean failed = status != null && Util.getMillis() < statusUntil;
		Component text = failed ? status : Component.translatable(TEXT + "hint.editor");
		String line = PaperUi.oneLine(font, text.getString(), Math.max(60, width - 2 * MARGIN));
		int textWidth = font.width(line);
		int x = toolbarX == MARGIN ? MARGIN : Math.max(MARGIN, toolbarRight - textWidth);
		int y = toolbarY - GAP - font.lineHeight;
		graphics.drawString(font, Component.literal(line), x, y, failed ? OVERLAP_FRAME : HINT, true);
	}

	// changes

	private int currentSteps(HudSpec spec, int guiScale) {
		HudPlacement entry = HudLayout.entry(spec.id());
		return entry != null && spec.scalable() ? HudPlacementMath.scaleSteps(entry.scale, guiScale) : guiScale;
	}

	/**
	 * Puts the element at {@code box} (on the screen, at {@code steps} / G): the offset of its pivot from its anchor. A change
	 * is undone as one step with the ones before it that share its {@code merge} key within a second (a held arrow, the wheel).
	 */
	private void put(HudSpec spec, HudBox box, int steps, @Nullable String merge) {
		HudFrame frame = HudLayout.frame();
		int g = Math.max(1, frame.guiScale());
		int[] offset = HudPlacementMath.offsetOf(spec.anchor(), frame, box);
		HudPlacement next = new HudPlacement(HudPlacementMath.clampOffset(offset[0]), HudPlacementMath.clampOffset(offset[1]),
				steps / (float) g);
		store(spec, next, merge);
		replaceShown(spec, box);
	}

	private void store(HudSpec spec, HudPlacement next, @Nullable String merge) {
		if (next.equals(HudLayout.entry(spec.id()))) {
			return;
		}
		recordUndo(merge);
		draft.put(spec.id(), next);
		spec.aliases().forEach(draft::remove);
		HudLayout.draftChanged();
	}

	private void recordUndo(@Nullable String merge) {
		if (drag != null) {
			if (drag.recorded) {
				return;
			}
			drag.recorded = true;
			history.record(draft);
			lastMerge = null;
			return;
		}
		long now = Util.getMillis();
		if (merge != null && merge.equals(lastMerge) && now - lastMergeAt < MERGE_MILLIS) {
			lastMergeAt = now;
			return;
		}
		history.record(draft);
		lastMerge = merge;
		lastMergeAt = now;
	}

	// a second key press before the next frame moves on from where the first one put the element
	private void replaceShown(HudSpec spec, HudBox box) {
		List<Shown> next = new ArrayList<>(shown.size());
		for (Shown element : shown) {
			next.add(element.spec().id().equals(spec.id()) ? new Shown(element.spec(), box, element.live()) : element);
		}
		shown = next;
	}

	private void resetSelected() {
		HudSpec spec = selected != null ? HudLayout.spec(selected) : null;
		if (spec == null || !HudLayout.moved(spec.id())) {
			return;
		}
		recordUndo(null);
		HudLayoutSettings.reset(draft, spec.id(), spec.aliases());
		HudLayout.draftChanged();
		relayout = true;
	}

	private void restore(@Nullable Map<String, HudPlacement> layout) {
		if (layout == null) {
			return;
		}
		draft.clear();
		draft.putAll(layout);
		lastMerge = null;
		HudLayout.draftChanged();
		relayout = true;
	}

	private void nudge(int dx, int dy) {
		Shown element = find(selected);
		if (element == null || relayout) {
			return;
		}
		int g = Math.max(1, HudLayout.frame().guiScale());
		HudBox box = HudPlacementMath.clamp(element.box().moved(dx, dy), width, height);
		put(element.spec(), box, currentSteps(element.spec(), g), "nudge " + element.spec().id());
	}

	/** One step of k / G bigger or smaller, about the element's pivot: its anchor side stays where it is. */
	private void scaleStep(@Nullable String id, int direction) {
		Shown element = find(id);
		if (element == null || relayout || !element.spec().scalable()) {
			return;
		}
		HudSpec spec = element.spec();
		HudFrame frame = HudLayout.frame();
		int g = Math.max(1, frame.guiScale());
		int steps = currentSteps(spec, g);
		int next = Math.max(HudPlacementMath.scaleSteps(HudPlacementMath.MIN_SCALE, g),
				Math.min(HudPlacementMath.scaleSteps(HudPlacementMath.MAX_SCALE, g), steps + direction));
		if (next == steps) {
			return;
		}
		HudPlacement entry = HudLayout.entry(spec.id());
		int[] offset = entry != null ? new int[] {entry.dx, entry.dy} : HudPlacementMath.offsetOf(spec.anchor(), frame, element.box());
		store(spec, new HudPlacement(offset[0], offset[1], next / (float) g), "scale " + spec.id());
		scaling = spec.id();
		scalingUntil = Util.getMillis() + SCALE_LABEL_MILLIS;
	}

	private void cycle(int direction) {
		List<Shown> choices = shown.stream().filter(this::selectable).toList();
		if (choices.isEmpty()) {
			return;
		}
		int index = -1;
		for (int i = 0; i < choices.size(); i++) {
			if (choices.get(i).spec().id().equals(selected)) {
				index = i;
			}
		}
		int next = index < 0 ? (direction > 0 ? 0 : choices.size() - 1) : Math.floorMod(index + direction, choices.size());
		selected = choices.get(next).spec().id();
	}

	// input

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		hoverTip.cancel();
		if (super.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		setFocused(null);
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			if (relayout) {
				return true;
			}
			boolean[] corner = cornerAt(mouseX, mouseY);
			Shown target = corner != null ? find(selected) : hit(mouseX, mouseY);
			if (target == null) {
				return false;
			}
			selected = target.spec().id();
			HudLayout.Placed placed = HudLayout.placed(selected);
			HudBox base = placed != null ? placed.defaultBox() : target.spec().box(HudLayout.frame());
			HudBox box = target.box();
			drag = new Drag(selected, corner != null, mouseX - box.x(), mouseY - box.y(), box, base,
					corner != null && corner[0], corner != null && corner[1]);
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			if (focusId == null && hit(mouseX, mouseY) == null) {
				selected = null;
			}
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (drag != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			dragTo(mouseX, mouseY);
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (drag != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			drag = null;
			guideX = -1;
			guideY = -1;
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	private void dragTo(double mouseX, double mouseY) {
		HudSpec spec = HudLayout.spec(drag.id);
		if (spec == null) {
			drag = null;
			return;
		}
		HudFrame frame = HudLayout.frame();
		int g = Math.max(1, frame.guiScale());
		if (drag.corner) {
			int steps = HudPlacementMath.stepsToReach(drag.startBox, drag.baseBox, mouseX, mouseY, drag.right, drag.bottom, g);
			HudBox box = HudPlacementMath.scaledFromCorner(drag.startBox, drag.baseBox, steps, g, drag.right, drag.bottom);
			put(spec, HudPlacementMath.clamp(box, width, height), steps, null);
			return;
		}
		HudBox wanted = HudPlacementMath.clamp(drag.startBox.at((int) Math.round(mouseX - drag.grabX),
				(int) Math.round(mouseY - drag.grabY)), width, height);
		guideX = -1;
		guideY = -1;
		if (!hasAltDown()) {
			HudSnapping.Result snapped = HudSnapping.snap(wanted, width, height, references(frame), others(drag.id), spec.box(frame),
					HudSnapping.threshold(g));
			wanted = snapped.box();
			guideX = snapped.guideX();
			guideY = snapped.guideY();
		}
		put(spec, wanted, currentSteps(spec, g), null);
	}

	private static List<HudBox> references(HudFrame frame) {
		return List.of(frame.ref(HudRef.HOTBAR), frame.ref(HudRef.XP_SLOT), frame.ref(HudRef.CROSSHAIR), frame.ref(HudRef.ACTION_BAR),
				frame.ref(HudRef.EFFECTS), frame.ref(HudRef.BOSS_BARS));
	}

	private List<HudBox> others(String id) {
		List<HudBox> boxes = new ArrayList<>();
		for (Shown element : shown) {
			if (!element.spec().id().equals(id)) {
				boxes.add(element.box());
			}
		}
		return boxes;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		hoverTip.cancel();
		if (drag != null || scrollY == 0) {
			return true;
		}
		Shown target = hit(mouseX, mouseY);
		if (target != null) {
			selected = target.spec().id();
			scaleStep(selected, scrollY > 0 ? 1 : -1);
		}
		return true;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (drag != null) {
			return true;
		}
		boolean control = hasControlDown();
		boolean shift = hasShiftDown();
		int step = shift ? NUDGE_FAR : NUDGE;
		switch (keyCode) {
			case GLFW.GLFW_KEY_Z -> {
				if (control) {
					restore(shift ? history.redo(draft) : history.undo(draft));
					return true;
				}
			}
			case GLFW.GLFW_KEY_Y -> {
				if (control) {
					restore(history.redo(draft));
					return true;
				}
			}
			case GLFW.GLFW_KEY_LEFT -> {
				nudge(-step, 0);
				return true;
			}
			case GLFW.GLFW_KEY_RIGHT -> {
				nudge(step, 0);
				return true;
			}
			case GLFW.GLFW_KEY_UP -> {
				nudge(0, -step);
				return true;
			}
			case GLFW.GLFW_KEY_DOWN -> {
				nudge(0, step);
				return true;
			}
			case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> {
				scaleStep(selected, 1);
				return true;
			}
			case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> {
				scaleStep(selected, -1);
				return true;
			}
			case GLFW.GLFW_KEY_TAB -> {
				if (focusId == null) {
					cycle(shift ? -1 : 1);
				}
				return true;
			}
			case GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_DELETE -> {
				if (!control) {
					resetSelected();
					return true;
				}
			}
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
				// the toolbar button clicked last keeps the focus, and would take Enter for itself
				done();
				return true;
			}
			default -> {}
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}
}
