package rotp.core.client.entityrender.stand;

import static net.minecraft.world.entity.HumanoidArm.LEFT;
import static net.minecraft.world.entity.HumanoidArm.RIGHT;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.serialization.JsonOps;

import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.barrage.AfterimageStyleMath;
import rotp.core.client.entityanim.barrage.TwoHandedBarrageLoopSwing;
import rotp.core.client.entityanim.gecko.ParseGeckoAnims;
import rotp.core.client.entityanim.molang.KeyframesMolangEngine;
import rotp.core.client.entityanim.pose.PathsToModelParts;
import rotp.core.client.entityrender.ModelPartWithName;
import rotp.core.client.entityrender.ModelUtil;
import rotp.core.client.entityrender.ModelWithExtraFeatures;
import rotp.core.client.entityrender.NamedModelParts;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel.ModelFormat;
import rotp.core.client.entityrender.stand.StandWeaponHold.InHand;
import rotp.core.client.entityrender.stand.StandWeaponHold.Place;
import rotp.core.client.entityrender.stand.StandWeaponHold.Stands;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.config.client.BarrageAfterimageStyle;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.client.GEImbuedGlint;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_useitem.VanillaItemUseAsAction;

import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.loading.LoadingModList;

/**
 * A Stand's weapon as it is drawn: Silver Chariot's rapier in the left hand, where an item sits in a hand by the resource
 * files, how large it is in the hand of a small Stand, a SlashBlade sword against a vanilla one, an item's glint, and the
 * weapon in the barrage's afterimages. The rigs and clips are the core's files. What the picture looks like stays with the
 * in-game pass.
 */
public final class StandWeaponDrawingSmokeTest {
	private static final Path SKINS = Path.of("src/main/resources/assets/jojo_ripples/stand_skins");
	private static final float EPS = 1.0E-4F;
	private static final List<LogEvent> LOG = Collections.synchronizedList(new ArrayList<>());

	private StandWeaponDrawingSmokeTest() {}

	public static void main(String[] args) throws IOException, ReflectiveOperationException {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		KeyframesMolangEngine.init();
		captureLog();
		verifyTheRapierInTheLeftHand();
		verifyHoldsAndGrips();
		verifyBrokenFiles();
		verifyAVanillaSwordsPlace();
		verifyHoldBones();
		verifyWhatIsHeldIsAsLargeAsTheStand();
		verifyASlashBladeSwordLiesAsAVanillaOne();
		verifyWeaponsInAfterimages();
		verifyFaintSwingsHaveNoLine();
		verifyAGlintFollowsItsItem();
		verifyAnItemClipAimsWhatIsHeld();
		verifyTheRotatedCubesOfTheTrunk();
		System.out.println("Stand weapon drawing checks passed; the picture itself is for the in-game pass");
	}

	// ---- the rapier in the left hand

	private static void verifyTheRapierInTheLeftHand() throws IOException {
		Recorder plain = new Recorder();
		rig("silver_chariot").render(new PoseStack(), plain, 0, 0, -1);
		TestModel model = new TestModel(rig("silver_chariot"));
		Recorder usual = drawn(model, state -> {});
		check(usual.corners().equals(plain.corners()), "in ordinary use Silver Chariot is drawn in another way than its model file has it");

		Recorder left = drawn(model, state -> state.silverChariotRapierInLeftHand = true);
		Map<String, Integer> gone = without(usual.corners(), left.corners());
		Map<String, Integer> come = without(left.corners(), usual.corners());
		check(!gone.isEmpty() && come.equals(usual.mirrored(gone)), "the rapier that comes to the left hand (" + count(come)
				+ " corners) is no mirror image of the one that leaves the right (" + count(gone) + ")");
		check(left.windings().equals(plain.windings()), "a face of the mirrored rapier is turned inside out: " + left.windings() + " against " + plain.windings());

		Recorder shot = drawn(model, state -> {
			state.silverChariotRapierInLeftHand = true;
			state.silverChariotRapierVisible = false;
		});
		int guard = count(without(shot.corners(), usual.corners()));
		check(guard > 0 && guard < count(come), "once the rapier is shot away " + guard + " of its " + count(come) + " corners stay in the left hand");
		check(drawn(model, state -> {}).corners().equals(plain.corners()), "the rapier did not go back to the right hand");
	}

	private static Recorder drawn(TestModel model, Consumer<StandEntityRenderState> look) {
		StandEntityRenderState state = new StandEntityRenderState();
		look.accept(state);
		RenderStateCrutches.Snapshot before = RenderStateCrutches.pushStand(state);
		try {
			model.setupAnim(state);
			Recorder drawing = new Recorder();
			model.renderToBuffer(new PoseStack(), drawing, 0, 0, -1);
			return drawing;
		}
		finally {
			RenderStateCrutches.restore(before);
		}
	}

	// ---- where an item sits

	private static final ResourceLocation STAR_PLATINUM = ResourceLocation.fromNamespaceAndPath(JojoMod.MOD_ID, "star_platinum");
	private static final ResourceLocation OTHER_STAND = ResourceLocation.fromNamespaceAndPath("other_mod", "stand");
	private static final ResourceLocation SKIN = ResourceLocation.fromNamespaceAndPath("other_mod", "skin");

