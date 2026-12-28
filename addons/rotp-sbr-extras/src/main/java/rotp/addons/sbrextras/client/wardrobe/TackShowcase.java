package rotp.addons.sbrextras.client.wardrobe;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Quaternionf;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.client.ExtrasClient;
import rotp.addons.sbrextras.mount.MountPreview;
import rotp.addons.sbrextras.mount.MountSlot;
import rotp.core.mechanics.clothes.itemdata.ClothesSet;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;
import rotp.core.mechanics.clothes.sewing.SewingMachineContainer;

/**
 * The sewing machine's showcase for the two tack sets: the matching mount wearing the machine's bridle, blanket and
 * wraps, drawn where and how the core draws the player.
 */
@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT)
public final class TackShowcase {
    private static final float BODY_YAW = 140.0F;
    @Nullable private static Mob horse;
    @Nullable private static Mob camel;

    private TackShowcase() {}

    // The cached mounts hold their level. Leaving it (a dimension change or the title screen) lets it go.
    @SubscribeEvent
    static void unload(LevelEvent.Unload event) {
        if (horse != null && horse.level() == event.getLevel()) horse = null;
        if (camel != null && camel.level() == event.getLevel()) camel = null;
    }

    /** Draws the mount and returns true, or returns false so the core draws its player showcase. */
    public static boolean render(@Nullable Holder<ClothesSet> selected, float x, float y, List<Slot> slots,
            float partialTick, float scale) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || selected == null) return false;
        FeatureState state = ExtrasClient.current();
        ResourceLocation set = selected.unwrapKey().map(key -> key.location()).orElse(null);
        TackPreview.Body body = TackPreview.body(set, state != null && state.allowsNew(Feature.CLOTHING_AND_TACK));
        if (body == null) return false;
        Mob mount = mount(mc.level, body);
        if (mount == null) return false;
        Map<MountSlot, ItemStack> pieces = new EnumMap<>(MountSlot.class);
        pieces.put(MountSlot.HEAD, SewingMachineContainer.CraftSlots.getItem(slots, ClothesSlotType.HEAD));
        pieces.put(MountSlot.CHEST, SewingMachineContainer.CraftSlots.getItem(slots, ClothesSlotType.CHEST));
        pieces.put(MountSlot.LEGS, SewingMachineContainer.CraftSlots.getItem(slots, ClothesSlotType.LEGS));
        MountPreview.dress(mount, pieces, Optional.ofNullable(set));
        draw(mc, mount, x, y, partialTick, scale * TackPreview.fit(mount.getBbWidth(), mount.getBbHeight()));
        return true;
    }

    @Nullable
    private static Mob mount(Level level, TackPreview.Body body) {
        Mob current = body == TackPreview.Body.HORSE ? horse : camel;
        if (current != null && current.level() == level) return current;
        Mob created = (body == TackPreview.Body.HORSE ? EntityType.HORSE : EntityType.CAMEL).create(level);
        if (body == TackPreview.Body.HORSE) horse = created;
        else camel = created;
        return created;
    }

    // Mirrors SewingMachineScreen.renderSetShowcase's transform, so the feet sit on the same line.
    private static void draw(Minecraft mc, Mob mount, float x, float y, float partialTick, float scale) {
        mount.yBodyRot = BODY_YAW;
        mount.yBodyRotO = BODY_YAW;
        mount.setYRot(BODY_YAW);
        mount.yRotO = BODY_YAW;
        mount.yHeadRot = BODY_YAW;
        mount.yHeadRotO = BODY_YAW;
        mount.setXRot(0.0F);
        mount.xRotO = 0.0F;
        PoseStack pose = new PoseStack();
        pose.translate(x, y, 1050.0F);
        pose.scale(1.0F, 1.0F, -1.0F);
        pose.translate(0.0F, 0.0F, 1000.0F);
        pose.scale(scale, scale, scale);
        Quaternionf flip = Axis.ZP.rotationDegrees(180.0F);
        pose.mulPose(flip);
        var dispatcher = mc.getEntityRenderDispatcher();
        dispatcher.overrideCameraOrientation(flip.conjugate(new Quaternionf()));
        dispatcher.setRenderShadow(false);
        var buffers = mc.renderBuffers().bufferSource();
        Lighting.setupForEntityInInventory();
        try {
            RenderSystem.runAsFancy(() -> dispatcher.render(mount, 0.0D, 0.0D, 0.0D, 0.0F, partialTick, pose, buffers,
                    LightTexture.FULL_BRIGHT));
            buffers.endBatch();
        } finally {
            dispatcher.setRenderShadow(true);
            Lighting.setupFor3DItems();
        }
    }
}
