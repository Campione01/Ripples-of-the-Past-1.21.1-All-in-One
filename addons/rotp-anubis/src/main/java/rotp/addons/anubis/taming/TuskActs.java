package rotp.addons.anubis.taming;

import java.lang.reflect.Method;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;
import rotp.core.powersystem.standpower.type.StandType;

/**
 * Whether somebody's Tusk has ever reached its fourth act. All its acts are one Stand to the game, so no list of Stands can say it.
 * The add-on is asked by name, so it need not be there. Server thread only.
 */
final class TuskActs {
    private static final ResourceLocation TUSK = ResourceLocation.fromNamespaceAndPath("rotp_t", "tusk");
    private static final String ADDON = "rotp.addons.tusk.TuskAddon";
    private static final Logger LOGGER = LogUtils.getLogger();

    @Nullable
    private static TuskActs asked;
    /** It has answered in a way we do not know: from then on its users weigh what their Resolve weighs. */
    private static boolean silent;

    /** {@code TuskAddon.state(LivingEntity)}. */
    private final Method stateOf;
    /** {@code TuskState.evolution()}. */
    private final Method evolutionOf;
    /** {@code TuskEvolution.hasUnlock(int)}: also of an act that does not stand out now. */
    private final Method hasUnlock;
    private final int fourth;

    private TuskActs() throws ReflectiveOperationException {
        Class<?> addon = Class.forName(ADDON, false, TuskActs.class.getClassLoader());
        stateOf = addon.getMethod("state", LivingEntity.class);
        evolutionOf = stateOf.getReturnType().getMethod("evolution");
        hasUnlock = evolutionOf.getReturnType().getMethod("hasUnlock", int.class);
        fourth = addon.getField("ACT_4").getInt(null);
    }

    /** False for every other Stand. */
    static boolean hasReachedTheFourth(Player user, StandType stand) {
        if (silent || !TUSK.equals(stand.getId())) {
            return false;
        }
        try {
            if (asked == null) {
                asked = new TuskActs();
            }
            return (boolean) asked.hasUnlock.invoke(asked.evolutionOf.invoke(asked.stateOf.invoke(null, user)), asked.fourth);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unknown) {
            silent = true;
            LOGGER.error("This Tusk cannot say which acts it has reached; Anubis goes by its user's Resolve from now on", unknown);
            return false;
        }
    }
}
