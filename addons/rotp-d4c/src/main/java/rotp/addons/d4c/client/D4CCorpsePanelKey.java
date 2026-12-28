package rotp.addons.d4c.client;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.network.OpenCorpsePanelRequestPayload;

@EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT)
public final class D4CCorpsePanelKey {
    private static final KeyMapping KEY = new KeyMapping("rotp_d4c.key.corpse_panel", KeyConflictContext.IN_GAME,
            KeyModifier.SHIFT, InputConstants.Type.KEYSYM, InputConstants.KEY_Y, "key.categories.rotp_d4c");

    private D4CCorpsePanelKey() {}

    @EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        private Registration() {}

        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            event.register(KEY);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        while (KEY.consumeClick()) {
            request(Minecraft.getInstance());
        }
    }

    private static void request(Minecraft minecraft) {
        if (minecraft.gameMode == null || minecraft.level == null || minecraft.player == null) return;
        var player = minecraft.player;
        var connection = minecraft.getConnection();
        if (!player.isAlive() || player.isSpectator() || minecraft.screen != null
                || connection == null || !connection.hasChannel(OpenCorpsePanelRequestPayload.TYPE)) return;

        int targetId = -1;
        LivingEntity pet = companionInSight(minecraft);
        if (pet != null) targetId = pet.getId();
        PacketDistributor.sendToServer(new OpenCorpsePanelRequestPayload(targetId));
    }

    /** The player's own companion under the crosshair, within the reach the server accepts, or null. */
    @Nullable
    static LivingEntity companionInSight(Minecraft minecraft) {
        var player = minecraft.player;
        if (player == null || minecraft.gameMode == null || minecraft.level == null) return null;
        return minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity pet
                && pet instanceof OwnableEntity owned && player.getUUID().equals(owned.getOwnerUUID())
                && pet.isAlive() && pet.level() == minecraft.level && player.canInteractWithEntity(pet, 0.0D)
                && player.distanceToSqr(pet) <= 16.0D ? pet : null;
    }
}
