package rotp.core.client.ui.utils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * G6-D1 and G6-D2: Chinese text on the skills pages is wrapped by the kinsoku rules (no line starts with a closing mark or
 * ends with an opening one, a lone mark takes the character before it down), not inside a number, a unit or an English word,
 * and not early at the spaces around numbers; and no text is drawn below its own size. The sources are read from
 * {@code rotp.cjk.root} (the project directory by default), so that a mutant copy can be checked.
 */
public final class CjkWrapSmokeTest {
	private static final Path ROOT = Path.of(System.getProperty("rotp.cjk.root", "."));
	private static final String NO_START = "』」）)】〉》〕］｝”’。，、．！？；：…‥％・ー々,.;:!?";
	private static final String NO_END = "『「（(【〈《〔［｛“‘";
	private static final String UNITS = "秒格個个級级次下把倍點点分米天日%％";
	private static final Pattern FONT_SPLIT = Pattern.compile("(?<![\\w.])(?:\\w+\\.)*font\\.split\\(|\\.splitLines\\(");
	private static final Pattern FONT_SPLIT_REFERENCE = Pattern.compile("[Ff]ont(?:\\(\\))?\\s*::\\s*split\\b|::\\s*splitLines\\b");
	// vanilla's Tooltip.splitTooltip is Font.split at 170
	private static final Pattern TOOLTIP_SPLIT = Pattern.compile("\\bsplitTooltip\\s*\\(|::\\s*splitTooltip\\b");
	private static final int[] WIDTHS = { 83, 101, 111, 117, 124, 150 };
	// 第, its number and the measure word after it, as the reader takes them in
	private static final Pattern ORDINAL = Pattern.compile("第 *(?:\\d+|[零〇一二三四五六七八九十百千万萬两兩]+)(?: *\\p{IsHan})?");
	// the Tusk wheel's ACT 4 step (R775 RA-49), whose 220 pixel lines must not move
	private static final String TUSK_ACT4_ZH_CN = "解锁 ACT3 并学会回旋第 5 课后，手持铁球，骑马或在驯服的马 10 格内进入觉悟";
	private static final String TUSK_ACT4_ZH_TW = "解鎖 ACT3 並學會迴旋第 5 課後，手持鐵球，騎馬或在馴服的馬 10 格內進入覺悟";

	private CjkWrapSmokeTest() {}

	public static void main(String[] args) throws IOException {
		theExamplesOfTheDefectReport();
		everySkillTextOfTheChineseLanguagesWrapsByTheRules();
		aLineIsFilledToTheEdge();
		anOrdinalStaysWhole();
		newlinesAndEmptyText();
		aWrappedLineStartsWithNoSpace();
		noTextIsDrawnSmaller();
		everyTextWrapGoesThroughTheCjkWrap();
		System.out.println("CjkWrapSmokeTest passed");
	}

	private static int width(int cp) {
		return cp == ' ' ? 4 : cp >= 0x2E80 || cp == 0x2026 ? 9 : 6;
	}

	private static List<String> wrap(String text, int maxWidth) {
		int[] cps = text.codePoints().toArray();
		List<String> lines = new ArrayList<>();
		for (int[] range : CjkWrap.lines(cps, index -> width(cps[index]), maxWidth)) {
			lines.add(new String(cps, range[0], range[1] - range[0]));
		}
		return lines;
	}

