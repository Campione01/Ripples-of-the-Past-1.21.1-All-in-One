package rotp.core.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.modcompat.RenderHook;

/** The guarded mixins on other mods are applied when every place they need is there, and otherwise left out as a group. */
public final class OptionalMixinGuardSmokeTest {
	private static final String SOURCE = "net/minecraft/world/damagesource/DamageSource";
	private static final String ENTITY = "()Lnet/minecraft/world/entity/Entity;";
	private static final String HURT = "(L" + SOURCE + ";F)Z";
	private static final String DAMAGE_PRE = "(Lnet/neoforged/neoforge/event/entity/living/LivingDamageEvent$Pre;)V";
	private static final String SHIP = "server/ghostship/";
	private static final String WINEFOX = "com/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/";
	private static final String BOSS = WINEFOX + "MagicalWinefoxBossEntity";
	private static final String HEALTH = WINEFOX + "WinefoxBossHealthController";
	private static final String IRIS = "net/irisshaders/iris/";
	private static final String LEVEL = "net/minecraft/client/multiplayer/ClientLevel";
	private static final String RENDERER = IRIS + "pipeline/CompositeRenderer";
	private static final List<String> SKY = List.of("client.render.IrisCelestialSkyPresentationMixin", "client.render.IrisWorldTimeSkyPresentationMixin");
	private static final List<String> COMPOSITE = List.of("client.render.CosmosIrisCompositeMixin");
	private static final List<String> SHIP_MIXINS = List.of("modcompat.GhostShipCutMixin", "modcompat.GhostShipAnchorMixin");
	private static final List<String> WINEFOX_MIXINS = List.of("modcompat.WinefoxBossMixin", "modcompat.WinefoxHealthMixin", "modcompat.WinefoxStandMixin");
	private static final List<String> WARNINGS = new ArrayList<>();

	private OptionalMixinGuardSmokeTest() {}

