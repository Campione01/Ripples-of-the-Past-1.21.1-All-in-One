package rotp.core.subsystems.entity_puppetcontrol.client.player;

import java.util.Set;

import rotp.core.client.ui.hud_misc.VanillaGuiHelper;
import rotp.core.client.ui.hud_misc.VanillaHudSprites;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.mixin.entity_like_player.puppetcontrol.client.GuiAccessor;
import rotp.core.subsystems.entity_puppetcontrol.BodyCrosshair;
import rotp.core.subsystems.entity_puppetcontrol.SteeringKeys;
import rotp.core.subsystems.entity_puppetcontrol.SteeringUserBody;
import rotp.core.subsystems.entity_puppetcontrol.client.ClientEntityController;
import rotp.core.subsystems.entity_puppetcontrol.client.LeftOverKeys;
import rotp.core.subsystems.entity_puppetcontrol.client.RestSign;
import rotp.core.subsystems.entity_puppetcontrol.client.SteeringKeyReader;
import rotp.core.subsystems.entity_puppetcontrol.player.SteeredPlayerKeysPacket;
import rotp.core.subsystems.entity_puppetcontrol.player.SteeredPlayerKeysPacket.Button;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.client.event.InputEvent.MouseScrollingEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Another player's body, seen through by this client's player. It says where they look and what they press ({@link
 * SteeredPlayerKeysPacket}) and moves nothing: the steps are made by the client of the player whose body it is and come back
 * like anybody's.
 */
public class ClientPlayerController extends ClientEntityController {
	/** What of the screen is about one's own body, or about what nobody is told of another player's. */
	private static final Set<ResourceLocation> NOT_OF_THIS_BODY = Set.of(VanillaGuiLayers.FOOD_LEVEL,
			VanillaGuiLayers.EXPERIENCE_BAR, VanillaGuiLayers.EXPERIENCE_LEVEL, VanillaGuiLayers.SELECTED_ITEM_NAME,
			VanillaGuiLayers.HOTBAR, VanillaGuiLayers.EFFECTS);

	private final LivingEntity body;
	private final SteeringKeyReader keyReader = new SteeringKeyReader();
	private final RestSign restSign = new RestSign();
	/** Where the one inside looks, in degrees; the body's own look is still on the way there when it comes back. */
	private float yRot;
	private float xRot;
	/** Since the last packet. */
	private boolean leftClicked;
	private boolean rightClicked;

	public ClientPlayerController(Player body) {
		super(body);
		this.body = body;
		this.yRot = body.getYRot();
		this.xRot = body.getXRot();
	}

	@Override
	public void onSet() {
		NeoForge.EVENT_BUS.register(this);
	}

	@Override
	public void onUnset() {
		NeoForge.EVENT_BUS.unregister(this);
		LeftOverKeys.takeNote(mc.options);
		if (mc.player != null) {
			SteeringUserBody.comeBack(mc.player);
		}
	}

	@Override
	public boolean simulatesBody() {
		return false;
	}

	@Override
	public RestSign restSign() {
		return restSign;
	}

	@Override
	public boolean turn(double yRot, double xRot) {
		holdLook();
		body.turn(yRot, xRot);
		this.yRot = Mth.wrapDegrees(body.getYRot());
		this.xRot = body.getXRot();
		holdLook();
		return true;
	}

	/** The camera looks out of the head, which turns with the one inside at once and not when the server has heard of it. */
	private void holdLook() {
		body.setYRot(yRot);
		body.setXRot(xRot);
		body.setYHeadRot(yRot);
		body.yRotO = yRot;
		body.xRotO = xRot;
		body.yHeadRotO = yRot;
	}

	@Override
	public void tickPre() {
		if (mc.getConnection() == null) {
			setInstance(null);
			return;
		}
		if (mc.screen == null) {
			leftClicked |= SteeringKeyReader.wasClicked(mc.options.keyAttack);
			rightClicked |= SteeringKeyReader.wasClicked(mc.options.keyUse);
			SteeringKeyReader.wasClicked(mc.options.keyPickItem);
			SteeringKeyReader.wasClicked(mc.options.keySwapOffhand);
			SteeringKeyReader.wasClicked(mc.options.keyDrop);
			for (KeyMapping slot : mc.options.keyHotbarSlots) {
				SteeringKeyReader.wasClicked(slot);
			}
		}
	}

	@Override
	public void tick() {
		restSign.tick();
		holdLook();
		boolean inPlay = mc.screen == null;
		LivingEntity aimed = BodyCrosshair.beingIn(mc.hitResult);
		PacketDistributor.sendToServer(new SteeredPlayerKeysPacket(yRot, xRot, inPlay ? keyReader.keys() : SteeringKeys.NONE,
				new Button(leftClicked, inPlay && mc.options.keyAttack.isDown()),
				new Button(rightClicked, inPlay && mc.options.keyUse.isDown()),
				aimed != null ? aimed.getId() : SteeredPlayerKeysPacket.NOBODY));
		leftClicked = false;
		rightClicked = false;
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public void readKeys(MovementInputUpdateEvent event) {
		keyReader.read(event.getInput(), mc.options);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void standStill(MovementInputUpdateEvent event) {
		clearInput(event.getInput());
	}

	@SubscribeEvent
	public void keepOwnHandsStill(InteractionKeyMappingTriggered event) {
		event.setCanceled(true);
		event.setSwingHand(false);
	}

	@SubscribeEvent
	public void keepOwnHotbarStill(MouseScrollingEvent event) {
		event.setCanceled(true);
	}

	/** Blocks are left alone, so none is offered. */
	@SubscribeEvent
	public void outlineNoBlock(RenderHighlightEvent.Block event) {
		event.setCanceled(true);
	}

	// after the elements of the mod that are drawn with these layers
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void showTheirBody(RenderGuiLayerEvent.Pre event) {
		ResourceLocation layer = event.getName();
		if (!NOT_OF_THIS_BODY.contains(layer)) {
			return;
		}
		event.setCanceled(true);
		if (mc.options.hideGui) {
			return;
		}
		GuiGraphics guiGraphics = event.getGuiGraphics();
		GuiAccessor gui = (GuiAccessor) mc.gui;
		VanillaHudSprites.cacheSpritePaths(gui);
		if (layer.equals(VanillaGuiLayers.HOTBAR)) {
			int centre = guiGraphics.guiWidth() / 2;
			VanillaGuiHelper.renderLivingHeldItems(body, guiGraphics, gui, event.getPartialTick(), mc, centre, centre, true);
		}
		else if (layer.equals(VanillaGuiLayers.EFFECTS)) {
			VanillaGuiHelper.renderStatusEffects(body, guiGraphics, gui, mc, BlitFloat.NO_TINT);
		}
	}
}