	private static void theExamplesOfTheDefectReport() {
		for (int maxWidth : new int[] { 72, 90, 117 }) {
			for (String text : List.of("准星对着 15 格内、超出范围时，抓取会把目标传送到你面前。", "特殊能力；按住 左Ctrl 时为『黑暗龙卷』",
					"最多连丢 4 把。", "一般 10 秒，强化种族 18 秒。", "进入天国武装 10 秒：连打每命中 4 下落下一道天雷。",
					"现实覆写把『真实之页』上写下的内容变成事实，最后一行不能只剩一个句号。")) {
				checkRules(text, maxWidth, "an example");
			}
		}
		check(wrap("准星对着 15 格内、超出范围时，抓取会把目标传送到你面前。", 90).get(0).equals("准星对着 15 格内、"),
				"a line is not broken at the space before a number: " + wrap("准星对着 15 格内、超出范围时，抓取会把目标传送到你面前。", 90));
		check(wrap("最多连丢 4 把。", 40).stream().noneMatch(line -> line.equals("。")), "no line is a lone full stop");
		for (int maxWidth = 45; maxWidth < 100; maxWidth++) {
			checkRules("甲乙丙丁戊 ，己庚辛壬癸 。子丑寅卯辰 『巳午』 未申酉戌亥", maxWidth, "spaces before closing marks");
			checkRules("第 2 个 Ctrl 键按住 10 秒后『世界』停止，共 3 次。", maxWidth, "numbers and words");
			checkRules("持续10秒后恢复18点生命值，每3次触发一次，冷却60秒，最多叠加5层，共造成250%伤害。", maxWidth, "numbers and units with no space");
		}
	}

	private static void everySkillTextOfTheChineseLanguagesWrapsByTheRules() throws IOException {
		int texts = 0;
		for (String locale : List.of("zh_cn", "zh_tw")) {
			JsonObject lang = JsonParser.parseString(read("src/main/resources/assets/jojo_ripples/lang/" + locale + ".json")).getAsJsonObject();
			for (var entry : lang.entrySet()) {
				JsonElement value = entry.getValue();
				String key = entry.getKey();
				if (value.isJsonPrimitive() && value.getAsString().length() > 5 && (key.startsWith("jojo_ripples.skill.")
						|| key.startsWith("stand.jojo_ripples.") || key.startsWith("jojo_ripples.ability."))) {
					for (int maxWidth : WIDTHS) {
						checkRules(value.getAsString(), maxWidth, locale + " " + key);
					}
					texts++;
				}
			}
		}
		check(texts > 300, "the lang files are read: " + texts);
	}

	// the rules every line of a wrapped text keeps
	private static void checkRules(String text, int maxWidth, String where) {
		int[] cps = text.codePoints().toArray();
		List<int[]> lines = CjkWrap.lines(cps, index -> width(cps[index]), maxWidth);
		for (int k = 0; k < lines.size(); k++) {
			int start = lines.get(k)[0];
			int end = lines.get(k)[1];
			if (start == end) {
				continue;
			}
			String line = new String(cps, start, end - start);
			String note = where + " at " + maxWidth + ": \"" + line + "\" of " + wrap(text, maxWidth);
			boolean afterNewline = start > 0 && cps[start - 1] == '\n';
			check(k == 0 || afterNewline || NO_START.indexOf(cps[start]) < 0, "a line starts with a closing mark: " + note);
			boolean beforeNewline = end >= cps.length || cps[end] == '\n';
			check(beforeNewline || NO_END.indexOf(cps[end - 1]) < 0, "a line ends with an opening mark: " + note);
			int lineWidth = 0;
			for (int i = start; i < end; i++) {
				lineWidth += width(cps[i]);
			}
			check(lineWidth <= maxWidth || end - start == 1, "a line is wider than the box: " + note);
			if (!beforeNewline) {
				check(!(cps[end] == ' ' && !CjkWrap.isCjk(cps[end - 1])), "a line ends before the space after a word or a number: " + note);
				boolean digitBefore = Character.isDigit(cps[end - 1]);
				check(!(digitBefore && (Character.isDigit(cps[end]) || UNITS.indexOf(cps[end]) >= 0)), "a number is split: " + note);
				if (cps[end - 1] == ' ' && end - 2 >= start && !CjkWrap.isCjk(cps[end - 2]) && CjkWrap.isCjk(cps[end])) {
					throw new AssertionError("a word is parted from the Chinese after it: " + note);
				}
				if (cps[end - 1] != ' ' && cps[end] != ' ' && !CjkWrap.isCjk(cps[end - 1]) && !CjkWrap.isCjk(cps[end])) {
					int first = end;
					while (first > 0 && cps[first - 1] != ' ' && cps[first - 1] != '\n' && !CjkWrap.isCjk(cps[first - 1])) {
						first--;
					}
					int last = end;
					while (last < cps.length && cps[last] != ' ' && cps[last] != '\n' && !CjkWrap.isCjk(cps[last])) {
						last++;
					}
					int wordWidth = 0;
					for (int i = first; i < last; i++) {
						wordWidth += width(cps[i]);
					}
					check(wordWidth > maxWidth, "a word that fits is split: " + note);
				}
			}
		}
		if (lines.size() > 1) {
			int[] last = lines.get(lines.size() - 1);
			check(last[1] - last[0] != 1 || NO_START.indexOf(cps[last[0]]) < 0, "the last line is a lone closing mark: " + where + " " + wrap(text, maxWidth));
		}
		StringBuilder kept = new StringBuilder();
		for (int[] range : lines) {
			kept.append(new String(cps, range[0], range[1] - range[0]));
		}
		check(kept.toString().replace(" ", "").equals(text.replace(" ", "").replace("\n", "")), "no character is lost: " + where);
	}

