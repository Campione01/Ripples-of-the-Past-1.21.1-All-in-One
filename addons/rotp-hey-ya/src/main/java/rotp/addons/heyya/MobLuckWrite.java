package rotp.addons.heyya;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

import static rotp.core.api.overwrite.OperationSchema.Intent.BENEFICIAL;
import static rotp.core.api.overwrite.OperationSchema.Intent.HOSTILE;

final class MobLuckWrite extends LuckWrites {
    private static final String LOOT = "mob_loot";
    private static final String RESCUE = "mob_rescue";

    MobLuckWrite() {
        super("mob_luck_state", Set.of(SubjectRef.Kind.MOB), Map.of("extra_rolls", BENEFICIAL,
                "no_bonus", HOSTILE, "save", BENEFICIAL, "strip_save", HOSTILE));
    }

    @Override WritePlan prepare(WriteRequest r, LivingEntity target) {
        String option = r.parameters().option();
        boolean strip = option.equals("strip_save");
        String channel = strip || option.equals("save") ? RESCUE : LOOT;
        List<Mob> selected = List.of((Mob) target);
        if (r.route() != WriteRequest.Route.DOMAIN && r.route() != WriteRequest.Route.CONTACT
                && r.route() != WriteRequest.Route.MARK) return new Refusal(Refusal.Code.WRONG_TARGET);
        if (r.route() == WriteRequest.Route.DOMAIN) {
            var tier = r.tier();
            double radius = tier.number("radius", tier.unrestricted() ? 12 : 0);
            int count = (int) tier.number("max_targets", tier.unrestricted() ? 8 : 1);
            if (radius <= 0) return new Refusal(Refusal.Code.PART_REQUIRED);
            selected = r.level().getEntitiesOfClass(Mob.class, target.getBoundingBox().inflate(radius),
                    mob -> mob.isAlive() && mob.distanceToSqr(target) <= radius * radius && (!strip || canStrip(mob)))
                    .stream().sorted(Comparator.comparingDouble((Mob mob) -> mob.distanceToSqr(target))
                            .thenComparing(Mob::getUUID)).limit(count).toList();
        }
        if (selected.isEmpty() || strip && !canStrip(target)) return new Refusal(Refusal.Code.TARGET_LOST);
        var participants = new ArrayList<WritePlan.Participant>();
        var members = new CompoundTag();
        for (Mob mob : selected) {
            var ref = new SubjectRef.Entity(SubjectRef.Kind.MOB, r.target().dimension(), mob.getUUID());
            String version = generation(current(mob, channel));
            participants.add(new WritePlan.Participant(ref, HeyYaMod.id(channel), version, OptionalLong.empty()));
            members.putLong(mob.getStringUUID(), 0);
        }
        var row = new CompoundTag();
        row.putString("Channel", channel);
        row.put("Members", members);
        return ready(r, (long) r.tier().number("duration_ticks", 1200), participants, participants.size(), row);
    }

    private static CompoundTag current(LivingEntity mob, String channel) {
        return top(mob.getServer(), channel, mob.getStringUUID(), row -> row.getCompound("Members").getLong(mob.getStringUUID())
                > mob.level().getGameTime());
    }

    private static boolean canStrip(LivingEntity mob) {
        var row = current(mob, RESCUE);
        return row != null ? row.getString("Mode").equals("save") : HeyYaState.summoned(mob);
    }

    static String rescue(LivingEntity victim) {
        if (!(victim instanceof Mob)) return "";
        var row = current(victim, RESCUE);
        if (row == null) return "";
        String action = row.getString("Mode");
        if (action.equals("save")) consume(victim, row);
        return action;
    }

    static boolean extraRolls(Mob mob) {
        var row = current(mob, LOOT);
        if (row == null || !row.getString("Mode").equals("extra_rolls")) return false;
        consume(mob, row);
        return true;
    }

    static boolean noBonus(LivingEntity mob) {
        if (!(mob instanceof Mob)) return false;
        var row = current(mob, LOOT);
        if (row == null || !row.getString("Mode").equals("no_bonus")) return false;
        consume(mob, row);
        return true;
    }

    private static void consume(LivingEntity mob, CompoundTag row) {
        consumeMember(mob.getServer(), row, mob.getStringUUID());
    }
}
