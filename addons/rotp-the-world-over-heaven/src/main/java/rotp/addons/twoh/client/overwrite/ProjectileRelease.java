package rotp.addons.twoh.client.overwrite;

import rotp.addons.twoh.net.ProjectileReleasePayloads;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Firing the projectiles he holds still (rotp_twoh:projectile_release) toward his crosshair: one by one or all together
 * from the Truth Page's ledger, all together from his quick writes. The server picks the projectiles, the aim and the
 * timing; the client only asks, once per press, and never while the optional channel is absent.
 */
public final class ProjectileRelease {
    private ProjectileRelease() {}

    /** An older server can leave the optional release channel absent. */
    public static boolean channel() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(ProjectileReleasePayloads.Request.TYPE);
    }

    /** Asks the server to fire them: all together, or one after another. */
    public static boolean send(boolean volley) {
        if (!channel()) {
            return false;
        }
        PacketDistributor.sendToServer(new ProjectileReleasePayloads.Request(volley));
        return true;
    }
}
