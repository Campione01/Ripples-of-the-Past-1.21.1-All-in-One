package rotp.addons.catchtherainbow.client;

import rotp.core.client.ClientGlobals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

public final class CatchTheRainbowMaskExtensions
        implements IClientItemExtensions {
    private CatchTheRainbowMaskModel maskModel;

    @Override
    public HumanoidModel<?> getHumanoidArmorModel(
            LivingEntity entity,
            ItemStack stack,
            EquipmentSlot slot,
            HumanoidModel<?> original) {
        if (slot != EquipmentSlot.HEAD) {
            return original;
        }
        if (maskModel == null) {
            maskModel = new CatchTheRainbowMaskModel(
                    Minecraft.getInstance()
                            .getEntityModels()
                            .bakeLayer(
                                    CatchTheRainbowMaskModel
                                            .LAYER_LOCATION));
        }
        return maskModel;
    }

    /** As in 1.16.5, nobody sees the mask who cannot see Stands. */
    @Override
    public Model getGenericArmorModel(
            LivingEntity entity,
            ItemStack stack,
            EquipmentSlot slot,
            HumanoidModel<?> original) {
        Model model = IClientItemExtensions.super.getGenericArmorModel(
                entity, stack, slot, original);
        // Hidden only here: NeoForge copies the original's visibility onto what getHumanoidArmorModel returned.
        if (model == maskModel
                && (!ClientGlobals.canSeeStands
                        || CatchTheRainbowWearableLayer.drawsOwnMask(
                                entity))) {
            maskModel.setAllVisible(false);
        }
        return model;
    }
}
