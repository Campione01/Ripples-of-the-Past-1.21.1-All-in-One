package rotp.core.client.entityanim;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.core.JojoMod;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * The head, arm and leg turns each player was last drawn with in the world. A player renderer's model is shared by every
 * player of its model type, so between two frames it holds whoever was drawn last; an arms-only Stand that takes its user's
 * pose (PreFrameEntityAnimCalc.copyUserBipedPose) reads its own user's here.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class UserBipedPoses {
	static final String[] BONES = { "head", "left_arm", "right_arm", "left_leg", "right_leg" };
	private static final Int2ObjectOpenHashMap<Drawn> DRAWN = new Int2ObjectOpenHashMap<>();
	private static int frame;
	private static boolean levelEntities;

	private static final class Drawn {
		final float[] turns = new float[BONES.length * 3];
		int frame;
	}

	private UserBipedPoses() {}

	/** The level's entities are about to be drawn, in a new frame. */
	static void beforeEntities() {
		frame++;
		levelEntities = true;
	}

	@SubscribeEvent
	public static void afterEntities(RenderLevelStageEvent event) {
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			entitiesDrawn();
		}
	}

	static void entitiesDrawn() {
		levelEntities = false;
	}

	@SubscribeEvent
	public static void afterPlayer(RenderPlayerEvent.Post event) {
		PlayerModel<?> model = event.getRenderer().getModel();
		store(event.getEntity().getId(), model.head, model.leftArm, model.rightArm, model.leftLeg, model.rightLeg);
	}

	static void store(int entityId, ModelPart head, ModelPart leftArm, ModelPart rightArm, ModelPart leftLeg, ModelPart rightLeg) {
		// a player drawn in a screen (the inventory's) is posed for the screen, not the world
		if (!levelEntities) {
			return;
		}
		Drawn drawn = DRAWN.get(entityId);
		if (drawn == null) {
			drawn = new Drawn();
			DRAWN.put(entityId, drawn);
		}
		drawn.frame = frame;
		write(drawn.turns, 0, head);
		write(drawn.turns, 1, leftArm);
		write(drawn.turns, 2, rightArm);
		write(drawn.turns, 3, leftLeg);
		write(drawn.turns, 4, rightLeg);
	}

	private static void write(float[] turns, int bone, ModelPart part) {
		turns[bone * 3] = part.xRot;
		turns[bone * 3 + 1] = part.yRot;
		turns[bone * 3 + 2] = part.zRot;
	}

	/** The player's turns as it was drawn in the last frame or this one, into the pose; false when it was not drawn then. */
	static boolean copy(int entityId, AnimFramePose pose) {
		Drawn drawn = DRAWN.get(entityId);
		if (drawn == null || frame - drawn.frame > 1) {
			return false;
		}
		for (int bone = 0; bone < BONES.length; bone++) {
			pose.getForModelPart(BONES[bone]).rotationOffset.set(drawn.turns[bone * 3], drawn.turns[bone * 3 + 1],
					drawn.turns[bone * 3 + 2]);
		}
		return true;
	}

	@SubscribeEvent
	public static void onLeave(EntityLeaveLevelEvent event) {
		if (event.getLevel().isClientSide() && event.getEntity() instanceof Player) {
			DRAWN.remove(event.getEntity().getId());
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		if (event.getLevel().isClientSide()) {
			forget();
		}
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		forget();
	}

	static void forget() {
		DRAWN.clear();
		levelEntities = false;
	}
}
