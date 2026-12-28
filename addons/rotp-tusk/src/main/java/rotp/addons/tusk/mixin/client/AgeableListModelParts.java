package rotp.addons.tusk.mixin.client;

import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The parts a humanoid model draws: some leave limbs out, some have parts of their own besides them. */
@Mixin(AgeableListModel.class)
public interface AgeableListModelParts {
    @Invoker("headParts")
    Iterable<ModelPart> rotp_t$headParts();

    @Invoker("bodyParts")
    Iterable<ModelPart> rotp_t$bodyParts();
}
