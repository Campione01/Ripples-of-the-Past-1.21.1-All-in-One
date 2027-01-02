package rotp.core.subsystems.soul.client;

import com.mojang.authlib.GameProfile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The look of a soul its player let go of, for a client that does not have the body it rose from: a player of its own,
 * never in the level. The entity that has the body's id by now is the player's next life.
 */
@OnlyIn(Dist.CLIENT)
public final class SoulPlayerForm extends RemotePlayer {
	private SoulPlayerForm(ClientLevel level, GameProfile of, float scale) {
		super(level, of);
		AttributeInstance size = getAttribute(Attributes.SCALE);
		if (size != null) {
			size.setBaseValue(scale);
		}
		// as the body lies: the soul's glow is measured by its height
		setPose(Pose.DYING);
	}

	public static LivingEntity of(Level level, GameProfile profile, float scale) {
		return new SoulPlayerForm((ClientLevel) level, profile, scale);
	}

	// who has left the game is no longer in the tab list
	@Override
	public PlayerSkin getSkin() {
		PlayerInfo online = getPlayerInfo();
		return online != null ? online.getSkin()
				: Minecraft.getInstance().getSkinManager().getInsecureSkin(getGameProfile());
	}
}
