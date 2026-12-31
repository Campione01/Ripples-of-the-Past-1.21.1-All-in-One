package rotp.core.client.entityrender.stand;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.SharedConstants;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Quaternionf;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.entityrender.stand.StandEntityRenderState.ObstructionRenderMode;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandInView;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.ClientStandEntityStuff;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;

/**
 * What a player sees of their own Stand before the camera, by its distance and both switches: the renderer's own decision and
 * its own drawing, up to the model. No window: each pass of the model is noted, not drawn. The fade in an Iris shadow pass is
 * not covered, as there is no Iris here.
 */
public final class StandAtTheCameraSmokeTest {
	private static final float USUAL_OPACITY = 0.75F;
	private static final Vec3 REST = new Vec3(-0.75, 0.2, -0.75);
	private static final double EYE_BLOCKS = 1.62;
	private static final double AT_A_WALL_BLOCKS = 0.04;
	private static final double ON_GUARD_BLOCKS = 0.3;
	private static final List<String> FAILURES = new ArrayList<>();

	private static ClientModSettings.Settings settings;
	private static Minecraft minecraft;
	private static FixturePlayer player;
	private static FixtureStand stand;
	private static FixtureRenderer renderer;

	private StandAtTheCameraSmokeTest() {}

	public static void main(String[] args) throws Exception {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		client();

		bodyGoesAndArmsStay();
		theOldSwitchAloneDoesNotFadeAtTheCamera();
		aStandWithoutArmsGoesWhole();
		whatIsNotRightAtTheCameraOrRestsThereStaysWhole();
		seenFromElsewhereItStaysWhole();
		theMaskHoldsNoPartThatIsGone();

		if (!FAILURES.isEmpty()) {
			throw new AssertionError(FAILURES.size() + " failed:\n" + String.join("\n", FAILURES));
		}
		System.out.println("StandAtTheCameraSmokeTest passed");
	}

	private static void bodyGoesAndArmsStay() throws Exception {
		fixture();
		check("by default, on guard", ON_GUARD_BLOCKS, 0, 1);
		for (StandInView view : StandInView.values()) {
			// up to 3 blocks before the eyes the arms alone are left of it in this look
			float whole = view == StandInView.ARMS_ONLY ? 0 : 1;
			for (boolean fades : new boolean[] {true, false}) {
				settings.standInView = view;
				settings.standFadeAtCamera = fades;
				String look = view + (fades ? ", fading" : ", not fading");
				check(look + ", at 1.9 blocks", 1.9, whole, 1);
				check(look + ", at 0.7 blocks", 0.7, fades ? whole / 2 : whole, 1);
				check(look + ", on guard", ON_GUARD_BLOCKS, fades ? 0 : whole, 1);
				check(look + ", at a wall", AT_A_WALL_BLOCKS, fades ? 0 : whole, fades ? 0 : 1);
			}
		}
	}

	private static void theOldSwitchAloneDoesNotFadeAtTheCamera() throws Exception {
		fixture();
		settings.standFadeInView = true;
		settings.standFadeAtCamera = false;
		check("the old switch alone, on guard", ON_GUARD_BLOCKS, StandViewFade.BODY_SHARE, 1);
		check("the old switch alone, at a wall", AT_A_WALL_BLOCKS, StandViewFade.BODY_SHARE, 1);
		settings.standFadeAtCamera = true;
		check("both switches, at 1.9 blocks", 1.9, StandViewFade.BODY_SHARE, 1);
		check("both switches, on guard", ON_GUARD_BLOCKS, 0, 1);
	}

	private static void aStandWithoutArmsGoesWhole() throws Exception {
		fixture();
		renderer.model.left_arm = null;
		renderer.model.right_arm = null;
		check("without arms, at 0.7 blocks", 0.7, 0.5F, 0.5F);
		check("without arms, on guard", ON_GUARD_BLOCKS, 0, 0);
	}

	private static void whatIsNotRightAtTheCameraOrRestsThereStaysWhole() throws Exception {
		fixture();
		stand.offsetFromUser = new FixtureOffset(stand, REST, 0.5);
		check("a user of half the size, the Stand at rest", REST.horizontalDistance() * 0.5, 1, 1);
		stand.offsetFromUser = new FixtureOffset(stand, new Vec3(0, 0.2, 0), 1);
		check("a Stand that rests where its user stands", 0, 1, 1);
	}

