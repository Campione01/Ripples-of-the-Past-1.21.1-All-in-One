package rotp.core.config.client.screen;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import rotp.core.config.client.screen.ConfigControls.PaperAction;
import rotp.core.config.client.screen.ConfigControls.PaperField;
import rotp.core.config.client.screen.PaperUi.Glyph;
import rotp.core.config.editor.ConfigChoices.Mark;
import rotp.core.api.stand.StandWorldRecords;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.client.ConfigChecklist;
import rotp.core.config.editor.client.ConfigChecklist.Item;
import rotp.core.config.editor.client.ConfigStore;

/**
 * A list whose items the server offers, as one tick box per item with its icon, its name and its id; a marked list's items
 * get one button for no prefix and one per prefix instead ({@link PaperMarkedList}). Nothing leaves the card until Done;
 * leaving with changes asks first. A long list gets a filter box (name, id, {@code mod:}); an item the server no longer
 * offers is marked so and can be unticked or have its prefix taken away.
 */
final class ConfigChecklistScreen extends PaperDialog {
	private static final String TEXT = "jojo_ripples.config.screen.";
	// a list this long is easier to search than to scroll
	private static final int FILTER_FROM = 9;

	private final ConfigStore store;
	private final String key;
	private ConfigEntry entry;
	private final ConfigChecklist checklist;
	private String query = "";
	private @Nullable Component failure;
	private boolean waitingForReply;
	private boolean askingToDiscard;
	private @Nullable PaperChecklist ticks;
	private @Nullable PaperMarkedList marked;
	private @Nullable JsonArray sent;
	private int restartY = -1;
	private int listY;
	private int listBottom;

	ConfigChecklistScreen(ConfigDialogParent parent, ConfigStore store, ConfigEntry entry) {
		super(parent, PaperUi.label(entry));
		this.store = store;
		this.key = entry.key();
		this.entry = entry;
		this.checklist = new ConfigChecklist(entry);
	}

	static String shownName(Item item) {
		return shownName(item.translationKey(), item.name());
	}

	/** The client's text for the key when it has one, else the name the server sent. */
	static String shownName(@Nullable String translationKey, String name) {
		Language language = Language.getInstance();
		return translationKey != null && language.has(translationKey) ? language.getOrDefault(translationKey) : name;
	}

	private boolean canEdit() {
		return store.access() == ConfigStore.Access.EDITABLE;
	}

	private boolean live() {
		return canEdit() && !waitingForReply;
	}

	private boolean hasFilter() {
		return checklist.items().size() >= FILTER_FROM;
	}

	@Override
	protected @Nullable PaperList<?> pagedList() {
		return marked != null ? marked : ticks;
	}

	private @Nullable PaperList<?> list() {
		return pagedList();
	}

