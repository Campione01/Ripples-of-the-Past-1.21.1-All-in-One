package rotp.addons.twentiethcenturyboy.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon;
import rotp.core.api.client.animation.AddonPlayerAnimations;
import rotp.core.api.client.animation.AddonPlayerAnimations.PlayerAnimationState;

@EventBusSubscriber(modid = TwentiethCenturyBoyAddon.MOD_ID,
        value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class TwentiethCenturyBoyClient {
    static final ResourceLocation STAND = TwentiethCenturyBoyAddon.id("twenty_century_boy");
    static final int ENTER_TICKS = 11;
    static final int RELEASE_TICKS = 5;
    static final int IMPACT_TICKS = 7;

    private TwentiethCenturyBoyClient() {}

    @SubscribeEvent
    public static void registerPose(FMLClientSetupEvent event) {
        event.enqueueWork(() -> AddonPlayerAnimations.register(
                STAND, TwentiethCenturyBoyClient::defensePose));
    }

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            addLayer(event.getSkin(skin), skin == PlayerSkin.Model.SLIM);
        }
        for (var type : event.getEntityTypes()) {
            addLayer(event.getRenderer(type), false);
        }
    }

    private static void addLayer(EntityRenderer<?> renderer, boolean slim) {
        if (renderer instanceof LivingEntityRenderer<?, ?> living
                && living.getModel() instanceof HumanoidModel<?>) {
            install(living, slim);
        }
    }

    private static <T extends LivingEntity, M extends EntityModel<T>> void install(
            LivingEntityRenderer<T, M> renderer, boolean slim) {
        renderer.addLayer(new HarnessLayer<>(renderer, slim));
    }

    static boolean inWorld(LivingEntity wearer) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.gameMode != null && minecraft.level != null
                && minecraft.player != null && wearer.level() == minecraft.level;
    }

    // All three phases sample the same server clock, including the first frame after tracking starts.
    private static PlayerAnimationState defensePose(Player player, float partialTick) {
        if (!inWorld(player) || !player.isAlive() || TwentiethCenturyBoyAddon.mobileSpeed(player) > 0) {
            return null;
        }
        // Extra shell depth changes the position of the planted knee, not the joint angles.
        boolean legs = !player.getItemBySlot(EquipmentSlot.LEGS).isEmpty();
        boolean boots = !player.getItemBySlot(EquipmentSlot.FEET).isEmpty();
        String fit = legs ? (boots ? "_both" : "_leggings") : (boots ? "_boots" : "");
        if (TwentiethCenturyBoyAddon.worn(player)) {
            float age = TwentiethCenturyBoyAddon.defenseTicks(player) + partialTick;
            if (age < ENTER_TICKS) {
                return new PlayerAnimationState(STAND, "20thcb_defense_enter" + fit, Math.max(0, age));
            }
            return new PlayerAnimationState(STAND, "20thcb_defense_hold" + fit, age - ENTER_TICKS);
        }
        int remaining = TwentiethCenturyBoyAddon.releaseTicks(player);
        if (remaining <= 0) {
            return null;
        }
        float time = Math.max(0, RELEASE_TICKS - remaining + partialTick);
        int elapsed = TwentiethCenturyBoyAddon.defenseTicks(player);
        // Releasing partway through the drop must not snap the player to the ground first.
        if (elapsed < ENTER_TICKS) {
            return new PlayerAnimationState(STAND, "20thcb_defense_enter" + fit,
                    elapsed * Math.max(0, 1 - time / RELEASE_TICKS));
        }
        return new PlayerAnimationState(STAND, "20thcb_defense_release" + fit, time);
    }
}