	private static void verifyHoldsAndGrips() {
		StandWeaponHolds holds = load(Map.of(
				JojoMod.MOD_ID + ":stand_weapon_holds.json", List.of("""
						{"stands": {"jojo_ripples:star_platinum": {"position": [0, 0, 8]}, "jojo_ripples:the_world": {"position": [0, 0, 5]}},
						 "skins": {"other_mod:skin": {"position": [0, 0, 6]}}}""", """
						{"stands": {"jojo_ripples:star_platinum": {"position": [1, 2, 3], "rotation": [10, 20, 30]}, "other_mod:stand": {"position": [9, 9, 9]}}}"""),
				"other_mod:stand_weapon_holds.json", List.of("""
						{"stands": {"other_mod:stand": {"position": [4, 0, 0]}, "jojo_ripples:star_platinum": {"position": [7, 7, 7]}},
						 "skins": {"other_mod:skin": {"rotation": [0, 0, 90], "scale": [2, 2, 2]}}}"""),
				"minecraft:stand_weapon_grips/diamond_sword.json", List.of("""
						{"position": [0, -1, 0]}"""),
				"minecraft:stand_weapon_grips/iron_sword.json", List.of("""
						{"position": [1, 0, 0], "left": {"position": [2, 0, 0]}}""")));

		InHand held = holds.inHand(new ItemStack(Items.DIAMOND_SWORD), RIGHT, true, STAR_PLATINUM, null, () -> false);
		check(held.hold().equals(place(1, 2, 3).withRotation(new Vector3f(10, 20, 30))) && held.grip().equals(place(0, -1, 0)),
				"the upper pack's entry for the Stand, or the item's grip, is not what counts: " + held);
		held = holds.inHand(new ItemStack(Items.DIAMOND_SWORD), LEFT, true, STAR_PLATINUM, null, () -> false);
		check(held.hold().equals(place(-1, 2, 3).withRotation(new Vector3f(10, -20, -30))), "the left hand is no mirror image: " + held);
		check(holds.inHand(new ItemStack(Items.DIAMOND_SWORD), RIGHT, true, JojoMod.resLoc("the_world"), null, () -> false).hold().equals(place(0, 0, 5)),
				"an entry of the lower pack is lost under a pack without it");
		check(holds.inHand(new ItemStack(Items.DIAMOND_SWORD), RIGHT, true, OTHER_STAND, null, () -> false).hold().equals(place(4, 0, 0)),
				"another namespace's entry counts over the Stand's own");
		held = holds.inHand(new ItemStack(Items.DIAMOND_SWORD), RIGHT, true, STAR_PLATINUM, SKIN, () -> false);
		check(held.hold().equals(place(0, 0, 0).withRotation(new Vector3f(0, 0, 90)).withScale(new Vector3f(2))), "the skin's own entry does not count: " + held);
		check(holds.inHand(new ItemStack(Items.IRON_SWORD), LEFT, true, STAR_PLATINUM, null, () -> false).grip().equals(place(2, 0, 0)),
				"an entry's own left hand does not count");

		held = holds.inHand(new ItemStack(Items.WOODEN_SWORD), RIGHT, true, JojoMod.resLoc("nobody"), null, () -> false);
		check(held.hold().equals(Place.AT_ITEM_BONE) && held.grip().equals(Place.AT_ITEM_BONE), "a weapon nobody wrote about is moved: " + held);
		check(holds.inHand(new ItemStack(Items.WOODEN_SWORD), LEFT, true, null, null, () -> true).grip().equals(Place.AS_VANILLA_SWORD),
				"a weapon whose model has no place in a hand is not held as a vanilla sword");
		check(holds.inHand(new ItemStack(Items.WOODEN_SWORD), RIGHT, false, STAR_PLATINUM, SKIN, () -> true) == null, "an ordinary item is moved in the hand");
		check(holds.inHand(new ItemStack(Items.DIAMOND_SWORD), RIGHT, false, STAR_PLATINUM, null, () -> false) != null, "the grip of an item without a profile does not count");
		check(holds.inHand(ItemStack.EMPTY, RIGHT, true, STAR_PLATINUM, null, () -> true) == null, "an empty hand has a way to hold");

		Stands read = Stands.CODEC.parse(JsonOps.INSTANCE, holds.stands().toJson()).getOrThrow();
		check(read.equals(holds.stands()), "what the command prints is not what it shows: " + holds.stands().toJson());
		StandWeaponHold edited = StandWeaponHold.edited(null, LEFT, place -> place.withPosition(new Vector3f(3, 0, 0)));
		check(edited.in(LEFT).equals(place(3, 0, 0)) && edited.in(RIGHT).equals(Place.AT_ITEM_BONE), "a value set for the left hand moved the right one: " + edited);
		holds.editStands(stands -> stands.withStand(OTHER_STAND, edited).withSkin(SKIN, null));
		check(holds.inHand(new ItemStack(Items.DIAMOND_SWORD), LEFT, true, OTHER_STAND, SKIN, () -> false).hold().equals(place(3, 0, 0)), "an edit of the running game does not count");
		check(LOG.isEmpty(), "sound files left a line in the log: " + lines());
	}

	private static void verifyBrokenFiles() {
		StandWeaponHolds holds = load(Map.of(
				"broken:stand_weapon_holds.json", List.of("{\"stands\": {"),
				"misspelt:stand_weapon_holds.json", List.of("{\"stands\": {\"a:b\": {\"postion\": [1, 2, 3]}}}"),
				JojoMod.MOD_ID + ":stand_weapon_holds.json", List.of("{\"stands\": {\"jojo_ripples:star_platinum\": {\"position\": [1, 2, 3]}}}"),
				"minecraft:stand_weapon_grips/diamond_sword.json", List.of("{\"position\": [0, 1]}", "{\"position\": [0, 2, 0]}"),
				"minecraft:stand_weapon_grips/iron_sword.json", List.of("{\"position\": [0, 1, 0], \"bone\": \"claw\"}")));
		check(holds.inHand(new ItemStack(Items.DIAMOND_SWORD), RIGHT, true, STAR_PLATINUM, null, () -> false).equals(new InHand(place(1, 2, 3), place(0, 2, 0))),
				"a broken file takes the sound ones with it");
		List<String> lines = lines();
		for (String[] expected : new String[][] { { "broken:stand_weapon_holds.json" }, { "misspelt:stand_weapon_holds.json", "postion", "position" },
				{ "minecraft:stand_weapon_grips/diamond_sword.json" }, { "minecraft:stand_weapon_grips/iron_sword.json", "bone" } }) {
			List<String> about = lines.stream().filter(line -> line.contains(expected[0])).toList();
			check(about.size() == 1 && about.getFirst().startsWith("ERROR") && about.getFirst().contains("test pack 0")
					&& List.of(expected).stream().allMatch(about.getFirst()::contains), "the log about " + String.join(", ", expected) + ": " + about);
		}
		check(lines.size() == 4, "four broken files left " + lines.size() + " lines: " + lines);
		LOG.clear();
	}