	private static void seenFromElsewhereItStaysWhole() throws Exception {
		fixture();
		set(Options.class, minecraft.options, "cameraType", CameraType.THIRD_PERSON_BACK);
		check("third person, on guard", ON_GUARD_BLOCKS, 1, 1);
		fixture();
		stand.user = allocate(FixturePlayer.class);
		stand.user.setYRot(0);
		check("another player's Stand", ON_GUARD_BLOCKS, 1, 1);
		fixture();
		minecraft.cameraEntity = stand;
		check("through the Stand's own eyes", 0, 1, 1);
		fixture();
		stand.armsOnly = true;
		check("its arms alone summoned", 0.15, 1, 1);
	}

	private static void theMaskHoldsNoPartThatIsGone() throws Exception {
		Field depthField = EntityMaskPostEffect.class.getDeclaredField("CAPTURE_DEPTH");
		depthField.setAccessible(true);
		@SuppressWarnings("unchecked")
		ThreadLocal<Integer> depth = (ThreadLocal<Integer>) depthField.get(null);
		for (StandInView view : StandInView.values()) {
			fixture();
			settings.standInView = view;
			float whole = view == StandInView.ARMS_ONLY ? 0 : 1;
			for (double blocks : new double[] {0.7, ON_GUARD_BLOCKS, AT_A_WALL_BLOCKS}) {
				look(blocks);
				depth.set(1);
				try {
					check(view + ", in the mask, at " + blocks, blocks, blocks == 0.7 ? whole : 0, blocks == AT_A_WALL_BLOCKS ? 0 : 1);
				}
				finally {
					depth.set(0);
				}
			}
		}
	}

	/** @param body what is to be left of the body's usual opacity, or of its line, {@code arms} of the arms' */
	private static void check(String what, double blocks, float body, float arms) throws Exception {
		Seen seen = look(blocks);
		if (Math.abs(seen.body - body) > 1.0E-3F || Math.abs(seen.arms - arms) > 1.0E-3F) {
			FAILURES.add(what + ": body " + seen.body + " and arms " + seen.arms + ", not " + body + " and " + arms);
		}
	}

	private record Seen(float body, float arms) {}

	/** One frame with the Stand so far before its user's eyes. */
	private static Seen look(double blocks) throws Exception {
		set(Entity.class, stand, "position", new Vec3(0, 0.2, blocks));
		stand.zo = blocks;
		stand.yo = 0.2;
		StandEntityRenderState state = new StandEntityRenderState();
		state.entityId = stand.getId();
		state.visualContext = new StandVisualContext(1, USUAL_OPACITY, USUAL_OPACITY, true,
				settings.standInView != StandInView.TRANSLUCENT, settings.standInView == StandInView.OUTLINE);
		state.alpha = USUAL_OPACITY;
		renderer.applyUsersView(stand, state, 1);
		renderer.body = 0;
		renderer.arms = 0;
		// the outline buffers belong to the game's window: what goes into them stands in the state
		if (state.obstructionRenderMode == ObstructionRenderMode.CLASSIC_OUTLINE) {
			boolean line = HumanoidPart.contains(state.classicOutlineParts, HumanoidPart.BODY);
			return new Seen(line ? state.bodyOutlineShare() : 0, state.classicSolidParts.length > 0 ? state.alpha / USUAL_OPACITY : 0);
		}
		renderer.render(stand, state, 0, 1, new PoseStack(), type -> null, 0);
		return new Seen(renderer.body, renderer.arms);
	}

	private static void client() throws Exception {
		minecraft = allocate(Minecraft.class);
		set(Minecraft.class, null, "instance", minecraft);
		set(Minecraft.class, minecraft, "options", allocate(Options.class));
		player = allocate(FixturePlayer.class);
		minecraft.player = player;

		Camera camera = allocate(Camera.class);
		set(Camera.class, camera, "position", new Vec3(0, EYE_BLOCKS, 0));
		EntityRenderDispatcher dispatcher = allocate(EntityRenderDispatcher.class);
		dispatcher.camera = camera;
		set(EntityRenderDispatcher.class, dispatcher, "cameraOrientation", new Quaternionf());
		renderer = allocate(FixtureRenderer.class);
		set(EntityRenderer.class, renderer, "entityRenderDispatcher", dispatcher);
		set(StandEntityRenderer.class, renderer, "standFireLayer", new StandFireLayer());
		// its logs name the type of a Stand, which this one has not
		set(StandEntityRenderer.class, renderer, "firstEntityRenderLogs", new Unlogged());
		set(StandEntityRenderer.class, renderer, "transparentEntityWarnings", new Unlogged());
		renderer.model = allocate(FixtureModel.class);
	}

