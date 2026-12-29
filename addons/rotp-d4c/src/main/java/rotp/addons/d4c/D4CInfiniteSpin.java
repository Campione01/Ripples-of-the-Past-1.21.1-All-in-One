package rotp.addons.d4c;

import java.lang.reflect.Method;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class D4CInfiniteSpin {
    private D4CInfiniteSpin() {}

    // A Stand only mirrors its user. Moving the Stand alone must not take the user's rotation away.
    public static void follow(Entity previous, @Nullable Entity replacement) {
        if (previous == replacement || !(previous instanceof LivingEntity from) || from instanceof StandEntity
                || !(replacement instanceof LivingEntity into) || !ModList.get().isLoaded("rotp_t")) return;
        Tusk api = Tusk.API;
        if (api == null) return;
        try {
            if ((boolean) api.active().invoke(null, from)) {
                api.move().invoke(null, from, into);
                // Tusk schedules pulses on the body's ticks. A fresh entity starts at zero even with the same UUID.
                into.tickCount = from.tickCount;
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not carry Infinite Spin to the new body", failure);
        }
    }

    private record Tusk(Method active, Method move) {
        @Nullable private static final Tusk API = find();

        @Nullable
        private static Tusk find() {
            try {
                Class<?> api = Class.forName("rotp.addons.tusk.compat.TuskSpinApi");
                return new Tusk(api.getMethod("isInfiniteSpinning", LivingEntity.class),
                        api.getMethod("moveInfiniteSpin", LivingEntity.class, LivingEntity.class));
            } catch (NoSuchMethodException olderTusk) {
                return null;
            } catch (ClassNotFoundException failure) {
                throw new IllegalStateException("Tusk does not expose its Spin API", failure);
            }
        }
    }
}
