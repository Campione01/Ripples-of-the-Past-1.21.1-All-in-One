package rotp.core.subsystems.playersteering;

import java.util.Optional;
import java.util.OptionalInt;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerSteering.Aim;
import rotp.core.api.control.PlayerSteering.View;
import rotp.core.api.control.PlayerSteering.Wish;
import rotp.core.entityattachment.ComponentUtil;
import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * What a player's own client is told of the hold on them; on the server the one told last. Absent while nobody has them, and
 * told to nobody else.
 *
 * @param wish the one in force, which the client drops by itself after {@code PlayerSteering.WISH_TICKS}
 */
public record HeldPlayerState(ResourceLocation source, float maxShare, boolean takesHands, boolean avoidsWater,
		float struggleShare, int ticksLeft, boolean paused, Optional<Wish> wish) {
	public static final StreamCodec<RegistryFriendlyByteBuf, HeldPlayerState> STREAM_CODEC =
			StreamCodec.ofMember(HeldPlayerState::write, HeldPlayerState::read);

	@Nullable
	public static HeldPlayerState of(Player body) {
		return ComponentUtil.getExistingDataOrNull(body, ModDataAttachmentTypes.HELD_PLAYER_STATE);
	}

	/** Whether the player's own blows and item use are out of their hands now. */
	public boolean takesHandsNow() {
		return takesHands && wish.isPresent();
	}

	public HeldPlayerState withoutWish() {
		return new HeldPlayerState(source, maxShare, takesHands, avoidsWater, struggleShare, ticksLeft, paused, Optional.empty());
	}

	public View view() {
		return new View(source, maxShare, wish.map(Wish::lookShare).orElse(0.0F), wish.map(Wish::walkShare).orElse(0.0F),
				struggleShare, ticksLeft, paused);
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeResourceLocation(source);
		buf.writeFloat(maxShare);
		buf.writeBoolean(takesHands);
		buf.writeBoolean(avoidsWater);
		buf.writeFloat(struggleShare);
		buf.writeVarInt(ticksLeft);
		buf.writeBoolean(paused);
		buf.writeBoolean(wish.isPresent());
		wish.ifPresent(wish -> write(buf, wish));
	}

	private static HeldPlayerState read(RegistryFriendlyByteBuf buf) {
		return new HeldPlayerState(buf.readResourceLocation(), buf.readFloat(), buf.readBoolean(), buf.readBoolean(),
				buf.readFloat(), buf.readVarInt(), buf.readBoolean(),
				buf.readBoolean() ? Optional.of(readWish(buf)) : Optional.empty());
	}

	private static void write(RegistryFriendlyByteBuf buf, Wish wish) {
		Aim aim = wish.aim();
		buf.writeFloat(aim.yawDegrees());
		buf.writeFloat(aim.pitchDegrees());
		buf.writeBoolean(aim.beingId().isPresent());
		if (aim.beingId().isPresent()) {
			buf.writeVarInt(aim.beingId().getAsInt());
			buf.writeFloat(aim.heightShare());
		}
		buf.writeFloat(wish.maxTurnDegreesPerTick());
		buf.writeFloat(wish.lookShare());
		buf.writeFloat(wish.forward());
		buf.writeFloat(wish.left());
		buf.writeFloat(wish.walkShare());
		buf.writeFloat(wish.stopAtBlocks());
		buf.writeBoolean(wish.jump());
		buf.writeBoolean(wish.sneak());
		buf.writeBoolean(wish.sprint());
	}

	private static Wish readWish(RegistryFriendlyByteBuf buf) {
		float yawDegrees = buf.readFloat();
		float pitchDegrees = buf.readFloat();
		Aim aim = buf.readBoolean() ? new Aim(yawDegrees, pitchDegrees, OptionalInt.of(buf.readVarInt()), buf.readFloat())
				: Aim.direction(yawDegrees, pitchDegrees);
		return new Wish(aim, buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
				buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean());
	}
}
