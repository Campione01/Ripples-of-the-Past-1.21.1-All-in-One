package rotp.addons.twoh.client.overwrite.inplace;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.line.LinePress;
import rotp.addons.twoh.client.overwrite.line.LineTarget;
import rotp.addons.twoh.client.overwrite.quick.QuickLink;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.net.TouchPress.Met;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.core.api.entity.TargetContacts;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Reality Overwrite pressed on this client, by its key or from the strip of quick writes. Every press names what the fist
 * would meet on his own screen; one that rewrites on the spot is for the words that stand there already, or takes a number by
 * which the facts it asks for are known again. Client thread only.
 */
public final class OverwritePress implements QuickLink {
    /** The only one: no two presses have the same number. */
    public static final OverwritePress PRESS = new OverwritePress();

    private static final TouchPress STOPS = new TouchPress(true, false, TouchPress.NO_FACTS, null, null);
    private static final TouchPress FOLDS = new TouchPress(false, true, TouchPress.NO_FACTS, null, null);

    /** What a press meets now, as the server is told it and as the words beside it know it; null each for nothing. */
    private record Aim(@Nullable Met met, @Nullable LineTarget target) {
        static final Aim NOTHING = new Aim(null, null);
    }

    private int lastNumber = TouchPress.NO_FACTS;
    /** As the latest overwrite_armed named it, or as he has chosen since. */
    private int chosen = TouchPress.NO_SLOT;

    private OverwritePress() {}

    @Override
    public int chosen() {
        return chosen;
    }

    /** @param slot which the key writes from now on, from 0; {@link TouchPress#NO_SLOT} for the rewriting on the spot */
    public void choose(int slot) {
        chosen = slot;
    }

    /**
     * What goes with a press of the key by this client's own player. Once for each press, before it leaves this client.
     *
     * @param speaks whether he speaks a write: the press stops it, and is nothing else
     */
    public TouchPress key(boolean speaks) {
        if (speaks) {
            return STOPS;
        }
        Aim aim = aim();
        if (chosen != TouchPress.NO_SLOT) {
            return new TouchPress(false, false, TouchPress.NO_FACTS, null, aim.met());
        }
        return TargetLines.pressed(aim.target()) ? FOLDS : new TouchPress(false, false, awaited(aim), null, aim.met());
    }

    /** The number of a press whose facts are waited for from now on. */
    private int awaited(Aim aim) {
        if (!InPlace.possible()) {
            return TouchPress.NO_FACTS;
        }
        lastNumber = lastNumber == Integer.MAX_VALUE ? TouchPress.NO_FACTS + 1 : lastNumber + 1;
        TargetLines.touched(lastNumber, aim.target());
        return lastNumber;
    }

    @Override
    public LinePress touch() {
        Aim aim = aim();
        if (!TargetLines.pressed(aim.target())) {
            PacketDistributor.sendToServer(new OverwriteClientPayloads.Press(TouchPress.NO_SLOT, awaited(aim), aim.met()));
        }
        return LinePress.SENT;
    }

    @Override
    public LinePress write(int slot) {
        PacketDistributor.sendToServer(new OverwriteClientPayloads.Press(slot, TouchPress.NO_FACTS, aim().met()));
        return LinePress.SENT;
    }

    @Override
    public void ask(int number) {
        PacketDistributor.sendToServer(new OverwriteClientPayloads.SlotPricesAsk(number, aim().met()));
    }

    @Override
    @Nullable
    public LineTarget aimed() {
        return aim().target();
    }

    @Override
    @Nullable
    public BlockPos standing() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? null : player.blockPosition();
    }

    /** By the server's own rule; while his Stand is away, what he looks at himself: it comes with the press. */
    private static Aim aim() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) {
            return Aim.NOTHING;
        }
        StandPower power = StandPower.get(player);
        StandEntity stand = power == null ? null : power.getSummonedStandEntity();
        if (stand == null) {
            HitResult seen = minecraft.hitResult;
            return seen instanceof EntityHitResult on ? new Aim(Met.of(on.getEntity(), on.getLocation()),
                    touching(player, TargetContacts.owner(on.getEntity()), on.getLocation())) : new Aim(null, LineTarget.of(seen));
        }
        OverwriteReach.Target hit = OverwriteReach.contact(level, player, stand);
        if (hit == null) {
            return Aim.NOTHING;
        }
        Entity entity = hit.entity() == null ? null : entity(level, hit.entity());
        if (hit.entity() != null && entity == null || !OverwriteReach.withinFist(player, stand, entity, hit)) {
            return Aim.NOTHING;
        }
        return new Aim(Met.of(hit), entity != null ? touching(player, entity, hit.hit())
                : new LineTarget.Blocks(hit.position(), hit.face(), List.of(hit.position())));
    }

    /** Null for himself, whom he can only meet through another Stand of his. */
    @Nullable
    private static LineTarget touching(LocalPlayer player, Entity met, Vec3 at) {
        Entity who = OverwriteReach.whoIsTouched(player, met);
        return who == player ? null : new LineTarget.Being(who.getId(), who == met ? at.subtract(met.position()) : null);
    }

    @Nullable
    private static Entity entity(ClientLevel level, UUID id) {
        for (Entity entity : level.entitiesForRendering()) {
            if (entity.getUUID().equals(id)) {
                return entity;
            }
        }
        return null;
    }
}
