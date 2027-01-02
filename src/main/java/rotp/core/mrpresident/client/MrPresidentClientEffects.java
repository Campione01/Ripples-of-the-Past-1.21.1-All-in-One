package rotp.core.mrpresident.client;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import rotp.core.client.render.PlayerFormRenderer;
import rotp.core.core.JojoMod;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.mrpresident.MrPresidentKeyMarkerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Turtle;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** The rotp_mrpresident add-on's client side: the room's shake, a player in Turtle Form drawn as a turtle, the key marker. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class MrPresidentClientEffects {
	private static final RandomSource RANDOM = RandomSource.create();
	private static final Map<UUID, Turtle> TURTLES = new WeakHashMap<>();
	private static int shakeTicksLeft;
	private static int shakeTicksTotal = 1;
	private static float shakeIntensity;

	private MrPresidentClientEffects() {}

	public static void startShake(int ticks, float intensity) {
		shakeTicksLeft = ticks;
		shakeTicksTotal = Math.max(1, ticks);
		shakeIntensity = intensity;
	}

	// A drawn turtle holds its level, and with it the players whose ids are the keys: nothing would ever let it go.
	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		if (event.getLevel().isClientSide()) {
			TURTLES.clear();
		}
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		TURTLES.clear();
		shakeTicksLeft = 0;
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		if (shakeTicksLeft > 0 && !Minecraft.getInstance().isPaused()) {
			shakeTicksLeft--;
		}
	}

	@SubscribeEvent
	public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
		if (shakeTicksLeft > 0) {
			float strength = shakeIntensity * shakeTicksLeft / shakeTicksTotal;
			event.setYaw(event.getYaw() + (RANDOM.nextFloat() - 0.5F) * 2.0F * strength);
			event.setPitch(event.getPitch() + (RANDOM.nextFloat() - 0.5F) * 2.0F * strength);
			event.setRoll(event.getRoll() + (RANDOM.nextFloat() - 0.5F) * 2.0F * strength);
		}
	}

	@SubscribeEvent
	public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
		Player player = event.getEntity();
		if (!player.hasEffect(ModStatusEffects.MR_PRESIDENT_TURTLE_FORM)) {
			return;
		}
		Turtle turtle = TURTLES.get(player.getUUID());
		if (turtle == null || turtle.level() != player.level()) {
			turtle = EntityType.TURTLE.create(player.level());
			if (turtle == null) {
				return;
			}
			TURTLES.put(player.getUUID(), turtle);
		}
		pose(turtle, player);
		EntityRenderer<? super Turtle> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(turtle);
		if (renderer == null) return;
		float yaw = Mth.rotLerp(event.getPartialTick(), player.yRotO, player.getYRot());
		PlayerFormRenderer.renderProxyWithNameTag(event, turtle, renderer, yaw, 1.3F);
	}

	private static void pose(Turtle turtle, Player player) {
		turtle.setPosRaw(player.getX(), player.getY(), player.getZ());
		turtle.xo = player.xo;
		turtle.yo = player.yo;
		turtle.zo = player.zo;
		turtle.setYRot(player.getYRot());
		turtle.yRotO = player.yRotO;
		turtle.setXRot(player.getXRot());
		turtle.xRotO = player.xRotO;
		turtle.yBodyRot = player.yBodyRot;
		turtle.yBodyRotO = player.yBodyRotO;
		turtle.yHeadRot = player.yHeadRot;
		turtle.yHeadRotO = player.yHeadRotO;
		PlayerFormRenderer.copyWalk(player.walkAnimation, turtle.walkAnimation);
		turtle.tickCount = player.tickCount;
	}

	/** The add-on's KeyMarkerRenderer: the turtle key, turning and bobbing, at full light. */
	public static class KeyMarkerRenderer extends EntityRenderer<MrPresidentKeyMarkerEntity> {
		private ItemStack key;

		public KeyMarkerRenderer(EntityRendererProvider.Context context) {
			super(context);
			shadowRadius = 0.0F;
		}

		@Override
		public void render(MrPresidentKeyMarkerEntity entity, float yaw, float partialTick, PoseStack poseStack,
				MultiBufferSource buffer, int packedLight) {
			if (key == null) {
				key = new ItemStack(ModItems.MR_PRESIDENT_KEY.get());
			}
			float time = entity.tickCount + partialTick;
			poseStack.pushPose();
			poseStack.translate(0.0, 0.7 + Mth.sin(time / 10.0F) * 0.08, 0.0);
			poseStack.mulPose(Axis.YP.rotationDegrees(time * 3.0F));
			poseStack.scale(1.8F, 1.8F, 1.8F);
			Minecraft.getInstance().getItemRenderer().renderStatic(key, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT,
					OverlayTexture.NO_OVERLAY, poseStack, buffer, entity.level(), entity.getId());
			poseStack.popPose();
			super.render(entity, yaw, partialTick, poseStack, buffer, packedLight);
		}

		@Override
		public ResourceLocation getTextureLocation(MrPresidentKeyMarkerEntity entity) {
			return TextureAtlas.LOCATION_BLOCKS;
		}
	}
}
