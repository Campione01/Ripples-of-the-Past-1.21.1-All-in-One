package rotp.core.client.phantom;

import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * A human phantom of a moment: a player of its own, never in the level, built from the moment's game profile (a rewind
 * gives the real player another id, so he is not looked up by the packet's). The packets of the clip move it and dress
 * it as they would any other player.
 */
@OnlyIn(Dist.CLIENT)
public final class PhantomRemotePlayer extends RemotePlayer {
	private final UUID standsFor;

	PhantomRemotePlayer(ClientLevel level, GameProfile of) {
		super(level, of);
		this.standsFor = of.getId();
	}

	// The skin from the tab list by the profile's UUID; the default skin of that UUID when he is not online.
	@Nullable
	@Override
	protected PlayerInfo getPlayerInfo() {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		return connection != null ? connection.getPlayerInfo(standsFor) : null;
	}
}
