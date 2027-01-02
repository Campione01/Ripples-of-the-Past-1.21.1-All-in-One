package rotp.addons.justice.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.blaze3d.shaders.FogShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import rotp.addons.justice.JusticeAddon;
import rotp.addons.justice.JusticeDisguise;
import rotp.addons.justice.JusticeFogView;
import rotp.addons.justice.JusticeSelectionPredicates;
import rotp.addons.justice.JusticeVisualPayload;

@EventBusSubscriber(modid = JusticeAddon.MOD_ID, value = Dist.CLIENT)
public final class JusticeClientState {
    private static final Map<UUID, JusticeVisualPayload> STATE = new HashMap<>();
    private static final float GREY = 0.58F;

    private JusticeClientState() {}

    public static void receive(JusticeVisualPayload state) {
        if (!state.fog() && state.mode() == JusticeDisguise.Mode.NONE) {
            STATE.remove(state.owner());
        }
        else {
            STATE.put(state.owner(), state);
        }
    }

    private static JusticeVisualPayload state(Player player) {
        if (player == null) {
            return null;
        }
        JusticeVisualPayload state = STATE.get(player.getUUID());
        return state != null && state.dimension().equals(player.level().dimension().location()) ? state : null;
    }

    static JusticeDisguise.Mode mode(Player player) {
        JusticeVisualPayload state = state(player);
        return state != null ? state.mode() : JusticeDisguise.Mode.NONE;
    }

    /** Thickness of the fog of others, and the share of its grey that is seen; each the last tick's and this one's. */
    private static float density;
    private static float densityBefore;
    private static float tint;
    private static float tintBefore;

    @SubscribeEvent
    public static void tickFog(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            density = densityBefore = tint = tintBefore = 0.0F;
            return;
        }
        if (minecraft.isPaused()) {
            return;
        }
        float wanted = 0.0F;
        float wantedTint = 0.0F;
        LocalPlayer viewer = minecraft.player;
        JusticeVisualPayload own = state(viewer);
        if (own != null && own.fog()) {
            wantedTint = JusticeFogView.OWN_SIDE_TINT;
        }
        else if (!viewer.isSpectator()) {
            // The place of the camera counts, so a steered Stand sees as little as whoever stands there.
            Vec3 eyes = minecraft.gameRenderer.getMainCamera().getPosition();
            for (JusticeVisualPayload fog : STATE.values()) {
                Player owner = fog.fog() ? minecraft.level.getPlayerByUUID(fog.owner()) : null;
                if (owner == null || state(owner) != fog) {
                    continue;
                }
                float here = JusticeFogView.density(eyes.distanceTo(owner.position()), fog.fogReach());
                if (isOwnSide(owner, viewer)) {
                    wantedTint = Math.max(wantedTint, here * JusticeFogView.OWN_SIDE_TINT);
                }
                else {
                    wanted = Math.max(wanted, here);
                    wantedTint = Math.max(wantedTint, here);
                }
            }
        }
        densityBefore = density;
        tintBefore = tint;
        density = JusticeFogView.fade(density, wanted);
        tint = JusticeFogView.fade(tint, wantedTint);
    }

    // The core's judgement of one's own side (LimitBreakingHits); its bonds of creatures do not matter between players.
    private static boolean isOwnSide(Player user, Player viewer) {
        return user.isAlliedTo(viewer) || viewer.isAlliedTo(user);
    }

    static boolean greenSelection(String move, LivingEntity user) {
        JusticeVisualPayload state = user instanceof Player player ? state(player) : null;
        return state != null && JusticeSelectionPredicates.donorGreenSelection(move, state.fog(), state.mode());
    }

    // The donor fogged its own user and nobody else; turned round on 12-30: whoever else stands in the fog is fogged. The
    // sky goes with the land, or a body against it would still show as a shape.
    @SubscribeEvent
    public static void setFog(ViewportEvent.RenderFog event) {
        float shown = Mth.lerp((float) event.getPartialTick(), densityBefore, density);
        if (shown > 0.0F) {
            event.setNearPlaneDistance(JusticeFogView.nearPlane(shown, event.getNearPlaneDistance()));
            event.setFarPlaneDistance(JusticeFogView.farPlane(shown, event.getFarPlaneDistance()));
            event.setFogShape(FogShape.SPHERE);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void fogColor(ViewportEvent.ComputeFogColor event) {
        float shown = Mth.lerp((float) event.getPartialTick(), tintBefore, tint);
        if (shown > 0.0F) {
            event.setRed(Mth.lerp(shown, event.getRed(), GREY));
            event.setGreen(Mth.lerp(shown, event.getGreen(), GREY));
            event.setBlue(Mth.lerp(shown, event.getBlue(), GREY));
        }
    }

    @SubscribeEvent
    public static void entityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof Player player) {
            JusticeVisualPayload state = STATE.get(player.getUUID());
            if (state != null && state.dimension().equals(player.level().dimension().location())) {
                STATE.remove(player.getUUID(), state);
            }
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        STATE.clear();
    }
}
