package rotp.addons.twoh.overwrite.slots.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;
import rotp.addons.twoh.net.AttributeEditorPayloads;
import rotp.addons.twoh.overwrite.slots.CuriosSlotCompat;
import rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

@Pseudo
@Mixin(targets = "top.theillusivec4.curios.common.inventory.CurioStacksHandler", remap = false)
abstract class CuriosSlotResizeMixin implements CuriosSlotCompat.NaturalSlots {
    @Shadow @Final private ICuriosItemHandler itemHandler;
    @Shadow @Final private Map<ResourceLocation, AttributeModifier> modifiers;
    @Shadow @Final private IDynamicStackHandler cosmeticStackHandler;
    @Shadow @Final private String identifier;
    @Unique private int twoh$naturalSlots;

    @Override
    public int twoh$naturalSlots() {
        return twoh$naturalSlots;
    }

    @WrapMethod(method = "resize(I)V", remap = false)
    private void twoh$publishOwnedResize(int size, Operation<Void> original) {
        var wearer = itemHandler.getWearer();
        boolean written = wearer != null && !wearer.level().isClientSide() && CuriosSlotCompat.recentlyResized(wearer);
        int before = written ? cosmeticStackHandler.getSlots() : 0;
        original.call(size);
        if (written) {
            AttributeEditorPayloads.publish(wearer, AttributeEditorPayloads.ChangeKind.CURIOS_SLOT,
                    identifier, before, cosmeticStackHandler.getSlots());
        }
    }

    @ModifyExpressionValue(method = "update()V", at = @At(value = "INVOKE", target =
            "Ltop/theillusivec4/curios/common/inventory/CurioStacksHandler;getModifiersByOperation("
                    + "Lnet/minecraft/world/entity/ai/attributes/AttributeModifier$Operation;)Ljava/util/Collection;",
            ordinal = 0, remap = false), require = 1, allow = 1, remap = false)
    private Collection<AttributeModifier> twoh$excludeFlatDeltaFromNativeAdditions(Collection<AttributeModifier> additions) {
        var own = modifiers.get(CuriosSlotOverwrites.ID);
        if (own == null) {
            return additions;
        }
        return additions.stream().filter(modifier -> !modifier.id().equals(own.id())).toList();
    }

    @ModifyExpressionValue(method = "update()V", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(DD)D",
            remap = false), require = 1, allow = 1, remap = false)
    private double twoh$applyFlatDelta(double nativeSize) {
        twoh$naturalSlots = (int) nativeSize;
        var own = modifiers.get(CuriosSlotOverwrites.ID);
        // Use the count after Curios applies all of its own modifiers, including for later equipment changes.
        return own == null ? nativeSize : Math.clamp(nativeSize + own.amount(), 0, Integer.MAX_VALUE);
    }

    @WrapOperation(method = "resize(I)V", at = @At(value = "INVOKE", target =
            "Ltop/theillusivec4/curios/api/type/inventory/IDynamicStackHandler;shrink(I)V", remap = false),
            slice = @Slice(from = @At(value = "FIELD", target =
                    "Ltop/theillusivec4/curios/common/inventory/CurioStacksHandler;cosmeticStackHandler:"
                    + "Ltop/theillusivec4/curios/api/type/inventory/IDynamicStackHandler;", ordinal = 0, remap = false)),
            require = 1, allow = 1, remap = false)
    private void twoh$returnLostCosmetics(IDynamicStackHandler cosmetics, int amount, Operation<Void> original) {
        var wearer = itemHandler.getWearer();
        if (wearer == null || wearer.level().isClientSide()
                || !modifiers.containsKey(CuriosSlotOverwrites.ID) && !CuriosSlotCompat.recentlyResized(wearer)) {
            original.call(cosmetics, amount);
            return;
        }
        List<ItemStack> displaced = new ArrayList<>();
        int oldSize = cosmetics.getSlots();
        for (int i = Math.max(0, oldSize - amount); i < oldSize; i++) {
            ItemStack stack = cosmetics.getStackInSlot(i);
            if (!stack.isEmpty()) {
                displaced.add(stack);
            }
        }
        original.call(cosmetics, amount);
        displaced.forEach(itemHandler::loseInvalidStack);
    }
}