	@Override
	protected void init() {
		super.init();
		int rowHeight = checklist.isMarked() ? PaperMarkedList.ROW_HEIGHT : PaperChecklist.ROW_HEIGHT;
		int rows = Math.max(3, Math.min(checklist.items().size(), 9));
		int extra = (entry.restart() != ConfigEntry.Restart.NONE ? 13 : 0) + (hasFilter() ? 22 : 0);
		placeCard(Math.max(checklist.isMarked() ? 320 : 240, Math.min(checklist.isMarked() ? 420 : 360, width - 40)),
				72 + extra + rows * rowHeight);
		int y = cardY + 22;
		restartY = -1;
		if (entry.restart() != ConfigEntry.Restart.NONE) {
			restartY = y;
			y += 13;
		}
		if (hasFilter()) {
			PaperField filter = new PaperField(font, Component.translatable(TEXT + "checklist.filter"), ConfigEntry.Kind.STRING);
			filter.setHint(Component.translatable(TEXT + "checklist.filter"));
			filter.setValue(query);
			filter.place(cardX + 10, y, cardWidth - 20, PaperUi.CONTROL_HEIGHT);
			filter.setResponder(text -> {
				if (!text.equals(query)) {
					query = text;
					refill(0);
				}
			});
			addRenderableWidget(filter);
			y += 22;
		}
		int footerY = cardY + cardHeight - 24;
		PaperList<?> before = list();
		double scroll = before != null ? before.getScrollAmount() : 0;
		listY = y;
		listBottom = footerY - 20;
		int height = Math.max(rowHeight, listBottom - listY);
		ticks = null;
		marked = null;
		if (checklist.isMarked()) {
			marked = addRenderableWidget(new PaperMarkedList(minecraft, cardX + 3, listY, cardWidth - 6, height, checklist.marks(),
					new PaperMarkedList.Marks() {
						@Override
						public @Nullable String markOf(String id) {
							return checklist.markOf(id);
						}

						@Override
						public void setMark(String id, @Nullable String prefix) {
							checklist.setMark(id, prefix);
							failure = null;
						}

						@Override
						public boolean editable() {
							return live();
						}
					}));
		}
		else {
			ticks = addRenderableWidget(new PaperChecklist(minecraft, cardX + 3, listY, cardWidth - 6, height, new PaperChecklist.Ticks() {
				@Override
				public boolean isTicked(String id) {
					return checklist.isTicked(id);
				}

				@Override
				public void toggle(String id) {
					checklist.toggle(id);
					failure = null;
				}

				@Override
				public boolean editable() {
					return live();
				}
			}));
		}
		refill(scroll);

		int gap = 6;
		if (askingToDiscard) {
			int half = (cardWidth - 20 - gap) / 2;
			addRenderableWidget(new PaperAction(cardX + 10, footerY, half, PaperUi.CONTROL_HEIGHT,
					Component.translatable(TEXT + "list.keep"), button -> {
						askingToDiscard = false;
						rebuildWidgets();
					}));
			addRenderableWidget(new PaperAction(cardX + 10 + half + gap, footerY, half, PaperUi.CONTROL_HEIGHT,
					Component.translatable(TEXT + "list.discard"), button -> super.onClose()));
			return;
		}
		if (!canEdit()) {
			addRenderableWidget(new PaperAction(cardX + (cardWidth - 100) / 2, footerY, 100, PaperUi.CONTROL_HEIGHT,
					CommonComponents.GUI_DONE, button -> super.onClose()));
			return;
		}
		int third = (cardWidth - 20 - gap * 2) / 3;
		PaperAction reset = addRenderableWidget(new PaperAction(cardX + 10, footerY, third, PaperUi.CONTROL_HEIGHT,
				Component.translatable(TEXT + "card.reset"), button -> {
					checklist.setTo(entry.defaultValue());
					failure = null;
					PaperList<?> list = list();
					refill(list != null ? list.getScrollAmount() : 0);
				}));
		reset.active = !waitingForReply;
		PaperAction save = addRenderableWidget(new PaperAction(cardX + 10 + third + gap, footerY, third, PaperUi.CONTROL_HEIGHT,
				CommonComponents.GUI_DONE, button -> save()));
		save.active = !waitingForReply;
		addRenderableWidget(new PaperAction(cardX + 10 + (third + gap) * 2, footerY, third, PaperUi.CONTROL_HEIGHT,
				CommonComponents.GUI_CANCEL, button -> onClose()));
	}

	private void refill(double scroll) {
		List<Item> shown = checklist.shown(query, ConfigChecklistScreen::shownName);
		if (marked != null) {
			marked.fill(shown);
			marked.setScrollAmount(scroll);
		}
		else if (ticks != null) {
			ticks.setItems(shown.stream().map(this::row).toList());
			ticks.setScrollAmount(scroll);
		}
	}

	private PaperChecklist.Item row(Item item) {
		String id = checklist.shownId(item);
		Component detail = item.offered() ? Component.literal(id) : Component.translatable(TEXT + "checklist.gone");
		return new PaperChecklist.Item(item.id(), Component.literal(shownName(item)), detail, !item.offered(),
				PaperChecklist.iconOf(item.icon(), id), null);
	}