	/** The files of each path, the lowest pack first. */
	private static StandWeaponHolds load(Map<String, List<String>> files) {
		Map<ResourceLocation, List<Resource>> resources = new LinkedHashMap<>();
		files.forEach((path, packs) -> {
			List<Resource> stack = new ArrayList<>();
			for (int i = 0; i < packs.size(); i++) {
				stack.add(resource("test pack " + i, packs.get(i)));
			}
			resources.put(ResourceLocation.parse(path), stack);
		});
		ResourceManager manager = manager(resources);
		StandWeaponHolds holds = new StandWeaponHolds();
		holds.apply(holds.prepare(manager, InactiveProfiler.INSTANCE), manager, InactiveProfiler.INSTANCE);
		return holds;
	}

	private static Resource resource(String packId, String text) {
		PackResources pack = (PackResources) Proxy.newProxyInstance(PackResources.class.getClassLoader(), new Class<?>[] { PackResources.class },
				(proxy, method, arguments) -> {
					if (method.getName().equals("packId")) return packId;
					throw new UnsupportedOperationException(method.getName());
				});
		return new Resource(pack, () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
	}

	@SuppressWarnings("unchecked")
	private static ResourceManager manager(Map<ResourceLocation, List<Resource>> files) {
		return (ResourceManager) Proxy.newProxyInstance(ResourceManager.class.getClassLoader(), new Class<?>[] { ResourceManager.class },
				(proxy, method, arguments) -> switch (method.getName()) {
					case "getNamespaces" -> Set.copyOf(files.keySet().stream().map(ResourceLocation::getNamespace).toList());
					case "getResourceStack" -> files.getOrDefault(arguments[0], List.of());
					case "listResourceStacks" -> {
						Map<ResourceLocation, List<Resource>> found = new LinkedHashMap<>();
						files.forEach((path, stack) -> {
							if (path.getPath().startsWith(arguments[0] + "/") && ((Predicate<ResourceLocation>) arguments[1]).test(path)) {
								found.put(path, stack);
							}
						});
						yield found;
					}
					default -> throw new UnsupportedOperationException(method.getName());
				});
	}

	private static Place place(float x, float y, float z) {
		return Place.AT_ITEM_BONE.withPosition(new Vector3f(x, y, z));
	}

	// ---- the place in the hand

	private static void verifyAVanillaSwordsPlace() throws IOException {
		TestModel model = new TestModel(rig("silver_chariot"));
		for (HumanoidArm arm : HumanoidArm.values()) {
			PoseStack vanilla = new PoseStack();
			model.translateToHand(arm, null, null, vanilla);
			asTheLayerTurns(arm, vanilla);
			handheld(arm).apply(arm == LEFT, vanilla);
			PoseStack ours = new PoseStack();
			model.translateToHand(arm, new InHand(Place.AT_ITEM_BONE, Place.AS_VANILLA_SWORD), null, ours);
			asTheLayerTurns(arm, ours);
			check(ours.last().pose().equals(vanilla.last().pose(), 1.0E-3F), "in the " + arm + " hand a weapon without a place of its own is held at\n"
					+ ours.last().pose() + "a vanilla sword at\n" + vanilla.last().pose());
			PoseStack bare = new PoseStack();
			model.translateToHand(arm, new InHand(Place.AT_ITEM_BONE, Place.AT_ITEM_BONE), null, bare);
			PoseStack usual = new PoseStack();
			model.translateToHand(arm, usual);
			check(bare.last().pose().equals(usual.last().pose(), EPS), "a weapon nobody wrote about does not lie where any item does in the " + arm + " hand");
		}
		check(StandItemInHandLayer.hasNoPlaceInHand(new HeldModel(ItemTransform.NO_TRANSFORM, false), RIGHT),
				"a model without a place in the hand is said to have one");
		check(!StandItemInHandLayer.hasNoPlaceInHand(new HeldModel(handheld(LEFT), false), LEFT), "a sword's model is said to have no place in the hand");
		check(!StandItemInHandLayer.hasNoPlaceInHand(new HeldModel(ItemTransform.NO_TRANSFORM, true), RIGHT),
				"an item that draws itself is said to have no place in the hand");
	}

	// StandItemInHandLayer.renderInHand, before the item draws itself
	private static void asTheLayerTurns(HumanoidArm arm, PoseStack poseStack) {
		poseStack.mulPose(Axis.XP.rotationDegrees(-90));
		poseStack.mulPose(Axis.YP.rotationDegrees(180));
		poseStack.translate((arm == LEFT ? -1 : 1) / 16.0F, 0.125F, -0.625F);
	}

	private static ItemTransform handheld(HumanoidArm arm) throws IOException {
		try (InputStream in = StandWeaponDrawingSmokeTest.class.getClassLoader().getResourceAsStream("assets/minecraft/models/item/handheld.json")) {
			check(in != null, "Fixture: the vanilla resources are not on the class path");
			JsonElement display = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject()
					.getAsJsonObject("display").get(arm == LEFT ? "thirdperson_lefthand" : "thirdperson_righthand");
			return new ItemTransform.Deserializer().deserialize(display, ItemTransform.class, null);
		}
	}

	private static void verifyHoldBones() throws IOException {
		TestModel model = new TestModel(rig("star_platinum"));
		PoseStack atBone = new PoseStack();
		model.translateToHand(RIGHT, new InHand(place(0, 0, 0).withBone(Optional.of("left_arm")), Place.AT_ITEM_BONE), null, atBone);
		PoseStack bone = new PoseStack();
		for (ModelPartWithName part : model.jojo_ripples$getPathToModelPart("left_arm")) {
			part.part().translateAndRotate(bone);
		}
		bone.translate(1 / 16.0F, -0.5F, 0.125F);
		check(atBone.last().pose().equals(bone.last().pose(), EPS), "a hold does not hang the weapon on the bone it names");
		for (int frame = 0; frame < 2; frame++) {
			PoseStack unknown = new PoseStack();
			model.translateToHand(RIGHT, new InHand(place(0, 0, 0).withBone(Optional.of("no_such_bone")), Place.AT_ITEM_BONE), null, unknown);
			PoseStack usual = new PoseStack();
			model.translateToHand(RIGHT, usual);
			check(unknown.last().pose().equals(usual.last().pose(), EPS), "with an unknown bone the weapon leaves the hand");
		}
		check(lines().size() == 1 && lines().getFirst().startsWith("WARN") && lines().getFirst().contains("no_such_bone"),
				"an unknown bone is not told once: " + lines());
		LOG.clear();
	}

	private static final ResourceLocation ECHOES_ACT1 = ResourceLocation.fromNamespaceAndPath("rotp_echoes", "echoes_act1");

	private static void verifyWhatIsHeldIsAsLargeAsTheStand() throws IOException {
		for (String stand : List.of("boy_ii_man", "crazy_diamond", "gold_experience", "hierophant_green", "magicians_red", "silver_chariot", "star_platinum", "the_world")) {
			float size = new TestModel(rig(stand)).heldSize();
			check(size == 1, "an ordinary Stand, " + stand + ", holds things of the size " + size);
		}
		TestModel man = new TestModel(rig("crazy_diamond"));
		TestModel half = new TestModel(bake(inHalf(json("crazy_diamond", "geo", "geo"), true)));
		check(half.heldSize() == 0.5F, "a Stand of half a man's size holds things of the size " + half.heldSize());
		check(new TestModel(bake(inHalf(json("crazy_diamond", "geo", "geo"), false))).heldSize() == 1, "a body without legs is measured all the same");

		StandWeaponHolds holds = load(Map.of(
				"rotp_anubis:stand_weapon_holds.json", List.of("{\"stands\": {\"rotp_echoes:echoes_act1\": {\"position\": [1, 2, 3]}}}"),
				"rotp_echoes:stand_weapon_holds.json", List.of("{\"stands\": {\"rotp_echoes:echoes_act1\": {\"held_size\": 0.35}}}"),
				"other_mod:stand_weapon_holds.json", List.of("{\"skins\": {\"other_mod:skin\": {\"held_size\": 2}}}")));
		check(Float.valueOf(0.35F).equals(holds.stands().heldSize(ECHOES_ACT1, null)), "the size of the Stand's own file is not found: " + holds.stands());
		check(Float.valueOf(2).equals(holds.stands().heldSize(ECHOES_ACT1, SKIN)), "the skin's size does not count before the Stand's");
		check(holds.stands().heldSize(STAR_PLATINUM, null) == null, "a Stand nobody wrote about has a size from the files");
		for (ResourceLocation skin : new ResourceLocation[] {null, SKIN}) {
			check(holds.inHand(new ItemStack(Items.DIAMOND_SWORD), RIGHT, true, ECHOES_ACT1, skin, () -> false).hold().equals(place(1, 2, 3)),
					"a size alone hides the place that another file gives the Stand's weapons");
		}
		holds.editStands(stands -> stands.withStand(ECHOES_ACT1, StandWeaponHold.edited(stands.hold(ECHOES_ACT1, null), RIGHT, place -> place.withPosition(new Vector3f(4, 0, 0)))));
		check(Float.valueOf(0.35F).equals(holds.stands().heldSize(ECHOES_ACT1, null)), "an edit of the place loses the size");
		check(Stands.CODEC.parse(JsonOps.INSTANCE, holds.stands().toJson()).getOrThrow().equals(holds.stands()), "a size is lost on the way through the file");
		check(LOG.isEmpty(), "files with a size left a line in the log: " + lines());

		for (HumanoidArm arm : HumanoidArm.values()) {
			// a plain thing, by what the model says: the whole of the man's hand in half, seen from the ground
			Matrix4f large = held(man, arm, null, null);
			Matrix4f small = held(half, arm, null, null);
			Vector3f origin = small.transformPosition(vanillaOrigin(arm));
			Vector3f expected = large.transformPosition(vanillaOrigin(arm)).sub(0, 1.5F, 0).mul(0.5F).add(0, 1.5F, 0);
			check(origin.distance(expected) < EPS, "a Stand of half the size has a thing at " + origin + " in its " + arm + " hand, not at " + expected);
			check(Math.abs(small.transformDirection(new Vector3f(1, 0, 0)).length() - 0.5F) < EPS, "a small Stand's thing is not small");
			// by the file: whatever holds the thing off the hand, a weapon's own place or a clip's keys, it is as much nearer as it is smaller
			PoseStack forearm = new PoseStack();
			for (ModelPartWithName part : man.jojo_ripples$getPathToModelPart(arm == LEFT ? "left_arm_bend" : "right_arm_bend")) {
				part.part().translateAndRotate(forearm);
			}
			Vector3f fist = forearm.last().pose().transformPosition(new Vector3f(0, (6 - 1.75F * 0.35F) / 16, 0));
			for (InHand way : new InHand[] {null, new InHand(place(1, 2, 3).withRotation(new Vector3f(10, 20, 30)), Place.AT_ITEM_BONE)}) {
				Vector3f usual = held(man, arm, way, null).transformPosition(vanillaOrigin(arm));
				Matrix4f byFile = held(man, arm, way, 0.35F);
				Vector3f nearer = byFile.transformPosition(vanillaOrigin(arm));
				check(nearer.sub(fist).distance(usual.sub(fist).mul(0.35F)) < EPS, "the thing does not get smaller round the " + arm + " hand");
				check(Math.abs(byFile.transformDirection(new Vector3f(1, 0, 0)).length() - 0.35F) < EPS, "the file's size does not stand above the model's");
			}
		}

		StandEntityRenderState state = new StandEntityRenderState();
		RenderStateCrutches.Snapshot before = RenderStateCrutches.pushStand(state);
		try {
			state.weaponInRightHand = true;
			state.heldSizeOfFiles = 0.35F;
			AfterimageWeapons.beginFrame();
			state.afterimageWeapons.begin();
			AfterimageWeapons.note(man, RIGHT, new PoseStack(), 1);
			Matrix4f copy = state.afterimageWeapons.take().getFirst().pose;
			check(copy.equals(held(man, RIGHT, null, 0.35F), EPS), "a weapon in an afterimage has another size than the one in the hand");
		}
		finally {
			RenderStateCrutches.restore(before);
		}
	}

	private static Matrix4f held(TestModel model, HumanoidArm arm, @Nullable InHand way, @Nullable Float sizeOfFiles) {
		PoseStack hand = new PoseStack();
		model.translateToHand(arm, way, sizeOfFiles, hand);
		return hand.last().pose();
	}

	/** The item bone from where translateToHand ends, which has moved on against vanilla's own way. */
	private static Vector3f vanillaOrigin(HumanoidArm arm) {
		return new Vector3f((arm == LEFT ? 1 : -1) / 16.0F, 0.5F, -0.125F);
	}

	private static ModelPart bake(JsonElement geo) {
		return ParseModEntityModel.parse(geo, ModelFormat.GECKO).bakeRoot();
	}

	/** The same body half as large, on the ground. */
	private static JsonElement inHalf(JsonElement geo, boolean legs) {
		for (JsonElement element : geo.getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones")) {
			JsonObject bone = element.getAsJsonObject();
			halve(bone, "pivot");
			if (!legs && bone.get("name").getAsString().contains("_leg")) {
				bone.remove("cubes");
			}
			if (bone.has("cubes")) {
				for (JsonElement cube : bone.getAsJsonArray("cubes")) {
					for (String field : List.of("origin", "size", "pivot", "inflate")) {
						halve(cube.getAsJsonObject(), field);
					}
				}
			}
		}
		return geo;
	}

	private static void halve(JsonObject of, String field) {
		JsonElement value = of.get(field);
		if (value instanceof JsonArray numbers) {
			for (int i = 0; i < numbers.size(); i++) {
				numbers.set(i, new JsonPrimitive(numbers.get(i).getAsFloat() / 2));
			}
		}
		else if (value != null) {
			of.addProperty(field, value.getAsFloat() / 2);
		}
	}

	private static void verifyASlashBladeSwordLiesAsAVanillaOne() throws IOException {
		for (HumanoidArm arm : HumanoidArm.values()) {
			// both from the pose of the hand an item is drawn from
			PoseStack vanilla = new PoseStack();
			asTheLayerTurns(arm, vanilla);
			handheld(arm).apply(arm == LEFT, vanilla);
			vanilla.translate(-0.5F, -0.5F, -0.5F);
			// the picture of a sword: its grip low on the left, its point high on the right
			Vector3f swordGrip = vanilla.last().pose().transformPosition(new Vector3f(2.5F / 16, 2.5F / 16, 0.5F));
			Vector3f swordPoint = vanilla.last().pose().transformPosition(new Vector3f(15.5F / 16, 15.5F / 16, 0.5F));
			PoseStack slashBlade = new PoseStack();
			SlashBladeInHand.toGrip(arm, slashBlade);
			Matrix4f blade = slashBlade.last().pose();
			Vector3f grip = blade.transformPosition(new Vector3f(0, 3.6F, 0));
			Vector3f along = blade.transformDirection(new Vector3f(-1, 0, 0)).normalize();
			Vector3f edge = blade.transformDirection(new Vector3f(0, 1, 0)).normalize();
			check(grip.distance(swordGrip) < 1 / 16.0F, "in the " + arm + " hand its grip is at " + grip + ", a vanilla sword's at " + swordGrip);
			check(along.dot(swordPoint.sub(swordGrip).normalize()) > 0.99F, "in the " + arm + " hand its blade points along " + along + ", a vanilla sword's along " + swordPoint);
			check(edge.y > 0.9F, "in the " + arm + " hand its edge is turned to " + edge + ", not away from the arm");
			check(Math.abs(blade.transformDirection(new Vector3f(1, 0, 0)).length() * 128 - 0.9375F) < EPS, "it is not as long as in a player's hand");
		}
	}

	/** Whose place in the hand only shows when it is asked to draw, as that of a model made of several. */
	private record HeldModel(ItemTransform transform, boolean isCustomRenderer) implements BakedModel {
		@Override public BakedModel applyTransform(ItemDisplayContext context, PoseStack poseStack, boolean leftHand) {
			transform.apply(leftHand, poseStack);
			return this;
		}
		@Override public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) { return List.of(); }
		@Override public boolean useAmbientOcclusion() { return false; }
		@Override public boolean isGui3d() { return false; }
		@Override public boolean usesBlockLight() { return false; }
		@Override public TextureAtlasSprite getParticleIcon() { return null; }
		@Override public ItemOverrides getOverrides() { return ItemOverrides.EMPTY; }
	}

