package rotp.core.client.ui.hud_power;

import javax.annotation.Nullable;

import rotp.core.client.ClientPowerCache;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_misc.BottomLeftNotifications;
import rotp.core.client.ui.hud_misc.StandExpBar;
import rotp.core.client.ui.hud_misc.StandOxygenTankHud;
import rotp.core.config.client.ClientModSettings;
import rotp.core.impl.powers.hamon.client.HamonTrainingHudFeedback;
import rotp.core.impl.powers.vampirism.client.SunsetClockHud;
import rotp.core.impl.stands.hierophant.client.PuppetGripHud;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.standarrow.client.StandVirusClientHud;
import rotp.core.mrpresident.client.CocoJumboClientDiscovery;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_puppetcontrol.client.mob.ClientMobController;
import rotp.core.subsystems.entity_puppetcontrol.client.stand.ClientStandController;
import rotp.core.subsystems.entity_puppetcontrol.client.stand.StandHudElements;
import rotp.core.subsystems.soul.client.ControllerSoul;

import net.minecraft.client.Minecraft;

/**
 * The core's HUD elements that are not ability HUD elements, registered with the HUD layout at client setup; and the
 * player's powers, which decide what the layout editor shows of the core's elements.
 */
public final class CoreHudSpecs {
	private CoreHudSpecs() {}

	public static boolean hasStand() {
		StandPower stand = ClientPowerCache.getPower(PowerClass.STAND);
		return stand != null && stand.hasPower();
	}

	public static boolean hasAnyPower() {
		PlayerPower power = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
		return hasStand() || power != null && power.hasPower();
	}

	/** Which of the four energy bars the player's power has, or null. */
	@Nullable
	public static CoreHudLayout.Energy energyPower() {
		PlayerPower power = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
		PowerType type = power != null && power.hasPower() ? power.getPowerType() : null;
		if (type == null) {
			return null;
		}
		if (type == ModPlayerPowers.HAMON.get()) {
			return CoreHudLayout.Energy.HAMON;
		}
		if (type == ModPlayerPowers.VAMPIRISM.get()) {
			return CoreHudLayout.Energy.VAMPIRE;
		}
		if (type == ModPlayerPowers.ZOMBIE.get()) {
			return CoreHudLayout.Energy.ZOMBIE;
		}
		if (type == ModPlayerPowers.PILLAR_MAN.get()) {
			return CoreHudLayout.Energy.PILLAR_MAN;
		}
		return null;
	}

	private static boolean hasHamon() {
		return energyPower() == CoreHudLayout.Energy.HAMON;
	}

	/** The Stand Arrow's levels by the experience bar, a claimant of the XP slot. */
	public static HudSpec standVirusXp() {
		return CoreHudLayout.template(CoreHudLayout.STAND_VIRUS_XP)
				.box(CoreHudLayout::standVirusXp)
				.visible(StandVirusClientHud::isShown)
				.relevant(StandVirusClientHud::isShown)
				.preview((graphics, frame, box) -> StandVirusClientHud.renderPreview(graphics))
				.build();
	}