	private static void aLineIsFilledToTheEdge() {
		String text = "准星对着 15 格内、超出范围时，抓取会把目标传送到你面前，并且在落地后留下一道只有自己看得见的痕迹。";
		for (int maxWidth : new int[] { 72, 90, 99, 117, 126 }) {
			List<String> lines = wrap(text, maxWidth);
			for (int k = 0; k < lines.size() - 1; k++) {
				int lineWidth = lines.get(k).codePoints().map(CjkWrapSmokeTest::width).sum();
				check(lineWidth >= maxWidth - 36, "a line stops short of the edge (" + lineWidth + " of " + maxWidth + "): " + lines);
			}
		}
	}

	// R775: a narrow line ended at 「第」 and the next began with 「5 课」; an ordinal that fits a line now goes down whole
	private static void anOrdinalStaysWhole() {
		for (String text : List.of(TUSK_ACT4_ZH_CN, TUSK_ACT4_ZH_TW, "第 2 个 Ctrl 键按住 10 秒后『世界』停止，共 3 次。",
				"回到第3课，再看第 12 章和第 7 次，第 4 ACT 也算。", "这是第一次，也是第十二章里第三部分的门第之争，落第者第二回再来。")) {
			int[] cps = text.codePoints().toArray();
			check(cps.length == text.length(), "the ordinal texts are all in the basic plane");
			for (int maxWidth = 32; maxWidth <= 220; maxWidth++) {
				// the rules from 45, as the sweeps above: narrower, "ACT3 并" (37) does not fit a line and is broken
				if (maxWidth >= 45) {
					checkRules(text, maxWidth, "ordinals");
				}
				List<int[]> lines = CjkWrap.lines(cps, index -> width(cps[index]), maxWidth);
				var ordinals = ORDINAL.matcher(text);
				while (ordinals.find()) {
					int from = ordinals.start();
					int to = ordinals.end();
					if (text.substring(from, to).codePoints().map(CjkWrapSmokeTest::width).sum() > maxWidth) {
						continue;
					}
					for (int k = 0; k < lines.size() - 1; k++) {
						int end = lines.get(k)[1];
						check(end <= from || end >= to, "the ordinal \"" + text.substring(from, to) + "\" is parted at "
								+ maxWidth + ": " + wrap(text, maxWidth));
					}
				}
				for (int k = 0; k < lines.size() - 1; k++) {
					int end = lines.get(k)[1];
					while (end > lines.get(k)[0] && cps[end - 1] == ' ') {
						end--;
					}
					// 门第 and 落第 are words that end in 第, not ordinals
					boolean ordinal = end > 0 && cps[end - 1] == '第' && ORDINAL.matcher(text).region(end - 1, text.length())
							.lookingAt();
					check(!ordinal, "a line ends at an ordinal's 第 at " + maxWidth + ": " + wrap(text, maxWidth));
				}
			}
		}
		check(wrap(TUSK_ACT4_ZH_CN, 110).equals(List.of("解锁 ACT3 并学会回旋", "第 5 课后，手持铁球，骑", "马或在驯服的马 10 格内进",
				"入觉悟")), "the ordinal does not go down whole: " + wrap(TUSK_ACT4_ZH_CN, 110));
		check(wrap(TUSK_ACT4_ZH_CN, 220).equals(List.of("解锁 ACT3 并学会回旋第 5 课后，手持铁球，骑马或", "在驯服的马 10 格内进入觉悟"))
				&& wrap(TUSK_ACT4_ZH_TW, 220).equals(List.of("解鎖 ACT3 並學會迴旋第 5 課後，手持鐵球，騎馬或",
						"在馴服的馬 10 格內進入覺悟")), "the Tusk wheel's 220 pixel lines moved: " + wrap(TUSK_ACT4_ZH_CN, 220)
				+ " " + wrap(TUSK_ACT4_ZH_TW, 220));
	}

