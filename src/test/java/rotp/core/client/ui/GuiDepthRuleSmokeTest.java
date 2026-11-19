package rotp.core.client.ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The GUI depth guard of the core's own sources; the add-on workspace runs the same rule on every add-on in
 * verifyStandCrossCuttingRules (gradle/gui-depth-rule.groovy). In every file that draws through GuiGraphics, a depth
 * that can be read without running the code (numbers, static final constants and sums of them) given to
 * translate/translation (z), addVertex (z), the 10-argument blit and 6-argument blitSprite (blit offset), fill
 * (6 arguments) or fillGradient (7 arguments) must stay at or below BOUND above the layer's base. Computed depths are
 * not seen. A line holding "gui-depth: allow" is skipped.
 */
public final class GuiDepthRuleSmokeTest {
	/** Half of GuiDepthHeadroom.HEADROOM: what stacks on top (a tooltip's 400, nesting) still fits. */
	static final double BOUND = 5_000.0;
	static final String ALLOW = "gui-depth: allow";
	private static final Pattern CONSTANT = Pattern.compile(
			"static\\s+final\\s+(?:float|double|int|long)\\s+([A-Z][A-Z0-9_]*)\\s*=\\s*([^;]+);");
	private static final Pattern TOKEN = Pattern.compile(
			"0[xX][0-9a-fA-F_]+[lL]?|\\d[\\d_]*(?:\\.\\d*)?(?:[eE][-+]?\\d+)?[fFdDlL]?|\\.\\d+[fFdD]?"
					+ "|[A-Za-z_$][\\w$.]*|[-+*/()]");
	private static final String[][] SITES = {
			{"translate", "3", "2"}, {"translation", "3", "2"}, {"addVertex", "4", "3"}, {"blit", "10", "3"},
			{"blitSprite", "6", "3"}, {"fill", "6", "4"}, {"fillGradient", "7", "4"}};
	private static int checks;

	private GuiDepthRuleSmokeTest() {}

	record Result(int guiFiles, int readDepths, double maxDepth, List<String> problems) {}

	record Definition(String file, String expression) {}

	public static void main(String[] args) throws IOException {
		selfCheck();
		Map<String, String> sources = new LinkedHashMap<>();
		Path root = Path.of("src/main/java");
		try (Stream<Path> files = Files.walk(root)) {
			for (Path file : files.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
				sources.put(root.relativize(file).toString().replace('\\', '/'), Files.readString(file, StandardCharsets.UTF_8));
			}
		}
		Result result = scan(sources);
		check(result.guiFiles() >= 50 && result.readDepths() >= 50,
				"the rule saw only " + result.guiFiles() + " GUI files and " + result.readDepths() + " depths");
		check(result.problems().isEmpty(), "GUI drawing above " + BOUND + " over its layer's base:\n  "
				+ String.join("\n  ", result.problems()));
		System.out.println("GUI depth rule smoke test passed: " + result.guiFiles() + " GUI drawing files, "
				+ result.readDepths() + " readable depths, the highest " + result.maxDepth() + ", none above " + BOUND
				+ " (" + checks + " checks).");
	}

	/** The rule must still see what it is for, and nothing else. */
	private static void selfCheck() {
		String header = "import net.minecraft.client.gui.GuiGraphics;\nclass A {\n";
		Map<String, String> over = Map.of("A.java", header
				+ "static final float DEPTH = 4000.0F;\nvoid r(GuiGraphics g) {\n"
				+ "g.pose().translate(0.0F, 0.0F, 6000.0F);\n"
				+ "g.pose().translate(0, 0, DEPTH + 1500);\n"
				+ "g.blit(T, 0, 0, 5001, 0.0F, 0.0F, 16, 16, 16, 16);\n"
				+ "b.addVertex(m, 0, 0, (float) 7_000);\n"
				+ "g.fill(0, 0, 1, 1, 0x1388 + 1, -1);\n"
				+ "g.blitSprite(S, 0, 0, 6000, 16, 16);\n"
				+ "g.pose().translate(0, 0, Far.Z);\n}\n}\n",
				"Far.java", "class Far { static final int Z = 9000; }\n");
		Result overResult = scan(over);
		check(overResult.problems().size() == 7, "the rule misses depths over the bound: " + overResult.problems());
		Map<String, String> fine = Map.of("A.java", header
				+ "static final float DEPTH = 1000.0F;\nvoid r(GuiGraphics g, float z) {\n"
				+ "g.pose().translate(0.0F, 0.0F, DEPTH);\n"
				+ "g.pose().translate(0.0F, 0.0F, z * 20000.0F);\n"
				+ "g.pose().translate(0.0F, 0.0F, 9000.0F); // " + ALLOW + ": layered sub-screen\n"
				+ "// g.pose().translate(0.0F, 0.0F, 90000.0F);\n"
				+ "g.fill(0, 0, 1, 1, 0x6600A0FF);\n"
				+ "g.blit(T, 0, 0, 0.0F, 0.0F, 16, 16, 16, 16);\n"
				+ "g.pose().translate(0.0F, 0.0F, SIZE);\n}\n}\n",
				"B.java", "class B { static final int SIZE = 16; void r(PoseStack p) { p.translate(0, 0, 90000.0F); } }\n",
				"C.java", "class C { static final int SIZE = 90000; }\n");
		Result fineResult = scan(fine);
		check(fineResult.problems().isEmpty() && fineResult.readDepths() == 1 && fineResult.guiFiles() == 1,
				"the rule flags or reads what it must not: " + fineResult);
	}

