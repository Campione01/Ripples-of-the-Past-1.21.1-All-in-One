package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mojang.datafixers.util.Function3;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.event.lifecycle.InterModProcessEvent;
import net.neoforged.neoforge.items.IItemHandler;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.api.MobSupportInventories;

public final class FriendlySupportMeals {
    private static Predicate<ServerPlayer> hasDish = owner -> false;
    private static Function3<Mob, IItemHandler, ServerPlayer, BooleanSupplier> cook =
            (mob, inventory, owner) -> null;

    private FriendlySupportMeals() {}

    @SuppressWarnings("unchecked")
    public static void registerCooking(InterModProcessEvent event) {
        InterModComms.getMessages(MobsWithPowersAddon.MOD_ID, method -> method.startsWith("friendly_support_"))
                .filter(message -> message.senderModId().equals("rotp_pj")).forEach(message -> {
            switch (message.method()) {
                case "friendly_support_has_dish" -> hasDish =
                        (Predicate<ServerPlayer>) message.messageSupplier().get();
                case "friendly_support_cook" -> cook =
                        (Function3<Mob, IItemHandler, ServerPlayer, BooleanSupplier>) message.messageSupplier().get();
                default -> { }
            }
        });
    }

    static boolean alreadyServed(ServerPlayer owner) {
        return hasDish.test(owner);
    }

    @Nullable
    static BooleanSupplier prepare(Mob mob, ServerPlayer owner) {
        IItemHandler inventory = MobSupportInventories.inventory(mob);
        return inventory == null ? null : cook.apply(mob, inventory, owner);
    }
}