	// ---- the barrage's afterimages

	private static void verifyWeaponsInAfterimages() throws IOException {
		TestModel model = new TestModel(rig("star_platinum"));
		RotpAnimDefinition barrage = ParseGeckoAnims.parseAnim(json("star_platinum", "animations", "animation").getAsJsonObject()
				.getAsJsonObject("animations").getAsJsonObject("barrage"));
		StandEntityRenderState state = new StandEntityRenderState();
		RenderStateCrutches.Snapshot before = RenderStateCrutches.pushStand(state);
		try {
			AfterimageWeapons.beginFrame();
			state.afterimageWeapons.begin();
			swings(model, barrage, RIGHT, 5);
			check(state.afterimageWeapons.take().isEmpty(), "the afterimages of an empty hand hold a weapon");

			state.weaponInRightHand = true;
			state.afterimageWeapons.begin();
			swings(model, barrage, LEFT, 5);
			check(state.afterimageWeapons.take().isEmpty(), "the empty hand's afterimages hold the other hand's weapon");
			state.afterimageWeapons.begin();
			swings(model, barrage, RIGHT, 1);
			PoseStack hand = new PoseStack();
			model.translateToHand(RIGHT, hand);
			List<AfterimageWeapons.Copy> one = state.afterimageWeapons.take();
			check(one.size() == 1 && one.getFirst().arm == RIGHT, "one swing has " + one.size() + " weapons");
			// a swing stands somewhat in front of the arm, by chance
			Matrix4f expected = hand.last().pose().setTranslation(hand.last().pose().m30(), hand.last().pose().m31(), one.getFirst().pose.m32());
			check(one.getFirst().pose.equals(expected, EPS), "the weapon is not in the hand of the afterimage's arm:\n" + one.getFirst().pose + "the hand:\n" + expected);
			swings(model, barrage, RIGHT, 3);
			check(state.afterimageWeapons.take().isEmpty(), "a layer drawn after the weapons notes them again");

			state.afterimageWeapons.begin();
			swings(model, barrage, RIGHT, 6);
			state.afterimageWeapons.restart();
			swings(model, barrage, RIGHT, 6);
			check(state.afterimageWeapons.take().size() == 6, "each layer that draws the arms adds their weapons once more");

			AfterimageWeapons.beginFrame();
			state.afterimageWeapons.begin();
			float[] opacities = swings(model, barrage, RIGHT, 15);
			List<AfterimageWeapons.Copy> strongest = state.afterimageWeapons.take();
			check(strongest.size() == AfterimageWeapons.MAX_PER_STAND, "of 15 swings " + strongest.size() + " have their weapon");
			for (AfterimageWeapons.Copy copy : strongest) {
				check(copy.alpha > opacities[2] + EPS, "a faint swing of " + copy.alpha + " took a stronger one's room");
			}
			List<Integer> drawn = new ArrayList<>();
			for (int stand = 1; stand < 6; stand++) {
				state.afterimageWeapons.begin();
				swings(model, barrage, RIGHT, 15);
				drawn.add(state.afterimageWeapons.take().size());
			}
			check(drawn.equals(List.of(12, 12, 12, 0, 0)), "the Stands after the first draw " + drawn + " weapons in one frame");
			AfterimageWeapons.beginFrame();
			state.afterimageWeapons.begin();
			swings(model, barrage, RIGHT, 15);
			check(state.afterimageWeapons.take().size() == AfterimageWeapons.MAX_PER_STAND, "the next frame has no room again");
		}
		finally {
			RenderStateCrutches.restore(before);
		}
	}