	static Result scan(Map<String, String> sources) {
		Map<String, List<Definition>> constants = new HashMap<>();
		Map<String, String> stripped = new LinkedHashMap<>();
		for (Map.Entry<String, String> source : sources.entrySet()) {
			String text = stripComments(source.getValue());
			stripped.put(source.getKey(), text);
			Matcher constant = CONSTANT.matcher(text);
			while (constant.find()) {
				constants.computeIfAbsent(constant.group(1), name -> new ArrayList<>())
						.add(new Definition(source.getKey(), constant.group(2).replaceAll("\\s+", "")));
			}
		}
		int guiFiles = 0;
		int read = 0;
		double max = 0.0;
		List<String> problems = new ArrayList<>();
		for (Map.Entry<String, String> source : stripped.entrySet()) {
			if (!sources.get(source.getKey()).contains("GuiGraphics")) {
				continue;
			}
			guiFiles++;
			String text = source.getValue();
			String[] lines = text.split("\n", -1);
			for (String[] site : SITES) {
				int argCount = Integer.parseInt(site[1]);
				int depthArg = Integer.parseInt(site[2]);
				for (Call call : calls(text, site[0])) {
					if (call.args().size() != argCount) {
						continue;
					}
					int line = lineOf(text, call.position());
					if (lines[line - 1].contains(ALLOW)) {
						continue;
					}
					String expression = call.args().get(depthArg);
					Double value = evaluate(expression, source.getKey(), constants, 0);
					if (value == null) {
						continue;
					}
					read++;
					max = Math.max(max, value);
					if (value > BOUND) {
						problems.add(source.getKey() + ":" + line + " " + site[0] + " at depth " + expression + " = " + value);
					}
				}
			}
		}
		return new Result(guiFiles, read, max, problems);
	}

	/** Blanks comments, keeping line breaks and the allow marker. */
	static String stripComments(String text) {
		StringBuilder out = new StringBuilder(text.length());
		int i = 0;
		char quote = 0;
		while (i < text.length()) {
			char c = text.charAt(i);
			if (quote != 0) {
				out.append(c);
				if (c == '\\' && i + 1 < text.length()) {
					out.append(text.charAt(++i));
				} else if (c == quote) {
					quote = 0;
				}
				i++;
			} else if (c == '"' || c == '\'') {
				quote = c;
				out.append(c);
				i++;
			} else if (text.startsWith("//", i)) {
				int end = text.indexOf('\n', i);
				end = end < 0 ? text.length() : end;
				String comment = text.substring(i, end);
				out.append(comment.contains(ALLOW) ? comment : " ".repeat(comment.length()));
				i = end;
			} else if (text.startsWith("/*", i)) {
				int end = text.indexOf("*/", i + 2);
				end = end < 0 ? text.length() : end + 2;
				for (int j = i; j < end; j++) {
					out.append(text.charAt(j) == '\n' ? '\n' : ' ');
				}
				i = end;
			} else {
				out.append(c);
				i++;
			}
		}
		return out.toString();
	}

	record Call(int position, List<String> args) {}

	static List<Call> calls(String text, String name) {
		List<Call> found = new ArrayList<>();
		Matcher matcher = Pattern.compile("(?<![\\w$])" + Pattern.quote(name) + "\\s*\\(").matcher(text);
		while (matcher.find()) {
			List<String> args = new ArrayList<>();
			StringBuilder current = new StringBuilder();
			int depth = 0;
			char quote = 0;
			for (int i = matcher.end(); i < text.length(); i++) {
				char c = text.charAt(i);
				if (quote != 0) {
					current.append(c);
					if (c == '\\' && i + 1 < text.length()) {
						current.append(text.charAt(++i));
					} else if (c == quote) {
						quote = 0;
					}
					continue;
				}
				if (c == '"' || c == '\'') {
					quote = c;
				} else if (c == '(' || c == '[' || c == '{') {
					depth++;
				} else if (c == ')' || c == ']' || c == '}') {
					if (depth == 0) {
						break;
					}
					depth--;
				} else if (c == ',' && depth == 0) {
					args.add(current.toString().replaceAll("\\s+", ""));
					current.setLength(0);
					continue;
				}
				current.append(c);
			}
			args.add(current.toString().replaceAll("\\s+", ""));
			found.add(new Call(matcher.start(), args));
		}
		return found;
	}

