package rotp.core.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import rotp.core.modcompat.RenderHook;

/**
 * A mixin on another mod's class is applied only while that mod has every place the mixin names. A changed mod loses the hook
 * that was changed, with one line in the log, and keeps all others.
 */
public final class OptionalMixinGuardSmokeTest {
	private static final String MIXINS = "rotp.core.mixin.";
	private static final List<String> NO_MOD = List.of("net.minecraft.", "com.mojang.", "net.neoforged.", "rotp.");
	private static final Map<String, String> MODS = Map.of(
			"net.caffeinemc.mods.lithium.", "lithium",
			"com.github.alexmodguy.alexscaves.", "alexscaves",
			"org.confluence.mod.", "confluence",
			"dev.xkmc.youkaishomecoming.", "youkaishomecoming",
			"net.acetheeldritchking.discerning_the_eldritch.", "discerning_the_eldritch",
			"server.ghostship.", "ghost_ship",
			"com.github.yimeng261.maidspell.", "touhou_little_maid_spell",
			"com.aetherteam.aether.", "aether",
			"net.irisshaders.iris.", "iris");
	/** One of the two alone would leave the boss or the sky half changed. */
	private static final List<Set<String>> TOGETHER = List.of(
			Set.of("modcompat.WinefoxBossMixin", "modcompat.WinefoxHealthMixin"),
			Set.of("client.render.IrisCelestialSkyPresentationMixin", "client.render.IrisWorldTimeSkyPresentationMixin"));
	/** One handler serves both classes of the ship, and each class has only its own method for it. */
	private static final Set<String> NOT_NEEDED = Set.of("server.ghostship.AnchorEntity#hurtThroughAnchor", "server.ghostship.ShipEntity#hurt");
	/** The calls made without an object, which the annotations do not say. */
	private static final Set<String> STATIC_CALLS = Set.of("basicDamageCap", "wouldBlockHitInterval", "isWithinHitInterval", "restore",
			"tryMoveSingleItem");

	private static final List<Place> PLACES = new ArrayList<>();
	private static final List<String> SAID = new ArrayList<>();
	private static final Set<String> WRONG = new LinkedHashSet<>();

	/** A method of another mod that a mixin names, and the call in it the mixin hangs on, or null. */
	private record Place(String mixin, String target, String name, String desc, boolean isStatic, String call) {
		String owner() {
			return target.replace('.', '/');
		}

		boolean names(String method, String itsDesc) {
			return (name.equals("*") || name.equals(method)) && desc.equals(itsDesc);
		}

		boolean sameMethod(Place other) {
			return target.equals(other.target) && name.equals(other.name) && desc.equals(other.desc);
		}

		/** What can be lost alone. Each limb of Alex's Caves is a creature part of its own. */
		String hook() {
			return mixin.equals("modcompat.AlexCavesPartMixin") ? target
					: TOGETHER.stream().filter(mixins -> mixins.contains(mixin)).map(Set::toString).findAny().orElse(mixin);
		}
	}

	private OptionalMixinGuardSmokeTest() {}

