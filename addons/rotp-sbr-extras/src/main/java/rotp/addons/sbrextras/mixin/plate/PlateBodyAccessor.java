package rotp.addons.sbrextras.mixin.plate;

import net.minecraft.client.model.HorseModel;
import net.minecraft.client.model.QuadrupedModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({HorseModel.class, QuadrupedModel.class})
public interface PlateBodyAccessor {
    @Accessor("body")
    ModelPart extras$plateBody();
}
