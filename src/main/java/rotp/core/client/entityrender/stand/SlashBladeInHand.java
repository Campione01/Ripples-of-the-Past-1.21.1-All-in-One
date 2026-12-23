package rotp.core.client.entityrender.stand;

import static rotp.core.modcompat.RenderHook.Kind.INSTANCE_METHOD;
import static rotp.core.modcompat.RenderHook.Kind.STATIC_FIELD;
import static rotp.core.modcompat.RenderHook.Kind.STATIC_METHOD;

import java.lang.invoke.MethodHandle;
import java.util.Optional;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.modcompat.RenderHook;
import rotp.core.modcompat.RenderHook.Member;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A SlashBlade sword in the hand of a Stand that fights with it: the bare blade, drawn by SlashBlade itself with the sword's
 * own model and texture. SlashBlade's item renderer draws nothing in a hand, and the layer it hangs on every living renderer
 * puts blade and scabbard where a player wears them, moved by its combos; on such a Stand that layer's draws are cancelled
 * through SlashBlade's own event. The mod is optional, so its public members are looked up; if they are not what they were,
 * one log line says so and its layer draws as on any other creature.
 */
final class SlashBladeInHand {
	private static final String MOD_ID = "slashblade";
	private static final String MOD = "mods/flammpfeil/slashblade/";
	private static final String STATE = MOD + "capability/slashblade/ISlashBladeState";
	private static final String MODEL = MOD + "client/renderer/model/obj/WavefrontObject";
	private static final String MODELS = MOD + "client/renderer/model/BladeModelManager";
	private static final String DRAWING = MOD + "client/renderer/util/BladeRenderState";
	private static final String DRAW_EVENT = MOD + "event/client/RenderOverrideEvent";
	private static final String STACK = "Lnet/minecraft/world/item/ItemStack;";
	private static final String ID = "Lnet/minecraft/resources/ResourceLocation;";
	private static final String DRAW_DESC = "(" + STACK + "L" + MODEL + ";Ljava/lang/String;" + ID
			+ "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
	private static final Member STATE_OF = new Member(STATIC_METHOD, MOD + "capability/slashblade/BladeStateAccess", "of",
			"(" + STACK + ")Ljava/util/Optional;");
	private static final Member MODEL_ID = new Member(INSTANCE_METHOD, STATE, "getModel", "()Ljava/util/Optional;");
	private static final Member TEXTURE_ID = new Member(INSTANCE_METHOD, STATE, "getTexture", "()Ljava/util/Optional;");
	private static final Member IS_BROKEN = new Member(INSTANCE_METHOD, STATE, "isBroken", "()Z");
	private static final Member DEFAULT_MODEL = new Member(STATIC_FIELD, MOD + "init/DefaultResources", "resourceDefaultModel", ID);
	private static final Member DEFAULT_TEXTURE = new Member(STATIC_FIELD, MOD + "init/DefaultResources", "resourceDefaultTexture", ID);
	private static final Member GET_MODELS = new Member(STATIC_METHOD, MODELS, "getInstance", "()L" + MODELS + ";");
	private static final Member GET_MODEL = new Member(INSTANCE_METHOD, MODELS, "getModel", "(" + ID + ")L" + MODEL + ";");
	private static final Member DRAW = new Member(STATIC_METHOD, DRAWING, "renderOverrided", DRAW_DESC);
	private static final Member DRAW_GLOW = new Member(STATIC_METHOD, DRAWING, "renderOverridedLuminous", DRAW_DESC);
	private static final Member DRAWN_STACK = new Member(INSTANCE_METHOD, DRAW_EVENT, "getStack", "()" + STACK);
	private static final RenderHook HOOK = new RenderHook("slashblade-in-a-stands-hand", DRAW);

	// all its models lie alike: the blade towards -x, its edge towards +y, the middle of the grip here
	private static final float GRIP_Y_UNITS = 3.6F;
	// as long as in a player's hand: LayerMainBlade's 1/128 of a block, on a player drawn at 0.9375
	private static final float BLOCKS_PER_UNIT = 0.9375F / 128;

	private static boolean asked;
	@Nullable private static Access access;
	private static boolean drawingInHand;

	private SlashBladeInHand() {}

