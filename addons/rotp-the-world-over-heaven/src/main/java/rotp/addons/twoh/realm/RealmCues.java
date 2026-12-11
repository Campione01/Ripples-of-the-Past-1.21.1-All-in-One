package rotp.addons.twoh.realm;

import java.util.Collection;
import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.realm.RealmRecovery.ReturnPoint;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.s2c.PlayVoiceLinePacket;

public final class RealmCues {
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, TheWorldOverHeavenAddon.MOD_ID);
    private static final net.neoforged.neoforge.registries.DeferredHolder<SoundEvent, SoundEvent> GATHER = SOUNDS.register("twoh.realm_gather", SoundEvent::createVariableRangeEvent);

    static {
        SOUNDS.register("twoh.realm_overtime", SoundEvent::createVariableRangeEvent);
        SOUNDS.register("twoh.realm_close", SoundEvent::createVariableRangeEvent);
    }

    private RealmCues() {}

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }

    static void gather(ServerPlayer caster) {
        caster.serverLevel().playSound(null, caster, GATHER.get(), SoundSource.PLAYERS, 1, 1);
    }

    static void voice(ServerPlayer caster, String cue, boolean interrupt, int repeatTicks,
            List<ServerPlayer> recipients, Collection<ReturnPoint> returnPoints, ReturnPoint casterReturn) {
        var key = ResourceKey.create(Registries.SOUND_EVENT, TheWorldOverHeavenAddon.id("twoh.voice." + cue));
        var sound = BuiltInRegistries.SOUND_EVENT.getHolder(key).orElseThrow();
        var data = caster.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get());
        if (repeatTicks > 0 && !data.checkNotRepeatingVoiceLine(sound, repeatTicks)) {
            return;
        }
        var packet = new PlayVoiceLinePacket(sound, SoundSource.VOICE, caster.getId(), 1, 1, interrupt);
        data.setLastSaid(packet);
        if (recipients == null) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(caster, packet);
        } else {
            for (ServerPlayer player : recipients) {
                if (player.connection != null) {
                    PacketDistributor.sendToPlayer(player, packet);
                }
            }
        }

        // The client voice-line manager needs a tracked speaker. Origin listeners
        // get the same sound at the return point while the speaker is across dimensions.
        if (casterReturn != null && caster.server.getLevel(casterReturn.dimension()) != null) {
            ServerLevel origin = caster.server.getLevel(casterReturn.dimension());
            for (ServerPlayer listener : origin.players()) {
                if (listener.connection != null && returnPoints.stream().anyMatch(point ->
                        point.dimension().equals(origin.dimension())
                                && listener.distanceToSqr(point.position()) <= 48.0 * 48.0)) {
                    var at = casterReturn.position();
                    listener.connection.send(new ClientboundSoundPacket(sound, SoundSource.VOICE, at.x, at.y, at.z,
                            1, 1, origin.getRandom().nextLong()));
                }
            }
        }
    }
}
