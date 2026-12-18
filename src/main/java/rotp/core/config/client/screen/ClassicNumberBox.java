package rotp.core.config.client.screen;

import java.math.BigDecimal;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Kind;
import rotp.core.config.editor.client.ConfigUnits;
import rotp.core.config.editor.client.ConfigWidgetRules;

/**
 * The official screen's NumericField: a value typed takes at once when the setting can hold it, else the text turns red;
 * a value changed elsewhere (Cancel, Reset) shows at once. A Stand's stat field scrolls by 1, 0.1 with Ctrl, 3 with Shift.
 * Numbers read in the unit the setting's name gives (ConfigUnits); a text setting takes any text but an empty one. A value
 * that stands for no limit leaves the box empty with a hint saying so, and the box left empty keeps it.
 */
final class ClassicNumberBox extends EditBox {
	private static final int INVALID = 0xFFFF0000;
	// the UI lane's text for a value that stands for no limit; English until the language files have it
	static final String NO_LIMIT = "jojo_ripples.config.screen.no_limit";
	// in the grey of vanilla's suggestion text
	private static final Component NO_LIMIT_HINT = Component.translatableWithFallback(NO_LIMIT, "No limit").withColor(0x808080);
	private final ClassicConfigScreen screen;
	private final String key;
	private final boolean text;
	private final boolean statScroll;
	private @Nullable JsonElement seen;
	// what an empty box keeps: the value that stood for no limit when the setting's own value was last put in the box
	private @Nullable JsonElement noLimit;
	private boolean showing;

	ClassicNumberBox(ClassicConfigScreen screen, ConfigEntry entry, int width, Component name, boolean statScroll) {
		super(Minecraft.getInstance().font, width, 20, name);
		this.screen = screen;
		this.key = entry.key();
		this.text = entry.kind() == Kind.STRING;
		this.statScroll = statScroll;
		if (text) {
			setMaxLength(256);
		}
		else {
			boolean negative = entry.bounds() == null || entry.bounds().minimum() < 0;
			setFilter(typed -> isNumber(typed) || isPartialNumber(typed, negative));
		}
		setResponder(this::typed);
		seen = screen.shown(entry);
		show(entry, seen);
	}

	// the setting's own value, not one typed: for no limit the box is empty and its hint says so
	private void show(ConfigEntry entry, JsonElement value) {
		noLimit = ConfigWidgetRules.noLimitValue(entry, value) ? value : null;
		setHint(noLimit != null ? NO_LIMIT_HINT : null);
		// no edit: the number read back from its twelve digits may be another value than the one shown
		showing = true;
		try {
			setValue(shownText(entry, value));
		}
		finally {
			showing = false;
		}
		setTextColor(DEFAULT_TEXT_COLOR);
		setTooltip(null);
	}

	private static String shownText(ConfigEntry entry, JsonElement value) {
		return entry.kind() == Kind.STRING ? value.getAsString() : ConfigWidgetRules.boxNumber(entry, entry.kind(), value);
	}

	/** Whether the box is empty for no limit: the row's title then says so too, with no unit. */
	boolean showsNoLimit() {
		return noLimit != null && getValue().isEmpty();
	}

	private static boolean isNumber(String typed) {
		try {
			new BigDecimal(typed);
			return true;
		}
		catch (NumberFormatException notANumber) {
			return false;
		}
	}

	static boolean isPartialNumber(String typed, boolean negative) {
		return switch (typed) {
			case "", "." -> true;
			case "-", "-." -> negative;
			default -> false;
		};
	}

	private @Nullable JsonElement parse(ConfigEntry entry, String typed) {
		return text ? ConfigWidgetRules.parseScalar(Kind.STRING, null, typed) : ConfigWidgetRules.boxValue(entry, typed, noLimit);
	}

	private void typed(String typed) {
		ConfigEntry entry = screen.entry(key);
		if (showing || entry == null) {
			return;
		}
		JsonElement value = parse(entry, typed);
		if (value != null) {
			screen.edit(entry, value);
			seen = screen.shown(entry);
			setTextColor(DEFAULT_TEXT_COLOR);
			setTooltip(null);
		}
		else {
			setTextColor(INVALID);
			Component range = ConfigTooltips.rangeOf(entry);
			setTooltip(range != null ? Tooltip.create(range) : null);
		}
	}

	@Override
	public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		ConfigEntry entry = screen.entry(key);
		boolean editable = entry != null && screen.editable();
		active = editable;
		setEditable(editable);
		if (entry != null) {
			JsonElement now = screen.shown(entry);
			if (!now.equals(seen)) {
				seen = now;
				show(entry, now);
			}
		}
		super.renderWidget(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		ConfigEntry entry = screen.entry(key);
		// a field left empty, half typed, or holding a number past any stat (1e99999999) does not scroll
		// a sideways scroll moves no stat
		BigDecimal typed = active && statScroll && scrollY != 0 && entry != null ? ConfigUnits.number(getValue()) : null;
		if (typed != null) {
			BigDecimal delta = new BigDecimal(Screen.hasControlDown() ? "0.1" : Screen.hasShiftDown() ? "3.0" : "1");
			BigDecimal result = typed.add(scrollY > 0 ? delta : delta.negate());
			if (entry.bounds() != null) {
				result = result.max(BigDecimal.valueOf(entry.bounds().minimum())).min(BigDecimal.valueOf(entry.bounds().maximum()));
			}
			setValue(result.toPlainString());
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}
}
