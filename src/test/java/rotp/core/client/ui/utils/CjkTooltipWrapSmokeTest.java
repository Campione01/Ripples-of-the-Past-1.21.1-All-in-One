package rotp.core.client.ui.utils;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.font.GlyphInfo;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/**
 * Vanilla's widget tooltips (Tooltip.splitTooltip) wrap a text with Chinese, Japanese or Korean in it by the CJK line
 * breaks; any other text, other mods' tooltips too, keeps vanilla's lines exactly. The font gives a CJK glyph 9 px, a
 * space 4 and anything else 6.
 */
public final class CjkTooltipWrapSmokeTest {
	private static final int VANILLA_WIDTH = 170;
	private static final Font FONT = new Font(location -> new TestFontSet(), false);

	private CjkTooltipWrapSmokeTest() {}

	public static void main(String[] args) throws IOException, ReflectiveOperationException {
		whatCountsAsCjk();
		aCjkTooltipWrapsByTheCjkLineBreaks();
		anyOtherTooltipKeepsVanillasLines();
		theHook();
		System.out.println("CjkTooltipWrapSmokeTest passed");
	}

	private static void whatCountsAsCjk() {
		for (String cjk : List.of("替身经验", "替身經驗", "ひらがな", "カタカナ", "ー", "한국어", "ㄅㄆㄇ", "Score：10", "「Quote」", "Hold Sneak。")) {
			check(CjkTooltipWrap.hasCjk(Component.literal(cjk)), "CJK: " + cjk);
		}
		check(CjkTooltipWrap.hasCjk(Component.literal("Hold ").append(Component.literal("替身").withStyle(ChatFormatting.GOLD))),
				"CJK in a part of the text");
		for (String latin : List.of("Hold Sneak to charge, then release.", "“Quoted” text — with dashes… and an ellipsis",
				"Café déjà vu", "Привет", "50% • 3× → ★", "")) {
			check(!CjkTooltipWrap.hasCjk(Component.literal(latin)), "not CJK: " + latin);
		}
	}

	private static void aCjkTooltipWrapsByTheCjkLineBreaks() {
		check(CjkTooltipWrap.WIDTH == VANILLA_WIDTH, "vanilla's tooltip width");
		// 18 glyphs fill 162 of the 170 px: vanilla starts the next line with the full stop
		Component message = Component.literal("甲乙丙丁戊己庚辛壬癸子丑寅卯辰巳午未。申酉戌亥").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
		List<FormattedText> vanilla = vanilla(message);
		check(vanilla.size() == 2 && vanilla.get(1).getString().startsWith("。"),
				"the vanilla lines of the example: " + vanilla.stream().map(FormattedText::getString).toList());
		List<FormattedCharSequence> lines = CjkTooltipWrap.lines(FONT, message);
		check(lines != null, "a CJK tooltip is taken");
		check(dump(lines).equals(dump(CjkText.split(FONT, message, VANILLA_WIDTH))), "a CJK tooltip has CjkText's lines: " + texts(lines));
		check(lines.stream().noneMatch(line -> text(line).startsWith("。")), "no line starts with the full stop: " + texts(lines));
		check(!dump(lines).equals(dumpTexts(vanilla)), "not vanilla's lines");
		Style first = styles(lines.get(0)).get(0);
		check(first.isItalic() && first.getColor() != null && first.getColor().getValue() == ChatFormatting.GRAY.getColor(), "the style is kept");
		check(texts(CjkTooltipWrap.lines(FONT, Component.literal("甲\n乙"))).equals(List.of("甲", "乙")), "a newline ends a line");
	}

