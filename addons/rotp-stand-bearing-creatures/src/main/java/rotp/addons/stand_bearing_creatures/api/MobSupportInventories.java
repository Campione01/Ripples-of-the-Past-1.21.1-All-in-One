package rotp.addons.stand_bearing_creatures.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

public final class MobSupportInventories {
    private static final Map<ResourceLocation, Function<Mob, IItemHandler>> PROVIDERS = new LinkedHashMap<>();

    private MobSupportInventories() {}

    public static synchronized void register(ResourceLocation id, Function<Mob, IItemHandler> provider) {
        if (PROVIDERS.putIfAbsent(Objects.requireNonNull(id), Objects.requireNonNull(provider)) != null) {
            throw new IllegalStateException("Duplicate mob support inventory provider " + id);
        }
    }

    @Nullable
    public static IItemHandler inventory(Mob mob) {
        for (Function<Mob, IItemHandler> provider : PROVIDERS.values()) {
            IItemHandler handler = provider.apply(mob);
            if (handler != null) {
                return handler;
            }
        }
        return mob instanceof InventoryCarrier carrier ? new InvWrapper(carrier.getInventory()) : null;
    }
}