	/** The line round a Stand in the view has no opacity: a swing hardly to be seen is drawn as ever, but not in the line. */
	private static void verifyFaintSwingsHaveNoLine() throws IOException {
		TestModel model = new TestModel(rig("star_platinum"));
		RotpAnimDefinition barrage = ParseGeckoAnims.parseAnim(json("star_platinum", "animations", "animation").getAsJsonObject()
				.getAsJsonObject("animations").getAsJsonObject("barrage"));
		// at an eighth of its time a swing has 0.1875, at a sixth 0.25, at a quarter 0.375
		for (float completion : new float[] {0.125F, 0.17F, 0.25F}) {
			Recorder line = new Recorder();
			Recorder drawn = new Recorder();
			VertexConsumer both = StandOutlineBuffers.lined(line, drawn);
			new TwoHandedBarrageLoopSwing(barrage, null, completion * TwoHandedBarrageLoopSwing.loopLen, TwoHandedBarrageLoopSwing.loopLen, RIGHT, 0, 0)
					.poseAndRender(model, new PoseStack(), both, 0, 0, -1, 0);
			boolean faint = completion < 1 / 6F;
			check(!drawn.drawn.isEmpty(), "Fixture: no swing drawn at " + completion);
			check(faint ? line.drawn.isEmpty() : line.corners().equals(drawn.corners()),
					"the line has " + line.drawn.size() + " of the " + drawn.drawn.size() + " corners of a swing at " + completion);
			int before = line.drawn.size();
			rig("star_platinum").render(new PoseStack(), both, 0, 0, -1);
			check(line.drawn.size() > before, "the Stand's own arms leave the line after a swing at " + completion);
		}
	}