	private static void anyOtherTooltipKeepsVanillasLines() {
		List<FormattedText> messages = List.of(
				Component.literal("You gain Stand experience by using your Stand in combat or by using its special abilities. "
						+ "You may then spend it to gain new skills of your choice.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC),
				Component.literal("Hold “Sneak” to charge — then release… for 10 s, 25% faster, 3x per 60 s"),
				Component.literal("Short"),
				Component.literal("Two parts: ").append(Component.literal("a gold one that goes on past the edge of the box")
						.withStyle(ChatFormatting.GOLD)),
				Component.literal("A line\nand the next"));
		for (FormattedText message : messages) {
			check(CjkTooltipWrap.lines(FONT, message) == null, "a tooltip with no CJK is left to vanilla: " + message.getString());
			check(hooked(message).equals(dumpTexts(vanilla(message))), "vanilla's lines: " + message.getString());
		}
		check(vanilla(messages.get(0)).size() > 1, "the long one wraps");
	}

	// what the mixin returns: its own lines, or vanilla's when it leaves the call alone
	private static List<String> hooked(FormattedText message) {
		List<FormattedCharSequence> lines = CjkTooltipWrap.lines(FONT, message);
		return lines != null ? dump(lines) : dumpTexts(vanilla(message));
	}

	// Font.split's lines before its visual reordering, a no-op for left-to-right text (the game's Language cannot load here)
	private static List<FormattedText> vanilla(FormattedText message) {
		return FONT.getSplitter().splitLines(message, VANILLA_WIDTH, Style.EMPTY);
	}

	private static void theHook() throws IOException, ReflectiveOperationException {
		List<Method> targets = Arrays.stream(Tooltip.class.getDeclaredMethods()).filter(method -> method.getName().equals("splitTooltip")).toList();
		check(targets.size() == 1, "one splitTooltip, so the bare name selects it: " + targets);
		Method target = targets.get(0);
		check(Modifier.isStatic(target.getModifiers()) && target.getReturnType() == List.class
				&& Arrays.equals(target.getParameterTypes(), new Class<?>[] { Minecraft.class, Component.class }),
				"the handler's arguments are the target's: " + target);
		String mixin = Files.readString(Path.of("src/main/java/rotp/core/mixin/client/screen/TooltipCjkWrapMixin.java"));
		check(mixin.chars().allMatch(c -> c < 128), "the mixin and its selectors are ASCII");
		String hook = mixin.replaceAll("\\s+", "");
		check(hook.contains("@Mixin(Tooltip.class)") && hook.contains("@Inject(method=\"splitTooltip\",at=@At(\"HEAD\"),cancellable=true,require=0)"),
				"the hook is at the head of splitTooltip, cancellable, and never fails the game");
		check(hook.contains("privatestaticvoidjojo_ripples$cjkWrap(Minecraftminecraft,Componentmessage,"
				+ "CallbackInfoReturnable<List<FormattedCharSequence>>cir){List<FormattedCharSequence>lines=CjkTooltipWrap.lines("
				+ "minecraft.font,message);if(lines!=null){cir.setReturnValue(lines);}}"), "the hook returns the CJK lines and only those");
		JsonObject config = JsonParser.parseString(Files.readString(Path.of("src/main/resources/jojo_ripples.mixins.json"))).getAsJsonObject();
		check(config.getAsJsonArray("client").contains(new JsonPrimitive("client.screen.TooltipCjkWrapMixin"))
				&& !mixinsOf(config.getAsJsonArray("mixins")).contains("client.screen.TooltipCjkWrapMixin"), "registered on the client only");
		String plugin = Files.readString(Path.of("src/main/java/rotp/core/core/RipplesMixinConfigPlugin.java"));
		check(!plugin.contains("Tooltip") && !plugin.contains("Cjk"), "the mixin plugin loads nothing for it");
	}

	private static List<String> mixinsOf(JsonArray array) {
		List<String> names = new ArrayList<>();
		array.forEach(element -> names.add(element.getAsString()));
		return names;
	}

	private static String text(FormattedCharSequence line) {
		StringBuilder text = new StringBuilder();
		line.accept((index, style, codePoint) -> {
			text.appendCodePoint(codePoint);
			return true;
		});
		return text.toString();
	}

	private static List<String> texts(List<FormattedCharSequence> lines) {
		return lines.stream().map(CjkTooltipWrapSmokeTest::text).toList();
	}

	private static List<Style> styles(FormattedCharSequence line) {
		List<Style> styles = new ArrayList<>();
		line.accept((index, style, codePoint) -> styles.add(style));
		return styles;
	}

	// each line's characters with their styles
	private static List<String> dump(List<FormattedCharSequence> lines) {
		List<String> dump = new ArrayList<>();
		for (FormattedCharSequence line : lines) {
			StringBuilder text = new StringBuilder();
			line.accept((index, style, codePoint) -> {
				text.append(style).append(':').appendCodePoint(codePoint).append(' ');
				return true;
			});
			dump.add(text.toString());
		}
		return dump;
	}

	private static List<String> dumpTexts(List<FormattedText> lines) {
		List<String> dump = new ArrayList<>();
		for (FormattedText line : lines) {
			StringBuilder text = new StringBuilder();
			line.visit((style, string) -> {
				string.codePoints().forEach(codePoint -> text.append(style).append(':').appendCodePoint(codePoint).append(' '));
				return Optional.empty();
			}, Style.EMPTY);
			dump.add(text.toString());
		}
		return dump;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private static final class TestFontSet extends FontSet {
		TestFontSet() {
			super(null, ResourceLocation.withDefaultNamespace("default"));
		}

		@Override
		public GlyphInfo getGlyphInfo(int codePoint, boolean filterFishyGlyphs) {
			float advance = codePoint == ' ' ? 4 : codePoint >= 0x2E80 ? 9 : 6;
			GlyphInfo.SpaceGlyphInfo glyph = () -> advance;
			return glyph;
		}
	}
}
