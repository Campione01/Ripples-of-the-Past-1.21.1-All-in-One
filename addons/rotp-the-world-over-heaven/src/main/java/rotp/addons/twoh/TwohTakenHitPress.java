package rotp.addons.twoh;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.twoh.TwohSelfOverwrites.SelfWrite;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.overwrite.taken.TakenHitPressPayload;
import rotp.addons.twoh.overwrite.taken.TakenHitWrite;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;

/**
 * The player let go on the hit just taken, in the wheel's second ring or in the strip, and their Stand writes that it never
 * landed. The blow is held for them from the press; it is undone and paid at the end of their line. Server thread.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
final class TwohTakenHitPress {
    private TwohTakenHitPress() {}

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(TakenHitPressPayload.TYPE, TakenHitPressPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) press(player, payload.id());
                });
    }

    private static void press(ServerPlayer player, int id) {
        if (!TwohOverwriteSession.acceptRequest(player) || TwohOverwriteCharges.charging(player)) return;
        if (TwohOverwriteCharges.silenced(player)) {
            say(player, Component.translatable("jojo.message.action_condition.stun"));
            return;
        }
        var write = TakenHitWrite.press(player, id).orElse(null);
        if (write == null) {
            ended(player, TakenHitWrite.End.nothingLeft());
            return;
        }
        var refusal = write.refusal();
        if (refusal.isPresent() || !speak(player, write)) write.cancel();
        refusal.ifPresent(end -> ended(player, end));
    }

    private static boolean speak(ServerPlayer player, TakenHitWrite write) {
        var hit = write.hit().orElseThrow();
        return TwohOverwriteCharges.speakOnHimself(player, new SelfWrite(hit.what(), hit.price(), SelfOverwriteAct.MIDDLE,
                () -> ended(player, write.finish()), write::cancel));
    }

    /**
     * What the player reads, sees and hears of a write that ended, also of one that had to be refused.
     *
     * @return whether it was written
     */
    private static boolean ended(ServerPlayer player, TakenHitWrite.End end) {
        if (end.words() != null) say(player, end.words());
        if (end.code() == ResultCode.SUCCESS) {
            TwohWriteFx.show(player.serverLevel(), player, player, player.position(), "negation", null);
            TwohVoice.overwriteSound(player.serverLevel(), player.position(), TwohVoice.WriteSound.NEGATE);
        } else if (end.code() == ResultCode.NO_SOULS) {
            TwohVoice.noSouls(player);
        }
        return end.code() == ResultCode.SUCCESS;
    }

    private static void say(ServerPlayer player, Component words) {
        player.displayClientMessage(words, true);
    }
}