	/** A glint shows only at the exact depth of its item, so where the item goes to the Stand queue it has to follow it there. */
	private static void verifyAGlintFollowsItsItem() throws ReflectiveOperationException {
		RenderSystem.initRenderThread();
		RenderType sheet = Sheets.cutoutBlockSheet();
		RenderType ownTexture = RenderType.entitySolid(ResourceLocation.withDefaultNamespace("textures/entity/trident.png"));
		StandEntityRenderState state = new StandEntityRenderState();
		state.surfaceDrawGroup = new Object();
		RenderStateCrutches.Snapshot before = RenderStateCrutches.pushStand(state);
		try {
			ItemStack sword = new ItemStack(Items.IRON_SWORD);
			Map<String, BiFunction<MultiBufferSource, RenderType, VertexConsumer>> foils = Map.of(
					"glint", (buffers, type) -> ItemRenderer.getFoilBufferDirect(buffers, type, true, true),
					"entity_glint_direct", (buffers, type) -> ItemRenderer.getFoilBufferDirect(buffers, type, false, true),
					"jojo_ge_glint", (buffers, type) -> GEImbuedGlint.foilBufferDirect(buffers, type, sword, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, new PoseStack()));
			for (String name : foils.keySet()) {
				OneBuffer faded = new OneBuffer();
				faded.drawItem(0.75F, sheet, foils.get(name));
				RenderType vanillas = faded.types.get(0);
				check(faded.types.size() == 3 && vanillas.toString().startsWith("RenderType[" + name + ":") && faded.buffers.get(0).drawn.isEmpty(),
						"a glint on an item in the Stand queue is drawn before it all the same: " + faded.types);
				RenderType item = faded.types.get(1);
				RenderType glint = faded.types.get(2);
				check(item.getClass() == glint.getClass() && queued(item, "groupKey") == state.surfaceDrawGroup
								&& queued(glint, "groupKey") == state.surfaceDrawGroup && (int) queued(item, "emissionOrder") < (int) queued(glint, "emissionOrder")
								&& glint.toString().contains("queued_layer_" + name),
						"the glint does not follow its item in the Stand queue: " + faded.types);
				List<Corner> ofItem = faded.buffers.get(1).drawn;
				List<Corner> ofGlint = faded.buffers.get(2).drawn;
				check(ofItem.size() == 4 && ofGlint.size() == 4, "of 4 corners the item has " + ofItem.size() + ", its glint " + ofGlint.size());
				for (int i = 0; i < 4; i++) {
					check(ofItem.get(i).pos.equals(ofGlint.get(i).pos) && ofItem.get(i).u == ofGlint.get(i).u && ofItem.get(i).v == ofGlint.get(i).v,
							"corner " + i + " of the glint is not that of the item");
				}
				check(Math.abs(Math.pow(faded.light / 255.0, 2) - 0.75) < 0.01, "at an opacity of 0.75 the glint has the light " + faded.light);

				OneBuffer whole = new OneBuffer();
				whole.drawItem(1, sheet, foils.get(name));
				check(whole.types.equals(List.of(vanillas, sheet)) && whole.buffers.get(0).drawn.size() == 4, "at full opacity a glint is not vanilla's: " + whole.types);
				OneBuffer own = new OneBuffer();
				own.drawItem(0.75F, ownTexture, foils.get(name));
				check(own.types.equals(List.of(vanillas, ownTexture)) && own.buffers.get(0).drawn.size() == 4,
						"the glint of an item outside the queue is not vanilla's: " + own.types);
			}
			OneBuffer plain = new OneBuffer();
			plain.drawItem(0.75F, sheet, (buffers, type) -> ItemRenderer.getFoilBufferDirect(buffers, type, true, false));
			check(plain.types.size() == 1 && plain.buffers.getFirst().drawn.size() == 4, "an item without a glint is drawn in " + plain.types);
		}
		finally {
			RenderStateCrutches.restore(before);
		}
	}