	public static void register() {
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.WINDUP)
				.box(CoreHudLayout::windup)
				.visible(WindupAtCrosshair::isShowing)
				.relevant(CoreHudSpecs::hasAnyPower)
				.preview((graphics, frame, box) -> WindupAtCrosshair.renderPreview(graphics))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.OUT_OF_BREATH)
				.box(CoreHudLayout::outOfBreath)
				.visible(() -> PowerHud.abilityHUDInstance != null && PowerHud.abilityHUDInstance.showsOutOfBreathBurst())
				.relevant(CoreHudSpecs::hasHamon)
				.preview((graphics, frame, box) -> PowerHud.AbilityHud.drawOutOfBreathBurst(graphics, false, false))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.STAND_SPEED)
				.box(CoreHudLayout::standSpeed)
				.visible(ClientStandController::showsSpeedBar)
				.relevant(CoreHudSpecs::hasStand)
				.preview((graphics, frame, box) -> ClientStandController.renderSpeedBar(graphics, Minecraft.getInstance(), 0.6F, -1))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.STAND_HELD_ITEMS)
				.box(CoreHudLayout::standHeldItems)
				.visible(StandHudElements::showsHeldItems)
				.relevant(CoreHudSpecs::hasStand)
				.preview((graphics, frame, box) -> StandHudElements.renderHeldItemsPreview(graphics, box))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.STAND_EFFECTS)
				.box(StandHudElements::effectsBox)
				.visible(StandHudElements::showsEffects)
				.relevant(CoreHudSpecs::hasStand)
				.preview((graphics, frame, box) -> StandHudElements.renderEffectsPreview(graphics, frame))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.STAND_EXP)
				.box(frame -> CoreHudLayout.standExp(frame, UiLook.classic()))
				.visible(StandExpBar::isShown)
				.relevant(() -> hasStand() && ClientModSettings.getSettingsReadOnly().standExpBar)
				.preview((graphics, frame, box) -> StandExpBar.renderPreview(graphics))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.SOUL_TIMER)
				.box(CoreHudLayout::soulTimer)
				.visible(ControllerSoul::showsSoulTimer)
				.relevant(ControllerSoul::showsSoulTimer)
				.preview((graphics, frame, box) -> ControllerSoul.renderSoulBar(graphics, 0.7F))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.PUPPET_GRIP)
				.box(CoreHudLayout::puppetGrip)
				.visible(PuppetGripHud::isShown)
				.relevant(PuppetGripHud::isShown)
				.preview((graphics, frame, box) -> PuppetGripHud.renderGauge(graphics, box, 0.7F))
				.build());
		HudLayout.register(standVirusXp());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.SUNSET_CLOCK)
				.box(SunsetClockHud::previewBox)
				.visible(() -> SunsetClockHud.text() != null)
				.relevant(SunsetClockHud::isRelevant)
				.preview((graphics, frame, box) -> SunsetClockHud.renderPreview(graphics, frame))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.OXYGEN_RESERVE)
				.box(frame -> CoreHudLayout.oxygenReserve(frame.width(), frame.height(), frame.rightHeight()))
				.visible(StandOxygenTankHud::isShown)
				.relevant(StandOxygenTankHud::hasReserve)
				.preview((graphics, frame, box) -> StandOxygenTankHud.renderPreview(graphics, frame))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.NOTIFICATIONS)
				.box(frame -> BottomLeftNotifications.isShown() ? BottomLeftNotifications.box(frame)
						: BottomLeftNotifications.previewBox(frame))
				.visible(BottomLeftNotifications::isShown)
				.relevant(CoreHudSpecs::hasStand)
				.preview((graphics, frame, box) -> BottomLeftNotifications.renderPreview(graphics))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.HAMON_TRAINING)
				.box(frame -> HamonTrainingHudFeedback.showsBottomLeft() ? HamonTrainingHudFeedback.bottomLeftBox(frame)
						: HamonTrainingHudFeedback.bottomLeftPreviewBox(frame))
				.visible(HamonTrainingHudFeedback::showsBottomLeft)
				.relevant(CoreHudSpecs::hasHamon)
				.preview((graphics, frame, box) -> HamonTrainingHudFeedback.renderBottomLeftPreview(graphics))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.HAMON_EXERCISE_DONE)
				.box(frame -> HamonTrainingHudFeedback.showsCenterOverlay() ? HamonTrainingHudFeedback.centerOverlayBox(frame)
						: HamonTrainingHudFeedback.centerOverlayPreviewBox(frame))
				.visible(HamonTrainingHudFeedback::showsCenterOverlay)
				.relevant(CoreHudSpecs::hasHamon)
				.preview((graphics, frame, box) -> HamonTrainingHudFeedback.renderCenterOverlayPreview(graphics, frame))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.COCO_JUMBO_SLOT)
				.box(CoreHudLayout::cocoJumboSlot)
				.visible(CocoJumboClientDiscovery::showsCarriedSlot)
				.relevant(CocoJumboClientDiscovery::showsCarriedSlot)
				.preview((graphics, frame, box) -> CocoJumboClientDiscovery.renderPreview(graphics, Minecraft.getInstance().getTimer()))
				.build());
		HudLayout.register(CoreHudLayout.template(CoreHudLayout.WITCH_HOTBAR)
				.box(CoreHudLayout::witchHotbar)
				.visible(ClientMobController::showsWitchHotbar)
				.relevant(ClientMobController::showsWitchHotbar)
				.preview((graphics, frame, box) -> ClientMobController.WitchStuff.renderPreview(graphics, Minecraft.getInstance()))
				.build());
	}
}