	public static void main(String[] args) throws IOException, ReflectiveOperationException {
		listen();
		checkEarlyWarning();
		readMixins();
		stopAtFaults();
		var list = JsonParser.parseString(Files.readString(Path.of("src/main/resources/META-INF/hooks/jojo_ripples.json"))).getAsJsonObject();
		checkHookList(list);
		stopAtFaults();
		expect("Every mod is there", mod -> true, new Classes(), place -> true, Set.of());
		for (String mod : MODS.values()) {
			var classes = new Classes();
			expect("Only " + mod + " is there", mod::equals, classes, place -> mod(place.target).equals(mod), Set.of());
			if (classes.read.stream().anyMatch(name -> !mod(name).equals(mod))) WRONG.add("Only " + mod + " is there, but it read " + classes.read);
		}
		for (Place place : PLACES) {
			String method = place.target + "#" + place.name + place.desc;
			changed(list, place.target + " has moved", other -> other.target.equals(place.target), classes -> classes.nodes.remove(place.target));
			changed(list, method + " has another name", other -> !place.name.equals("*") && place.sameMethod(other), classes -> classes.method(place).name += "New");
			changed(list, method + " has another parameter", place::sameMethod, classes -> classes.method(place).desc = place.desc.replace(")", "I)"));
			changed(list, method + " is static now, or no longer", place::sameMethod, classes -> classes.method(place).access ^= Opcodes.ACC_STATIC);
			changed(list, method + " has no code", place::sameMethod, classes -> classes.method(place).instructions.clear());
			changed(list, method + " stands behind an overload", other -> false, classes -> classes.nodes.get(place.target).methods
					.addFirst(new MethodNode(place.isStatic ? 0 : Opcodes.ACC_STATIC, place.name, "(I)V", null, null)));
			if (place.call != null) {
				changed(list, method + " no longer calls " + place.call, other -> place.sameMethod(other) && place.call.equals(other.call),
						classes -> classes.call(place).name += "New");
			}
		}
		checkAddOnPlaces();
		stopAtFaults();
		System.out.println("OptionalMixinGuardSmokeTest passed: " + PLACES.size() + " places of " + MODS.size() + " mods");
	}

