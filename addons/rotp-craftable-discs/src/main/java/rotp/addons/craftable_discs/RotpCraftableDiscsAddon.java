package rotp.addons.craftable_discs;

import net.minecraft.advancements.critereon.ItemSubPredicate;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(RotpCraftableDiscsAddon.MOD_ID)
public final class RotpCraftableDiscsAddon {
    public static final String MOD_ID = "rotp_cds";
    private static final DeferredRegister<ItemSubPredicate.Type<?>> ITEM_PREDICATES =
            DeferredRegister.create(Registries.ITEM_SUB_PREDICATE_TYPE, MOD_ID);
    public static final DeferredHolder<ItemSubPredicate.Type<?>, ItemSubPredicate.Type<BlankStandDisc>> BLANK_STAND_DISC =
            ITEM_PREDICATES.register("blank_stand_disc", () -> new ItemSubPredicate.Type<>(BlankStandDisc.CODEC));

    public RotpCraftableDiscsAddon(IEventBus modBus) {
        ITEM_PREDICATES.register(modBus);
    }
}