	private static Object queued(RenderType type, String field) throws ReflectiveOperationException {
		Field queued = type.getClass().getDeclaredField(field);
		queued.setAccessible(true);
		return queued.get(type);
	}

	/** As the game's buffer source has it: glints have a buffer of their own, the other types share one, and the next of them ends the last. */
	private static final class OneBuffer implements MultiBufferSource {
		final List<RenderType> types = new ArrayList<>();
		final List<Recorder> buffers = new ArrayList<>();
		int light;
		@Nullable private Recorder shared;

		@Override
		public VertexConsumer getBuffer(RenderType type) {
			Recorder buffer = new Recorder();
			types.add(type);
			buffers.add(buffer);
			if (type.format() == DefaultVertexFormat.POSITION_TEX) {
				return buffer;
			}
			shared = buffer;
			return new VertexConsumer() {
				private VertexConsumer open() {
					check(shared == buffer, "written into a buffer that had ended: " + type);
					return buffer;
				}
				@Override public VertexConsumer addVertex(float x, float y, float z) { open().addVertex(x, y, z); return this; }
				@Override public VertexConsumer setColor(int red, int green, int blue, int alpha) { light = red; return this; }
				@Override public VertexConsumer setUv(float u, float v) { open().setUv(u, v); return this; }
				@Override public VertexConsumer setUv1(int u, int v) { return this; }
				@Override public VertexConsumer setUv2(int u, int v) { return this; }
				@Override public VertexConsumer setNormal(float x, float y, float z) { open().setNormal(x, y, z); return this; }
			};
		}

		/** One face, through what the game draws an item in. */
		void drawItem(float opacity, RenderType type, BiFunction<MultiBufferSource, RenderType, VertexConsumer> foil) {
			AlphaMultiBufferSource items = AlphaMultiBufferSource.wrapItems(this, opacity);
			VertexConsumer vertices = foil.apply(items, type);
			for (int i = 0; i < 4; i++) {
				vertices.addVertex(i, 2, 3, -1, i / 4.0F, 0.5F, 0, 0, 0, 1, 0);
			}
			items.endItem();
		}
	}

	/** Draws so many swings of one arm, each stronger than the one before it, up to nearly the middle of a swing; their opacities. */
	private static float[] swings(TestModel model, RotpAnimDefinition barrage, HumanoidArm arm, int count) {
		float[] opacities = new float[count];
		for (int i = 0; i < count; i++) {
			float completion = 0.05F + 0.4F * (i + 1) / count;
			new TwoHandedBarrageLoopSwing(barrage, null, completion * TwoHandedBarrageLoopSwing.loopLen, TwoHandedBarrageLoopSwing.loopLen, arm, 0, 0)
					.poseAndRender(model, new PoseStack(), new Recorder(), 0, 0, -1, 0);
			opacities[i] = AfterimageStyleMath.alpha(BarrageAfterimageStyle.DEFAULT, AfterimageStyleMath.swingAmount(completion));
		}
		return opacities;
	}

	// ---- the points the core adds for held items

	private static void verifyAnItemClipAimsWhatIsHeld() throws IOException {
		RotpAnimDefinition crossbow = ParseGeckoAnims.parseAnim(JsonParser.parseString(Files.readString(
				Path.of("src/main/resources/assets/jojo_ripples/animations/stand_default.animation.json"))).getAsJsonObject()
				.getAsJsonObject("animations").getAsJsonObject("crossbow_shoot"));
		float aimSeconds = 1.3F;
		for (String stand : List.of("crazy_diamond", "magicians_red", "silver_chariot")) {
			TestModel model = new TestModel(rig(stand));
			ModelPart held = model.left_arm_bend.getChild("left_item");
			StandEntityRenderState state = new StandEntityRenderState();
			state.action.pose = crossbow.calcAnimPose(null, null, aimSeconds, 1);
			Vector3f turn = new Vector3f(state.action.pose.getIfPresent("left_item").rotationOffset);
			check(turn.length() > 0.1F, "Fixture: the crossbow clip does not turn the crossbow at the aim: " + turn);

			state.action.pose.movesHeldItem = VanillaItemUseAsAction.movesHeldItem(ActionAnimIdentifier.getOrCreate("crossbow_shoot_left", false));
			model.setupAnim(state);
			check(new Vector3f(held.xRot, held.yRot, held.zRot).distance(turn) < EPS, stand + "'s crossbow is turned by "
					+ held.xRot + ", " + held.yRot + ", " + held.zRot + ", not as its clip aims it: " + turn);

			state.action.pose.movesHeldItem = VanillaItemUseAsAction.movesHeldItem(ActionAnimIdentifier.getOrCreate("punch", false));
			model.setupAnim(state);
			check(held.xRot == 0 && held.yRot == 0 && held.zRot == 0, stand + "'s held item is turned by a clip that is not made for one");
		}
	}

	// ---- fixture

	private static JsonElement json(String stand, String folder, String kind) throws IOException {
		return JsonParser.parseString(Files.readString(SKINS.resolve(stand).resolve("assets/jojo_ripples").resolve(folder)
				.resolve(stand + "." + kind + ".json")));
	}

