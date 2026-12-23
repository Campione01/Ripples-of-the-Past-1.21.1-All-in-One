package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.UsableWithStandOutItems;
import rotp.core.core.JojoMod;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * R773 G6-D4: with The World out, DIO's Diary never got a right click - a tap was the heavy punch, a hold the guard - so
 * its ascension hold could not start; only Left Alt (the Stand controls off) let the click through. An item of
 * jojo_ripples:usable_with_stand_out now keeps a bare right click while the Stand's controls are up, a tap and a hold
 * alike (both start with the same press, which is where the client decides). Shift (the default grab chord), the
 * Variation key and every other item go to the Stand as before. The client's routing is read from
 * UsableWithStandOutItems' decisions, which InputHandler calls (checked in its bytecode, as the dedicated server loads
 * no client class).
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandOutItemUseGameTests {
	private static final String INPUT = "rotp/core/client/input/InputHandler";
	private static final String CLICK = "rotp/core/client/input/StandVanillaClickInput";
	private static final String RULE = "rotp/core/api/stand/UsableWithStandOutItems";
	private static final String GUARD = "shouldPreserveStandOutItemUse";
	/** The one rule the routing and the HUD both ask (InputHandler). */
	private static final String SHARED = "standOutItemTakesPress";
	private static final String HUD = "rotp/core/client/ui/hud_power/PowerHudControlsElement";
	private static final String SLOT_UI = "rotp/core/client/ui/hud_power/PowerHudControlsElement$AbilityBindUI";
	/** Stands in for DIO's Diary, an add-on item: bound into the tag only while a test reads it. */
	private static final Item TAGGED = Items.WRITABLE_BOOK;
	private static final Item UNTAGGED = Items.STICK;

	private StandOutItemUseGameTests() {}

	private enum Press { TAP, HOLD }

	// what InputHandler reads as a bare press: no modifier key (getCurModifier() == NONE) and no Variation key held
	private enum Modifier {
		NONE(true), SNEAK(false), VARIATION(false), GRAB_CHORD(false);

		final boolean bare;

		Modifier(boolean bare) {
			this.bare = bare;
		}
	}

	private record Hands(String name, Item main, Item off, boolean taggedFirst) {
		ItemStack mainStack() {
			return main == null ? ItemStack.EMPTY : new ItemStack(main);
		}

		ItemStack offStack() {
			return off == null ? ItemStack.EMPTY : new ItemStack(off);
		}
	}

	private static List<Hands> hands() {
		return List.of(
				new Hands("tagged item in the main hand", TAGGED, null, true),
				new Hands("tagged item in the main hand, another in the off hand", TAGGED, UNTAGGED, true),
				new Hands("tagged item in the off hand, main hand empty", null, TAGGED, true),
				// vanilla tries the main hand first: its item keeps today's Stand routing
				new Hands("tagged item in the off hand, another item in the main hand", UNTAGGED, TAGGED, false),
				new Hands("untagged item in the main hand", UNTAGGED, null, false),
				new Hands("untagged items in both hands", UNTAGGED, UNTAGGED, false),
				new Hands("empty hands", null, null, false));
	}

	/** Where the client sends a right click with the Stand's controls up: true for vanilla, false for the Stand. */
	private static boolean keepsRightClick(boolean standControls, boolean useKey, Modifier modifier, Hands hands) {
		return UsableWithStandOutItems.keepsRightClick(standControls, useKey, modifier.bare,
				UsableWithStandOutItems.inUseHand(hands.mainStack(), hands.offStack()));
	}

	@GameTest(template = "empty", batch = "stand_out_item_use_routing", timeoutTicks = 20)
	public static void aTaggedItemKeepsTheBareRightClickWithTheStandOut(GameTestHelper helper) {
		Runnable restoreTags = bindTag(UsableWithStandOutItems.TAG, TAGGED);
		List<String> wrong = new ArrayList<>();
		try {
			helper.assertTrue(new ItemStack(TAGGED).is(UsableWithStandOutItems.TAG)
					&& !new ItemStack(UNTAGGED).is(UsableWithStandOutItems.TAG), "Setup: the test item is not in the tag");
			for (Hands hands : hands()) {
				for (Press press : Press.values()) {
					for (Modifier modifier : Modifier.values()) {
						boolean expected = hands.taggedFirst() && modifier.bare;
						if (keepsRightClick(true, true, modifier, hands) != expected) {
							wrong.add(hands.name() + " / " + press + " / " + modifier + ": "
									+ (expected ? "went to the Stand, not to the item" : "left the Stand's controls"));
						}
						if (keepsRightClick(false, true, modifier, hands)) {
							wrong.add(hands.name() + " / " + press + " / " + modifier + ": another power's right-button move lost the click");
						}
						if (keepsRightClick(true, false, modifier, hands)) {
							wrong.add(hands.name() + " / " + press + " / " + modifier + ": a key other than use left the Stand's controls");
						}
					}
				}
			}
		}
		finally {
			restoreTags.run();
		}
		helper.assertTrue(wrong.isEmpty(), "A right click with the Stand out went the wrong way:\n  " + String.join("\n  ", wrong));
		helper.assertTrue(!UsableWithStandOutItems.isTagged(new ItemStack(TAGGED)), "The test's tag binding was not undone");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "stand_out_item_use_routing", timeoutTicks = 20)
	public static void everyRightClickOfTheClientAsksTheTag(GameTestHelper helper) {
		helper.assertTrue(calls(INPUT, "findControlSchemeForInput", INPUT, GUARD),
				"A raw right-button press finds the Stand's controls without asking the item's tag (the tap and the hold of G6-D4)");
		helper.assertTrue(calls(INPUT, "shouldPreserveSemanticVanillaUsePress", INPUT, GUARD)
				&& calls(CLICK, "onVanillaClickInput", INPUT, "shouldPreserveSemanticVanillaUsePress"),
				"Vanilla's use click (StandVanillaClickInput, the grab chord's conflict context) does not ask the item's tag");
		helper.assertTrue(calls(INPUT, GUARD, INPUT, SHARED) && calls(INPUT, SHARED, RULE, "keepsRightClick")
				&& calls(INPUT, SHARED, RULE, "inUseHand"),
				"InputHandler decides the item's right click without UsableWithStandOutItems");
		helper.assertTrue(calls(INPUT, GUARD, INPUT, "isVariationKeyHeld")
				&& reads(INPUT, SHARED, "net/neoforged/neoforge/client/settings/KeyModifier", "NONE"),
				"A press with Shift or the Variation key could leave the Stand's controls with a tagged item in hand");
		helper.assertTrue(calls(INPUT, SHARED, "net/minecraft/world/entity/player/Player", "getMainHandItem")
				&& calls(INPUT, SHARED, "net/minecraft/world/entity/player/Player", "getOffhandItem"),
				"The item's tag is not read from the player's hands");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "stand_out_item_use_data", timeoutTicks = 20)
	public static void theCoreTagsItsKnivesForTheWorldsVolley(GameTestHelper helper) {
		// StandEntity.onKnivesThrow: The World throws knives with its user only while it is out
		ItemStack knives = new ItemStack(ModItems.KNIFE.get(), 8);
		helper.assertTrue(UsableWithStandOutItems.isTagged(knives), "jojo_ripples:knife is not in jojo_ripples:usable_with_stand_out");
		helper.assertTrue(UsableWithStandOutItems.inUseHand(knives, ItemStack.EMPTY)
				&& UsableWithStandOutItems.keepsRightClick(true, true, true, true),
				"A right click with knives still goes to The World's heavy punch and guard");
		helper.assertTrue(UsableWithStandOutItems.TAG.location().toString().equals("jojo_ripples:usable_with_stand_out"),
				"The tag's name changed: add-ons' data files name jojo_ripples:usable_with_stand_out");
		helper.succeed();
	}

	// the hold half of G6-D4 on the server: nothing there ends a use that the client let through with The World out
	@GameTest(template = "empty", batch = "stand_out_item_use_hold", timeoutTicks = 80)
	public static void aUseHeldWithTheWorldOutRunsToItsEnd(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.moveTo(at.x, at.y, at.z, 0, 0);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the player");
		StandPower power = PowerClass.STAND.attachGet(player);
		try {
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.THE_WORLD.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give The World");
			helper.assertTrue(ModStands.THE_WORLD.get().summon(player, power) && power.getSummonedStandEntity() != null,
					"Could not summon The World");
			ItemStack bottle = new ItemStack(Items.HONEY_BOTTLE);
			player.setItemInHand(InteractionHand.MAIN_HAND, bottle);
			bottle.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
			helper.assertTrue(player.isUsingItem(), "The held use did not start with The World out");
		}
		catch (RuntimeException setupFailed) {
			GameTestPlayers.discardAfterFailedSetup(player);
			throw setupFailed;
		}
		helper.runAfterDelay(50, () -> {
			try {
				helper.assertTrue(!player.isUsingItem() && player.getMainHandItem().is(Items.GLASS_BOTTLE),
						"The use held with The World out did not run to its end: using " + player.isUsingItem() + ", in hand "
								+ player.getMainHandItem());
				helper.assertTrue(power.isSummoned(), "The World went away while its user held the use");
			}
			finally {
				GameTestPlayers.discardAfterFailedSetup(player);
			}
			helper.succeed();
		});
	}

	/**
	 * The coordinator's rule (12-03, with RMB-4): the main hand's item decides the right click, and an empty main hand leaves
	 * it to the off hand, in vanilla's order. So a tagged item in the off hand behind an empty main hand keeps the bare right
	 * click: the client reads both hands, and the server lets the off hand's held use run with The World out.
	 */
	@GameTest(template = "empty", batch = "stand_out_item_use_off_hand", timeoutTicks = 80)
	public static void anEmptyMainHandLeavesTheRightClickToATaggedOffHandItem(GameTestHelper helper) {
		Runnable restoreTags = bindTag(UsableWithStandOutItems.TAG, TAGGED);
		try {
			ItemStack tagged = new ItemStack(TAGGED);
			boolean offHandFirst = UsableWithStandOutItems.inUseHand(ItemStack.EMPTY, tagged);
			helper.assertTrue(offHandFirst && UsableWithStandOutItems.keepsRightClick(true, true, true, offHandFirst),
					"With the main hand empty, a tagged item in the off hand does not keep the bare right click with the Stand out");
			helper.assertTrue(!UsableWithStandOutItems.keepsRightClick(true, true, false, offHandFirst),
					"With the main hand empty, Shift or the Variation key let the off hand's tagged item take the right click");
			helper.assertTrue(!UsableWithStandOutItems.inUseHand(new ItemStack(UNTAGGED), tagged),
					"An untagged item in the main hand let the off hand's tagged item take the right click (RMB-4)");
		}
		finally {
			restoreTags.run();
		}
		helper.assertTrue(passesBothHands(), "InputHandler does not hand the off hand's item to UsableWithStandOutItems.inUseHand");

		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.moveTo(at.x, at.y, at.z, 0, 0);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the player");
		StandPower power = PowerClass.STAND.attachGet(player);
		try {
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.THE_WORLD.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give The World");
			helper.assertTrue(ModStands.THE_WORLD.get().summon(player, power) && power.getSummonedStandEntity() != null,
					"Could not summon The World");
			ItemStack bottle = new ItemStack(Items.HONEY_BOTTLE);
			player.setItemInHand(InteractionHand.OFF_HAND, bottle);
			// vanilla's order: the empty main hand passes, then the off hand is used
			helper.assertTrue(!player.getMainHandItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND).getResult()
					.consumesAction(), "Setup: the empty main hand took the use");
			bottle.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
			helper.assertTrue(player.isUsingItem() && player.getUsedItemHand() == InteractionHand.OFF_HAND,
					"The off hand's held use did not start with The World out");
		}
		catch (RuntimeException setupFailed) {
			GameTestPlayers.discardAfterFailedSetup(player);
			throw setupFailed;
		}
		helper.runAfterDelay(50, () -> {
			try {
				helper.assertTrue(!player.isUsingItem() && player.getOffhandItem().is(Items.GLASS_BOTTLE),
						"The off hand's use held with The World out did not run to its end: using " + player.isUsingItem()
								+ ", in the off hand " + player.getOffhandItem());
				helper.assertTrue(power.isSummoned(), "The World went away while its user held the off hand's use");
			}
			finally {
				GameTestPlayers.discardAfterFailedSetup(player);
			}
			helper.succeed();
		});
	}

	/**
	 * With a tagged item in the hand vanilla tries first, the HUD must not promise the Stand's move on the bare use key: it
	 * draws that row as it draws an unusable slot, and asks the routing's own rule (InputHandler.standOutItemTakesPress) with
	 * the modifier and Variation key held now, so the dimmed row and the skipped move cannot drift apart. The Shift and
	 * Variation rows stay as they are. Read from the client classes' bytecode.
	 */
	@GameTest(template = "empty", batch = "stand_out_item_use_routing", timeoutTicks = 20)
	public static void theHudDimsTheStandsRowTheItemTakes(GameTestHelper helper) {
		helper.assertTrue(calls(HUD, "prepare", INPUT, SHARED) && calls(HUD, "prepare", INPUT, "isVanillaUseKey"),
				"The HUD does not ask InputHandler.standOutItemTakesPress whether the held item takes the bare right click");
		helper.assertTrue(!callsAny(HUD, "prepare", RULE),
				"The HUD reads the tag with a hand rule of its own instead of the routing's");
		helper.assertTrue(passesHeldModifiers(HUD, "prepare") && passesHeldModifiers(INPUT, GUARD),
				"The HUD or the routing asks the rule without the modifier and the Variation key held now");
		helper.assertTrue(writes(HUD, "prepare", SLOT_UI, "givenToItem"), "The HUD does not mark the row the held item takes");
		helper.assertTrue(reads(HUD, "slotColor", SLOT_UI, "givenToItem") && calls(HUD, "renderAbility", HUD, "slotColor"),
				"A row the held item takes is not drawn as an unusable slot");
		helper.succeed();
	}

	/** The call of the shared rule takes the modifier from a local (the one held now) and the Variation key's state. */
	private static boolean passesHeldModifiers(String type, String method) {
		return read(type).methods.stream()
				.filter(candidate -> candidate.name.equals(method))
				.anyMatch(candidate -> {
					AbstractInsnNode[] code = candidate.instructions.toArray();
					for (int i = 0; i < code.length; i++) {
						if (code[i] instanceof MethodInsnNode call && call.owner.equals(INPUT) && call.name.equals(SHARED)) {
							int variation = previous(code, i);
							int receiver = previous(code, variation);
							int modifier = previous(code, receiver);
							return variation >= 0 && modifier >= 0
									&& code[variation] instanceof MethodInsnNode held && held.name.equals("isVariationKeyHeld")
									&& code[receiver].getOpcode() == Opcodes.ALOAD
									&& code[modifier] instanceof VarInsnNode local && local.getOpcode() == Opcodes.ALOAD;
						}
					}
					return false;
				});
	}

	private static int previous(AbstractInsnNode[] code, int from) {
		int at = from - 1;
		while (at >= 0 && code[at].getOpcode() < 0) {
			at--;
		}
		return at;
	}

	private static boolean callsAny(String type, String method, String owner) {
		return read(type).methods.stream()
				.filter(candidate -> candidate.name.equals(method))
				.flatMap(candidate -> Arrays.stream(candidate.instructions.toArray()))
				.anyMatch(insn -> insn instanceof MethodInsnNode call && call.owner.equals(owner));
	}

	private static boolean writes(String type, String method, String owner, String field) {
		return read(type).methods.stream()
				.filter(candidate -> candidate.name.equals(method))
				.flatMap(candidate -> Arrays.stream(candidate.instructions.toArray()))
				.anyMatch(insn -> insn instanceof FieldInsnNode put && put.getOpcode() == Opcodes.PUTFIELD
						&& put.owner.equals(owner) && put.name.equals(field));
	}

	/** The shared rule hands both hands' items to the two-stack inUseHand: the main hand's, then the off hand's. */
	private static boolean passesBothHands() {
		String player = "net/minecraft/world/entity/player/Player";
		String twoStacks = "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z";
		return read(INPUT).methods.stream()
				.filter(candidate -> candidate.name.equals(SHARED))
				.anyMatch(guard -> {
					List<String> order = new ArrayList<>();
					for (var insn : guard.instructions.toArray()) {
						if (insn instanceof MethodInsnNode call) {
							if (call.owner.equals(player) && (call.name.equals("getMainHandItem") || call.name.equals("getOffhandItem"))) {
								order.add(call.name);
							}
							else if (call.owner.equals(RULE) && call.name.equals("inUseHand") && call.desc.equals(twoStacks)) {
								order.add("inUseHand");
							}
						}
					}
					int main = order.indexOf("getMainHandItem");
					int off = order.indexOf("getOffhandItem");
					int rule = order.indexOf("inUseHand");
					return main >= 0 && off == main + 1 && rule == off + 1;
				});
	}

	static Runnable bindTag(TagKey<Item> tag, Item... added) {
		Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
		BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
		// the registry keeps a set that a later binding leaves out: a tag no data file defines has to be bound empty again, or the next test finds it filled
		List<Holder<Item>> present = original.computeIfAbsent(tag, undefined -> List.of());
		Map<TagKey<Item>, List<Holder<Item>>> modified = new IdentityHashMap<>(original);
		modified.put(tag, Stream.concat(present.stream(),
				Arrays.stream(added).<Holder<Item>>map(Item::builtInRegistryHolder)).toList());
		BuiltInRegistries.ITEM.bindTags(modified);
		return () -> BuiltInRegistries.ITEM.bindTags(original);
	}

	private static ClassNode read(String type) {
		try (InputStream in = StandOutItemUseGameTests.class.getResourceAsStream("/" + type + ".class")) {
			if (in == null) {
				throw new IllegalStateException("Missing class file " + type);
			}
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			return node;
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + type, e);
		}
	}

	private static boolean calls(String type, String method, String owner, String name) {
		return read(type).methods.stream()
				.filter(candidate -> candidate.name.equals(method))
				.flatMap(candidate -> Arrays.stream(candidate.instructions.toArray()))
				.anyMatch(insn -> insn instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name));
	}

	private static boolean reads(String type, String method, String owner, String field) {
		return read(type).methods.stream()
				.filter(candidate -> candidate.name.equals(method))
				.flatMap(candidate -> Arrays.stream(candidate.instructions.toArray()))
				.anyMatch(insn -> insn instanceof FieldInsnNode get && get.owner.equals(owner) && get.name.equals(field));
	}
}
