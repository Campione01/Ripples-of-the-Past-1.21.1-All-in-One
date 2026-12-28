package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.undo.WriteRun;

/** An area form changes only the eligible cells around its already validated anchor. */
final class TwohBlockFormArea {
    private TwohBlockFormArea() {}

    record Prepared(Code code, @Nullable Plan plan) {}

    static boolean multiple(String shape) {
        return shape.equals("vein") || shape.equals("cube1") || shape.equals("cube2") || shape.equals("cube3");
    }

    /** How far an area reaches from the block he aims at with the parts he carries; 0 when he can change no more than that one. */
    static int radius(ServerPlayer actor, OverwriteOperationDefinition form) {
        return (Math.clamp((int) TwohCorpseLimits.limitsFor(actor, form).number("max_side", 7), 1, 7) - 1) / 2;
    }

    static Prepared prepare(ServerPlayer actor, Resolution anchor, Block output, String shape, int radius, Direction face) {
        if (anchor.code() != Code.OK) return new Prepared(anchor.code(), null);
        if (anchor.position() == null || anchor.state() == null || anchor.entity() != null) {
            return new Prepared(Code.WRONG_TARGET, null);
        }
        var level = actor.serverLevel();
        var positions = TwohMaterialArea.select(level, anchor.position(), anchor.state().getBlock(), shape, radius);
        var cells = new ArrayList<Cell>(positions.size());
        var taken = new HashSet<BlockPos>();
        Code refusal = Code.TARGET_LOST;
        for (BlockPos pos : positions) {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) continue;
            var source = new Resolution(Code.OK, anchor.distance(), pos, chunk.getBlockState(pos), null);
            var planned = TwohBlockForms.prepare(actor, source, output, false, face);
            if (planned.plan() != null) {
                // The upper half of one door cannot be the lower half of the next.
                if (Collections.disjoint(taken, planned.plan().cells())) {
                    taken.addAll(planned.plan().cells());
                    cells.add(new Cell(source, planned.plan()));
                }
            } else if (pos.equals(anchor.position())) {
                refusal = planned.code();
            }
        }
        return cells.isEmpty() ? new Prepared(refusal, null) : new Prepared(Code.OK, new Plan(output, List.copyOf(cells)));
    }

    record Cell(Resolution source, TwohBlockForms.Plan form) {}

    record Plan(Block output, List<Cell> cells) {
        Plan permitted(ServerPlayer actor) {
            return new Plan(output, cells.stream().filter(cell -> cell.form().probe(actor, cell.source()) == Code.OK).toList());
        }

        @Nullable Item item() {
            return ItemCreation.blockItem(output);
        }

        /** @param time the share of the price until it is undone, for a block that nobody can take along as an item */
        long price(ServerPlayer actor, int count, double time) {
            if (count == 0) return 0;
            var item = item();
            if (item != null) {
                return ItemCreation.price(actor, item, count, TwohItemScarcity.value(actor.server, item));
            }
            var formula = new OverwriteCost(OverwriteDefinitions.current().tuning());
            return formula.form(OverwriteCost.FormKind.MATTER, OverwriteCost.FormKind.MATTER,
                    TwohItemScarcity.blockValue(actor.server, output), 1, count, false,
                    OverwriteCost.Price.FREE, 1, TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).total().times(time).souls();
        }

        int commit(ServerPlayer actor, WriteRun run) {
            int changed = 0;
            for (Cell cell : cells) {
                if (cell.form().commit(actor, cell.source(), run) == Code.OK) changed++;
            }
            return changed;
        }
    }
}
