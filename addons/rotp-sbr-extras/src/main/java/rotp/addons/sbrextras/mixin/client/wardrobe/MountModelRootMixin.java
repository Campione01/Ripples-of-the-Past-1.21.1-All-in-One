package rotp.addons.sbrextras.mixin.client.wardrobe;

import net.minecraft.client.model.HorseModel;
import net.minecraft.client.model.PigModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sbrextras.client.wardrobe.MountModelRoot;

@Mixin({HorseModel.class, PigModel.class})
public abstract class MountModelRootMixin implements MountModelRoot {
    @Unique private ModelPart rotp_sbr_extras$root;

    @Inject(method = "<init>(Lnet/minecraft/client/model/geom/ModelPart;)V", at = @At("RETURN"))
    private void rotp_sbr_extras$rememberRoot(ModelPart root, CallbackInfo ci) {
        rotp_sbr_extras$root = root;
    }

    @Override
    public ModelPart rotp_sbr_extras$mountRoot() {
        return rotp_sbr_extras$root;
    }
}
