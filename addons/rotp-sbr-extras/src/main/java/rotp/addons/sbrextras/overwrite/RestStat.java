package rotp.addons.sbrextras.overwrite;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.StatAwardEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID)
public final class RestStat extends ExtrasProvider {
    private static final String RECORD = "rotp_sbr_extras.rest_write";

    RestStat() {
        super("rest_stat", Feature.TEDDY_BEAR, OperationSchema.Kind.EVENT, Map.of("", new OperationSchema.Mode(
                Set.of(SubjectRef.Kind.SELF, SubjectRef.Kind.PLAYER), OperationSchema.Intent.NEUTRAL,
                OperationSchema.SelfAccess.DIRECT, Optional.of(new OperationSchema.Magnitude(
                        -168000, 0, 20, "ticks")), Set.of(), Map.of())));
    }

    private static int rest(ServerPlayer player) {
        return player.getStats().getValue(Stats.CUSTOM.get(Stats.TIME_SINCE_REST));
    }

    // Ordinary awake ticks advance the statistic without replacing its owner.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onStat(StatAwardEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getStat().getValue() == Stats.TIME_SINCE_REST
                && player.getPersistentData().hasUUID(RECORD) && event.getValue() != rest(player) + 1) {
            player.getPersistentData().remove(RECORD);
        }
    }

    @Override
    protected WritePlan preview(WriteRequest request) {
        var player = player(request);
        if (player == null) return new Refusal(Refusal.Code.OFFLINE);
        CompoundTag tag = new CompoundTag();
        tag.putInt("before", rest(player));
        tag.putInt("after", (int) request.parameters().magnitude());
        if (player.getPersistentData().hasUUID(RECORD)) {
            tag.putUUID("previous", player.getPersistentData().getUUID(RECORD));
        }
        return ready(request, tag, participant(request.target(), "rest_stat", tag.toString()));
    }

    @Override
    protected ApplyResult commit(ApplyContext context, WritePlan.Ready plan) {
        ServerPlayer player = player(context.request());
        CompoundTag tag = plan.nativePlan();
        if (!set(player, tag.getInt("after"))) return new Refusal(Refusal.Code.CONFLICT);
        player.getPersistentData().putUUID(RECORD, context.recordId());
        return new Receipt(1, tag);
    }

    @Override
    protected RestoreOutcome undo(RestoreContext context, CompoundTag tag) {
        ServerPlayer player = player(context, context.participants().getFirst().subject());
        if (player == null) return RestoreOutcome.UNAVAILABLE;
        var data = player.getPersistentData();
        if (!data.hasUUID(RECORD) || !data.getUUID(RECORD).equals(context.recordId())) {
            return RestoreOutcome.SUPERSEDED;
        }
        if (!set(player, tag.getInt("before"))) return RestoreOutcome.CONFLICT;
        if (tag.hasUUID("previous")) data.putUUID(RECORD, tag.getUUID("previous"));
        else data.remove(RECORD);
        return RestoreOutcome.RESTORED;
    }

    private static boolean set(ServerPlayer player, int value) {
        var counter = player.getStats();
        var stat = Stats.CUSTOM.get(Stats.TIME_SINCE_REST);
        int before = counter.getValue(stat);
        counter.setValue(player, stat, value);
        if (counter.getValue(stat) != value) {
            if (counter.getValue(stat) != before) counter.setValue(player, stat, before);
            return false;
        }
        counter.sendStats(player);
        return true;
    }
}