	private void save() {
		if (checklist.sameAs(entry.value())) {
			super.onClose();
			return;
		}
		JsonArray value = checklist.value();
		sent = value;
		failure = null;
		if (store.set(key, value)) {
			waitingForReply = true;
			rebuildWidgets();
		}
		else {
			failure = Component.translatable(TEXT + "status.forbidden");
		}
	}

	@Override
	public void tick() {
		super.tick();
		ConfigEntry fresh = store.entry(key);
		boolean recordsSaved = fresh != null && fresh != entry && StandWorldRecords.isRecordList(key);
		if (fresh != null) {
			entry = fresh;
		}
		if (waitingForReply && store.pending(key) == null && !store.busy()) {
			waitingForReply = false;
			if (sent != null && (recordsSaved || checklist.sameAs(entry.value()))) {
				super.onClose();
			}
			else {
				String reason = store.refusal(key);
				failure = Component.translatable(reason != null ? reason : TEXT + "status.invalid_value");
				rebuildWidgets();
			}
		}
	}

	@Override
	public void onClose() {
		if (waitingForReply) {
			return;
		}
		if (askingToDiscard) {
			askingToDiscard = false;
			rebuildWidgets();
			return;
		}
		if (canEdit() && !checklist.sameAs(entry.value())) {
			askingToDiscard = true;
			rebuildWidgets();
			return;
		}
		super.onClose();
	}

	/** A marked list's count per prefix, then the total offered: "Allowed 1 · Excluded 1 · 312 in all". */
	static String markSummary(List<Mark> marks, java.util.function.ToIntFunction<String> count, int offered) {
		List<String> parts = new ArrayList<>();
		for (Mark mark : marks) {
			parts.add(Component.translatable(mark.summaryKey(), count.applyAsInt(mark.prefix())).getString());
		}
		if (offered >= 0) {
			parts.add(Component.translatable(TEXT + "marked.total", offered).getString());
		}
		return String.join(" · ", parts);
	}

	@Override
	protected void renderCard(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		heading(graphics, cardY + 8);
		if (restartY >= 0) {
			// a value read when the world starts: said on the card itself, not only in the row's tooltip
			String flag = entry.restart() == ConfigEntry.Restart.GAME ? "flag.restart_game" : "flag.restart_world";
			String line = PaperUi.oneLine(font, Component.translatable(TEXT + flag).getString(), cardWidth - 36);
			int lineX = cardX + (cardWidth - font.width(line) - 12) / 2;
			PaperUi.glyph(graphics, Glyph.RESTART, lineX, restartY - 1, PaperUi.PENDING);
			PaperUi.text(graphics, font, Component.literal(line), lineX + 12, restartY, PaperUi.PENDING);
		}
		PaperList<?> list = list();
		if (list != null && list.children().isEmpty()) {
			String empty = checklist.items().isEmpty() ? TEXT + "list.empty" : TEXT + "checklist.no_match";
			centered(graphics, Component.translatable(empty).getString(), (listY + listBottom) / 2 - 4, PaperUi.INK_FAINT);
		}
		int lineY = cardY + cardHeight - 30;
		graphics.fill(cardX + 8, lineY, cardX + cardWidth - 8, lineY + 1, PaperUi.LINE_SOFT);
		int messageY = cardY + cardHeight - 41;
		if (askingToDiscard) {
			centered(graphics, Component.translatable(TEXT + "list.discard_question").getString(), messageY, PaperUi.ERROR);
		}
		else if (failure != null) {
			centered(graphics, failure.getString(), messageY, PaperUi.ERROR);
		}
		else if (waitingForReply) {
			centered(graphics, Component.translatable(TEXT + "status.waiting").getString(), messageY, PaperUi.PENDING);
		}
		else if (checklist.isMarked()) {
			centered(graphics, markSummary(checklist.marks(), checklist::count, checklist.offeredCount()), messageY, PaperUi.INK_SOFT);
		}
		else {
			centered(graphics, Component.translatable(TEXT + "checklist.summary", checklist.tickedCount(), checklist.offeredCount()).getString(),
					messageY, PaperUi.INK_SOFT);
		}
	}
}
