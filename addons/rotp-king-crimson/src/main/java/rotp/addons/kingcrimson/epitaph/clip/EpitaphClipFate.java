package rotp.addons.kingcrimson.epitaph.clip;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.ClipEvent;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.SettledNode;

/**
 * What a clip of the manga form fixes (revision 3, R8, and the owner's rule of 2026-11-22: Epitaph never leaves its caster
 * worse off than he would be without it): of the events wholly inside it, each attack on the one who foresees, once. A
 * dodge makes that attacker's first attack on him in its window do nothing to him, whatever its form. A hit is a cap:
 * armed {@link #LEAD_TICKS} before its moment, that attacker's first real attack on him in the window deals at most the
 * health the hit took in the vision, never more than it would deal by itself; with no attack nothing happens. A foreseen
 * death and a foreseen effect fix nothing: the real blow does what it does, and his totem, his reflexes and any rescue
 * answer it as they would.
 */
public final class EpitaphClipFate {
    /** A fixed attack is awaited from this many ticks before its foreseen moment. */
    public static final int LEAD_TICKS = 10;
    /** A carried hit waits this long in all: from the lead to twenty ticks after its moment. */
    public static final int HIT_WINDOW = 30;
    /** A dodge awaits its attack this long. */
    public static final int DODGE_WINDOW = 20;
    /** A dodged shot stays harmless to him this long past its pass, and no longer than this in all. */
    public static final int FLIGHT_SLACK = 20;
    public static final int MAX_FLIGHT = 200;

    private EpitaphClipFate() {}

    /**
     * @param attackerOf the UUID of the real root an attacker's key stands for, whatever has become of its body since the
     *                   press (a shot already flying is still his); null for one with no real body (born in the room)
     */
    public static List<SettledNode> nodes(List<ClipEvent> events, EpitaphClip clip, int decidedAt,
            IntFunction<LivingEntity> realBody, IntFunction<java.util.UUID> attackerOf, SandboxRoom room) {
        List<SettledNode> nodes = new ArrayList<>();
        for (ClipEvent event : events) {
            if (!event.containedBy(clip.start(), clip.start() + clip.length())) {
                continue;
            }
            LivingEntity body = realBody.apply(event.victim());
            java.util.UUID attacker = event.attacker().isNone() ? null : attackerOf.apply(event.attacker().id());
            if (!EpitaphClipEvents.realVictim(body) || attacker == null) {
                // an attack nobody real made cannot be carried out, and fate does not strike in its place
                continue;
            }
            RecordedOp op = event.op();
            LivingEntity known = realBody.apply(event.attacker().id());
            FateCause cause = known != null ? cause(op).withAttacker(known) : withAttacker(cause(op), attacker);
            int armed = Math.max(0, event.attackTick() - decidedAt - LEAD_TICKS);
            switch (event.kind()) {
                case DEATH, AFFLICTION -> {
                    // no effect on reality (the owner, 2026-11-22)
                }
                case STRIKE, FALL, DEED, WALK, STIR, QUIET -> {
                    // what the one under the crosshair does by itself: only shown
                }
                case HIT -> {
                    RecordedOp.Damage damage = (RecordedOp.Damage) op;
                    nodes.add(SettledNode.injury(body.getUUID(), Math.max(0, event.hit() - decidedAt - LEAD_TICKS), damage.healthAfter(),
                            body.getMaxHealth(), cause, false).carriedBy(attacker, HIT_WINDOW, damage.taken()));
                }
                case DODGE -> {
                    boolean shot = op instanceof RecordedOp.Attack attack && (attack.kind() == RecordedOp.AttackKind.PROJECTILE
                            || attack.kind() == RecordedOp.AttackKind.AREA);
                    int flight = shot ? Math.min(MAX_FLIGHT, event.hit() - event.attackTick() + FLIGHT_SLACK) : 0;
                    nodes.add(SettledNode.evaded(body.getUUID(), armed, attacker, DODGE_WINDOW, flight, cause));
                }
            }
        }
        return List.copyOf(nodes);
    }

    private static FateCause withAttacker(FateCause cause, java.util.UUID attacker) {
        return new FateCause(cause.damageType(), attacker, null, "", cause.direct(), cause.directType(), cause.ability(), cause.visual());
    }

    private static FateCause cause(RecordedOp op) {
        var ability = KingCrimsonAddon.id("epitaph");
        var source = EpitaphClipEvents.source(op);
        var type = source == null ? null : source.typeHolder().unwrapKey().orElse(null);
        return type == null ? FateCause.ofAbility(ability) : FateCause.ofDamageType(type.location(), ability);
    }
}
