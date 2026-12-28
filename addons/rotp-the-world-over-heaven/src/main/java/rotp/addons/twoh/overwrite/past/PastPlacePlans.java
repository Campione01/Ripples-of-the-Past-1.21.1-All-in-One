package rotp.addons.twoh.overwrite.past;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.OverwritePosition;
import rotp.addons.twoh.overwrite.ReturnPlaces;
import rotp.addons.twoh.overwrite.past.PastDeed.Fell;
import rotp.addons.twoh.overwrite.past.PastDeed.Moved;
import rotp.addons.twoh.overwrite.past.PastFightPlans.Loss;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.overwrite.Refusal.Code;

/** The rewrites of where somebody was before they were elsewhere: teleports, other worlds, falls. */
final class PastPlacePlans {
    /** Where somebody comes to stand who is said to have ended up before the writer. */
    private static final double BEFORE_BLOCKS = 2;

    private PastPlacePlans() {}

    static void move(PastAsk ask, PastPlan plan) throws PastRefusal {
        Moved moved = (Moved) ask.entry().deed();
        LivingEntity being = ask.being();
        ServerPlayer writer = ask.writer();
        var prices = PastRules.current().prices().world();
        double souls = prices.moveSouls() * PastPrice.weight(writer, being) * ask.ageFactor();
        if (being instanceof Player && !ask.own()) plan.harms();
        switch (ask.option()) {
            case MOVE_NEVER -> {
                ServerLevel level = writer.server.getLevel(moved.dimension());
                if (level == null) throw new PastRefusal(Code.WRONG_TARGET);
                Vec3 place = ReturnPlaces.landing(level, moved.place(), PastTravel.bounds(being), being.getType(), being);
                if (place == null) throw new PastRefusal(Why.NO_FOOTING);
                PastTravel.mayGo(writer, being, level, place);
                // Without this way there was none of those that led on from here.
                plan.costs(level == being.level() ? souls : souls * prices.crossingFactor())
                        .undoes(entry -> entry.kind() == PastKind.MOVE && entry.key() > ask.entry().key())
                        .does(acts -> acts.move(being, level, place, moved.yaw(), moved.pitch()));
            }
            case MOVE_HERE -> {
                if (ask.own()) throw new PastRefusal(Code.WRONG_TARGET);
                ServerLevel level = writer.serverLevel();
                Vec3 before = writer.position().add(Vec3.directionFromRotation(0, writer.getYRot()).scale(BEFORE_BLOCKS));
                Vec3 place = OverwritePosition.find(level, before, PastTravel.bounds(being), being);
                if (place == null) throw new PastRefusal(Why.NO_ROOM);
                PastTravel.mayGo(writer, being, level, place);
                plan.costs(souls).does(acts -> acts.move(being, level, place, being.getYRot(), being.getXRot()));
            }
            default -> throw new PastRefusal(Code.WRONG_TARGET);
        }
        plan.says(ask, ask.fact());
    }

    static void fall(PastAsk ask, PastPlan plan) throws PastRefusal {
        Fell fell = (Fell) ask.entry().deed();
        LivingEntity being = ask.being();
        Loss loss = PastFightPlans.giveBack(ask, plan, fell.health(), fell.golden());
        if (loss.any()) plan.costs(PastFightPlans.price(ask, loss));
        if (ask.option() == PastOption.FALL_NEVER) {
            Vec3 up = footing(being, fell);
            if (up == null) throw new PastRefusal(Why.NO_FOOTING);
            ServerLevel level = (ServerLevel) being.level();
            PastTravel.mayGo(ask.writer(), being, level, up);
            if (being instanceof Player && !ask.own()) plan.harms();
            plan.costs(PastRules.current().prices().world().fallSouls() * PastPrice.weight(ask.writer(), being) * ask.ageFactor())
                    .does(acts -> acts.move(being, level, up, being.getYRot(), being.getXRot()));
        } else if (!loss.any()) {
            throw new PastRefusal(Why.HEALED);
        }
        plan.says(ask, ask.fact());
    }

    /** Null when that was in another world, or is not loaded, or nobody can stand there now. */
    @Nullable
    private static Vec3 footing(LivingEntity being, Fell fell) {
        return !being.level().dimension().equals(fell.dimension()) ? null
                : OverwritePosition.find((ServerLevel) being.level(), fell.place(), PastTravel.bounds(being), being);
    }
}
