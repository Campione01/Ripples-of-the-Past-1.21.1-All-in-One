package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.blockstate.BlockFact;
import rotp.addons.twoh.overwrite.blockstate.BlockTurn;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.addons.twoh.realm.RealmPricing;

/** Writes how a block is right now: open, lit, ripe, which way it faces. It stays the block it is and keeps what it holds. */
final class TwohBlockStates {
    /** As long as a piece of coal burns. */
    private static final int COAL_TICKS = 1600;
    /** The game's own name for how long a furnace still burns, in ticks. */
    private static final String BURN_TICKS = "BurnTime";

    /**
     * What a write comes to.
     *
     * @param code   OK, or why the block he aims at cannot be so
     * @param souls  the price of all of it
     * @param realm  the share of the price that is, and the arena it ends with
     * @param things one cell of every block that changes, the nearest first; a door or a bed is one
     */
    record Plan(Code code, long souls, RealmPricing.Quote realm, OverwriteOperationDefinition definition, BlockFact fact, String word,
            List<BlockPos> things) {
        Plan {
            things = List.copyOf(things);
        }

        /** What they are then, in his list. */
        Component result() {
            return Component.translatable(definition.nameKey() + ".option." + word);
        }
    }

    private TwohBlockStates() {}

    /** {@code target} is a block within his reach, and the option and the shape are the operation's own. */
    static Plan plan(ServerPlayer author, Resolution target, OverwriteOperationDefinition definition, String option, String shape,
            RealmPricing.Quote realm) {
        var level = author.serverLevel();
        var aimed = target.position();
        var fact = definition.blockFact();
        String word = definition.resolvedOption(option);
        var things = new ArrayList<BlockPos>();
        Set<BlockPos> taken = new HashSet<>();
        double factor = 0;
        int most = TwohConfig.value(TwohConfig.MAX_BLOCKS_PER_OVERWRITE);
        for (var pos : cells(author, target, definition, shape)) {
            if (things.size() == most) break;
            if (taken.contains(pos)) continue;
            var turn = turn(author, pos, fact, word);
            if (turn.code() != Code.OK) continue;
            taken.addAll(turn.cells().keySet());
            things.add(pos);
            factor += factor(level, pos);
        }
        var code = things.isEmpty() ? turn(author, aimed, fact, word).code() : Code.OK;
        return new Plan(code, things.isEmpty() ? 0 : price(definition, factor, things.size(), realm), realm, definition, fact, word,
                things);
    }

    /** @return the price of what has changed, below 0 when nothing has */
    static long write(ServerPlayer author, Plan plan, WriteRun run) {
        var level = author.serverLevel();
        double factor = 0;
        int written = 0;
        for (var pos : plan.things()) {
            var turn = turn(author, pos, plan.fact(), plan.word());
            // Whoever protects the place is asked now, and may change something in answer.
            if (turn.code() != Code.OK || !permitted(author, turn) || !turn.equals(turn(author, pos, plan.fact(), plan.word()))) continue;
            double hardness = factor(level, pos);
            if (!run.turn(turn.cells(), values(level, turn, plan))) continue;
            factor += hardness;
            written++;
        }
        return written == 0 ? -1 : price(plan.definition(), factor, written, plan.realm());
    }

    private static List<BlockPos> cells(ServerPlayer author, Resolution target, OverwriteOperationDefinition definition, String shape) {
        var level = author.serverLevel();
        var block = target.state().getBlock();
        var limits = TwohCorpseLimits.limitsFor(author, definition.id());
        if (!"vein".equals(shape)) {
            return TwohMaterialArea.select(level, target.position(), block, shape.isEmpty() ? "single" : shape,
                    (int) limits.number("cube_radius", 1));
        }
        int most = limits.enabled("vein") ? (int) limits.number("vein_blocks", 1) : 1;
        // None of so many can be farther away than that.
        var joined = TwohMaterialArea.select(level, target.position(), block, shape, most);
        return joined.subList(0, Math.min(joined.size(), most));
    }

    /** What the word makes of the block there, or why he cannot write it. Asks nobody else. */
    private static BlockTurn turn(ServerPlayer author, BlockPos pos, BlockFact fact, String word) {
        var level = author.serverLevel();
        var turn = BlockTurn.of(level, pos, fact, word);
        for (var cell : turn.cells().keySet()) {
            var state = level.getBlockState(cell);
            Code code = ConversionService.holds(level, cell) ? Code.BEING_INSIDE
                    // a tall plant grows into it
                    : state.isAir() ? level.mayInteract(author, cell) ? Code.OK : Code.NO_PERMISSION
                    : ObjectErasure.quote(author, new Resolution(Code.OK, 0, cell, state, null)).code();
            if (code != Code.OK) return BlockTurn.refused(code);
        }
        return turn.code() == Code.OK && fact == BlockFact.LIT && word.equals("dark") && lightsItself(level, pos)
                ? BlockTurn.refused(Code.WRONG_TARGET) : turn;
    }

    /** A furnace with fuel and something to smelt takes the next piece at once, so it does not go dark. */
    private static boolean lightsItself(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity furnace
                && AbstractFurnaceBlockEntity.isFuel(furnace.getItem(1)) && !furnace.getItem(0).isEmpty();
    }

    private static boolean permitted(ServerPlayer author, BlockTurn turn) {
        var level = author.serverLevel();
        return turn.cells().keySet().stream().allMatch(cell -> {
            var state = level.getBlockState(cell);
            return state.isAir() || EraseProbe.allows(level, cell, state, author);
        });
    }

    /** A furnace burns for as long as it says, whatever its state is. */
    private static @Nullable CompoundTag values(ServerLevel level, BlockTurn turn, Plan plan) {
        var first = level.getBlockState(turn.cells().keySet().iterator().next());
        if (plan.fact() != BlockFact.LIT || !(first.getBlock() instanceof AbstractFurnaceBlock)) return null;
        var values = new CompoundTag();
        values.putInt(BURN_TICKS, plan.word().equals("lit") ? COAL_TICKS : 0);
        return values;
    }

    private static double factor(ServerLevel level, BlockPos pos) {
        return new OverwriteCost(OverwriteDefinitions.current().tuning())
                .blockFactor(level.getBlockState(pos).getDestroySpeed(level, pos));
    }

    private static long price(OverwriteOperationDefinition definition, double factor, int things, RealmPricing.Quote realm) {
        double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER) * TwohConfig.value(TwohConfig.COST_MULTIPLIER_BLOCK);
        return new OverwriteCost(OverwriteDefinitions.current().tuning())
                .price(definition.baseCost(), 1, factor, 1, things > 1, realm.factor(), multiplier).souls();
    }
}
