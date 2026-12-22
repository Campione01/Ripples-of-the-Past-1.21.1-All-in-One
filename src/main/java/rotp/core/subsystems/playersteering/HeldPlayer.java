package rotp.core.subsystems.playersteering;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerOperationDecision;
import rotp.core.api.control.PlayerOperationPolicies;
import rotp.core.api.control.PlayerSteering.Claim;
import rotp.core.api.control.PlayerSteering.Grant;
import rotp.core.api.control.PlayerSteering.Refusal;
import rotp.core.api.control.PlayerSteering.View;
import rotp.core.core.JojoMod;
import rotp.core.entityattachment.ComponentUtil;
import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** A player and the mind that has them, one at most. Never saved. Server thread. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class HeldPlayer {
	@Nullable private PlayerHold hold;
	private boolean wasHeldInFull;
	private int fullHoldEndedAtServerTick;

	@Nullable
	static PlayerHold holdOf(ServerPlayer body) {
		HeldPlayer held = ComponentUtil.getExistingDataOrNull(body, ModDataAttachmentTypes.HELD_PLAYER);
		return held != null ? held.hold : null;
	}

	public static Grant take(ServerPlayer body, Claim claim) {
		Refusal refusal = HoldRules.refusal(body, claim, null);
		if (refusal != null) {
			return Grant.refused(refusal);
		}
		PlayerHold bending = holdOf(body);
		if (bending != null) {
			bending.displace();
		}
		PlayerHold hold = new PlayerHold(body, claim);
		body.getData(ModDataAttachmentTypes.HELD_PLAYER.get()).hold = hold;
		if (claim.takesHands()) {
			if (body.containerMenu != body.inventoryMenu) {
				body.closeContainer();
			}
			body.stopUsingItem();
		}
		hold.tellBody();
		return Grant.granted(hold);
	}

	@Nullable
	public static Refusal ask(ServerPlayer body, Claim claim) {
		return HoldRules.refusal(body, claim, null);
	}

	static void release(PlayerHold over) {
		ServerPlayer body = over.body();
		HeldPlayer held = ComponentUtil.getExistingDataOrNull(body, ModDataAttachmentTypes.HELD_PLAYER);
		if (held != null && held.hold == over) {
			held.hold = null;
			if (over.claim().isFull()) {
				held.wasHeldInFull = true;
				held.fullHoldEndedAtServerTick = body.server.getTickCount();
			}
			// a new body of theirs has the old one's connection and must not hear of the old hold
			if (!body.isRemoved()) {
				body.removeData(ModDataAttachmentTypes.HELD_PLAYER_STATE.get());
			}
		}
	}

	public static void registerHolder(ResourceLocation owner, Predicate<ServerPlayer> holds) {
		HoldRules.registerHolder(owner, holds);
	}

	public static int ticksSinceHeld(ServerPlayer body) {
		HeldPlayer held = ComponentUtil.getExistingDataOrNull(body, ModDataAttachmentTypes.HELD_PLAYER);
		if (held == null) {
			return Integer.MAX_VALUE;
		}
		if (held.hold != null && held.hold.claim().isFull() && !held.hold.isOver()) {
			return 0;
		}
		return held.wasHeldInFull ? body.server.getTickCount() - held.fullHoldEndedAtServerTick : Integer.MAX_VALUE;
	}

	@Nullable
	public static View view(ServerPlayer body) {
		PlayerHold hold = holdOf(body);
		return hold != null && !hold.isOver() ? hold.view() : null;
	}

	/** Whether somebody else has this player's hands now: their own blows, item use and menus are refused at their packets. */
	public static boolean handsAreTaken(ServerPlayer body) {
		PlayerHold hold = holdOf(body);
		return hold != null && hold.takesHandsNow();
	}

	// not fired for a body that is stopped in time: its hold stands still with it
	@SubscribeEvent
	public static void onTick(EntityTickEvent.Post event) {
		if (event.getEntity() instanceof ServerPlayer body) {
			PlayerHold hold = holdOf(body);
			if (hold != null) {
				hold.tick();
			}
		}
	}

	@SubscribeEvent
	public static void refuseMenus(FMLCommonSetupEvent event) {
		PlayerOperationPolicies.register(JojoMod.resLoc("held_player"), query -> switch (query.operation()) {
			case MENU_OPEN_STANDARD, MENU_OPEN_AS_NON_PLAYER, MENU_OPEN_EXTERNAL ->
					query.player() != null && handsAreTaken(query.player()) ? PlayerOperationDecision.deny()
							: PlayerOperationDecision.pass();
			case CRAFT_RESULT_RECOMPUTE, CRAFT_RESULT_TAKE -> PlayerOperationDecision.pass();
		});
	}
}
