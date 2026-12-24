package rotp.core.mechanics.clothes.client.layer;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.joml.Vector3f;

import rotp.core.api.client.render.BodyPartLayers;
import rotp.core.api.client.render.ClothesLook;
import rotp.core.api.client.render.ClothesLookPolicies;
import rotp.core.api.client.render.ScopedHumanoidArmorVisibility;
import rotp.core.client.firstperson.FirstPersonRender;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.client.rendertype.CustomRenderType;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mechanics.clothes.EntityClothesInventory;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.SharedConstants;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * R775 live re-check D-P13A-01, all body parts: a part of the wearer's body that its own renderer draws away from the body
 * wears the clothes of that part, in the clothes layer's own order, with the overlay and the colour the part was drawn
 * with; and the body, where that part is missing, does not wear them a second time. A disguise says whose clothes they
 * are, as it does for the body (ClothesLookPolicies), or the part would give the disguise away.
 */
public final class BodyPartClothesSmokeTest {
	private static final Path MAIN = Path.of(System.getProperty("rotp.projectDir", "."), "src/main/java/rotp/core");
	private static final String LAYER = "mechanics/clothes/client/layer/";
	/** The player model's box of each part, in pixels from the part's pivot: from, to. */
	private static final Map<BodyPartLayers.Part, float[]> BOXES = Map.of(
			BodyPartLayers.Part.HEAD, new float[] {-4, -8, -4, 4, 0, 4},
			BodyPartLayers.Part.BODY, new float[] {-4, 0, -2, 4, 12, 2},
			BodyPartLayers.Part.RIGHT_ARM, new float[] {-3, -2, -2, 1, 10, 2},
			BodyPartLayers.Part.LEFT_ARM, new float[] {-1, -2, -2, 3, 10, 2},
			BodyPartLayers.Part.RIGHT_LEG, new float[] {-2, 0, -2, 2, 12, 2},
			BodyPartLayers.Part.LEFT_LEG, new float[] {-2, 0, -2, 2, 12, 2});
	private static final int LIGHT = 0xA000D0;
	private static final int OVERLAY = 0x30005;
	private static final int COLOR = 0xFFFF9999;

	private BodyPartClothesSmokeTest() {}

	public static void main(String[] args) throws IOException {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		List<String> faults = new ArrayList<>();
		clothesLieOnThePart(faults);
		bodyLeavesThemOut(faults);
		disguiseDecides(faults);
		fadeWithThePart(faults);
		lieOverThePart(faults);
		layersLieOverThePart(faults);
		swirlsKeepTheirTypes(faults);
		sources(faults);
		if (!faults.isEmpty()) {
			throw new AssertionError(faults.size() + " faults:\n" + String.join("\n", faults));
		}
		System.out.println("Body part clothes smoke test passed: a part away from the body wears its clothes, and the body does not.");
	}

