package rotp.addons.twoh.client.overwrite;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.hud.CorpsePart;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.Result;
import rotp.addons.twoh.net.OverwriteWire.ChargeSkip;
import rotp.addons.twoh.overwrite.CorpseInterventions;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * A charge the server could not begin because it refused every target: its START carries the refusals and no entry.
 * The client made a priced charge of it, and the action bar said only "0 · short 0" (US-D27: nine parts of the Saint's
 * Corpse and an erase of another player). Each refusal here is the result the charge would have ended with, so the
 * line of {@link OwFeedback} says why; a corpse refusal names what it takes, from the code (every part) or from the
 * operation's own thresholds. A world write's refusals come the same way in its END, before or after he speaks. Pure.
 */
public final class StartRefusal {
    /** The operation a refusal was for, as far as the client knows it ({@link #NONE} when it does not). */
    public record Op(int index, @Nullable String path, Group group, CorpseCaps.Entry corpse) {
        public static final Op NONE = new Op(-1, null, Group.VITAL, CorpseCaps.Entry.NONE);

        public static Op of(int index) {
            return OwState.defs().op(index).map(Op::of).orElse(NONE);
        }

        public static Op of(OwModel.OpDef def) {
            return new Op(def.index(), def.id().getPath(), def.group(), CorpseCaps.of(def.id()));
        }

        /** The same on this kind of target: whoever writes on a cell needs the parts for the cell, whatever he writes. */
        public Op on(TargetKind kind) {
            return kind == TargetKind.CELL && path != null
                    ? new Op(index, path, group, CorpseCaps.of(TheWorldOverHeavenAddon.id("cells"))) : this;
        }
    }

    private StartRefusal() {}

    /** A START or UPDATE with refusals and no entry charges nothing. */
    public static boolean refusedAll(List<?> entries, List<?> skipped) {
        return entries.isEmpty() && !skipped.isEmpty();
    }

    /** The server already says on the action bar that a quick charge's target is out of reach. */
    public static boolean toldByServer(Code code, boolean batch) {
        return !batch && code == Code.OUT_OF_REACH;
    }

    /** One refusal as the result the charge would have ended with. */
    public static Result result(ChargeSkip skip, TargetKind kind, Component target, Op op, int mask) {
        String name = skip.code().name();
        ResultCode code = OwCodes.parse(ResultCode.class, name, null);
        StateCode reason = null;
        if (OwCodes.alreadySo(code, op.path())) {
            code = null;
        }
        if (code == null) {
            reason = OwCodes.state(name, op.path());
            if (reason == null) {
                reason = StateCode.WRONG_TARGET;
            }
            reason = OwCodes.inContext(reason, kind, op.path());
        }
        CorpseCaps.Need need = reason == StateCode.CORPSE_THRESHOLD ? need(skip.code(), op.corpse(), mask) : null;
        return new Result(code != null ? code : ResultCode.REFUSED, reason, op.index(), target,
                skip.number() != null ? skip.number() : 0, op.group(), 0, need);
    }

    /**
     * What a corpse refusal takes: every part when the code says so; else the operation's one threshold of that kind he
     * does not meet (its own, or a variant's), and null, the plain "not enough parts", when there is none or several.
     */
    @Nullable
    static CorpseCaps.Need need(Code code, CorpseCaps.Entry entry, int mask) {
        if (code == Code.CORPSE_ALL_NINE_REQUIRED) {
            return CorpseCaps.Need.ALL;
        }
        Set<CorpseCaps.Need> unmet = new LinkedHashSet<>();
        if (entry.gate() != null) {
            unmet.add(entry.gate());
        }
        unmet.addAll(entry.variants().values());
        unmet.removeIf(need -> need.met(mask) || !named(code, need));
        return unmet.size() == 1 ? unmet.iterator().next() : null;
    }

    /**
     * What a refusal of this operation takes, also where no threshold of its own says so: a being that only the spine and
     * three can change, a corpse write's own parts, what the parts switch on, else what raises its limit next.
     */
    @Nullable
    public static CorpseCaps.Need need(Code code, Op op, int mask) {
        CorpseCaps.Need named = need(code, op.corpse(), mask);
        if (named != null || op.path() == null) {
            return named;
        }
        if (code == Code.CORPSE_SPINE_AND_THREE_REQUIRED) {
            return CorpseCaps.Need.of(CorpsePart.SPINE, 3, false);
        }
        if (code != Code.CORPSE_PART_REQUIRED) {
            return null;
        }
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, op.path());
        var held = CorpsePart.of(mask).stream().map(part -> TwohCorpseLimits.part(part.id())).collect(Collectors.toSet());
        var own = CorpseInterventions.requirement(id, held);
        CorpseCaps.Need whole = own != null ? CorpseLimitText.need(own) : CorpseLimitText.whole(id);
        return whole != null ? whole : CorpseCaps.raise(op.corpse(), mask);
    }

    /** The server names a requirement by how it reads: every part, three parts or more, else a part or two. */
    private static boolean named(Code code, CorpseCaps.Need need) {
        boolean every = need.equals(CorpseCaps.Need.ALL);
        return switch (code) {
            case CORPSE_SPINE_AND_THREE_REQUIRED -> !every && need.minParts() >= 3;
            case CORPSE_PART_REQUIRED -> !every && need.minParts() < 3;
            default -> false;
        };
    }
}
