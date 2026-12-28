package rotp.addons.heyya;

import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.attachment.AttachmentType;
import rotp.addons.heyya.mixin.AdviceGuiAccessor;

/** An empty key retracts only the action-bar message still owned by this player and this channel. */
record WhisperPayload(UUID owner, ResourceLocation dimension, UUID generation, String key, long until)
        implements CustomPacketPayload {
    static final Type<WhisperPayload> TYPE = new Type<>(HeyYaMod.id("private_whisper"));
    static final StreamCodec<RegistryFriendlyByteBuf, WhisperPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, WhisperPayload::owner, ResourceLocation.STREAM_CODEC, WhisperPayload::dimension,
            UUIDUtil.STREAM_CODEC, WhisperPayload::generation, ByteBufCodecs.stringUtf8(24), WhisperPayload::key,
            ByteBufCodecs.VAR_LONG, WhisperPayload::until, WhisperPayload::new);

    record Last(WhisperPayload payload, Component message) {}
    static final AttachmentType<Last> LAST = AttachmentType.builder(() -> new Last(null, Component.empty())).build();

    @Override public Type<WhisperPayload> type() { return TYPE; }

    static final class Client {
        static void apply(Player player, WhisperPayload payload) {
            if (!payload.owner.equals(player.getUUID()) || !payload.dimension.equals(player.level().dimension().location())) return;
            Last last = player.getExistingDataOrNull(LAST);
            if (payload.key.isEmpty() || payload.until <= player.level().getGameTime()) {
                clear(player, last);
                return;
            }
            if (last != null && last.payload.generation.equals(payload.generation)) return;
            Component message = Component.translatable("rotp_heyya.message." + payload.key);
            var gui = Minecraft.getInstance().gui;
            gui.setOverlayMessage(message, false);
            ((AdviceGuiAccessor) gui).heyya$setRemaining((int) Math.min(120, payload.until - player.level().getGameTime()));
            player.setData(LAST, new Last(payload, message));
        }

        static void expire(Player player) {
            Last last = player.getExistingDataOrNull(LAST);
            if (last != null && (!player.isAlive() || !last.payload.dimension.equals(player.level().dimension().location())
                    || last.payload.until <= player.level().getGameTime())) clear(player, last);
        }

        private static void clear(Player player, Last last) {
            if (last == null) return;
            AdviceGuiAccessor gui = (AdviceGuiAccessor) Minecraft.getInstance().gui;
            if (gui.heyya$overlay() == last.message) gui.heyya$setRemaining(0);
            player.removeData(LAST);
        }
    }
}