	/** Clothes that lie flat on the part must cover each of its faces by a hair, wherever it is and however the wearer stood. */
	private static void clothesLieOnThePart(List<String> faults) {
		for (Map.Entry<BodyPartLayers.Part, float[]> entry : BOXES.entrySet()) {
			float[] box = entry.getValue();
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition bone = mesh.getRoot().addOrReplaceChild("bone", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
			bone.addOrReplaceChild("slot1_bone", CubeListBuilder.create().addBox(box[0], box[1], box[2],
					box[3] - box[0], box[4] - box[1], box[5] - box[2], CubeDeformation.NONE), PartPose.ZERO);
			ModelPart clothes = LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild("bone");
			clothes.setPos(3.0F, 14.0F, -7.0F);
			clothes.setRotation(-1.2F, 0.4F, 0.3F);
			clothes.xScale = 1.3F;

			PoseStack place = new PoseStack();
			place.translate(12.0F, 3.0F, -7.0F);
			place.mulPose(Axis.YP.rotationDegrees(130.0F));
			place.mulPose(Axis.XP.rotationDegrees(-65.0F));
			PoseStack drawn = new PoseStack();
			drawn.last().pose().set(place.last().pose());
			drawn.last().normal().set(place.last().normal());
			entry.getKey().growLayers(drawn);
			Recorder recorder = new Recorder();
			BodyPartClothes.draw(clothes, drawn, recorder, LIGHT, OVERLAY, COLOR);

			float[] seen = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
			var toPart = place.last().pose().invert(new org.joml.Matrix4f());
			for (Vector3f vertex : recorder.vertices) {
				Vector3f own = toPart.transformPosition(vertex, new Vector3f()).mul(16.0F);
				for (int axis = 0; axis < 3; axis++) {
					seen[axis] = Math.min(seen[axis], own.get(axis));
					seen[axis + 3] = Math.max(seen[axis + 3], own.get(axis));
				}
			}
			boolean covers = recorder.vertices.size() == 24;
			for (int axis = 0; axis < 3; axis++) {
				float below = box[axis] - seen[axis];
				float above = seen[axis + 3] - box[axis + 3];
				covers &= below > 2.0E-4F && above > 2.0E-4F && below < 0.02F && above < 0.02F && Math.abs(below - above) < 2.0E-4F;
			}
			check(faults, covers, "[place] the clothes of " + entry.getKey() + " end at " + java.util.Arrays.toString(seen)
					+ " and not a hair outside its box " + java.util.Arrays.toString(box));
			check(faults, recorder.looks.stream().distinct().toList().equals(List.of(COLOR + " " + OVERLAY + " " + LIGHT)),
					"[look] the clothes of " + entry.getKey() + " were drawn with " + recorder.looks.stream().distinct().toList()
							+ " and not the part's colour, overlay and light");
		}
	}

	private static void bodyLeavesThemOut(List<String> faults) {
		HumanoidModel<LivingEntity> wearer = humanoid();
		HumanoidModel<LivingEntity> clothes = humanoid();
		ModelPart rightSlim = new ModelPart(List.of(), Map.of());
		ModelPart leftSlim = new ModelPart(List.of(), Map.of());
		List<ModelPart> own = List.of(wearer.head, wearer.body, wearer.rightArm, wearer.leftArm, wearer.rightLeg, wearer.leftLeg);
		List<List<ModelPart>> worn = List.of(List.of(clothes.head), List.of(clothes.body), List.of(clothes.rightArm, rightSlim),
				List.of(clothes.leftArm, leftSlim), List.of(clothes.rightLeg), List.of(clothes.leftLeg));
		for (int away = 0; away < 1 << own.size(); away++) {
			for (int i = 0; i < own.size(); i++) {
				own.get(i).visible = (away & 1 << i) == 0;
				worn.get(i).forEach(part -> part.visible = true);
			}
			BodyPartClothes.leaveOutPartsAway(wearer, clothes, rightSlim, leftSlim);
			boolean replaced = away == (1 << own.size()) - 1;
			for (int i = 0; i < own.size(); i++) {
				boolean expected = replaced || own.get(i).visible;
				int part = i;
				check(faults, worn.get(i).stream().allMatch(piece -> piece.visible == expected),
						"[body] with the parts " + Integer.toBinaryString(away) + " away the body "
								+ (expected ? "lost" : "still wears") + " the clothes of part " + part);
			}
		}
		wearer.leftArm.visible = true;
		clothes.leftArm.visible = false;
		leftSlim.visible = true;
		BodyPartClothes.leaveOutPartsAway(wearer, clothes, rightSlim, leftSlim);
		check(faults, !clothes.leftArm.visible && leftSlim.visible, "[body] a slim wearer's wide sleeve came back");

		own.forEach(part -> part.visible = false);
		worn.forEach(pieces -> pieces.forEach(part -> part.visible = true));
		try {
			ScopedHumanoidArmorVisibility.hidePartsForCurrentRender(allocate(ArmorStand.class),
					ScopedHumanoidArmorVisibility.Part.RIGHT_ARM, ScopedHumanoidArmorVisibility.Part.LEFT_LEG);
			BodyPartClothes.leaveOutPartsAway(wearer, clothes, rightSlim, leftSlim);
		}
		catch (ReflectiveOperationException error) {
			faults.add("[body] cannot make a wearer: " + error);
		}
		finally {
			ScopedHumanoidArmorVisibility.beforePlayerRender(null);
		}
		check(faults, !clothes.rightArm.visible && !rightSlim.visible && !clothes.leftLeg.visible,
				"[body] a disguised body still wears the clothes of the parts that are away");
		check(faults, clothes.head.visible && clothes.body.visible && clothes.leftArm.visible && leftSlim.visible && clothes.rightLeg.visible,
				"[body] a disguised body lost the clothes of a part it has");
	}

	/** A disguised wearer's part away from the body shows what the disguise shows; his own first-person arm is asked as such. */
	private static void disguiseDecides(List<String> faults) {
		LivingEntity[] people;
		try {
			AttachmentType<EntityClothesInventory> type = attachClothes();
			people = new LivingEntity[] {wearing(type, ClothesSlotType.CHEST), wearing(type, ClothesSlotType.LEGS)};
		}
		catch (ReflectiveOperationException error) {
			faults.add("[disguise] cannot dress the test wearers: " + error);
			return;
		}
		LivingEntity wearer = people[0];
		LivingEntity look = people[1];
		check(faults, !BodyPartLayers.showsOuterLayer(wearer, BodyPartLayers.Part.BODY)
						&& BodyPartLayers.showsOuterLayer(wearer, BodyPartLayers.Part.LEFT_LEG),
				"[disguise] undisguised, a part wears its owner's own shirt and no trousers");
		try (var disguise = ClothesLookPolicies.register(ResourceLocation.fromNamespaceAndPath("smoke", "disguise"),
				(entity, firstPerson) -> entity == wearer && !firstPerson ? new ClothesLook(look, true) : null)) {
			check(faults, BodyPartLayers.showsOuterLayer(wearer, BodyPartLayers.Part.BODY)
							&& BodyPartLayers.showsOuterLayer(wearer, BodyPartLayers.Part.RIGHT_ARM)
							&& !BodyPartLayers.showsOuterLayer(wearer, BodyPartLayers.Part.LEFT_LEG)
							&& !BodyPartLayers.showsOuterLayer(wearer, BodyPartLayers.Part.RIGHT_LEG),
					"[disguise] a disguised wearer's part away from the body must wear the disguise's trousers, not his own shirt");
			check(faults, slimArms(wearer, faults), "[disguise] the disguise's clothes must lie on the arms it says");
			check(faults, !FirstPersonRender.showsOuterSleeve(wearer, HumanoidArm.RIGHT),
					"[disguise] his own first-person arm must be asked as such, and this disguise leaves him his shirt there");
		}
		try (var bare = ClothesLookPolicies.register(ResourceLocation.fromNamespaceAndPath("smoke", "bare"),
				(entity, firstPerson) -> entity == wearer ? ClothesLook.NONE : null)) {
			check(faults, BodyPartLayers.showsOuterLayer(wearer, BodyPartLayers.Part.BODY),
					"[disguise] a disguise without clothes must leave the part without his shirt");
		}
		check(faults, !BodyPartLayers.showsOuterLayer(wearer, BodyPartLayers.Part.BODY),
				"[disguise] once the disguise is gone the part wears his own shirt again");
	}

	/** Clothes on a part that fades, as a Stand's limb does, fade with it: the clothes' own type draws without blending. */
	private static void fadeWithThePart(List<String> faults) {
		ResourceLocation texture = ResourceLocation.fromNamespaceAndPath("smoke", "textures/clothes.png");
		MultiBufferSource plain = type -> new Recorder();
		try {
			Method type = BodyPartClothes.class.getDeclaredMethod("renderType", ResourceLocation.class, MultiBufferSource.class);
			type.setAccessible(true);
			String bare = type.invoke(null, texture, plain).toString();
			String whole = type.invoke(null, texture, AlphaMultiBufferSource.wrap(plain, 1.0F)).toString();
			String faded = type.invoke(null, texture, AlphaMultiBufferSource.wrap(plain, 0.5F)).toString();
			check(faults, bare.contains("jojo_clothes") && whole.contains("jojo_clothes"),
					"[fade] clothes on a part drawn whole must keep the body's clothes type, not " + bare + " and " + whole);
			check(faults, faded.contains("stand_translucent") && faded.contains("skin_overlay") && !faded.contains("jojo_clothes"),
					"[fade] clothes on a fading part must blend as the part does and lie over it, not draw as " + faded);
		}
		catch (ReflectiveOperationException absent) {
			faults.add("[fade] clothes on a part away from the body cannot follow the part's fade: "
					+ (absent.getCause() != null ? absent.getCause() : absent));
		}
	}

	/** On a part in the Stand queue the clothes must share its group and come after it: only there does their depth bias count. */
	private static void lieOverThePart(List<String> faults) {
		ResourceLocation texture = ResourceLocation.fromNamespaceAndPath("smoke", "textures/clothes.png");
		List<RenderType> drawn = new ArrayList<>();
		MultiBufferSource buffers = AlphaMultiBufferSource.wrap(type -> {
			drawn.add(type);
			return new Recorder();
		}, 0.75F);
		try {
			AskedWearer wearer = allocate(AskedWearer.class);
			wearer.asked = () -> {
				buffers.getBuffer(BodyPartClothes.renderType(texture, buffers));
				buffers.getBuffer(BodyPartClothes.renderType(texture, buffers));
			};
			for (int limb = 0; limb < 2; limb++) {
				buffers.getBuffer(ModRenderTypes.standTranslucent(texture));
				BodyPartLayers.render(wearer, BodyPartLayers.Part.RIGHT_LEG, new PoseStack(), buffers, LIGHT, OVERLAY, COLOR, 0.0F);
			}
			buffers.getBuffer(ModRenderTypes.standTranslucent(texture));
			check(faults, drawn.size() == 7, "[queue] two limbs with trousers and shoes and one bare limb drew " + drawn.size() + " times");
			for (int limb = 0; limb < 6; limb += 3) {
				check(faults, queued(drawn.get(limb), "groupKey") == queued(drawn.get(limb + 1), "groupKey")
								&& queued(drawn.get(limb), "groupKey") == queued(drawn.get(limb + 2), "groupKey"),
						"[queue] a limb's clothes must be in the limb's own group");
				check(faults, (int) queued(drawn.get(limb), "emissionOrder") < (int) queued(drawn.get(limb + 1), "emissionOrder")
								&& (int) queued(drawn.get(limb + 1), "emissionOrder") < (int) queued(drawn.get(limb + 2), "emissionOrder"),
						"[queue] the limb must be drawn first, then the clothes in their order");
			}
			check(faults, queued(drawn.get(0), "groupKey") != queued(drawn.get(3), "groupKey")
							&& queued(drawn.get(3), "groupKey") != queued(drawn.get(6), "groupKey"),
					"[queue] each limb must be a group of its own");
		}
		catch (ReflectiveOperationException error) {
			faults.add("[queue] cannot read the queue's order: " + error);
		}
	}

	/**
	 * What else lies on a part in the Stand queue must be drawn there, after the part: drawn before the queue it keeps the
	 * part's own skin from being drawn beneath it, and a cut-out layer stays opaque on a part that fades.
	 */
	private static void layersLieOverThePart(List<String> faults) {
		ResourceLocation texture = ResourceLocation.fromNamespaceAndPath("smoke", "textures/layer.png");
		record Layer(String what, RenderType type, String blend) {}
		List<Layer> layers = List.of(
				new Layer("a frozen or Hamon burnt skin", RenderType.entityTranslucent(texture), "TRANSLUCENT"),
				new Layer("a zombie's skin", CustomRenderType.skinOverlay(texture), "TRANSLUCENT"),
				new Layer("a glove", RenderType.armorCutoutNoCull(texture), "CUT_OUT"),
				new Layer("a bracer", RenderType.entityCutoutNoCull(texture), "CUT_OUT"),
				new Layer("a glow", CustomRenderType.skinOverlayGlow(texture), "LIGHT"),
				new Layer("Hamon protection", CustomRenderType.skinOverlaySwirl(texture, 0.25F, 0.5F), "LIGHT"));
		List<RenderType> asked = layers.stream().map(Layer::type).toList();
		List<RenderType> drawn = new ArrayList<>();
		MultiBufferSource buffers = AlphaMultiBufferSource.wrap(type -> {
			drawn.add(type);
			return new Recorder();
		}, 0.75F);
		try {
			AskedWearer wearer = allocate(AskedWearer.class);
			wearer.asked = () -> asked.forEach(buffers::getBuffer);
			buffers.getBuffer(ModRenderTypes.standTranslucent(texture));
			BodyPartLayers.render(wearer, BodyPartLayers.Part.RIGHT_LEG, new PoseStack(), buffers, LIGHT, OVERLAY, COLOR, 0.0F);
			RenderType limb = drawn.getFirst();
			for (int i = 0; i < layers.size(); i++) {
				Layer layer = layers.get(i);
				RenderType type = drawn.get(i + 1);
				if (type.getClass() != limb.getClass()) {
					faults.add("[layers] " + layer.what + " on a part in the queue is drawn before it, as " + type);
					continue;
				}
				check(faults, queued(type, "groupKey") == queued(limb, "groupKey")
								&& (int) queued(type, "emissionOrder") == (int) queued(limb, "emissionOrder") + i + 1,
						"[layers] " + layer.what + " must be drawn in the part's group, after it and in the layers' order");
				RenderType material = (RenderType) queued(type, "surfaceMaterial");
				check(faults, own(queued(material, "layer")) == layer.type && own(queued(type, "shadowMaterial")) == layer.type
								&& queued(material, "blend").toString().equals(layer.blend),
						"[layers] " + layer.what + " must keep its own look and shadow, and blend as " + layer.blend);
			}

			drawn.clear();
			buffers.getBuffer(RenderType.entityTranslucent(texture));
			BodyPartLayers.render(wearer, BodyPartLayers.Part.RIGHT_LEG, new PoseStack(), buffers, LIGHT, OVERLAY, COLOR, 0.0F);
			check(faults, drawn.subList(1, drawn.size()).equals(asked), "[layers] on a part outside the queue the layers must keep their types");
			drawn.clear();
			asked.forEach(buffers::getBuffer);
			check(faults, drawn.equals(asked), "[layers] what lies on no part must keep its type");
		}
		catch (ReflectiveOperationException error) {
			faults.add("[layers] cannot read the queue's order: " + error);
		}
	}

	/** A swirl is a new type at every use; what the queue draws it in must not be, or each would leave a vertex buffer behind. */
	private static void swirlsKeepTheirTypes(List<String> faults) {
		ResourceLocation texture = ResourceLocation.fromNamespaceAndPath("smoke", "textures/layer.png");
		List<RenderType> drawn = new ArrayList<>();
		MultiBufferSource buffers = AlphaMultiBufferSource.wrap(type -> {
			drawn.add(type);
			return new Recorder();
		}, 0.75F);
		RenderSystem.initRenderThread();
		try {
			AskedWearer wearer = allocate(AskedWearer.class);
			List<RenderType> before = List.of();
			for (int frame = 0; frame < 3; frame++) {
				List<RenderType> asked = List.of(CustomRenderType.skinOverlaySwirl(texture, frame * 0.1F, 0.0F),
						CustomRenderType.skinOverlaySwirl(texture, 0.0F, frame * 0.1F));
				wearer.asked = () -> asked.forEach(buffers::getBuffer);
				ModRenderTypes.beginSurfaceFrame();
				drawn.clear();
				buffers.getBuffer(ModRenderTypes.standTranslucent(texture));
				BodyPartLayers.render(wearer, BodyPartLayers.Part.RIGHT_LEG, new PoseStack(), buffers, LIGHT, OVERLAY, COLOR, 0.0F);
				List<RenderType> swirls = List.copyOf(drawn.subList(1, drawn.size()));
				check(faults, swirls.size() == 2 && swirls.get(0) != swirls.get(1), "[swirl] each swirl of a frame needs a type of its own");
				for (int i = 0; i < swirls.size(); i++) {
					check(faults, own(queued((RenderType) queued(swirls.get(i), "surfaceMaterial"), "layer")) == asked.get(i)
									&& own(queued((RenderType) queued(swirls.get(i), "fallbackMaterial"), "layer")) == asked.get(i)
									&& own(queued(swirls.get(i), "shadowMaterial")) == asked.get(i),
							"[swirl] swirl " + i + " of frame " + frame + " must be drawn as the one asked for in that frame");
				}
				check(faults, frame == 0 || swirls.equals(before), "[swirl] frame " + frame + " must draw its swirls in the types of the last");
				before = swirls;
			}
		}
		catch (ReflectiveOperationException error) {
			faults.add("[swirl] cannot read what a swirl is drawn in: " + error);
		}
	}

	/** The type a layer is drawn with; what is kept over the frames for swirls stands for the one of this use. */
	private static Object own(Object layer) throws ReflectiveOperationException {
		return layer.getClass().getSimpleName().equals("SwirlSlot") ? queued((RenderType) layer, "swirl") : layer;
	}

	private static Object queued(RenderType type, String field) throws ReflectiveOperationException {
		Field queued = type.getClass().getDeclaredField(field);
		queued.setAccessible(true);
		return queued.get(type);
	}

	/** Lets the test draw where the wearer's clothes are drawn, which starts by asking whether he is invisible. */
	private static final class AskedWearer extends ArmorStand {
		private Runnable asked;

		private AskedWearer() {
			super(null, 0.0, 0.0, 0.0);
		}

		@Override
		public boolean isInvisible() {
			asked.run();
			return true;
		}
	}

	private static boolean slimArms(LivingEntity wearer, List<String> faults) {
		try {
			Method worn = BodyPartClothes.class.getDeclaredMethod("worn", LivingEntity.class, boolean.class);
			worn.setAccessible(true);
			return worn.invoke(null, wearer, false) instanceof HumanoidClothesRSExtension clothes && clothes.slimModel;
		}
		catch (ReflectiveOperationException absent) {
			faults.add("[disguise] a part has no way to read the clothes its wearer is drawn in: " + absent);
			return true;
		}
	}

	/** The clothes attachment as a client without a level holds it: what the server synced. */
	private static AttachmentType<EntityClothesInventory> attachClothes() throws ReflectiveOperationException {
		AttachmentType<EntityClothesInventory> type = AttachmentType.<EntityClothesInventory>builder(() -> null).build();
		Registry.register(NeoForgeRegistries.ATTACHMENT_TYPES, ResourceLocation.fromNamespaceAndPath("smoke", "humanoid_clothes"),
				type);
		Field holder = DeferredHolder.class.getDeclaredField("holder");
		holder.setAccessible(true);
		holder.set(ModDataAttachmentTypes.HUMANOID_CLOTHES, Holder.direct(type));
		return type;
	}

	/** An entity with nothing on but one piece, which only has to be there. */
	private static LivingEntity wearing(AttachmentType<EntityClothesInventory> type, ClothesSlotType slot)
			throws ReflectiveOperationException {
		LivingEntity wearer = allocate(ArmorStand.class);
		EntityClothesInventory clothes = allocate(EntityClothesInventory.class);
		Map<ClothesSlotType, ItemStack> items = new EnumMap<>(ClothesSlotType.class);
		for (ClothesSlotType each : ClothesSlotType.values()) {
			items.put(each, each == slot ? new ItemStack(Items.STICK) : ItemStack.EMPTY);
		}
		Field worn = EntityClothesInventory.class.getDeclaredField("items");
		worn.setAccessible(true);
		worn.set(clothes, items);
		Field attachments = AttachmentHolder.class.getDeclaredField("attachments");
		attachments.setAccessible(true);
		Map<AttachmentType<?>, Object> attached = new IdentityHashMap<>();
		attached.put(type, clothes);
		attachments.set(wearer, attached);
		return wearer;
	}

	@SuppressWarnings("unchecked")
	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field instance = unsafe.getDeclaredField("theUnsafe");
		instance.setAccessible(true);
		return (T) unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type);
	}

	private static HumanoidModel<LivingEntity> humanoid() {
		return new HumanoidModel<>(LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 64).bakeRoot(),
				texture -> null);
	}

	private static void sources(List<String> faults) throws IOException {
		String clothes = code(LAYER + "BodyPartClothes.java");
		check(faults, inOrder(clothes, "public static void render(", "if (wearer.isInvisible()) return;",
						"HumanoidClothesRSExtension clothes = clothesModels != null ? worn(wearer, firstPerson) : null;",
						"if (clothes == null) return;",
						"for (ClothesSlotType piece : HumanoidClothesLayer.RENDER_ORDER) {",
						"if (!priority.showsClothes(wearer, piece)) continue;", "clothes.items.get(piece)",
						"EntityRenderState.resetPose(clothesModel);", "clothesModel.setClothesPartsVisibility(clothes.slimModel, piece);",
						"buffers.getBuffer(renderType(clothesPiece.textureActualPath, buffers))"),
				"[order] the part's clothes must be drawn as the body's are: same order, setting and model, and the body's render"
						+ " type unless the part fades");
		for (String part : List.of("case HEAD -> draw(clothesModel.head,", "case BODY -> draw(clothesModel.body,",
				"case RIGHT_ARM -> { draw(clothesModel.rightArm, poseStack, vertices, light, overlay, color); draw(clothesModel.rightArmSlim,",
				"case LEFT_ARM -> { draw(clothesModel.leftArm, poseStack, vertices, light, overlay, color); draw(clothesModel.leftArmSlim,",
				"case RIGHT_LEG -> draw(clothesModel.rightLeg,", "case LEFT_LEG -> draw(clothesModel.leftLeg,")) {
			check(faults, clothes.contains(part), "[part] missing: " + part);
		}
		check(faults, !clothes.contains("reusedInstance") && !clothes.contains(".extract(") && clothes.contains(
						"static HumanoidClothesRSExtension worn(LivingEntity wearer, boolean firstPerson) {"
								+ " HumanoidClothesRSExtension clothes = new HumanoidClothesRSExtension();"
								+ " ExtractRSExtensionManually.extractClothes(clothes, wearer, firstPerson);"
								+ " return clothes.hasClothesComponent ? clothes : null; }"),
				"[state] a part wears what its wearer is drawn in, a disguise's clothes too, read without touching the state of"
						+ " the entity being drawn around it");

		String body = code(LAYER + "HumanoidClothesLayer.java");
		check(faults, inOrder(body, "void render(M parentModel, @Nullable LivingEntity wearer,",
						"clothesModel.setClothesPartsVisibility(clothesRS.slimModel, piece);",
						"BodyPartClothes.leaveOutPartsAway(parentModel, clothesModel, clothesModel.rightArmSlim, clothesModel.leftArmSlim);",
						"clothesModel.renderToBuffer("),
				"[body] the body must leave out the clothes of a part that is away");

		String api = code("api/client/render/BodyPartLayers.java");
		check(faults, api.contains("return !BodyPartClothes.covers(wearer, part.clothes, firstPerson)"
						+ " && (!(wearer instanceof Player player) || player.isModelPartShown(part.outerLayer));"),
				"[outer layer] worn clothes must take its place, and else the player's setting decides");
		check(faults, api.contains("public static boolean showsOuterLayer(LivingEntity wearer, Part part) {"
						+ " return showsOuterLayer(wearer, part, false); }"),
				"[outer layer] a part away from the body is seen as the body is, not as his own first-person arm");
		for (String part : List.of("HEAD(ClothesSlotType.HEAD, PlayerModelPart.HAT,", "BODY(ClothesSlotType.CHEST, PlayerModelPart.JACKET,",
				"RIGHT_ARM(ClothesSlotType.CHEST, PlayerModelPart.RIGHT_SLEEVE,", "LEFT_ARM(ClothesSlotType.CHEST, PlayerModelPart.LEFT_SLEEVE,",
				"RIGHT_LEG(ClothesSlotType.LEGS, PlayerModelPart.RIGHT_PANTS_LEG,", "LEFT_LEG(ClothesSlotType.LEGS, PlayerModelPart.LEFT_PANTS_LEG,")) {
			check(faults, api.contains(part), "[outer layer] missing: " + part);
		}
		check(faults, api.contains("case RIGHT_ARM, LEFT_ARM -> FirstPersonRender.renderLayersOnArm(wearer, poseStack, buffers, light,"
						+ " part == Part.LEFT_ARM ? HumanoidArm.LEFT : HumanoidArm.RIGHT, partialTick, overlay, color, firstPerson);")
						&& inOrder(api, "default -> {", "poseStack.pushPose();", "part.growLayers(poseStack);",
								"BodyPartClothes.render(wearer, part, poseStack, buffers, light, overlay, color, firstPerson);",
								"poseStack.popPose();"),
				"[route] arms must take the arm layers' route and every other part its clothes");
		check(faults, api.contains("int overlay, int color, float partialTick) {"
						+ " render(wearer, part, poseStack, buffers, light, overlay, color, partialTick, false); }"),
				"[route] a part drawn away from the body is seen as the body is, unless its renderer says it is his own view");
	}

	private static String code(String file) throws IOException {
		Path path = MAIN.resolve(file);
		return Files.exists(path) ? Files.readString(path).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "")
				.replaceAll("\\s+", " ") : "";
	}

	private static boolean inOrder(String text, String... parts) {
		int from = 0;
		for (String part : parts) {
			int found = text.indexOf(part, from);
			if (found < 0) {
				return false;
			}
			from = found + part.length();
		}
		return true;
	}

	private static void check(List<String> faults, boolean condition, String message) {
		if (!condition) {
			faults.add(message);
		}
	}

	private static final class Recorder implements VertexConsumer {
		private final List<Vector3f> vertices = new ArrayList<>();
		private final List<String> looks = new ArrayList<>();

		@Override
		public void addVertex(float x, float y, float z, int color, float u, float v, int packedOverlay, int packedLight,
				float normalX, float normalY, float normalZ) {
			vertices.add(new Vector3f(x, y, z));
			looks.add(color + " " + packedOverlay + " " + packedLight);
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			throw new UnsupportedOperationException();
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			throw new UnsupportedOperationException();
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			throw new UnsupportedOperationException();
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			throw new UnsupportedOperationException();
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			throw new UnsupportedOperationException();
		}

		@Override
		public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
			throw new UnsupportedOperationException();
		}
	}
}
