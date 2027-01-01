package rotp.core.gametest;

import java.io.IOException;
import java.io.Reader;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GEStuckObjectsState;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mechanics.resolve.ResolveCounter;
import rotp.core.network.s2c.TrGEStuckObjectsPacket;
import rotp.core.powersystem.standpower.StandAwakening;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.tags.TagEntry;
import net.minecraft.tags.TagFile;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What 1.16 Gold Experience did and the port had lost (creature design D1, D2): a lifeform drops no experience, and its
 * hit gives its creator Resolve for 1.25 times its damage. With them: the Saint's Corpse of the D4C add-on is never given
 * life (item tag jojo_ripples:never_given_life), and a counting lifeform outlives its creator's Stand becoming another
 * that reverts lifeforms (Gold Experience to Requiem), but not one that does not.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceLostMechanicsGameTests {
	private static final String BATCH = "jojo_ripples_ge_lost_mechanics";
	private static final float EPSILON = 1.0E-4F;
	private static final List<String> SAINTS_CORPSE = List.of("saint_corpse_heart", "saint_corpse_ears",
			"saint_corpse_left_eye", "saint_corpse_right_eye", "saint_corpse_head", "saint_corpse_left_arm",
			"saint_corpse_right_arm", "saint_corpse_thorax", "saint_corpse_spine");
	// the D4C add-on's own list of the corpse, which the core's tag names
	private static final String SAINTS_CORPSE_TAG = "rotp_d4c:saint_corpse_parts";

	private GoldExperienceLostMechanicsGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aBodyPutBackWithoutKnivesTellsThePlayer(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer player = scene.player(1.5, 2.0, 1.5);
		var knives = ModDataAttachmentTypes.GE_STUCK_OBJECTS_STATE;
		var before = EntityStateRestore.capture(player);
		scene.sentToPlayers.clear();
		EventHooks.onStartEntityTracking(player, player);
		helper.assertTrue(!player.hasData(knives) && knifePackets(scene).isEmpty(),
				"Tracking a fresh body gave it a knife attachment or sent a count");

		GEStuckObjectsState.get(player);
		var empty = EntityStateRestore.capture(player);
		GEStuckObjectsState.get(player).incrementStuckKnife();
		EntityStateRestore.restore(player, empty);
		scene.sentToPlayers.clear();
		EventHooks.onStartEntityTracking(player, player);
		List<TrGEStuckObjectsPacket> tracked = knifePackets(scene);

		GEStuckObjectsState removed = GEStuckObjectsState.get(player);
		removed.incrementStuckKnife();
		scene.sentToPlayers.clear();
		EntityStateRestore.restore(player, before, ProofItems.GO_BACK);
		List<TrGEStuckObjectsPacket> cleared = knifePackets(scene);
		var zero = List.of(new TrGEStuckObjectsPacket(player.getId(), 0));
		helper.assertTrue(tracked.equals(zero) && cleared.equals(zero) && removed.getStuckKnives() == 0,
				"Expected zero on tracking and removal, got " + tracked + " and " + cleared
						+ ", removed count " + removed.getStuckKnives());
		scene.sentToPlayers.clear();
		EventHooks.onStartEntityTracking(player, player);
		helper.assertTrue(!player.hasData(knives) && knifePackets(scene).isEmpty(), "The removed state still answered tracking");

		Pig pig = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 3));
		GEStuckObjectsState.get(pig).setStuckKnives(30);
		var full = EntityStateRestore.capture(pig);
		GEStuckObjectsState.get(pig).setStuckKnives(0);
		EntityStateRestore.restore(pig, full);
		scene.sentToPlayers.clear();
		EventHooks.onStartEntityTracking(pig, player);
		helper.assertTrue(knifePackets(scene).equals(List.of(new TrGEStuckObjectsPacket(pig.getId(), 30))),
				"Tracking missed the pig's restored knives");
		pig.getData(ModDataAttachmentTypes.DATA_EVENT_HELPER).onTick();
		helper.assertTrue(GEStuckObjectsState.stuckKnives(pig) == 29, "The pig's restored knives stopped falling out");
		helper.succeed();
	}

	private static List<TrGEStuckObjectsPacket> knifePackets(WorldHistoryScene scene) {
		return scene.sentToPlayers.stream()
				.filter(ClientboundCustomPayloadPacket.class::isInstance).map(ClientboundCustomPayloadPacket.class::cast)
				.map(ClientboundCustomPayloadPacket::payload)
				.filter(TrGEStuckObjectsPacket.class::isInstance).map(TrGEStuckObjectsPacket.class::cast).toList();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 40)
	public static void aLifeformDropsNoExperience(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 156);
		CreatureScene.TestPlayer owner = scene.player("XpOwner", scene.at(0, 0));
		CreatureScene.TestPlayer hunter = scene.player("XpHunter", scene.at(0, 6));
		StandPower power = scene.goldExperience(owner, false);
		Cow lifeform = scene.mob(EntityType.COW, scene.at(4, 2), false);
		Cow plain = scene.mob(EntityType.COW, scene.at(-4, 2), false);
		scene.lifeform(power, lifeform);
		scene.onClose(() -> {
			orbs(scene, plain).forEach(Entity::discard);
			orbs(scene, lifeform).forEach(Entity::discard);
		});
		// a player's kill drops experience; a lifeform turns a player's hit back, so his kill is told as vanilla keeps it
		helper.runAfterDelay(5, () -> {
			for (Cow cow : List.of(lifeform, plain)) {
				cow.setLastHurtByPlayer(hunter);
				cow.kill();
			}
			helper.assertTrue(!lifeform.isAlive() && !plain.isAlive(), "CREATURE premise: the cows did not die");
			helper.assertTrue(!orbs(scene, plain).isEmpty(), "CREATURE premise: a plain cow killed by a player dropped no experience");
			helper.assertTrue(orbs(scene, lifeform).isEmpty(), "CREATURE: a Gold Experience lifeform dropped experience (1.16: none)");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aLifeformsHitGivesItsCreatorResolveForOneAndAQuarterItsDamage(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 157);
		CreatureScene.TestPlayer owner = scene.player("ResolveOwner", scene.at(0, 0));
		CreatureScene.TestPlayer twin = scene.player("ResolveTwin", scene.at(0, -6));
		StandPower power = resolveUser(helper, scene, owner);
		StandPower twinPower = resolveUser(helper, scene, twin);
		Wolf lifeform = scene.mob(EntityType.WOLF, scene.at(2, 1), false);
		Wolf stray = scene.mob(EntityType.WOLF, scene.at(-2, 1), false);
		Spider target = scene.mob(EntityType.SPIDER, scene.at(0, 4), false);
		Spider twinTarget = scene.mob(EntityType.SPIDER, scene.at(5, -6), false);
		scene.lifeform(power, lifeform);
		float before = power.getResolveCounter().getResolveValue();
		target.hurt(scene.mobAttack(stray), 2.0F);
		helper.assertTrue(power.getResolveCounter().getResolveValue() == before,
				"CREATURE premise: a stray wolf's hit gave the Gold Experience user Resolve");
		target.invulnerableTime = 0;
		target.hurt(scene.mobAttack(lifeform), 2.0F);
		float gained = power.getResolveCounter().getResolveValue() - before;
		// the same user hitting the same kind for 1.25 times the damage, as 1.16's ResolveCounter counted it
		float twinBefore = twinPower.getResolveCounter().getResolveValue();
		ResolveCounter.addResolve(twinPower, twinTarget, 2.0F * 1.25F);
		float expected = twinPower.getResolveCounter().getResolveValue() - twinBefore;
		helper.assertTrue(expected > 0.0F, "CREATURE premise: hitting a spider gives a Gold Experience user no Resolve");
		helper.assertTrue(Math.abs(gained - expected) < EPSILON,
				"CREATURE: his lifeform's hit of 2 gave the Gold Experience user " + gained + " Resolve, not " + expected
						+ " (1.16: 1.25 times its damage)");
		helper.succeed();
	}

	/**
	 * The owner: the Saint's Corpse never becomes life, for Gold Experience and Requiem alike (Requiem gives life through
	 * Gold Experience's own Create). The core's tag names the optional D4C tag, which has every part, and nine
	 * of the parts by their optional item IDs as well. A nautilus shell stands in for D4C's tag so the game's tag loader
	 * can exercise that entry even with the add-on absent.
	 */
	@GameTest(template = "empty", batch = BATCH)
	public static void theSaintsCorpseIsNeverGivenLife(GameTestHelper helper) {
		TagKey<Item> tag = GoldExperienceCreateLifeformAbility.NEVER_GIVEN_LIFE;
		helper.assertTrue(BuiltInRegistries.ITEM.getTag(tag).isPresent(), "CREATURE: the item tag " + tag.location() + " is not loaded");
		Optional<Resource> resource = helper.getLevel().getServer().getResourceManager()
				.getResource(JojoMod.resLoc("tags/item/never_given_life.json"));
		helper.assertTrue(resource.isPresent(), "CREATURE: the item tag file never_given_life.json is missing");
		JsonObject file = null;
		try (Reader reader = resource.get().openAsReader()) {
			file = JsonParser.parseReader(reader).getAsJsonObject();
		}
		catch (IOException | JsonParseException | IllegalStateException e) {
			helper.fail("CREATURE: the item tag never_given_life.json could not be read: " + e);
		}
		Set<String> listed = new TreeSet<>();
		for (JsonElement value : file.getAsJsonArray("values")) {
			JsonObject entry = value.getAsJsonObject();
			helper.assertTrue(entry.has("id") && entry.has("required") && !entry.get("required").getAsBoolean(),
					"CREATURE: " + entry + " is not an optional entry; the D4C add-on may be absent");
			listed.add(entry.get("id").getAsString());
		}
		Set<String> expected = new TreeSet<>();
		expected.add("#" + SAINTS_CORPSE_TAG);
		SAINTS_CORPSE.forEach(part -> expected.add("rotp_d4c:" + part));
		helper.assertTrue(listed.equals(expected) && file.getAsJsonArray("values").size() == expected.size(),
				"CREATURE: never_given_life does not list each Saint's Corpse entry once: " + listed);

		ResourceLocation d4cTag = ResourceLocation.parse(SAINTS_CORPSE_TAG);
		TagLoader<Holder<Item>> loader = new TagLoader<>(BuiltInRegistries.ITEM::getHolder, Registries.tagsDirPath(Registries.ITEM));
		Map<ResourceLocation, List<TagLoader.EntryWithSource>> builders = new HashMap<>();
		builders.put(tag.location(), TagFile.CODEC.parse(JsonOps.INSTANCE, file).getOrThrow().entries().stream()
				.map(entry -> new TagLoader.EntryWithSource(entry, "jojo_ripples")).toList());
		builders.put(d4cTag, List.of(new TagLoader.EntryWithSource(
				TagEntry.element(BuiltInRegistries.ITEM.getKey(Items.NAUTILUS_SHELL)), "stand-in for rotp_d4c")));
		Collection<Holder<Item>> resolved = loader.build(builders).get(tag.location());
		Set<Holder<Item>> expectedItems = new HashSet<>();
		expectedItems.add(Items.NAUTILUS_SHELL.builtInRegistryHolder());
		for (String partId : SAINTS_CORPSE) {
			ResourceLocation id = ResourceLocation.fromNamespaceAndPath("rotp_d4c", partId);
			BuiltInRegistries.ITEM.getHolder(id).ifPresent(holder -> {
				helper.assertTrue(new ItemStack(holder.value()).is(tag), "CREATURE: the loaded tag omits " + id);
				expectedItems.add(holder);
			});
		}
		helper.assertTrue(resolved != null && Set.copyOf(resolved).equals(expectedItems),
				"CREATURE: never_given_life did not resolve the stand-in tag and the registered fallback items: " + resolved);

		ItemStack part = new ItemStack(Items.NAUTILUS_SHELL);
		ItemEntity droppedPart = new ItemEntity(helper.getLevel(), 0.0D, 0.0D, 0.0D, part.copy());
		ItemStack stick = new ItemStack(Items.STICK);
		ItemEntity droppedStick = new ItemEntity(helper.getLevel(), 0.0D, 0.0D, 0.0D, stick.copy());
		helper.assertTrue(GoldExperienceCreateLifeformAbility.canGiveLifeTo(part)
				&& GoldExperienceCreateLifeformAbility.isDroppedItemSource(droppedPart),
				"CREATURE premise: a nautilus shell is not given life outside the stand-in");
		Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
		BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
		Map<TagKey<Item>, List<Holder<Item>>> tagged = new IdentityHashMap<>(original);
		tagged.put(tag, List.copyOf(resolved));
		try {
			BuiltInRegistries.ITEM.bindTags(tagged);
			helper.assertTrue(!GoldExperienceCreateLifeformAbility.canGiveLifeTo(part),
					"CREATURE: Gold Experience gives life to a part of the Saint's Corpse it holds");
			helper.assertTrue(!GoldExperienceCreateLifeformAbility.isDroppedItemSource(droppedPart),
					"CREATURE: Gold Experience gives life to a dropped part of the Saint's Corpse");
			helper.assertTrue(GoldExperienceCreateLifeformAbility.canGiveLifeTo(stick)
					&& GoldExperienceCreateLifeformAbility.isDroppedItemSource(droppedStick),
					"CREATURE premise: the tag keeps Gold Experience from more than the Saint's Corpse");
		}
		finally {
			BuiltInRegistries.ITEM.bindTags(original);
		}
		helper.assertTrue(GoldExperienceCreateLifeformAbility.canGiveLifeTo(part), "CREATURE: the item tags were not restored");
		helper.succeed();
	}
	@GameTest(template = "empty", batch = BATCH)
	public static void aCountingLifeformOutlivesItsCreatorsStandBecomingAnotherThatRevertsLifeforms(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 158);
		CreatureScene.TestPlayer owner = scene.player("LineageOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		scene.onClose(() -> power.setStand(null));
		StandType goldExperience = power.getPowerType();
		Pig pig = scene.mob(EntityType.PIG, scene.at(2, 1), false);
		GECreatedLifeformEffect record = scene.lifeform(power, pig);
		// another Stand instance whose moveset reverts lifeforms, as Requiem's does (the add-on is not in the core)
		StandInstance another = new StandInstance(goldExperience);
		another.removePart(StandPart.LEGS);
		power.setStandInstance(Optional.of(another));
		helper.assertTrue(power.getStandInstance().filter(stand -> !stand.hasPart(StandPart.LEGS)).isPresent(),
				"CREATURE premise: the Stand instance did not change");
		helper.assertTrue(!record.isStopped() && power.userStandEffects.getById(record.getId()) == record && pig.isAlive(),
				"CREATURE: a counting lifeform turned back when its creator's Stand became another that reverts lifeforms");
		StandType other = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		helper.assertTrue(other != null, "CREATURE premise: missing Star Platinum");
		power.setStand(other);
		helper.assertTrue(power.getPowerType() == other, "CREATURE premise: the Stand did not become Star Platinum");
		helper.assertTrue(record.isStopped(), "CREATURE: a counting lifeform outlived its creator's Stand becoming Star Platinum");
		helper.succeed();
	}

	private static StandPower resolveUser(GameTestHelper helper, CreatureScene scene, CreatureScene.TestPlayer player) {
		StandPower power = scene.goldExperience(player, false);
		power.userStandAwakeningState.setStage(player, StandAwakening.AwakeningStage.FULL_CONTROL);
		power.setResolveLevel(0);
		helper.assertTrue(power.usesResolve(), "CREATURE premise: Gold Experience does not use Resolve");
		return power;
	}

	private static List<ExperienceOrb> orbs(CreatureScene scene, Entity around) {
		return scene.level.getEntitiesOfClass(ExperienceOrb.class, new AABB(around.blockPosition()).inflate(3.0D));
	}
}
