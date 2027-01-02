package rotp.addons.twoh.client.iris;

import org.jetbrains.annotations.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import rotp.addons.twoh.client.realm.HeavenRealm;

/**
 * Iris takes the level whose dimension it describes to a shader pack (ambient light, sky light, height limits) once, when it builds
 * a pipeline. The realm runs on the overworld's ({@link HeavenIrisAlias}), so the pack would light it as the overworld.
 */
public final class HeavenIrisLevel {
    private HeavenIrisLevel() {}

    /**
     * The level to describe: the present one if it or the one the pipeline was built in is the realm, else what Iris took.
     *
     * @param built the level Iris took when it built the pipeline, null if there was none
     */
    @Nullable
    public static ClientLevel described(@Nullable ClientLevel built) {
        ClientLevel present = Minecraft.getInstance().level;
        if (present == built || present == null) return built;
        return HeavenRealm.isRealm(present) || HeavenRealm.isRealm(built) ? present : built;
    }
}