	public static void main(String[] args) throws IOException {
		var appender = new AbstractAppender("hooks", null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				WARNINGS.add(event.getMessage().getFormattedMessage());
			}
		};
		appender.start();
		var log = (Logger) LogManager.getLogger(RenderHook.class);
		log.addAppender(appender);
		log.setAdditive(false);
		boss("youkaishomecoming", List.of("modcompat.YoukaiRumiaMixin"), OptionalMixinGuardSmokeTest::youkaiMod);
		boss("discerning_the_eldritch", List.of("modcompat.AscendedOneCapMixin"), OptionalMixinGuardSmokeTest::eldritchMod);
		boss("ghost_ship", SHIP_MIXINS, OptionalMixinGuardSmokeTest::shipMod);
		boss("touhou_little_maid_spell", WINEFOX_MIXINS, OptionalMixinGuardSmokeTest::winefoxMod);
		together();
		hookList();
		iris();
		System.out.println("OptionalMixinGuardSmokeTest passed");
	}

	/** The classes hold nothing but what the mixins need, so whatever is taken away must take all of them out. */
	private static void boss(String mod, List<String> mixins, Supplier<Classes> classes) {
		boss(mod::equals, mixins, classes.get(), mixins.size(), 0, mod + ", complete");
		boss(id -> false, mixins, new Classes(), 0, 0, mod + ", not installed");
		for (String owner : classes.get().nodes.keySet()) {
			var moved = classes.get();
			moved.nodes.remove(owner);
			boss(mod::equals, mixins, moved, 0, 1, mod + " without " + owner);
			for (int i = 0; i < classes.get().nodes.get(owner).methods.size(); i++) {
				var gone = classes.get();
				var method = gone.nodes.get(owner).methods.remove(i);
				boss(mod::equals, mixins, gone, 0, 1, mod + " without " + method.name);
				var otherKind = classes.get();
				otherKind.nodes.get(owner).methods.get(i).access ^= Opcodes.ACC_STATIC;
				boss(mod::equals, mixins, otherKind, 0, 1, mod + " with " + method.name + " no longer static, or static now");
				for (int j = 0; j < method.instructions.size(); j++) {
					if (!(method.instructions.get(j) instanceof MethodInsnNode call)) continue;
					var changed = classes.get();
					var code = changed.nodes.get(owner).methods.get(i).instructions;
					code.remove(code.get(j));
					boss(mod::equals, mixins, changed, 0, 1, mod + " with " + method.name + " no longer calling " + call.name);
				}
			}
		}
	}

	private static void boss(Predicate<String> installed, List<String> mixins, Classes classes, int applied, int warnings, String message) {
		WARNINGS.clear();
		var guard = new BossMixinGuard(installed, classes::read);
		long count = mixins.stream().filter(guard::shouldApply).count();
		check(count == applied && WARNINGS.size() == warnings && WARNINGS.stream().allMatch(line -> line.contains("hook unavailable: limit-break-")),
				message + ": " + count + " of " + mixins.size() + " mixins applied, said " + WARNINGS);
	}

	private static void together() {
		var all = new Classes();
		for (Classes mod : List.of(youkaiMod(), eldritchMod(), shipMod(), winefoxMod())) all.nodes.putAll(mod.nodes);
		all.nodes.get(SHIP + "GhostShipMod").methods.getFirst().name = "lambda$new$31";
		boss(id -> true, SHIP_MIXINS, all, 2, 0, "The number the compiler gave the ship's handler");
		all.nodes.remove(SHIP + "AnchorEntity");
		boss(id -> true, List.of("modcompat.YoukaiRumiaMixin", "modcompat.AscendedOneCapMixin", "modcompat.GhostShipCutMixin",
				"modcompat.GhostShipAnchorMixin", "modcompat.WinefoxStandMixin", "damage.LivingLimitMixin"), all, 4, 1, "Only the ship has changed");
	}

	private static Classes youkaiMod() {
		var mod = new Classes();
		mod.add("dev/xkmc/youkaishomecoming/content/entity/characters/rumia/RumiaEntity", 0, "hurt", HURT,
				call(Opcodes.INVOKEVIRTUAL, SOURCE, "is", "(Lnet/minecraft/tags/TagKey;)Z"));
		return mod;
	}

	private static Classes eldritchMod() {
		var mod = new Classes();
		mod.add("net/acetheeldritchking/discerning_the_eldritch/events/ServerEvents", Opcodes.ACC_STATIC, "livingDamageEventPre", DAMAGE_PRE,
				call(Opcodes.INVOKESTATIC, "net/acetheeldritchking/aces_spell_utils/utils/ASUtils", "basicDamageCap", "(FFF)F"));
		return mod;
	}

	private static Classes shipMod() {
		var mod = new Classes();
		mod.add(SHIP + "GhostShipMod", Opcodes.ACC_STATIC, "lambda$new$14", DAMAGE_PRE,
				call(Opcodes.INVOKEVIRTUAL, SHIP + "ShipEntity", "receivingAnchorDamage", "()Z"));
		mod.add(SHIP + "AnchorEntity", 0, "hurt", HURT, call(Opcodes.INVOKEVIRTUAL, SOURCE, "getEntity", ENTITY));
		mod.add(SHIP + "ShipEntity", 0, "hurtThroughAnchor", "(L" + SHIP + "AnchorEntity;L" + SOURCE + ";F)Z",
				call(Opcodes.INVOKEVIRTUAL, SOURCE, "getEntity", ENTITY));
		return mod;
	}

	private static Classes winefoxMod() {
		String ask = "(L" + BOSS + ";)Z";
		var mod = new Classes();
		mod.add(BOSS, 0, "isPhaseTwo", "()Z");
		mod.add(BOSS, 0, "isTransitioning", "()Z");
		mod.add(BOSS, 0, "hurtGuarded", HURT, call(Opcodes.INVOKESTATIC, HEALTH, "wouldBlockHitInterval", ask));
		mod.add(BOSS, Opcodes.ACC_STATIC, "mobAttacker", "(L" + SOURCE + ";)Lnet/minecraft/world/entity/LivingEntity;");
		mod.add(BOSS, 0, "isChallengerPlayerDamage", "(L" + SOURCE + ";)Z", call(Opcodes.INVOKEVIRTUAL, SOURCE, "getEntity", ENTITY));
		mod.add(HEALTH, Opcodes.ACC_STATIC, "write", "(L" + BOSS + ";F)V",
				call(Opcodes.INVOKESTATIC, HEALTH, "isWithinHitInterval", ask),
				call(Opcodes.INVOKESTATIC, HEALTH, "restore", "(L" + BOSS + ";FFL" + HEALTH + "$Cause;)V"));
		return mod;
	}

	/** After an update of one of these mods, hook_check.py asks its jar for what this list says. */
	private static void hookList() throws IOException {
		var hosts = JsonParser.parseString(Files.readString(Path.of("src/main/resources/META-INF/hooks/jojo_ripples.json")))
				.getAsJsonObject().getAsJsonArray("hosts").asList();
		for (var branch : BossMixinGuard.BRANCHES) {
			for (var hook : branch.hooks()) {
				check(hosts.stream().map(JsonElement::getAsJsonObject).filter(host -> text(host, "modId").equals(branch.modId()))
						.flatMap(host -> host.getAsJsonArray("hooks").asList().stream()).map(JsonElement::getAsJsonObject)
						.anyMatch(entry -> text(entry, "branch").equals(branch.name()) && lists(entry, hook)),
						"The hook list lacks " + branch.modId() + ": " + hook.owner() + "#" + hook.name() + hook.desc() + ", " + hook.anchorLabel());
			}
		}
	}

	private static boolean lists(JsonObject entry, HookTarget hook) {
		return entry.getAsJsonArray("members").asList().stream().map(JsonElement::getAsJsonObject)
				.anyMatch(member -> text(member, "owner").equals(hook.owner()) && text(member, "desc").equals(hook.desc())
						&& (hook.name().equals(HookTarget.ANY_NAME) || text(member, "name").equals(hook.name()))
						&& member.getAsJsonArray("access").toString().equals(hook.isStatic() ? "[\"static\"]" : "[\"!static\"]"))
				&& (hook.anchorLabel().equals("code") || entry.getAsJsonArray("anchors").asList().stream().map(JsonElement::getAsJsonObject)
				.anyMatch(anchor -> hook.anchorLabel().equals(text(anchor, "type") + " " + text(anchor, "owner") + "#" + text(anchor, "name") + text(anchor, "desc"))));
	}

	private static String text(JsonObject object, String key) {
		return object.get(key).getAsString();
	}

	private static void iris() {
		check(iris(true, SKY, irisMod()) == 2 && iris(true, COMPOSITE, irisMod()) == 1, "A complete Iris must take every mixin");
		check(iris(false, SKY, irisMod()) == 0 && iris(false, COMPOSITE, irisMod()) == 0, "Without Iris no mixin may be applied");
		check(iris(true, SKY, irisMod().withoutCall("getTimeOfDay")) == 0
				&& iris(true, COMPOSITE, irisMod().withoutCall("getTimeOfDay")) == 1, "The sky and the composite are guarded apart");
		check(iris(true, SKY, irisMod().withoutCall("renderAll")) == 2
				&& iris(true, COMPOSITE, irisMod().withoutCall("renderAll")) == 0, "The composite mixin was applied without its call");
		check(iris(true, SKY, irisMod().without("getWorldDayTime")) == 0, "A sky mixin was applied without the day time");
	}

	private static long iris(boolean present, List<String> mixins, Classes classes) {
		var guard = new IrisRenderMixinGuard(() -> present, classes::read);
		return mixins.stream().filter(guard::shouldApply).count();
	}

	private static Classes irisMod() {
		var mod = new Classes();
		for (String owner : List.of("uniforms/CelestialUniforms", "shadows/ShadowRenderer")) {
			mod.add(IRIS + owner, Opcodes.ACC_STATIC, "getSkyAngle", "()F", call(Opcodes.INVOKEVIRTUAL, LEVEL, "getTimeOfDay", "(F)F"));
		}
		mod.add(IRIS + "uniforms/WorldTimeUniforms", Opcodes.ACC_STATIC, "getWorldDayTime", "()I", new InsnNode(Opcodes.IRETURN));
		mod.add(IRIS + "pipeline/IrisRenderingPipeline", 0, "finalizeLevelRendering", "()V",
				call(Opcodes.INVOKEVIRTUAL, RENDERER, "renderAll", "()V"));
		return mod;
	}

	private static MethodInsnNode call(int opcode, String owner, String name, String desc) {
		return new MethodInsnNode(opcode, owner, name, desc, false);
	}

	private static final class Classes {
		final Map<String, ClassNode> nodes = new HashMap<>();

		ClassNode read(String name) throws ClassNotFoundException {
			ClassNode node = nodes.get(name.replace('.', '/'));
			if (node == null) throw new ClassNotFoundException(name);
			return node;
		}

		void add(String owner, int access, String name, String desc, AbstractInsnNode... code) {
			var method = new MethodNode(access, name, desc, null, null);
			for (AbstractInsnNode insn : code) method.instructions.add(insn);
			method.instructions.add(new InsnNode(Opcodes.NOP));
			var node = nodes.computeIfAbsent(owner, key -> new ClassNode());
			node.name = owner;
			node.methods.add(method);
		}

		Classes without(String name) {
			nodes.values().forEach(node -> node.methods.removeIf(method -> method.name.equals(name)));
			return this;
		}

		Classes withoutCall(String name) {
			for (ClassNode node : nodes.values()) {
				for (MethodNode method : node.methods) {
					for (AbstractInsnNode insn : method.instructions.toArray()) {
						if (insn instanceof MethodInsnNode call && call.name.equals(name)) method.instructions.remove(insn);
					}
				}
			}
			return this;
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) throw new AssertionError(message);
	}
}