	private static void newlinesAndEmptyText() {
		check(wrap("甲\n乙", 90).equals(List.of("甲", "乙")), "a newline ends a line");
		check(wrap("甲\n\n乙", 90).equals(List.of("甲", "", "乙")), "an empty line stays");
		check(wrap("", 90).equals(List.of("")), "an empty text is one empty line");
		check(wrap("ABCDEFGHIJKLMNOP", 30).size() > 1, "a word wider than the box is broken, not lost");
	}

	// R775 UI review 2, N2: a word that fills the line to its edge breaks at the space after it, and the next line starts with
	// the next word, not with that space alone
	private static void aWrappedLineStartsWithNoSpace() {
		check(wrap("abcde fghij猫", 30).equals(List.of("abcde", "fghij", "猫")), "a line of spaces: " + wrap("abcde fghij猫", 30));
		check(wrap("abcde   fg", 30).equals(List.of("abcde", "fg")), "a line starts with spaces: " + wrap("abcde   fg", 30));
		check(wrap("  abc", 60).equals(List.of("  abc")), "a paragraph's own leading spaces are lost: " + wrap("  abc", 60));
	}

	private static void noTextIsDrawnSmaller() {
		check(TextBoxFit.SCALES.length == 1 && TextBoxFit.SCALES[0] == 1.0F && TextBoxFit.SMALLEST_SCALE == 1.0F, "the only size is 1");
		check(TextBoxFit.scaleToFit(lines -> 99, 117, 31, 9, 3) == 1.0F && TextBoxFit.labelScale(500, 56) == 1.0F, "a long text keeps its size");
	}

	private static void everyTextWrapGoesThroughTheCjkWrap() throws IOException {
		check(read("src/main/java/rotp/core/powersystem/standpower/client_screens/StandSkillsScreen.java")
				.contains("box.setText(CjkText.split(font, text, textWidth), 1.0F);"), "the skill page wraps its boxes with CjkText, at 1");
		for (String vanilla : List.of("font.split(", "this.minecraft.font.split(", "font::split", "minecraft.font::split", "Font::split",
				"getFont()::split", "font.getSplitter()::splitLines", "splitter :: splitLines", "Tooltip.splitTooltip(minecraft, text)",
				"Tooltip::splitTooltip")) {
			check(wrapsByVanilla(vanilla), "the scan misses " + vanilla);
		}
		for (String cjk : List.of("CjkText.split(font, text, width)", "(text, width) -> CjkText.split(font, text, width)", "CjkText::split")) {
			check(!wrapsByVanilla(cjk), "the scan takes the CJK wrap for vanilla's: " + cjk);
		}
		List<String> offenders = new ArrayList<>();
		try (Stream<Path> files = Files.walk(ROOT.resolve("src/main/java"))) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				String source = Files.readString(file);
				if (wrapsByVanilla(source)) {
					offenders.add(ROOT.relativize(file).toString());
				}
			}
		}
		check(offenders.isEmpty(), "a text is still wrapped by vanilla's Font.split: " + offenders);
	}

	// a call or a method reference
	private static boolean wrapsByVanilla(String source) {
		return FONT_SPLIT.matcher(source).find() || FONT_SPLIT_REFERENCE.matcher(source).find() || TOOLTIP_SPLIT.matcher(source).find();
	}

	private static String read(String path) throws IOException {
		return Files.readString(ROOT.resolve(path));
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
