package rotp.addons.softandwet.client;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetPopTargeting;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.event.RipplesAbilityKeyPressEvent;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.subsystems.target.ActionTargetRange;

/**
 * The two held inputs whose front end lives on the client: holding the plunder slot opens the plunder wheel
 * ({@link PlunderWheelScreen}), and holding the pop slot aims a precise pop, which lights the bubble the server would
 * pop if the key were let go now ({@link SoftAndWetPopTargeting#pick}, the same function the server calls).
 * Both start from the core's key-press event on the client; neither sends anything but the wheel's final pick.
 */
@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID, value = Dist.CLIENT)
public final class SoftAndWetClientInput {
    private static boolean wheelRequested;
    @Nullable private static ClientKey wheelKey;
    @Nullable private static ClientKey aimKey;
    private static int aimTargetId = -1;

    private SoftAndWetClientInput() {}

    /** The entity id of the bubble the held precise pop would pop now, or -1. */
    public static int precisePopTarget() {
        return aimKey != null ? aimTargetId : -1;
    }

    @SubscribeEvent
    public static void onAbilityKeyPress(RipplesAbilityKeyPressEvent event) {
        if (event.isBufferedReplay() || event.isCanceled() || !event.getEntity().level().isClientSide()
                || event.getEntity() != Minecraft.getInstance().player || event.inputMethod != InputMethod.HOLD) {
            return;
        }
        String move = softAndWetMove(event.getAbility());
        if ("plunder_wheel".equals(move)) {
            wheelRequested = true;
            wheelKey = InputHandler.lastActionKey;
        } else if ("bubble_pop_one".equals(move)) {
            aimKey = InputHandler.lastActionKey;
            aimTargetId = -1;
        }
    }

    @Nullable
    static String softAndWetMove(@Nullable Ability ability) {
        return ability != null && SoftAndWetAddon.SOFT_AND_WET.getId().equals(ability.abilityId.powerTypeId())
                ? ability.abilityId.nameInMoveset() : null;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || !SoftAndWetAddon.hasSoftAndWet(player)) {
            wheelRequested = false;
            aimKey = null;
            aimTargetId = -1;
            return;
        }
        if (wheelRequested) {
            wheelRequested = false;
            if (minecraft.screen == null) {
                minecraft.setScreen(new PlunderWheelScreen(wheelKey));
            }
        }
        if (aimKey != null) {
            if (!InputHandler.getInstance().isHeld(aimKey, null) || minecraft.screen != null) {
                aimKey = null;
                aimTargetId = -1;
            } else {
                LivingEntity looker = ActionTargetRange.standLooker(player);
                aimTargetId = SoftAndWetPopTargeting.pick(looker.getEyePosition(), looker.getLookAngle(),
                        SoftAndWetPopTargeting.candidates(player), SoftAndWetPopTargeting.range(player))
                        .map(SoftAndWetPopTargeting.Candidate::entityId)
                        .orElse(-1);
            }
        }
    }
}
