package rotp.core.client;

import java.util.OptionalInt;

import javax.annotation.Nullable;

import rotp.core.client.input.InputHandler;
import rotp.core.mechanics.standarrow.client.ClientArrowStandCount;
import rotp.core.network.c2s.ClNoParamsPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.client.ClientEntityController;
import rotp.core.subsystems.entity_puppetcontrol.client.RestSign;
import rotp.core.subsystems.entity_puppetcontrol.client.mob.ClientMobController;
import rotp.core.subsystems.entity_puppetcontrol.client.player.ClientPlayerController;
import rotp.core.subsystems.entity_puppetcontrol.client.stand.ClientStandController;
import rotp.core.subsystems.itemtracking.ItemTracking;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ClientProxy {

	public static Player getClientPlayer() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player;
	}

	public static Entity getCameraEntity() {
		return Minecraft.getInstance().getCameraEntity();
	}

	public static Level getClientWorld() {
		Minecraft mc = Minecraft.getInstance();
		return mc.level;
	}
	
	public static Vec3 getCameraPos() {
		Minecraft mc = Minecraft.getInstance();
		return mc.gameRenderer.getMainCamera().getPosition();
	}

	public static Entity getEntityById(int entityId) {
		Minecraft mc = Minecraft.getInstance();
		return mc.level != null ? mc.level.getEntity(entityId) : null;
	}

	public static void onStandChanged(LivingEntity user, @Nullable StandType stand) {
		if (user == getClientPlayer()) {
			InputHandler.getInstance().onOwnStandChanged(stand);
		}
	}

	public static void onPlayerPowerLost(LivingEntity user) {
		if (user == getClientPlayer()) {
			InputHandler.getInstance().onOwnPlayerPowerLost();
		}
	}

	/** Whether this client is the entity's own and has the skill bar of a power beside the Stand open, hidden from sight or not. */
	public static boolean hasPlayerPowerBarOpen(LivingEntity user) {
		return user == getClientPlayer() && InputHandler.getInstance().getStandHud().toggle() == PowerClass.PLAYER_POWER;
	}

	public static void closeDeathScreenAfterRevive(LivingEntity revived) {
		Minecraft mc = Minecraft.getInstance();
		if (revived == mc.player) {
			closeDeathScreen();
		}
	}

	public static void closeDeathScreen() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen instanceof DeathScreen || mc.screen instanceof DeathScreen.TitleConfirmScreen) {
			mc.setScreen(null);
		}
	}

	public static void syncLocalEntityController(LivingEntity controller, @Nullable Entity target, @Nullable String controllerType) {
		if (controller != getClientPlayer()) {
			return;
		}
		if (target == null) {
			ClientEntityController.setInstance(null);
		}
		else if ("stand".equals(controllerType) && target instanceof StandEntity stand) {
			ClientEntityController.setInstance(new ClientStandController(stand));
		}
		else if (EntityComponentController.TYPE_MOB.equals(controllerType) && target instanceof LivingEntity) {
			ClientEntityController.setInstance(new ClientMobController(target));
		}
		else if (EntityComponentController.TYPE_PLAYER.equals(controllerType) && target instanceof Player body) {
			ClientEntityController.setInstance(new ClientPlayerController(body));
		}
		else if (ClientEntityController.isBeingControlledByClient(target)) {
			ClientEntityController.setInstance(null);
		}
	}
	
	/** The body this client steers struck or shot and cannot do it again for so long. */
	public static void showSteeredBodyRests(int ticks) {
		ClientEntityController controller = ClientEntityController.getInstance();
		RestSign sign = controller != null ? controller.restSign() : null;
		if (sign != null) {
			sign.show(ticks);
		}
	}

	/** For an Arrow's tooltip that is shown now: how many Stands it could give, empty until the server has answered once. */
	public static OptionalInt lookAtArrowStandCount() {
		// the game's search reads every item's tooltip on a worker thread, and nobody sees that one
		if (!Minecraft.getInstance().isSameThread()) {
			return OptionalInt.empty();
		}
		return ClientArrowStandCount.look(Util.getMillis(),
				() -> PacketDistributor.sendToServer(ClNoParamsPacket.of(ClNoParamsPacket.PacketType.ASK_ARROW_STAND_COUNT)));
	}

	public static Iterable<Entity> getEntities(Level level) {
		return ((ClientLevel) level).entitiesForRendering();
	}
	
	public static void openScreen(Object screen) {
		Minecraft.getInstance().setScreen((Screen) screen);
	}
	
	public static void setOverlayMessage(Component message, boolean animateColor) {
		Minecraft.getInstance().gui.setOverlayMessage(message, animateColor);
	}

	public static boolean isDestroyingBlock() {
		Minecraft mc = Minecraft.getInstance();
		return mc.gameMode != null && mc.gameMode.isDestroying();
	}
	
	public static boolean isClientPaused() {
		return Minecraft.getInstance().isPaused();
	}
	
    public static final ItemTracking clientTrackedItems = new ItemTracking(null);
	
}
