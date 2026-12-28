package rotp.addons.heyya;

import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

import static rotp.core.api.overwrite.OperationSchema.Intent.BENEFICIAL;
import static rotp.core.api.overwrite.OperationSchema.Intent.HOSTILE;
import static rotp.core.api.overwrite.OperationSchema.SelfAccess.DIRECT;
import static rotp.core.api.overwrite.SubjectRef.Kind.PLAYER;
import static rotp.core.api.overwrite.SubjectRef.Kind.SELF;

final class FortuneWrites extends LuckWrites {
    private static final String BONUS = "hey_ya_fortune";
    private static final String CURSE = "hey_ya_suppress";
    private static final String COOLDOWN = "MiracleDeadline";

    FortuneWrites(boolean hostile) {
        super(hostile ? CURSE : BONUS, modes(hostile));
    }

    private static Map<String, OperationSchema.Mode> modes(boolean hostile) {
        if (hostile) {
            var curse = mode(Set.of(PLAYER), HOSTILE, DIRECT);
            return Map.of("suppress", curse, "misfortune", curse);
        }
        var deadline = mode(Set.of(SELF, PLAYER), BENEFICIAL, DIRECT);
        return Map.of("boost", mode(Set.of(SELF), BENEFICIAL, DIRECT), "halve", deadline, "reset", deadline);
    }

    @Override WritePlan prepare(WriteRequest r, LivingEntity target) {
        var option = r.parameters().option();
        var tier = r.tier();
        if ((option.equals("misfortune") || option.equals("reset")) && !tier.unrestricted()
                && !tier.gates().getOrDefault(option, false)) return new Refusal(Refusal.Code.PART_REQUIRED);
        if (option.equals("halve") || option.equals("reset")) return deadline(r, target);
        var tag = new CompoundTag();
        tag.putString("Channel", path);
        long ticks;
        if (path.equals(BONUS)) {
            tag.putInt("Luck", (int) tier.number("luck", tier.unrestricted() ? 10 : 2));
            tag.putInt("Chance", (int) tier.number("chance", tier.unrestricted() ? 100 : 25));
            ticks = (long) tier.number("duration_ticks", tier.unrestricted() ? 0 : 1200);
        } else {
            boolean invert = option.equals("misfortune");
            tag.putInt("Luck", invert ? -5 : -2);
            ticks = invert ? 600 : (long) tier.number("duration_ticks", tier.unrestricted() ? 1200 : 600);
        }
        return ready(r, ticks, generation(layer(target, path)), tag);
    }

    private WritePlan deadline(WriteRequest r, LivingEntity target) {
        long left = remaining(target, r.gameTime());
        if (left == 0) return new Refusal(Refusal.Code.TARGET_LOST);
        long after = r.parameters().option().equals("reset") ? 0 : r.gameTime() + left / 2;
        var tag = new CompoundTag();
        tag.putLong("Before", r.gameTime() + left);
        tag.putLong("After", after);
        var participant = new WritePlan.Participant(r.target(), HeyYaMod.id("save_ready"),
                String.valueOf(tag.getLong("Before")), OptionalLong.empty());
        return ready(r, left, List.of(participant), 1, tag);
    }

    private static long remaining(LivingEntity user, long now) {
        Long until = user.getExistingDataOrNull(HeyYaMod.SAVE_READY);
        return until == null ? 0 : Math.max(0, until - now);
    }

    @Override Receipt commit(ApplyContext ctx, WritePlan.Ready ready, LivingEntity target) {
        var tag = ready.nativePlan();
        if (!tag.contains("Before")) return super.commit(ctx, ready, target);
        var state = data(target);
        if (state.hasUUID(COOLDOWN)) tag.putUUID("Prior", state.getUUID(COOLDOWN));
        state.putUUID(COOLDOWN, ctx.recordId());
        target.setData(HeyYaMod.SAVE_READY, tag.getLong("After"));
        return receipt(ctx, tag);
    }

    @Override public RestoreOutcome restore(RestoreContext ctx, Receipt receipt) {
        return receipt.data().contains("Before") ? deadlineStatus(ctx, receipt, true) : super.restore(ctx, receipt);
    }

    @Override public RestoreOutcome reconcile(RestoreContext ctx, Receipt receipt) {
        return receipt.data().contains("Before") ? deadlineStatus(ctx, receipt, false) : super.reconcile(ctx, receipt);
    }

    private RestoreOutcome deadlineStatus(RestoreContext ctx, Receipt receipt, boolean release) {
        if (receipt.version() != 1) return RestoreOutcome.UNAVAILABLE;
        var tag = receipt.data();
        if (!ctx.recordId().equals(tag.getUUID("Record"))) return RestoreOutcome.CONFLICT;
        var user = resolve(ctx.server(), tag.getUUID("Target"));
        if (user == null) return RestoreOutcome.UNAVAILABLE;
        var state = peek(user);
        if (!state.hasUUID(COOLDOWN)) return RestoreOutcome.FINISHED;
        if (!ctx.recordId().equals(state.getUUID(COOLDOWN))) return RestoreOutcome.SUPERSEDED;
        Long actual = user.getExistingDataOrNull(HeyYaMod.SAVE_READY);
        if (actual == null || actual != tag.getLong("After")) {
            state.remove(COOLDOWN);
            return RestoreOutcome.SUPERSEDED;
        }
        if (ctx.gameTime() >= tag.getLong("Before")) {
            state.remove(COOLDOWN);
            return RestoreOutcome.FINISHED;
        }
        if (!release) return RestoreOutcome.ACTIVE;
        user.setData(HeyYaMod.SAVE_READY, tag.getLong("Before"));
        if (tag.hasUUID("Prior")) state.putUUID(COOLDOWN, tag.getUUID("Prior"));
        else state.remove(COOLDOWN);
        return RestoreOutcome.RESTORED;
    }

    private static CompoundTag layer(LivingEntity user, String path) {
        return user.getServer() == null ? null : top(user.getServer(), path, user.getStringUUID(), row -> true);
    }

    static boolean misfortune(LivingEntity user) {
        var row = layer(user, CURSE);
        return row != null && row.getString("Mode").equals("misfortune");
    }

    static boolean suppressed(LivingEntity user) { return layer(user, CURSE) != null; }

    static int chance(LivingEntity user) {
        var row = layer(user, BONUS);
        return row == null ? 0 : row.getInt("Chance");
    }

    static void refresh(ServerPlayer user) {
        var attribute = user.getAttribute(Attributes.LUCK);
        var id = HeyYaMod.id("written_luck");
        var row = layer(user, CURSE);
        if (row == null) row = layer(user, BONUS);
        if (row == null) attribute.removeModifier(id);
        else attribute.addOrUpdateTransientModifier(new AttributeModifier(id, row.getInt("Luck"),
                AttributeModifier.Operation.ADD_VALUE));
    }
}