	/** All as the game starts it: default settings, first person, a Stand of the usual kind and size. */
	private static void fixture() throws Exception {
		settings = new ClientModSettings.Settings();
		ClientModSettings holder = allocate(ClientModSettings.class);
		set(ClientModSettings.class, holder, "settings", settings);
		set(ClientModSettings.class, null, "instance", holder);
		set(Options.class, minecraft.options, "cameraType", CameraType.FIRST_PERSON);
		minecraft.cameraEntity = player;
		set(Entity.class, player, "position", Vec3.ZERO);
		stand = allocate(FixtureStand.class);
		set(Entity.class, stand, "dimensions", EntityDimensions.fixed(0.7F, 2.1F));
		stand.clientStuff = new ClientStandEntityStuff();
		stand.offsetFromUser = new FixtureOffset(stand, REST, 1);
		stand.user = player;
		renderer.model.left_arm = new ModelPart(List.of(), Map.of());
		renderer.model.right_arm = new ModelPart(List.of(), Map.of());
	}

	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field instance = unsafe.getDeclaredField("theUnsafe");
		instance.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type));
	}

	private static void set(Class<?> type, Object target, String name, Object value) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static final class Unlogged extends HashSet<String> {
		@Override
		public boolean add(String key) {
			return false;
		}
	}

	private static final class FixtureModel extends StandEntityModel<FixtureStand, StandEntityRenderState> {
		private FixtureModel() {
			super(null);
		}
	}

	/** Never constructed, only allocated, as all that follow but the offset. */
	private static final class FixtureRenderer extends StandEntityRenderer<FixtureStand, StandEntityRenderState, FixtureModel> {
		private FixtureModel model;
		private float body;
		private float arms;

		private FixtureRenderer() {
			super(null);
		}

		@Override
		public FixtureModel getEntityModel(StandEntityRenderState renderState) {
			return model;
		}

		@Override
		protected FixtureModel modelFrom(StandEntityRenderState renderState) {
			return model;
		}

		@Override
		public void doRender(FixtureStand entity, float entityYaw, float partialTicks, PoseStack poseStack,
				MultiBufferSource bufferSource, int light) {
			StandEntityRenderState state = rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches.currentStandEntityRenderState;
			HumanoidPart[] parts = state.obstructionRenderMode == ObstructionRenderMode.CLASSIC_ARMS_ONLY
					? state.classicSolidParts : state.visibleParts;
			float share = state.alpha / USUAL_OPACITY;
			if (Math.abs(state.visualContext.effectiveAlpha() - state.alpha) > 1.0E-3F) {
				FAILURES.add("the layers draw with " + state.visualContext.effectiveAlpha() + ", the model with " + state.alpha);
			}
			if (HumanoidPart.contains(parts, HumanoidPart.BODY)) {
				body += share;
			}
			if (HumanoidPart.contains(parts, HumanoidPart.LEFT_ARM)) {
				arms += share;
			}
		}
	}

	private static final class FixtureOffset extends StandOffsetFromUser {
		private final double scale;

		private FixtureOffset(StandEntity stand, Vec3 idleOffset, double scale) {
			super(stand, idleOffset, Rotations.HEAD);
			this.scale = scale;
		}

		@Override
		public double horizontalScale(LivingEntity user) {
			return scale;
		}

		// asked by the constructor of a second offset, for the glide from the first
		@Override
		public Vec3 getAbsoluteOffset(LivingEntity user, boolean lerp) {
			return idleOffset;
		}
	}

	private static final class FixturePlayer extends LocalPlayer {
		private FixturePlayer() {
			super(null, null, null, null, null, false, false);
		}

		@Override
		public boolean isSpectator() {
			return false;
		}
	}

	private static final class FixtureStand extends StandEntity {
		private LivingEntity user;
		private boolean armsOnly;

		private FixtureStand() {
			super(null, null);
		}

		@Override
		public LivingEntity getUser() {
			return user;
		}

		@Override
		public StandPower getUserPower() {
			return null;
		}

		@Override
		public boolean isInvisible() {
			return false;
		}

		@Override
		public boolean isArmsOnlyMode() {
			return armsOnly;
		}
	}
}
