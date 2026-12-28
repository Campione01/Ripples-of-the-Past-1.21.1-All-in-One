package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealCharge;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteShows;

/**
 * Which charges are running, on whom, and how far each is: {@link RealCharge} says how they look, in either style. A place
 * and a world rule have no target and nothing to be seen. Caster identity controls timing, and Over Heaven's range.
 */
final class ChargeRings {
    /** A charge that has ended, at the level it had: its light falls back ({@link RealCharge}). */
    private record Ended(int casterId, Hold hold, float level, long at) {}

    private record Hold(long start, int requiredTicks, int heldTicks, boolean spoken, List<OwFx.Spot> spots) {
        /** How far the charge is, from 0 to 1. */
        float level(boolean own, long now, float partialTick) {
            if (own && !spoken) {
                var charge = OwState.charge();
                return charge != null && charge.affordable() ? FxMath.clamp01(charge.progress(now, partialTick)) : 0F;
            }
            return requiredTicks <= 0 ? 0F
                    : FxMath.clamp01((heldTicks + Math.max(0, now - start) + partialTick) / requiredTicks);
        }
    }

    private final Map<Integer, Hold> active = new HashMap<>();

    /** How far each was when it was last seen: the viewer's own charge is already forgotten when its end is told. */
    private final Map<Integer, Float> reached = new HashMap<>();
    private final List<Ended> ended = new ArrayList<>();

    ChargeRings() {
        RealCharge.INSTANCE.from(this::targets);
    }

    void start(OwFx.Event event, long now) {
        reached.remove(event.casterId());
        active.put(event.casterId(), new Hold(now, event.requiredTicks(), event.heldTicks(), event.spoken(),
                event.spots().stream().filter(spot -> !spot.world()).toList()));
    }

    void stop(int casterId) {
        Hold hold = active.remove(casterId);
        Float level = reached.remove(casterId);
        var world = Minecraft.getInstance().level;
        if (hold != null && level != null && level > 0F && world != null) {
            ended.add(new Ended(casterId, hold, level, world.getGameTime()));
        }
    }

    void clear() {
        active.clear();
        reached.clear();
        ended.clear();
    }

    /** What is to be seen in this frame: whoever charges for themself, and the targets of the others. */
    private List<RealCharge.Target> targets(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return List.of();
        }
        long now = mc.level.getGameTime();
        List<RealCharge.Target> out = new ArrayList<>();
        // nobody is told of a charge on oneself but by the act of the hand
        for (SelfOverwriteShows.Acting act : SelfOverwriteShows.acting(partialTick)) {
            Entity user = mc.level.getEntity(act.userId());
            float fade = 1F - Math.max(act.sinceEnd(), 0F) / RealCharge.FALLS_TICKS;
            if (user != null && act.level() > 0F && fade > 0F) {
                out.add(new RealCharge.Target(user, FxShapes.chest(user, partialTick), FxShapes.feet(user, partialTick),
                        user.getBbWidth(), user.getBbHeight(), act.level(), fade, true));
            }
        }
        active.forEach((casterId, hold) -> {
            float level = hold.level(casterId == mc.player.getId(), now, partialTick);
            if (level > 0F) {
                reached.put(casterId, level);
            }
            add(out, hold, casterId, level, 1F, partialTick);
        });
        for (Ended end : ended) {
            float fade = 1F - (now - end.at() + partialTick) / RealCharge.FALLS_TICKS;
            add(out, end.hold(), end.casterId(), end.level(), Math.min(fade, 1F), partialTick);
        }
        return out;
    }

    private static void add(List<RealCharge.Target> out, Hold hold, int casterId, float level, float fade, float partialTick) {
        if (level <= 0F || fade <= 0F) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        Entity caster = mc.level.getEntity(casterId);
        for (OwFx.Spot spot : hold.spots()) {
            Entity target = spot.entityId() >= 0 ? mc.level.getEntity(spot.entityId()) : null;
            if (target == null && spot.pos() == null) {
                continue;
            }
            double ground = target != null ? 0 : FxMath.ground(mc.level, spot.pos());
            Vec3 chest = target != null ? FxShapes.chest(target, partialTick)
                    : Vec3.atCenterOf(spot.pos()).add(0, ground, 0);
            if (!FxMath.ringsInSight(hold.spoken(), eye, caster, chest)) {
                continue;
            }
            Vec3 feet = target != null ? FxShapes.feet(target, partialTick)
                    : Vec3.atBottomCenterOf(spot.pos()).add(0, ground, 0);
            out.add(new RealCharge.Target(target, chest, feet, target != null ? target.getBbWidth() : 1F,
                    target != null ? target.getBbHeight() : 1F, level, fade, target != null && target == caster));
        }
    }

    void tick(long now) {
        ended.removeIf(end -> now - end.at() >= RealCharge.FALLS_TICKS || now < end.at());
        active.values().removeIf(hold -> FxMath.ringsLost(now - hold.start(), hold.spoken(),
                hold.requiredTicks() - hold.heldTicks()));
        reached.keySet().retainAll(active.keySet());
    }
}