	// Boy II Man's trunk has four cubes with a rotation of their own on the bone that carries the shown parts
	private static void verifyTheRotatedCubesOfTheTrunk() throws IOException {
		Recorder whole = new Recorder();
		rig("boy_ii_man").render(new PoseStack(), whole, 0, 0, -1);
		Map<String, Integer> missing = without(whole.corners(), drawn(new TestModel(rig("boy_ii_man")), state -> {}).corners());
		check(missing.isEmpty(), count(missing) + " corners of Boy II Man's model are never drawn");
	}

	private static ModelPart rig(String stand) throws IOException {
		return ParseModEntityModel.parse(json(stand, "geo", "geo"), ModelFormat.GECKO).bakeRoot();
	}

	// The plain JVM has no Model mixins, which know a model's parts by name.
	private static final class TestModel extends StandEntityModel<StandEntity, StandEntityRenderState>
			implements Model_1_21_2plus, NamedModelParts, ModelWithExtraFeatures {
		private ModelPart root;

		TestModel(ModelPart root) {
			super(root);
		}

		@Override public void jojo_ripples$initRoot(ModelPart root) { this.root = root; }
		@Override public ModelPart jojo_ripples$root() { return root; }
		@Override public List<ModelPart> jojo_ripples$allParts() { return root.getAllParts().toList(); }
		@Override public Optional<ModelPart> jojo_ripples$getAnyDescendantWithName(String name) {
			return Optional.ofNullable(ModelUtil.mapNamedModelParts(root).get(name));
		}
		@Override public Iterator<Map.Entry<String, Optional<ModelPart>>> jojo_ripples$getAllNamedParts() { return Collections.emptyIterator(); }
		@Override public Collection<ModelPart> jojo_ripples$lazyInitHiddenParts() { return List.of(); }
		@Override public Collection<ModelPart> jojo_ripples$getInitiallyHidden() { return List.of(); }
		@Override public ModelPartWithName[] jojo_ripples$getPathToModelPart(String name) { return PathsToModelParts.make("root", root).get(name); }
	}

	private static final class Corner {
		final Vector3f pos;
		final Vector3f normal = new Vector3f();
		float u;
		float v;

		Corner(float x, float y, float z) {
			pos = new Vector3f(x, y, z);
		}

		// in whole numbers, which have no -0; the odd scale keeps a corner on a sixteenth away from where it rounds either way
		String key(int side) {
			return Math.round(side * pos.x * 997.3F) + " " + Math.round(pos.y * 997.3F) + " " + Math.round(pos.z * 997.3F) + " "
					+ Math.round(u * 4096) + " " + Math.round(v * 4096) + " " + Math.round(side * normal.x * 100) + " "
					+ Math.round(normal.y * 100) + " " + Math.round(normal.z * 100);
		}
	}

	private static final class Recorder implements VertexConsumer {
		final List<Corner> drawn = new ArrayList<>();

		/** Each corner drawn, and how often. */
		Map<String, Integer> corners() {
			Map<String, Integer> corners = new TreeMap<>();
			drawn.forEach(corner -> corners.merge(corner.key(1), 1, Integer::sum));
			return corners;
		}

		/** The mirror images of some of the corners drawn. */
		Map<String, Integer> mirrored(Map<String, Integer> some) {
			Map<String, Integer> rest = new TreeMap<>(some);
			Map<String, Integer> mirrored = new TreeMap<>();
			for (Corner corner : drawn) {
				if (rest.merge(corner.key(1), -1, Integer::sum) >= 0) {
					mirrored.merge(corner.key(-1), 1, Integer::sum);
				}
			}
			return mirrored;
		}

		/** To which side of its corners' order each face looks. */
		Set<Integer> windings() {
			Set<Integer> windings = new HashSet<>();
			for (int i = 0; i + 3 < drawn.size(); i += 4) {
				Vector3f a = new Vector3f(drawn.get(i + 1).pos).sub(drawn.get(i).pos);
				Vector3f b = new Vector3f(drawn.get(i + 2).pos).sub(drawn.get(i).pos);
				Vector3f across = a.cross(b);
				// a flat cube's sides have no face
				if (across.length() > 1.0E-6F) {
					windings.add(across.dot(drawn.get(i).normal) > 0 ? 1 : -1);
				}
			}
			return windings;
		}

		private Corner last() {
			return drawn.getLast();
		}

		@Override public VertexConsumer addVertex(float x, float y, float z) { drawn.add(new Corner(x, y, z)); return this; }
		@Override public VertexConsumer setColor(int red, int green, int blue, int alpha) { return this; }
		@Override public VertexConsumer setUv(float u, float v) { last().u = u; last().v = v; return this; }
		@Override public VertexConsumer setUv1(int u, int v) { return this; }
		@Override public VertexConsumer setUv2(int u, int v) { return this; }
		@Override public VertexConsumer setNormal(float x, float y, float z) { last().normal.set(x, y, z); return this; }
	}

	/** What the first has more of than the second. */
	private static Map<String, Integer> without(Map<String, Integer> corners, Map<String, Integer> others) {
		Map<String, Integer> rest = new TreeMap<>();
		corners.forEach((corner, times) -> {
			int more = times - others.getOrDefault(corner, 0);
			if (more > 0) {
				rest.put(corner, more);
			}
		});
		return rest;
	}

	private static int count(Map<String, Integer> corners) {
		return corners.values().stream().mapToInt(Integer::intValue).sum();
	}

	private static List<String> lines() {
		return LOG.stream().map(event -> event.getLevel() + " " + event.getMessage().getFormattedMessage()).toList();
	}

	private static void captureLog() {
		AbstractAppender appender = new AbstractAppender("stand-weapon-capture", null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				if (event.getLevel().isMoreSpecificThan(Level.WARN)) {
					LOG.add(event.toImmutable());
				}
			}
		};
		appender.start();
		LoggerContext context = (LoggerContext) LogManager.getContext(false);
		context.getConfiguration().getRootLogger().addAppender(appender, Level.ALL, null);
		context.updateLoggers();
		JojoMod.getLogger().error("stand weapon capture probe");
		check(lines().stream().anyMatch(line -> line.contains("stand weapon capture probe")), "Fixture: the test cannot see the log");
		LOG.clear();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException(message);
		}
	}
}
