package rotp.core.api.client.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.client.firstperson.FirstPersonModelLayer;
import rotp.core.client.firstperson.FirstPersonRender;
import rotp.core.core.JojoMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Client-only registration for addon-owned layers rendered after the vanilla
 * first-person arm and all core arm layers.
 *
 * <p>Each contributor receives an isolated pose stack and a bounded context
 * that can render only the entity's arms. Lower order values run first; ties are
 * resolved by the registration ID, so ordering does not depend on addon load
 * order. Only a layer that changes the skin itself comes before the core's, see
 * {@link #registerOnSkin}.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class FirstPersonPostArmLayers {
	private static final Object LOCK = new Object();
	private static final Map<ResourceLocation, Entry> REGISTERED =
			new HashMap<>();
	private static final Comparator<Entry> ORDERING =
			Comparator.comparingInt(Entry::order)
					.thenComparing(entry -> entry.id().toString());
	private static volatile List<Entry> snapshot = List.of();
	private static volatile List<Entry> onSkin = List.of();

	/**
	 * Registers one addon-owned post-arm contributor.
	 *
	 * @throws IllegalStateException if the ID is already registered
	 */
	public static Registration register(
			ResourceLocation id,
			int order,
			Contributor contributor) {
		return register(id, order, contributor, false);
	}

	/**
	 * As {@link #register}, for a layer that changes the skin itself: it is rendered right after the arm and before every core
	 * arm layer, so that clothes and whatever else lies on the skin cover it. It belongs at the arm's own depth, in a type
	 * like {@code RenderType.entityTranslucent}; one of {@link SkinOverlays} would come through what has to cover it.
	 *
	 * @throws IllegalStateException if the ID is already registered, here or with {@link #register}
	 */
	public static Registration registerOnSkin(
			ResourceLocation id,
			int order,
			Contributor contributor) {
		return register(id, order, contributor, true);
	}

	private static Registration register(
			ResourceLocation id,
			int order,
			Contributor contributor,
			boolean isOnSkin) {
		Entry entry = new Entry(
				Objects.requireNonNull(id, "id"),
				order,
				Objects.requireNonNull(contributor, "contributor"),
				isOnSkin);
		synchronized (LOCK) {
			if (REGISTERED.putIfAbsent(id, entry) != null) {
				throw new IllegalStateException(
						"A first-person post-arm layer is already "
								+ "registered as "
								+ id);
			}
			publishSnapshot();
		}
		return new Registration(entry);
	}

	private static void publishSnapshot() {
		List<Entry> next = new ArrayList<>(REGISTERED.values());
		next.sort(ORDERING);
		snapshot = next.stream().filter(entry -> !entry.isOnSkin()).toList();
		onSkin = next.stream().filter(Entry::isOnSkin).toList();
	}

	@ApiStatus.Internal
	public static void render(
			LivingEntity entity,
			HumanoidModel<?> model,
			HumanoidArm handSide,
			PoseStack poseStack,
			MultiBufferSource buffer,
			int packedLight,
			float partialTick) {
		render(entity, model, handSide, poseStack, buffer, packedLight, partialTick, false,
				FirstPersonModelLayer.getArm(model, handSide).storePose());
	}

	/** @param armAsDrawn the pose the arm was drawn in: an item in the other hand may turn both */
	@ApiStatus.Internal
	public static void render(
			LivingEntity entity,
			HumanoidModel<?> model,
			HumanoidArm handSide,
			PoseStack poseStack,
			MultiBufferSource buffer,
			int packedLight,
			float partialTick,
			boolean placedElsewhere,
			PartPose armAsDrawn) {
		List<Entry> entries = snapshot;
		if (entries.isEmpty()) {
			return;
		}
		FirstPersonModelLayer.setupForFirstPersonRender(
				model, entity, partialTick);
		// an animation has just posed the arm as it was drawn, and with a scale, which a PartPose does not hold
		if (!FirstPersonModelLayer.isRipplesAnimPlaying(model)) {
			FirstPersonModelLayer.getArm(model, handSide).loadPose(armAsDrawn);
			if (model instanceof PlayerModel<?> playerModel) {
				FirstPersonModelLayer.getArmOuter(playerModel, handSide).loadPose(armAsDrawn);
			}
		}
		renderPosed(entries, entity, model, handSide, poseStack, buffer, packedLight, partialTick, placedElsewhere);
	}

	/**
	 * Those of {@link #registerOnSkin}: called before the core's arm layers, as {@link #render} after them. They take the model
	 * as the arm was drawn with it, and it stays so: what is worn takes the arm's pose from it next.
	 */
	@ApiStatus.Internal
	public static void renderOnSkin(
			LivingEntity entity,
			HumanoidModel<?> model,
			HumanoidArm handSide,
			PoseStack poseStack,
			MultiBufferSource buffer,
			int packedLight,
			float partialTick,
			boolean placedElsewhere) {
		renderPosed(onSkin, entity, model, handSide, poseStack, buffer, packedLight, partialTick, placedElsewhere);
	}

	private static void renderPosed(
			List<Entry> entries,
			LivingEntity entity,
			HumanoidModel<?> model,
			HumanoidArm handSide,
			PoseStack poseStack,
			MultiBufferSource buffer,
			int packedLight,
			float partialTick,
			boolean placedElsewhere) {
		boolean preserveCurrentPose =
				FirstPersonModelLayer.isRipplesAnimPlaying(model);
		for (Entry entry : entries) {
			Context context = new Context(
					entity,
					handSide,
					copyTopPose(poseStack),
					buffer,
					packedLight,
					partialTick,
					model,
					preserveCurrentPose,
					placedElsewhere);
			invoke(entry, context, FirstPersonPostArmLayers::logFailure);
		}
	}

	private static PoseStack copyTopPose(PoseStack source) {
		PoseStack copy = new PoseStack();
		copy.last().pose().set(source.last().pose());
		copy.last().normal().set(source.last().normal());
		return copy;
	}

	private static void logFailure(
			ResourceLocation id,
			Throwable throwable) {
		JojoMod.getLogger().error(
				"First-person post-arm layer {} failed; "
						+ "continuing with later layers.",
				id,
				throwable);
	}

	static void dispatchForTest(
			Context context,
			BiConsumer<ResourceLocation, Throwable> failureHandler) {
		for (Entry entry : snapshot) {
			invoke(entry, context, failureHandler);
		}
	}

	private static void invoke(
			Entry entry,
			Context context,
			BiConsumer<ResourceLocation, Throwable> failureHandler) {
		try {
			entry.contributor().render(context);
		}
		catch (VirtualMachineError error) {
			throw error;
		}
		catch (Throwable throwable) {
			if (throwable.getClass().getName()
					.equals("java.lang.ThreadDeath")) {
				throw (Error) throwable;
			}
			failureHandler.accept(entry.id(), throwable);
		}
	}

	@FunctionalInterface
	public interface Contributor {
		void render(Context context);
	}

	/**
	 * Immutable metadata plus an isolated pose stack for one contributor.
	 * The model is intentionally not exposed.
	 */
	public static final class Context {
		private final LivingEntity entity;
		private final HumanoidArm handSide;
		private final PoseStack poseStack;
		private final MultiBufferSource buffer;
		private final int packedLight;
		private final float partialTick;
		private final HumanoidModel<?> model;
		private final boolean preserveCurrentPose;
		private final boolean placedElsewhere;

		private Context(
				LivingEntity entity,
				HumanoidArm handSide,
				PoseStack poseStack,
				MultiBufferSource buffer,
				int packedLight,
				float partialTick,
				HumanoidModel<?> model,
				boolean preserveCurrentPose,
				boolean placedElsewhere) {
			this.entity = entity;
			this.handSide = handSide;
			this.poseStack = poseStack;
			this.buffer = buffer;
			this.packedLight = packedLight;
			this.partialTick = partialTick;
			this.model = model;
			this.preserveCurrentPose = preserveCurrentPose;
			this.placedElsewhere = placedElsewhere;
		}

		public LivingEntity entity() {
			return entity;
		}

		public HumanoidArm handSide() {
			return handSide;
		}

		public PoseStack poseStack() {
			return poseStack;
		}

		public MultiBufferSource buffer() {
			return buffer;
		}

		public int packedLight() {
			return packedLight;
		}

		public float partialTick() {
			return partialTick;
		}

		/**
		 * Whether another renderer drew this arm at a place of its own: a layer on the arm still fits it, but nothing may
		 * count on the place where vanilla draws the arm.
		 */
		public boolean placedElsewhere() {
			return placedElsewhere;
		}

		/**
		 * Draws the entity's other arm in the current pose, as its bare hand is drawn: with the worn sleeve and every arm
		 * layer. The contributors run for that arm too, so call this for one hand side only.
		 */
		public void renderOtherArm() {
			FirstPersonRender.renderHand(FirstPersonRender.getLivingRenderer(entity), entity, poseStack, buffer, packedLight,
					partialTick, handSide.getOpposite(), entity.isInvisible());
		}

		public void renderArm(VertexConsumer vertices) {
			renderArm(
					vertices,
					OverlayTexture.NO_OVERLAY,
					0xFFFFFFFF);
		}

		public void renderArm(
				VertexConsumer vertices,
				int packedOverlay,
				int color) {
			ModelPart arm =
					FirstPersonModelLayer.getArm(model, handSide);
			PartPose armPose = arm.storePose();
			boolean armVisible = arm.visible;
			ModelPart outer = model instanceof PlayerModel<?> playerModel
					? FirstPersonModelLayer.getArmOuter(
							playerModel, handSide)
					: null;
			PartPose outerPose =
					outer != null ? outer.storePose() : null;
			boolean outerVisible =
					outer != null && outer.visible;
			try {
				FirstPersonModelLayer.renderArmAndOuter(
						model,
						handSide,
						poseStack,
						Objects.requireNonNull(vertices, "vertices"),
						packedLight,
						packedOverlay,
						color,
						preserveCurrentPose);
			}
			finally {
				arm.loadPose(armPose);
				arm.visible = armVisible;
				if (outer != null) {
					outer.loadPose(outerPose);
					outer.visible = outerVisible;
				}
			}
		}
	}

	public static final class Registration implements AutoCloseable {
		private final Entry entry;
		private boolean closed;

		private Registration(Entry entry) {
			this.entry = entry;
		}

		public ResourceLocation id() {
			return entry.id();
		}

		public int order() {
			return entry.order();
		}

		@Override
		public void close() {
			synchronized (LOCK) {
				if (closed) {
					return;
				}
				closed = true;
				REGISTERED.remove(entry.id(), entry);
				publishSnapshot();
			}
		}
	}

	private record Entry(
			ResourceLocation id,
			int order,
			Contributor contributor,
			boolean isOnSkin) {}

	private FirstPersonPostArmLayers() {}
}