	private static int lineOf(String text, int position) {
		int line = 1;
		for (int i = 0; i < position; i++) {
			if (text.charAt(i) == '\n') {
				line++;
			}
		}
		return line;
	}

	private static String simpleName(String file) {
		String name = file.substring(file.lastIndexOf('/') + 1);
		return name.endsWith(".java") ? name.substring(0, name.length() - 5) : name;
	}

	/** X.NAME is read in X.java only; a bare NAME in its own file, else where every definition in the sources agrees. */
	private static Definition resolve(String token, String file, Map<String, List<Definition>> constants) {
		String[] parts = token.split("\\.");
		String name = parts[parts.length - 1];
		List<Definition> definitions = constants.getOrDefault(name, List.of());
		List<Definition> candidates = new ArrayList<>();
		if (parts.length > 1) {
			String owner = parts[parts.length - 2];
			definitions.stream().filter(d -> simpleName(d.file()).equals(owner)).forEach(candidates::add);
		} else {
			definitions.stream().filter(d -> d.file().equals(file)).forEach(candidates::add);
			if (candidates.isEmpty()) {
				candidates.addAll(definitions);
			}
		}
		if (candidates.isEmpty() || candidates.stream().map(Definition::expression).distinct().count() != 1) {
			return null;
		}
		return candidates.get(0);
	}

	/** + - * / over numbers, static final constants and parentheses, casts dropped; null when not readable. */
	static Double evaluate(String expression, String file, Map<String, List<Definition>> constants, int nesting) {
		if (nesting > 8) {
			return null;
		}
		String cleaned = expression.replaceAll("\\((?:float|double|int|long)\\)", "");
		List<Object> values = new ArrayList<>();
		Matcher token = TOKEN.matcher(cleaned);
		int consumed = 0;
		while (token.find()) {
			if (token.start() != consumed) {
				return null;
			}
			String t = token.group();
			consumed = token.end();
			char first = t.charAt(0);
			if (Character.isLetter(first) || first == '_' || first == '$') {
				Definition definition = resolve(t, file, constants);
				Double value = definition == null ? null
						: evaluate(definition.expression(), definition.file(), constants, nesting + 1);
				if (value == null) {
					return null;
				}
				values.add(value);
			} else if ("+-*/()".indexOf(first) >= 0 && t.length() == 1) {
				values.add(first);
			} else {
				Double value = number(t);
				if (value == null) {
					return null;
				}
				values.add(value);
			}
		}
		if (consumed != cleaned.length() || values.isEmpty()) {
			return null;
		}
		int[] at = {0};
		Double result = sum(values, at);
		return at[0] == values.size() ? result : null;
	}

	private static Double number(String token) {
		String t = token.replace("_", "");
		try {
			if (t.startsWith("0x") || t.startsWith("0X")) {
				return (double) Long.parseLong(t.substring(2).replaceAll("[lL]$", ""), 16);
			}
			return Double.parseDouble(t.replaceAll("[fFdDlL]$", ""));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static Double sum(List<Object> values, int[] at) {
		Double left = product(values, at);
		while (left != null && at[0] < values.size() && (values.get(at[0]).equals('+') || values.get(at[0]).equals('-'))) {
			boolean plus = values.get(at[0]++).equals('+');
			Double right = product(values, at);
			left = right == null ? null : plus ? left + right : left - right;
		}
		return left;
	}

	private static Double product(List<Object> values, int[] at) {
		Double left = unary(values, at);
		while (left != null && at[0] < values.size() && (values.get(at[0]).equals('*') || values.get(at[0]).equals('/'))) {
			boolean times = values.get(at[0]++).equals('*');
			Double right = unary(values, at);
			left = right == null || !times && right == 0.0 ? null : times ? left * right : left / right;
		}
		return left;
	}

	private static Double unary(List<Object> values, int[] at) {
		if (at[0] >= values.size()) {
			return null;
		}
		Object value = values.get(at[0]);
		if (value.equals('-') || value.equals('+')) {
			at[0]++;
			Double operand = unary(values, at);
			return operand == null ? null : value.equals('-') ? -operand : operand;
		}
		if (value.equals('(')) {
			at[0]++;
			Double inner = sum(values, at);
			if (inner == null || at[0] >= values.size() || !values.get(at[0]).equals(')')) {
				return null;
			}
			at[0]++;
			return inner;
		}
		if (value instanceof Double number) {
			at[0]++;
			return number;
		}
		return null;
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