	private static void checkEarlyWarning() throws ReflectiveOperationException {
		ClassLoader early = new ClassLoader(OptionalMixinGuardSmokeTest.class.getClassLoader()) {
			@Override
			protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
				if (name.startsWith("net.minecraft.") || name.startsWith("com.mojang.blaze3d.")
						|| name.startsWith("rotp.core.modcompat.")) throw new ClassNotFoundException(name);
				if (!name.startsWith("rotp.core.core.")) return super.loadClass(name, resolve);
				Class<?> type = findLoadedClass(name);
				if (type == null) {
					try (var in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
						if (in == null) throw new ClassNotFoundException(name);
						byte[] bytes = in.readAllBytes();
						type = defineClass(name, bytes, 0, bytes.length);
					}
					catch (IOException failure) {
						throw new ClassNotFoundException(name, failure);
					}
				}
				if (resolve) resolveClass(type);
				return type;
			}
		};
		SAID.clear();
		var check = early.loadClass(EarlyCheck.class.getName()).asSubclass(Runnable.class);
		check.getConstructor().newInstance().run();
		if (!SAID.equals(List.of("[jojo_ripples] hook unavailable: early -> addon/Ball#mark()V (class addon/Ball)"))) {
			WRONG.add("Missing hook before game loading: " + SAID);
		}
	}

	public static final class EarlyCheck implements Runnable {
		@Override
		public void run() {
			if (HookTarget.check("early", List.of(HookTarget.of("addon.Ball", false, "mark()V", null)), name -> null)) {
				throw new AssertionError("Accepted a missing class before game loading");
			}
		}
	}

	/** An add-on names a place with the text of its mixin. */
	private static void checkAddOnPlaces() {
		var ball = new ClassNode();
		ball.name = "addon/Ball";
		var made = new MethodNode(0, "<init>", "(I)V", null, null);
		made.instructions.add(new FieldInsnNode(Opcodes.PUTFIELD, ball.name, "golden", "Z"));
		made.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, ball.name, "mark", "(I)Z", false));
		ball.methods.add(made);
		SAID.clear();
		for (String at : Arrays.asList(null, "Laddon/Ball;golden:Z", "Laddon/Ball;mark(I)Z")) {
			if (!HookTarget.check("addon", List.of(HookTarget.of("addon.Ball", false, "<init>(I)V", at)), name -> ball)) WRONG.add("An add-on's place is not found: " + at);
		}
		if (HookTarget.fits("addon", "addon", HookTarget.of("addon.Ball", false, "<init>(I)V", null))) WRONG.add("A place in a mod that is not there");
		if (!SAID.isEmpty()) WRONG.add("Said without a reason: " + SAID);
		for (String gone : List.of("Laddon/Ball;golden:I", "Laddon/Ball;mark()Z", "Laddon/Other;golden:Z")) {
			SAID.clear();
			if (HookTarget.check("addon", List.of(HookTarget.of("addon.Ball", false, "<init>(I)V", gone)), name -> ball)) WRONG.add("An add-on's place is gone: " + gone);
			if (SAID.size() != 1 || !SAID.get(0).contains(gone)) WRONG.add("One line for " + gone + " was due, said " + SAID);
		}
	}

	private static void stopAtFaults() {
		if (!WRONG.isEmpty()) throw new AssertionError(WRONG.size() + " faults:\n" + String.join("\n", WRONG));
	}

	private static void changed(JsonObject list, String what, Predicate<Place> hit, Consumer<Classes> change) {
		var classes = new Classes();
		change.accept(classes);
		Set<String> lost = PLACES.stream().filter(hit).map(Place::hook).collect(Collectors.toSet());
		expect(what, mod -> true, classes, place -> !lost.contains(place.hook()),
				PLACES.stream().filter(hit).map(place -> branch(list, place)).collect(Collectors.toSet()));
	}

	/** Asks what Mixin asks at the start of the game. */
	private static void expect(String what, Predicate<String> installed, Classes classes, Predicate<Place> applied, Set<String> branches) {
		SAID.clear();
		var plugin = new RipplesMixinConfigPlugin(installed, classes::read);
		for (Place place : PLACES) {
			if (plugin.shouldApplyMixin(place.target, MIXINS + place.mixin) != applied.test(place)) {
				WRONG.add(what + ": " + place.mixin + (applied.test(place) ? " was left out of " : " was applied to ") + place.target);
			}
		}
		if (!SAID.stream().map(line -> line.replaceAll(".*hook unavailable: (\\S+) -> .*", "$1")).sorted().toList()
				.equals(branches.stream().sorted().toList())) {
			WRONG.add(what + ": one line for each of " + branches + " was due, said " + SAID);
		}
	}

	private static void listen() {
		var appender = new AbstractAppender("hooks", null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				SAID.add(event.getMessage().getFormattedMessage());
			}
		};
		appender.start();
		var log = (Logger) LogManager.getLogger(RenderHook.class);
		log.addAppender(appender);
		log.setAdditive(false);
	}

	private static void readMixins() throws IOException {
		var list = JsonParser.parseString(Files.readString(Path.of("src/main/resources/jojo_ripples.mixins.json"))).getAsJsonObject();
		for (String side : List.of("mixins", "client", "server")) {
			if (!list.has(side)) continue;
			for (JsonElement mixin : list.getAsJsonArray(side)) readMixin(mixin.getAsString());
		}
		// The composite needs more than the mixin names: the pack's own draw, over which it is laid.
		PLACES.add(new Place("client.render.CosmosIrisCompositeMixin", "net.irisshaders.iris.pipeline.IrisRenderingPipeline",
				"finalizeLevelRendering", "()V", false, "Lnet/irisshaders/iris/pipeline/CompositeRenderer;renderAll()V"));
		// The hopper calls the outer helper. Its two insertion paths must both report the accepted slot.
		String helper = "net.caffeinemc.mods.lithium.common.hopper.HopperHelper";
		String mixin = "history.LithiumHopperHelperMixin";
		String slot = "(Lnet/minecraft/world/Container;Lnet/minecraft/world/WorldlyContainer;Lnet/minecraft/world/item/ItemStack;"
				+ "Lnet/minecraft/world/item/ItemStack;ILnet/minecraft/core/Direction;)Z";
		PLACES.add(new Place(mixin, helper, "tryMoveSingleItem",
				"(Lnet/minecraft/world/Container;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;)Z", true,
				"L" + helper.replace('.', '/') + ";tryMoveSingleItem" + slot));
		PLACES.add(new Place(mixin, helper, "tryMoveSingleItem", slot, true, "Lnet/minecraft/world/Container;setItem(ILnet/minecraft/world/item/ItemStack;)V"));
		PLACES.add(new Place(mixin, helper, "tryMoveSingleItem", slot, true, "Lnet/minecraft/world/item/ItemStack;grow(I)V"));
	}

	private static void readMixin(String mixin) throws IOException {
		var node = new ClassNode();
		try (var in = OptionalMixinGuardSmokeTest.class.getResourceAsStream("/" + (MIXINS + mixin).replace('.', '/') + ".class")) {
			new ClassReader(in).accept(node, ClassReader.SKIP_CODE);
		}
		var targets = annotations(node.visibleAnnotations, node.invisibleAnnotations).filter(a -> a.desc.endsWith("/Mixin;"))
				.flatMap(a -> Stream.concat(values(a, "targets").stream(), values(a, "value").stream().map(type -> ((Type) type).getClassName())))
				.map(name -> name.toString().replace('/', '.')).filter(name -> NO_MOD.stream().noneMatch(name::startsWith)).toList();
		for (String target : targets) {
			int before = PLACES.size();
			for (MethodNode handler : node.methods) {
				boolean isStatic = (handler.access & Opcodes.ACC_STATIC) != 0;
				for (AnnotationNode annotation : annotations(handler.visibleAnnotations, handler.invisibleAnnotations).toList()) {
					if (annotation.desc.matches(".*/(Shadow|Overwrite);")) PLACES.add(new Place(mixin, target, handler.name, handler.desc, isStatic, null));
					for (Object selector : values(annotation, "method")) {
						String[] parts = selector.toString().split("(?=\\()", 2);
						if (parts.length < 2 || !parts[0].matches("\\*|[\\w$]+")) {
							WRONG.add(mixin + " takes the first method of the name " + selector + ", whatever its parameters are");
							continue;
						}
						if (NOT_NEEDED.contains(target + "#" + parts[0])) continue;
						var calls = values(annotation, "at").stream().map(at -> values((AnnotationNode) at, "target").stream().findAny().orElse(null)).toList();
						for (Object call : calls.isEmpty() ? Collections.singletonList(null) : calls) {
							PLACES.add(new Place(mixin, target, parts[0], parts[1], isStatic, (String) call));
						}
					}
				}
			}
			if (node.fields.stream().anyMatch(field -> annotations(field.visibleAnnotations, field.invisibleAnnotations).anyMatch(a -> a.desc.endsWith("/Shadow;")))) {
				WRONG.add(mixin + " needs a field of " + target + ", which the guards cannot ask for");
			}
			if (PLACES.size() == before) WRONG.add(mixin + " names no place in " + target + " that a guard can ask for");
		}
	}

	private static Stream<AnnotationNode> annotations(List<AnnotationNode> visible, List<AnnotationNode> invisible) {
		return Stream.of(visible, invisible).filter(list -> list != null).flatMap(List::stream);
	}

	private static List<?> values(AnnotationNode annotation, String key) {
		int at = annotation.values == null ? -1 : annotation.values.indexOf(key);
		if (at < 0) return List.of();
		return annotation.values.get(at + 1) instanceof List<?> list ? list : List.of(annotation.values.get(at + 1));
	}

	private static String mod(String target) {
		return MODS.entrySet().stream().filter(mod -> target.startsWith(mod.getKey())).map(Map.Entry::getValue).findAny()
				.orElseThrow(() -> new AssertionError(target + " belongs to a mod this test does not know"));
	}

	/** After an update of one of these mods, hook_check.py asks its jar for what this list says. */
	private static void checkHookList(JsonObject list) {
		for (Place place : PLACES) {
			if (row(list, place) == null) WRONG.add("The hook list lacks " + mod(place.target) + ": " + place);
		}
		for (String mod : MODS.values()) {
			for (JsonObject row : rows(list, mod).toList()) {
				if (PLACES.stream().noneMatch(place -> row == row(list, place))) WRONG.add("The hook list names what no mixin needs: " + row);
			}
		}
	}

	private static String branch(JsonObject list, Place place) {
		var row = row(list, place);
		return row == null ? "(not in the hook list)" : text(row, "branch");
	}

	/** Two hooks can lie in one method. The one without a call has the row without an anchor. */
	private static JsonObject row(JsonObject list, Place place) {
		return rows(list, mod(place.target)).filter(row -> lists(row, place)).min(Comparator.comparing(row -> objects(row, "anchors").count())).orElse(null);
	}

	private static Stream<JsonObject> rows(JsonObject list, String mod) {
		return objects(list, "hosts").filter(host -> text(host, "modId").equals(mod)).flatMap(host -> objects(host, "hooks"))
				.filter(row -> text(row, "kind").equals("mixin"));
	}

	private static boolean lists(JsonObject row, Place place) {
		return objects(row, "members").anyMatch(member -> text(member, "owner").equals(place.owner()) && place.names(text(member, "name"), text(member, "desc"))
						&& member.getAsJsonArray("access").contains(new JsonPrimitive(place.isStatic ? "static" : "!static")))
				&& (place.call == null || text(row, "class").equals(place.owner()) && place.names(text(row, "method"), text(row, "desc"))
						&& objects(row, "anchors").anyMatch(anchor -> place.call.equals("L" + text(anchor, "owner") + ";" + text(anchor, "name") + text(anchor, "desc"))));
	}

	private static Stream<JsonObject> objects(JsonObject object, String key) {
		return object.has(key) ? object.getAsJsonArray(key).asList().stream().map(JsonElement::getAsJsonObject) : Stream.empty();
	}

	private static String text(JsonObject object, String key) {
		return object.get(key).getAsString();
	}

	/** The mods, with nothing in them but the places the mixins need. */
	private static final class Classes {
		final Map<String, ClassNode> nodes = new HashMap<>();
		final Set<String> read = new TreeSet<>();

		Classes() {
			for (Place place : PLACES) {
				var node = nodes.computeIfAbsent(place.target, name -> new ClassNode());
				node.name = place.owner();
				var method = method(place);
				if (method == null) {
					method = new MethodNode(place.isStatic ? Opcodes.ACC_STATIC : 0, place.name.equals("*") ? "lambda$new$14" : place.name, place.desc, null, null);
					method.instructions.add(new InsnNode(Type.getReturnType(place.desc).getOpcode(Opcodes.IRETURN)));
					node.methods.add(method);
				}
				if (place.call != null) {
					String[] parts = place.call.substring(1).split(";|(?=\\()", 3);
					method.instructions.insert(new MethodInsnNode(STATIC_CALLS.contains(parts[1]) ? Opcodes.INVOKESTATIC : Opcodes.INVOKEVIRTUAL,
							parts[0], parts[1], parts[2], false));
				}
			}
		}

		ClassNode read(String name) throws ClassNotFoundException {
			read.add(name);
			if (!nodes.containsKey(name)) throw new ClassNotFoundException(name);
			return nodes.get(name);
		}

		MethodNode method(Place place) {
			return nodes.get(place.target).methods.stream().filter(method -> place.names(method.name, method.desc)).findAny().orElse(null);
		}

		MethodInsnNode call(Place place) {
			return Arrays.stream(method(place).instructions.toArray()).filter(MethodInsnNode.class::isInstance).map(MethodInsnNode.class::cast)
					.filter(call -> place.call.equals("L" + call.owner + ";" + call.name + call.desc)).findAny().orElseThrow();
		}
	}
}
