package rotp.core.subsystems.entity_puppetcontrol.mob;

import rotp.core.api.control.CreatureSpecialMove;
import rotp.core.core.JojoMod;

import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;

/** The creatures of the game that have a move of their own for the right button. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class CoreCreatureMoves {

	private CoreCreatureMoves() {}

	@SubscribeEvent
	public static void register(FMLCommonSetupEvent event) {
		CreatureSpecialMove.register(JojoMod.resLoc("creeper"), Creeper.class::isInstance, new Swell());
		CreatureSpecialMove.register(JojoMod.resLoc("enderman"), EnderMan.class::isInstance, new EnderStep());
	}

	/** It swells as long as the button is held, and calms down again when it is let go in time. */
	private static final class Swell implements CreatureSpecialMove {

		@Override
		public Step hold(Mob body, LivingEntity guide, int heldTicks) {
			((Creeper) body).setSwellDir(1);
			return Step.GOES_ON;
		}

		@Override
		public void release(Mob body, LivingEntity guide) {
			((Creeper) body).setSwellDir(-1);
		}
	}

	/** It is where its guide looks from one moment to the next. */
	private static final class EnderStep implements CreatureSpecialMove {
		private static final double SIGHT_BLOCKS = 32.0D;
		private static final int REST_TICKS = 30;

		@Override
		public Step hold(Mob body, LivingEntity guide, int heldTicks) {
			SteeredMob steered = SteeredMob.of(body);
			if (steered == null) {
				return Step.NOTHING;
			}
			double reachBlocks = Math.min(SIGHT_BLOCKS, steered.rangeBlocks());
			if (!(steered.crosshair().pick(reachBlocks, 0.0F, ClipContext.Block.COLLIDER) instanceof BlockHitResult hit)
					|| hit.getType() == HitResult.Type.MISS || !stepTo(steered, (EnderMan) body, hit)) {
				steered.tellGuide("no_room");
				return Step.NOTHING;
			}
			return Step.DONE;
		}

		/** Where the look meets a floor; of a wall its top if there is room, or else at its foot; under a ceiling. */
		private static boolean stepTo(SteeredMob steered, EnderMan enderMan, BlockHitResult hit) {
			Direction face = hit.getDirection();
			double gap = face == Direction.DOWN ? enderMan.getBbHeight() : face == Direction.UP ? 0.0D : enderMan.getBbWidth() / 2.0F;
			Vec3 before = hit.getLocation().add(Vec3.atLowerCornerOf(face.getNormal()).scale(gap + 0.01D));
			return face.getAxis().isHorizontal()
					&& stepTo(steered, enderMan, Vec3.atBottomCenterOf(hit.getBlockPos().above()))
					|| stepTo(steered, enderMan, before);
		}

		private static boolean stepTo(SteeredMob steered, EnderMan enderMan, Vec3 place) {
			Vec3 from = enderMan.position();
			double range = steered.rangeBlocks();
			if (place.distanceToSqr(steered.guide().position()) > range * range
					&& place.distanceToSqr(steered.guide().position()) > from.distanceToSqr(steered.guide().position())) {
				return false;
			}
			EntityTeleportEvent.EnderEntity step = EventHooks.onEnderTeleport(enderMan, place.x, place.y, place.z);
			if (step.isCanceled()
					|| !enderMan.randomTeleport(step.getTargetX(), step.getTargetY(), step.getTargetZ(), true)) {
				return false;
			}
			if (enderMan.isPassenger()) {
				Vec3 there = enderMan.position();
				enderMan.stopRiding();
				enderMan.teleportTo(there.x, there.y, there.z);
			}
			enderMan.level().gameEvent(GameEvent.TELEPORT, from, GameEvent.Context.of(enderMan));
			if (!enderMan.isSilent()) {
				enderMan.level().playSound(null, from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT,
						enderMan.getSoundSource(), 1.0F, 1.0F);
				enderMan.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.0F, 1.0F);
			}
			return true;
		}

		@Override
		public int restTicks(Mob body) {
			return REST_TICKS;
		}
	}
}
