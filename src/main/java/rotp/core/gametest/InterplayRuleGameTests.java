package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.InterplayEvent;
import rotp.core.api.interplay.InterplayRule;
import rotp.core.api.interplay.InterplayRules;
import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class InterplayRuleGameTests {
	private static final ResourceLocation RAPIER = JojoMod.resLoc("rapier_deflect");

	private InterplayRuleGameTests() {}

	@GameTest(template = "empty")
	public static void duplicateInterplayIdPreservesOriginalRule(GameTestHelper helper) {
		boolean rejected = false;
		try {
			InterplayRules.register(RAPIER, InterplayRule.of(Element.COLD, "unrelated"));
		}
		catch (IllegalStateException expected) {
			rejected = true;
		}
		helper.assertTrue(rejected, "Accepted duplicate interplay id");
		List<InterplayRules.Entry> matches = InterplayRules.lookup(Element.FIRE, "silver_chariot");
		for (String path : List.of("rapier_deflect", "rapier_hit", "rapier_projectile", "rapier_block")) {
			helper.assertTrue(matches.stream().anyMatch(entry -> entry.id().equals(JojoMod.resLoc(path))
					&& entry.rule().stands().equals(List.of(JojoMod.resLoc("magicians_red"), JojoMod.resLoc("silver_chariot")))
					&& entry.nameKey().equals("interplay.jojo_ripples." + path + ".name")
					&& entry.hintKey().equals("interplay.jojo_ripples." + path + ".hint")), "Missing metadata for " + path);
		}
		helper.assertTrue(InterplayRules.lookup(Element.COLD, "silver_chariot").stream().noneMatch(e -> e.id().equals(RAPIER))
				&& InterplayRules.lookup(Element.FIRE, "unrelated").stream().noneMatch(e -> e.id().equals(RAPIER)),
				"Lookup ignored the element or target");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void cancelledInterplaySkipsActionAndPost(GameTestHelper helper) {
		Player source = helper.makeMockPlayer(GameType.SURVIVAL);
		Player target = helper.makeMockPlayer(GameType.SURVIVAL);
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		List<String> order = new ArrayList<>();
		Runnable effect = () -> order.add("action");
		Consumer<InterplayEvent.Pre> pre = event -> {
			if (event.getSource() == source) {
				helper.assertTrue(event.getTarget() == target && event.getId().equals(RAPIER)
						&& event.getElement() == Element.FIRE && pos.equals(event.getPos()), "Wrong pre-contact context");
				if (order.isEmpty()) {
					event.setCanceled(true);
				}
				order.add("pre");
			}
		};
		Consumer<InterplayEvent.Post> post = event -> {
			if (event.getSource() == source) {
				helper.assertTrue(event.getTarget() == target && event.getId().equals(RAPIER)
						&& event.getElement() == Element.FIRE && pos.equals(event.getPos()), "Wrong post-contact context");
				order.add("post");
			}
		};
		NeoForge.EVENT_BUS.addListener(InterplayEvent.Pre.class, pre);
		NeoForge.EVENT_BUS.addListener(InterplayEvent.Post.class, post);
		try {
			helper.assertTrue(!InterplayRules.trigger(RAPIER, Element.COLD, source, target, pos, effect)
					&& !InterplayRules.trigger(JojoMod.resLoc("unregistered_test"), Element.FIRE, source, target, pos, effect)
					&& order.isEmpty(), "Unknown or mismatched rule dispatched");
			helper.assertTrue(!InterplayRules.trigger(RAPIER, Element.FIRE, source, target, pos, effect)
					&& order.equals(List.of("pre")), "Cancelled rule performed its effect or posted Post");
			helper.assertTrue(InterplayRules.trigger(RAPIER, Element.FIRE, source, target, pos, effect)
					&& order.equals(List.of("pre", "pre", "action", "post")), "Expected one action between Pre and Post");
		}
		finally {
			NeoForge.EVENT_BUS.unregister(post);
			NeoForge.EVENT_BUS.unregister(pre);
		}
		helper.succeed();
	}
}
