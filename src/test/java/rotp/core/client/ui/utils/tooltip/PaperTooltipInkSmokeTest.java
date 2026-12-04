package rotp.core.client.ui.utils.tooltip;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * G2-D5: a tooltip on the light paper style shows a line that names no colour in black, not in vanilla's white, which cannot
 * be read there (an ability's description in a HUD slot tooltip). A colour a line names itself is kept, and every other
 * tooltip is untouched. The sources are read from {@code rotp.paper.root} (the project directory by default).
 */
public final class PaperTooltipInkSmokeTest {
	private static final Path ROOT = Path.of(System.getProperty("rotp.paper.root", "."));

	private PaperTooltipInkSmokeTest() {}

	public static void main(String[] args) throws IOException {
		check(TooltipParams.defaultTextColor(-1) == -1, "with no paper tooltip set, white stays");
		TooltipParams.set(TooltipParams.paperStyle());
		check(TooltipParams.defaultTextColor(-1) == 0xFF000000, "on the paper style a line of no colour is black");
		check(TooltipParams.defaultTextColor(0xFFFF5555) == 0xFFFF5555, "a colour the line names is kept");
		TooltipParams.renderTooltipPost();
		check(TooltipParams.defaultTextColor(-1) == -1, "the next tooltip is vanilla's again");
		TooltipParams.set(TooltipParams.paperStyle(1));
		check(TooltipParams.defaultTextColor(-1) == TooltipParams.PAPER_INK, "the opaque paper style too");
		TooltipParams.renderTooltipPost();

		String mixin = Files.readString(ROOT.resolve("src/main/java/rotp/core/mixin/client/text/tooltip/ClientTextTooltipMixin.java"));
		check(mixin.contains("index = 3") && mixin.contains("return TooltipParams.defaultTextColor(color);"),
				"the tooltip text's colour argument goes through defaultTextColor");
		List<String> notPaper = new ArrayList<>();
		try (Stream<Path> files = Files.walk(ROOT.resolve("src/main/java"))) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				for (String line : Files.readAllLines(file)) {
					if (line.contains("TooltipParams.set(") && !line.contains("paperStyle")) {
						notPaper.add(ROOT.relativize(file) + ": " + line.trim());
					}
				}
			}
		}
		check(notPaper.stream().noneMatch(line -> !line.contains("TooltipParams.java")),
				"a tooltip style that is not paper would be drawn in black: " + notPaper);
		System.out.println("PaperTooltipInkSmokeTest passed");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
