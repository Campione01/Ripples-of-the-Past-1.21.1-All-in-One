package rotp.core.gametest;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import rotp.core.api.stand.StandBlow;
import rotp.core.api.stand.StandWeaponHand;
import rotp.core.api.stand.StandWeaponProfile;
import rotp.core.api.stand.StandWeaponProfiles;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.impl.stands._entitybase.StandEntityBlockAbility;
import rotp.core.impl.stands.silverchariot.SilverChariotState;
import rotp.core.init.ModSoundEvents;
import rotp.core.network.s2c.TrBarrageHitSoundPacket;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegistryManager;

/**
 * A Stand that holds a weapon it knows how to fight with ({@link StandWeaponProfiles}): the hand each blow strikes with, how
 * that hand sounds, Silver Chariot with two blades and with the weapon alone; and Stands that hold an ordinary sword, which
 * fight as with empty hands. No other test puts a hoe into a Stand's hand.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandWeaponGameTests {
	private static final String SOUNDS = "stand_weapon_sounds";
	private static final String NO_RAPIER = "jojo.message.action_condition.chariot_rapier";

	private static final Holder<SoundEvent> LIGHT_HIT = SoundEvents.NOTE_BLOCK_BELL;
	private static final Holder<SoundEvent> HEAVY_HIT = SoundEvents.NOTE_BLOCK_CHIME;
	private static final Holder<SoundEvent> BARRAGE_HIT = SoundEvents.NOTE_BLOCK_FLUTE;

	private static final Item STRIKES = weapon(Items.WOODEN_HOE, StandWeaponHand.WEAPON);
	private static final Item SPARED = weapon(Items.STONE_HOE, StandWeaponHand.EMPTY);
	private static final Item IN_TURN = weapon(Items.IRON_HOE, StandWeaponHand.IN_TURN);
	private static final Item AS_USUAL = weapon(Items.GOLDEN_HOE, StandWeaponHand.USUAL);

	private StandWeaponGameTests() {}

	private static Item weapon(Item item, StandWeaponHand hand) {
		StandWeaponProfiles.register(item.builtInRegistryHolder(), profile(hand));
		return item;
	}

	private static StandWeaponProfile profile(StandWeaponHand hand) {
		return StandWeaponProfile.builder().blow(StandBlow.LIGHT, hand, null, LIGHT_HIT)
				.blow(StandBlow.HEAVY, hand, null, HEAVY_HIT).blow(StandBlow.BARRAGE, hand, null, BARRAGE_HIT).build();
	}

	// ---- which hand

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void aStandWeaponsProfileChoosesTheStrikingHand(GameTestHelper helper) {
		StandTaskTargetOffsetGameTests.withStand(helper, "star_platinum", scene -> {
			for (InteractionHand held : InteractionHand.values()) {
				InteractionHand other = other(held);
				verifyBlows(scene, STRIKES, held, held, false);
				verifyBlows(scene, SPARED, held, other, false);
				verifyBlows(scene, IN_TURN, held, null, true);
				verifyBlows(scene, AS_USUAL, held, null, false);
			}
		});
		helper.succeed();
	}

	/** @param only the hand of every blow, null for hands that take turns */
	private static void verifyBlows(StandTaskTargetOffsetGameTests.Scene scene, Item weapon, InteractionHand held,
			@Nullable InteractionHand only, boolean barrageInTurn) {
		GameTestHelper helper = scene.helper();
		StandEntity stand = scene.stand();
		String what = weapon + " in the " + held;
		stand.setItemInHand(held, new ItemStack(weapon));
		for (String ability : List.of("punch", "heavy_punch", "heavy_charged")) {
			List<InteractionHand> hands = hands(scene, ability);
			helper.assertTrue(only != null ? hands.stream().allMatch(hand -> hand == only) : takeTurns(hands),
					what + ": four of " + ability + " strike with " + hands + ", not " + (only != null ? "each with the " + only : "in turn"));
		}
		StandEntityBarrage barrage = (StandEntityBarrage) begin(scene, "barrage");
		helper.assertTrue(barrage.getStrikingHand() == only && barrage.strikesInTurn() == barrageInTurn,
				what + ": its barrage strikes with " + barrage.getStrikingHand() + ", in turn: " + barrage.strikesInTurn());
		stand.setItemInHand(held, ItemStack.EMPTY);
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void silverChariotTakesASecondSwordInTheRightHandAndTheRapierInTheLeft(GameTestHelper helper) {
		for (boolean armor : new boolean[] { true, false }) {
			StandTaskTargetOffsetGameTests.withStand(helper, "silver_chariot", scene -> {
				StandEntity stand = scene.stand();
				equip(scene, true, armor);
				// both blades take turns whatever the profile says
				for (Item weapon : List.of(STRIKES, SPARED, AS_USUAL)) {
					stand.setItemInHand(MAIN_HAND, new ItemStack(weapon));
					verifyChariot(scene, "armor " + armor + ", " + weapon + " and the rapier", null, OFF_HAND, OFF_HAND, MAIN_HAND, "block");
				}
				stand.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
				stand.setItemInHand(OFF_HAND, new ItemStack(STRIKES));
				verifyChariot(scene, "armor " + armor + ", the weapon in the other hand", null, MAIN_HAND, MAIN_HAND, OFF_HAND, "block");

				equip(scene, false, armor);
				verifyChariot(scene, "armor " + armor + ", the weapon alone in the other hand", OFF_HAND, MAIN_HAND, OFF_HAND, OFF_HAND, "block");
				stand.setItemInHand(OFF_HAND, ItemStack.EMPTY);
				stand.setItemInHand(MAIN_HAND, new ItemStack(SPARED));
				verifyChariot(scene, "armor " + armor + ", the weapon alone", MAIN_HAND, OFF_HAND, MAIN_HAND, MAIN_HAND, "block");
				for (String move : List.of("light_attack", "melee_barrage", "dash_attack", "sweeping_attack")) {
					helper.assertTrue(!lacksRapier(scene, move), "with a weapon in its hand Silver Chariot is refused its " + move);
				}
				helper.assertTrue(lacksRapier(scene, "rapier_launch"), "the weapon was taken for a rapier to shoot");
				// an ordinary sword is no blade to it, as ever
				stand.setItemInHand(MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
				helper.assertTrue(lacksRapier(scene, "melee_barrage") && lacksRapier(scene, "sweeping_attack")
						&& "no_rapier_block".equals(StandEntityBlockAbility.blockAnim(stand).name()),
						"without its rapier Silver Chariot fights with an ordinary sword");
				stand.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
			});
		}
		helper.succeed();
	}

	/**
	 * @param only the hand of the light blows and the barrage, null for both in turn
	 * @param rapier the hand the rapier or its bare guard is in
	 */
	private static void verifyChariot(StandTaskTargetOffsetGameTests.Scene scene, String what, @Nullable InteractionHand only,
			InteractionHand rapier, InteractionHand thrust, InteractionHand cut, String guard) {
		GameTestHelper helper = scene.helper();
		StandEntity stand = scene.stand();
		helper.assertTrue(stand.getSilverChariotRapierHand() == rapier, what + ": the rapier is in the " + stand.getSilverChariotRapierHand());
		List<InteractionHand> light = hands(scene, "light_attack");
		helper.assertTrue(only != null ? light.stream().allMatch(hand -> hand == only) : takeTurns(light),
				what + ": four light attacks strike with " + light);
		StandEntityBarrage barrage = (StandEntityBarrage) begin(scene, "melee_barrage");
		helper.assertTrue(barrage.getStrikingHand() == only && barrage.strikesInTurn() == (only == null),
				what + ": the barrage strikes with " + barrage.getStrikingHand() + ", in turn: " + barrage.strikesInTurn());
		InteractionHand dash = begin(scene, "dash_attack").getStrikingHand();
		InteractionHand sweep = begin(scene, "sweeping_attack").getStrikingHand();
		helper.assertTrue(dash == thrust && sweep == cut, what + ": the dash strikes with " + dash + ", the sweep with " + sweep);
		String block = StandEntityBlockAbility.blockAnim(stand).name();
		helper.assertTrue(guard.equals(block), what + ": the guard's clip is " + block);
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void aWeaponTakenAwayInTheMiddleOfABarrageLeavesTheStandsOwnBarrage(GameTestHelper helper) {
		for (String id : List.of("star_platinum", "silver_chariot")) {
			StandTaskTargetOffsetGameTests.withStand(helper, id, scene -> {
				StandEntity stand = scene.stand();
				stand.setItemInHand(MAIN_HAND, new ItemStack(IN_TURN));
				scene.power().setStamina(scene.power().getMaxStamina());
				StandEntityBarrage barrage = (StandEntityBarrage) scene.start("silver_chariot".equals(id) ? "melee_barrage" : "barrage",
						ActionPhase.PERFORM);
				LivingComponentAction actions = LivingComponentAction.getComponent(stand);
				actions.tick();
				helper.assertTrue(barrage.strikesInTurn(), "Fixture: the hands of " + id + " do not take turns");
				stand.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
				for (int tick = 0; tick < 5; tick++) {
					actions.tick();
				}
				helper.assertTrue(stand.getCurStandAction() == barrage && barrage.getPhase() == ActionPhase.PERFORM,
						"the barrage of " + id + " ended with its weapon");
				helper.assertTrue(!barrage.strikesInTurn() && barrage.getStrikingHand() == null && stand.getSilverChariotRapierHand() == MAIN_HAND,
						id + " still strikes as with the weapon it lost");
				actions.setAction(null, scene.user(), SyncType.NO_SYNC);
			});
		}
		helper.succeed();
	}

	// ---- an ordinary sword

	@GameTest(template = "empty", timeoutTicks = 100)
	public static void aStandWithAnOrdinarySwordFightsAsWithEmptyHands(GameTestHelper helper) {
		List<InteractionHand> turns = List.of(MAIN_HAND, OFF_HAND, MAIN_HAND, OFF_HAND);
		for (String id : List.of("star_platinum", "the_world", "crazy_diamond", "gold_experience", "silver_chariot")) {
			boolean chariot = "silver_chariot".equals(id);
			// as it was before Stands knew weapons
			List<InteractionHand> expected = new ArrayList<>(chariot ? Collections.nCopies(4, MAIN_HAND) : turns);
			expected.addAll(chariot ? List.of(MAIN_HAND, MAIN_HAND) : List.of(MAIN_HAND, OFF_HAND));
			for (InteractionHand held : new InteractionHand[] { null, MAIN_HAND, OFF_HAND }) {
				StandTaskTargetOffsetGameTests.withStand(helper, id, scene -> {
					StandEntity stand = scene.stand();
					String what = id + (held != null ? " with a diamond sword in the " + held : " with empty hands");
					if (held != null) {
						stand.setItemInHand(held, new ItemStack(Items.DIAMOND_SWORD));
					}
					List<InteractionHand> struck = new ArrayList<>(hands(scene, chariot ? "light_attack" : "punch"));
					struck.addAll(hands(scene, chariot ? "sweeping_attack" : "heavy_punch").subList(0, 2));
					helper.assertTrue(struck.equals(expected), what + " strikes with " + struck + ", not " + expected);
					StandEntityBarrage barrage = (StandEntityBarrage) begin(scene, chariot ? "melee_barrage" : "barrage");
					helper.assertTrue(barrage.getStrikingHand() == null && !barrage.strikesInTurn()
							&& stand.getSilverChariotRapierHand() == MAIN_HAND && StandWeaponProfiles.held(stand) == null
							&& stand.canAlternatePunchHands() != chariot && "block".equals(StandEntityBlockAbility.blockAnim(stand).name()),
							what + " barrages or guards in another way than before");
					if (held != null) {
						stand.setItemInHand(held, ItemStack.EMPTY);
					}
				});
			}
		}
		helper.succeed();
	}

	// ---- sounds

	@GameTest(template = "empty", timeoutTicks = 60, batch = SOUNDS)
	public static void theWeaponsHandSoundsAsTheWeaponAndTheOtherAsAFist(GameTestHelper helper) {
		StandImpactSoundGameTests.Scene scene = new StandImpactSoundGameTests.Scene(helper, "stand_weapon", true);
		try {
			SoundEvent lightFist = ModSoundEvents.STAR_PLATINUM_PUNCH_LIGHT.get();
			SoundEvent heavyFist = ModSoundEvents.STAR_PLATINUM_PUNCH_HEAVY.get();
			verifyHit(helper, scene, STRIKES, "punch", LIGHT_HIT.value(), lightFist);
			verifyHit(helper, scene, STRIKES, "heavy_punch", HEAVY_HIT.value(), heavyFist);
			verifyHit(helper, scene, SPARED, "punch", lightFist, LIGHT_HIT.value());
			verifyHit(helper, scene, SPARED, "heavy_punch", heavyFist, HEAVY_HIT.value());
			verifyHit(helper, scene, Items.DIAMOND_SWORD, "punch", lightFist, LIGHT_HIT.value());

			List<Boolean> inTurn = barrageSounds(scene, IN_TURN);
			boolean alternate = inTurn.size() > 1;
			for (int i = 1; i < inTurn.size(); i++) {
				alternate &= !inTurn.get(i).equals(inTurn.get(i - 1));
			}
			helper.assertTrue(alternate, "with hands in turn every other hit of a barrage sounds as the weapon's, got " + inTurn);
			List<Boolean> weapon = barrageSounds(scene, STRIKES);
			helper.assertTrue(!weapon.isEmpty() && !weapon.contains(false), "a barrage of the weapon's hand sounds as a fist: " + weapon);
			List<Boolean> sword = barrageSounds(scene, Items.DIAMOND_SWORD);
			helper.assertTrue(!sword.isEmpty() && !sword.contains(true), "a barrage with an ordinary sword sounds as a weapon's: " + sword);
		}
		finally {
			scene.stand.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
			scene.close();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = SOUNDS)
	public static void silverChariotCutsWithItsWeaponOnceTheRapierIsShotAway(GameTestHelper helper) {
		for (Item held : List.of(STRIKES, Items.DIAMOND_SWORD)) {
			StandTaskTargetOffsetGameTests.withStand(helper, "silver_chariot", scene -> {
				StandEntity stand = scene.stand();
				equip(scene, false, true);
				stand.setItemInHand(MAIN_HAND, new ItemStack(held));
				stand.gradualSummonWeaknessTicks = 0;
				scene.power().setStamina(scene.power().getMaxStamina());
				Vec3 user = scene.user().position();
				stand.moveTo(user.x, user.y, user.z + 1, 0, 0);
				stand.setYHeadRot(0);
				Cow cow = scene.cow(new Vec3(0, 0, 2.5));
				cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
				cow.setHealth(500);
				List<SoundEvent> heard = soundsOf(helper, () -> begin(scene, "sweeping_attack").actionPerformStart());
				boolean weapon = held == STRIKES;
				helper.assertTrue(cow.getHealth() < 500 == weapon && Collections.frequency(heard, HEAVY_HIT.value()) == (weapon ? 1 : 0),
						"without its rapier Silver Chariot's sweep with " + held + " took " + (500 - cow.getHealth())
								+ " health and sounded " + Collections.frequency(heard, HEAVY_HIT.value()) + " times as the weapon");
				stand.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
			});
		}
		helper.succeed();
	}

	private static void verifyHit(GameTestHelper helper, StandImpactSoundGameTests.Scene scene, Item held, String ability,
			SoundEvent expected, SoundEvent other) {
		scene.stand.setItemInHand(MAIN_HAND, new ItemStack(held));
		Cow cow = scene.cow();
		List<SoundEvent> heard = soundsOf(helper, () -> scene.strike(ability, cow, null));
		cow.discard();
		helper.assertTrue(Collections.frequency(heard, expected) == 1 && !heard.contains(other), "a hit of " + ability + " with " + held
				+ " sounds as " + heard.stream().map(SoundEvent::getLocation).toList() + ", not once as " + expected.getLocation());
	}

	/** What the server plays while it runs this. */
	private static List<SoundEvent> soundsOf(GameTestHelper helper, Runnable blow) {
		List<SoundEvent> heard = new ArrayList<>();
		Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
			if (event.getLevel() == helper.getLevel() && event.getSound() != null) {
				heard.add(event.getSound().value());
			}
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PlayLevelSoundEvent.AtPosition.class, listener);
		try {
			blow.run();
		}
		finally {
			NeoForge.EVENT_BUS.unregister(listener);
		}
		return heard;
	}

	/** Of a barrage's hits in their order, which sounded as the weapon's. */
	private static List<Boolean> barrageSounds(StandImpactSoundGameTests.Scene scene, Item held) {
		scene.stand.setItemInHand(MAIN_HAND, new ItemStack(held));
		Cow cow = scene.cow();
		scene.barrage(cow, null);
		cow.discard();
		List<Boolean> asWeapon = new ArrayList<>();
		for (Packet<?> packet : scene.connection.packets) {
			if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof TrBarrageHitSoundPacket hit
					&& hit.standEntityId() == scene.stand.getId() && hit.hit()) {
				asWeapon.add(hit.sound().value() == BARRAGE_HIT.value());
			}
		}
		return asWeapon;
	}

	// ---- registration

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void aWeaponProfileComesFromDataFromAnItemOrFromAComponent(GameTestHelper helper) {
		helper.assertTrue(RegistryManager.getDataMap(Registries.ITEM, StandWeaponProfiles.DATA.id()) == StandWeaponProfiles.DATA,
				"the data map of the weapon profiles is not registered");
		StandWeaponProfile read = StandWeaponProfile.CODEC.parse(helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE),
				JsonParser.parseString("""
						{"light": {"hand": "weapon", "swing_sound": "minecraft:block.note_block.flute", "hit_sound": "minecraft:block.note_block.bell"},
						 "heavy": {"hand": "empty"}, "barrage": {"hand": "in_turn"},
						 "clip_variant": "test_blade", "animations": "rotp_test:blades"}""")).getOrThrow();
		StandWeaponProfile built = StandWeaponProfile.builder().blow(StandBlow.LIGHT, StandWeaponHand.WEAPON, SoundEvents.NOTE_BLOCK_FLUTE, LIGHT_HIT)
				.blow(StandBlow.HEAVY, StandWeaponHand.EMPTY).blow(StandBlow.BARRAGE, StandWeaponHand.IN_TURN)
				.clipVariant("test_blade").animations(ResourceLocation.fromNamespaceAndPath("rotp_test", "blades")).build();
		helper.assertTrue(read.equals(built), "the profile read from data is " + read + ", not " + built);

		StandWeaponProfile spirit = StandWeaponProfile.builder().clipVariant("spirit").build();
		StandWeaponProfiles.registerComponent(BuiltInRegistries.DATA_COMPONENT_TYPE.wrapAsHolder(DataComponents.CREATIVE_SLOT_LOCK), spirit);
		ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
		helper.assertTrue(StandWeaponProfiles.of(sword) == null, "an ordinary sword is a weapon");
		sword.set(DataComponents.CREATIVE_SLOT_LOCK, Unit.INSTANCE);
		ItemStack hoe = new ItemStack(STRIKES);
		helper.assertTrue(profile(StandWeaponHand.WEAPON).equals(StandWeaponProfiles.of(hoe)), "the item's own profile is " + StandWeaponProfiles.of(hoe));
		hoe.set(DataComponents.CREATIVE_SLOT_LOCK, Unit.INSTANCE);
		helper.assertTrue(StandWeaponProfiles.of(sword) == spirit && StandWeaponProfiles.of(hoe) == spirit,
				"what dwells in a sword does not make it a weapon, or gives way to the item's own profile");

		StandWeaponProfiles.register(Items.WOODEN_HOE.builtInRegistryHolder(), profile(StandWeaponHand.WEAPON));
		boolean refused = false;
		try {
			StandWeaponProfiles.register(Items.WOODEN_HOE.builtInRegistryHolder(), spirit);
		}
		catch (IllegalStateException e) {
			refused = true;
		}
		helper.assertTrue(refused && profile(StandWeaponHand.WEAPON).equals(StandWeaponProfiles.of(new ItemStack(STRIKES))),
				"a second profile for one item was taken");
		helper.succeed();
	}

	// ---- fixture

	private static InteractionHand other(InteractionHand hand) {
		return hand == MAIN_HAND ? OFF_HAND : MAIN_HAND;
	}

	private static boolean takeTurns(List<InteractionHand> hands) {
		for (int i = 1; i < hands.size(); i++) {
			if (hands.get(i) == hands.get(i - 1)) {
				return false;
			}
		}
		return !hands.contains(null);
	}

	/** The hands of four such blows, one after the other. */
	private static List<InteractionHand> hands(StandTaskTargetOffsetGameTests.Scene scene, String ability) {
		List<InteractionHand> hands = new ArrayList<>();
		for (int blow = 0; blow < 4; blow++) {
			hands.add(begin(scene, ability).getStrikingHand());
		}
		return hands;
	}

	private static EntityActionInstance begin(StandTaskTargetOffsetGameTests.Scene scene, String name) {
		StandEntity stand = scene.stand();
		stand.summonLockTicks = 0;
		// two blows are never struck in one tick
		stand.tickCount += 2;
		EntityActionInstance action = ((EntityActionType) ability(scene.helper(), scene.power(), name))
				.initActionOnAbilityUse(scene.helper().getLevel(), scene.user(), stand, null);
		LivingComponentAction.getComponent(stand).setAction(action, scene.user(), SyncType.NO_SYNC);
		scene.helper().assertTrue(stand.getCurStandAction() == action, "Fixture: " + name + " did not start");
		return action;
	}

	private static Ability ability(GameTestHelper helper, StandPower power, String name) {
		if (power.getAbility(name) == null) {
			power.getCurTypeData()._setSkillUnlocked(name, true, false);
		}
		Ability ability = power.getAbility(name);
		helper.assertTrue(ability instanceof EntityActionType, "Missing action " + name);
		return ability;
	}

	private static void equip(StandTaskTargetOffsetGameTests.Scene scene, boolean rapier, boolean armor) {
		SilverChariotState state = SilverChariotState.get(scene.user());
		state.setHasRapier(rapier);
		state.setHasArmor(armor);
		scene.stand().refreshSilverChariotStateAfterMutation(scene.user());
		scene.helper().assertTrue(scene.stand().isSilverChariotRapierVisible() == rapier && scene.stand().isSilverChariotArmorVisible() == armor,
				"Fixture: Silver Chariot does not show rapier " + rapier + ", armor " + armor);
	}

	private static boolean lacksRapier(StandTaskTargetOffsetGameTests.Scene scene, String move) {
		Component warning = ability(scene.helper(), scene.power(), move).checkSpecificConditions(scene.power()).getWarning();
		return warning != null && warning.getContents() instanceof TranslatableContents contents && NO_RAPIER.equals(contents.getKey());
	}
}