	private record Access(MethodHandle stateOf, MethodHandle modelId, MethodHandle textureId, MethodHandle isBroken,
			Object defaultModel, Object defaultTexture, MethodHandle getModels, MethodHandle getModel,
			MethodHandle draw, MethodHandle drawGlow, MethodHandle drawnStack) {}

	/**
	 * Draws a SlashBlade sword from the pose an item in that hand is drawn from.
	 *
	 * @param glow with the parts of the blade that shine by themselves
	 * @return false for any other item: nothing is drawn
	 */
	static boolean draw(ItemStack stack, HumanoidArm arm, boolean glow, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
		Access slashBlade = access();
		if (slashBlade == null) {
			return false;
		}
		poseStack.pushPose();
		drawingInHand = true;
		try {
			Object state = ((Optional<?>) slashBlade.stateOf().invoke(stack)).orElse(null);
			if (state == null) {
				return false;
			}
			Object modelId = ((Optional<?>) slashBlade.modelId().invoke(state)).orElse(null);
			Object textureId = ((Optional<?>) slashBlade.textureId().invoke(state)).orElse(null);
			Object texture = textureId != null ? textureId : slashBlade.defaultTexture();
			Object models = slashBlade.getModels().invoke();
			Object model = slashBlade.getModel().invoke(models, modelId != null ? modelId : slashBlade.defaultModel());
			String blade = (boolean) slashBlade.isBroken().invoke(state) ? "blade_damaged" : "blade";
			toGrip(arm, poseStack);
			slashBlade.draw().invoke(stack, model, blade, texture, poseStack, buffer, packedLight);
			if (glow) {
				slashBlade.drawGlow().invoke(stack, model, blade + "_luminous", texture, poseStack, buffer, packedLight);
			}
			return true;
		}
		catch (Throwable failure) {
			HOOK.failCall(DRAW, failure);
			return false;
		}
		finally {
			drawingInHand = false;
			poseStack.popPose();
		}
	}

	/** From the hand to the model's own frame, so that its grip and its blade lie where a vanilla sword has them, edge away from the arm. */
	static void toGrip(HumanoidArm arm, PoseStack poseStack) {
		poseStack.translate((arm == HumanoidArm.LEFT ? 1 : -1) / 16.0F, 8.8F / 16, -0.3F / 16);
		poseStack.mulPose(Axis.XP.rotationDegrees(10));
		poseStack.mulPose(Axis.YN.rotationDegrees(90));
		poseStack.scale(BLOCKS_PER_UNIT, BLOCKS_PER_UNIT, BLOCKS_PER_UNIT);
		poseStack.translate(0, -GRIP_Y_UNITS, 0);
	}

	private static void onDraw(Event event) {
		StandEntityRenderState stand = RenderStateCrutches.currentStandEntityRenderState;
		Access slashBlade = stand != null && !drawingInHand ? access() : null;
		if (slashBlade == null) {
			return;
		}
		try {
			Object stack = slashBlade.drawnStack().invoke(event);
			if (stand.holdsWeapon(HumanoidArm.RIGHT) && stack == stand.rightHandItem
					|| stand.holdsWeapon(HumanoidArm.LEFT) && stack == stand.leftHandItem) {
				((ICancellableEvent) event).setCanceled(true);
			}
		}
		catch (Throwable failure) {
			HOOK.failCall(DRAWN_STACK, failure);
		}
	}

	@Nullable
	private static Access access() {
		if (!asked) {
			asked = true;
			if (RenderHook.isLoaded(MOD_ID)) {
				try {
					access = resolve();
					NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST,
							Class.forName(DRAW_EVENT.replace('/', '.')).asSubclass(Event.class), SlashBladeInHand::onDraw);
				}
				catch (Throwable failure) {
					access = null;
					HOOK.failCall(DRAW, failure);
				}
			}
		}
		return HOOK.isUnavailable() ? null : access;
	}

	private static Access resolve() throws Throwable {
		return new Access(STATE_OF.resolve(), MODEL_ID.resolve(), TEXTURE_ID.resolve(), IS_BROKEN.resolve(),
				DEFAULT_MODEL.resolve().invoke(), DEFAULT_TEXTURE.resolve().invoke(), GET_MODELS.resolve(), GET_MODEL.resolve(),
				DRAW.resolve(), DRAW_GLOW.resolve(), DRAWN_STACK.resolve());
	}
}
