package rotp.addons.oasis.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.client.GroundPicture.Detail;
import rotp.addons.oasis.client.GroundWaves.Area;
import rotp.addons.oasis.network.EarsBurstPayload;
import rotp.core.api.client.camera.CameraShake;

/**
 * What one sees and hears of burst eardrums: the wearer a ringing and a shaken picture, everybody a wave through the ground. It
 * runs as far as a loud sound can burst them.
 */
public final class BurstEars {
    private static final int WAVE_TICKS = 16;
    private static final double STRENGTH_FIRST = 2;
    private static final double STRENGTH_LAST = 0.8;
    private static final float SHAKE_STRENGTH = 1;
    private static final int SHAKE_TICKS = 30;

    private static final class Wave {
        final Vec3 at;
        final long since;
        GroundPicture picture;
        long paintedAt;

        Wave(Vec3 at, long since) {
            this.at = at;
            this.since = since;
        }

        GroundPicture picture(ClientLevel level, long now) {
            if (picture == null || paintedAt != now) {
                paintedAt = now;
                double share = (double) (now - since) / WAVE_TICKS, front = share * OasisSpec.EARS_WITHIN_BLOCKS;
                BlockPos middle = BlockPos.containing(at);
                // A block has its corners up to 0.71 from its middle.
                List<BlockPos> ground = GroundPicture.round(level, middle, Math.min(front + 1, OasisSpec.EARS_WITHIN_BLOCKS), pos ->
                        Mth.length(pos.getX() + 0.5 - at.x, pos.getZ() + 0.5 - at.z) < front - GroundWaves.FRONT_BEHIND_BLOCKS - 0.71);
                picture = GroundPicture.of(level, middle, ground, new GroundWaves(at, Area.round(at, OasisSpec.EARS_WITHIN_BLOCKS), List.of(),
                        front, Mth.lerp(share, STRENGTH_FIRST, STRENGTH_LAST), 0, 0), Detail.OVER, -1);
            }
            return picture;
        }
    }

    private static final List<Wave> WAVES = new ArrayList<>();

    private BurstEars() {}

    /** @param player whose client this is */
    public static void on(Player player, EarsBurstPayload payload) {
        WAVES.add(new Wave(payload.at(), player.level().getGameTime()));
        if (payload.wearerId() == player.getId()) {
            CameraShake.request(SHAKE_STRENGTH, SHAKE_TICKS);
            // In his own ears, so from nowhere in the world.
            Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(OasisAddon.RINGING.get().getLocation(), SoundSource.PLAYERS,
                    1, 1, RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        }
    }

    static void forget() {
        WAVES.clear();
    }

    /** Whether no wave runs now. */
    static boolean isQuiet(long now) {
        WAVES.removeIf(wave -> now - wave.since >= WAVE_TICKS || now < wave.since);
        return WAVES.isEmpty();
    }

    static List<GroundPicture> pictures(ClientLevel level, long now) {
        return isQuiet(now) ? List.of() : WAVES.stream().map(wave -> wave.picture(level, now)).toList();
    }
}
