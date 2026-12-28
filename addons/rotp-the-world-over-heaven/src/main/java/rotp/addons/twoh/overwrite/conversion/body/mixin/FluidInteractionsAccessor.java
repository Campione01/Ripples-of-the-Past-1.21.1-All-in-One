package rotp.addons.twoh.overwrite.conversion.body.mixin;

import java.util.List;
import java.util.Map;

import net.neoforged.neoforge.fluids.FluidInteractionRegistry;
import net.neoforged.neoforge.fluids.FluidInteractionRegistry.InteractionInformation;
import net.neoforged.neoforge.fluids.FluidType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** NeoForge only offers to look for the neighbour at a cell that is a fluid itself, and a walking one is in no cell. */
@Mixin(value = FluidInteractionRegistry.class, remap = false)
public interface FluidInteractionsAccessor {
    @Accessor("INTERACTIONS")
    static Map<FluidType, List<InteractionInformation>> twoh$interactions() {
        throw new AssertionError();
    }
}
