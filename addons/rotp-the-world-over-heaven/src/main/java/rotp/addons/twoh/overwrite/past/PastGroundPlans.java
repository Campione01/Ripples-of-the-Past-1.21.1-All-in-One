package rotp.addons.twoh.overwrite.past;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohPastMaterials;
import rotp.addons.twoh.overwrite.past.PastBlocks.Look;
import rotp.addons.twoh.overwrite.past.PastCells.Cell;
import rotp.addons.twoh.overwrite.past.PastCrater.Victim;
import rotp.addons.twoh.overwrite.past.PastDeed.Blocks;
import rotp.addons.twoh.overwrite.past.PastDeed.Caught;
import rotp.addons.twoh.overwrite.past.PastDeed.Exploded;
import rotp.addons.twoh.overwrite.past.PastDeed.Work;
import rotp.addons.twoh.overwrite.past.PastFightPlans.Loss;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.overwrite.Refusal.Code;

/** The rewrites of what somebody did to the world: the blocks they moved, and the blasts. */
final class PastGroundPlans {
    private PastGroundPlans() {}

    static void blast(PastAsk ask, PastPlan plan) throws PastRefusal {
        PastDeed deed = ask.entry().deed();
        plan.says(ask, ask.fact());
        switch (ask.option()) {
            case BLAST_NEVER -> neverBurst(ask, plan, deed instanceof Exploded exploded ? exploded.blast() : ((Caught) deed).blast());
            case BLAST_UNSCATHED -> {
                if (!(deed instanceof Caught caught)) throw new PastRefusal(Code.WRONG_TARGET);
                Loss loss = PastFightPlans.giveBack(ask, plan, caught.health(), caught.golden());
                if (!loss.any()) throw new PastRefusal(Why.HEALED);
                PastFightPlans.endFlight(ask, plan);
                plan.costs(PastFightPlans.price(ask, loss));
            }
            default -> throw new PastRefusal(Code.WRONG_TARGET);
        }
    }

    private static void neverBurst(PastAsk ask, PastPlan plan, UUID blast) throws PastRefusal {
        PastCrater crater = crater(ask.writer(), ask.being(), blast).orElseThrow(() -> new PastRefusal(Why.FORGOTTEN));
        if (!crater.whole()) throw new PastRefusal(Why.TOO_LARGE);
        Look ground = look(ask, plan, crater.cells());
        if (!ground.open().isEmpty()) {
            var chests = PastStores.fill(ask, plan, crater.cells(), ground.open());
            plan.does(acts -> acts.restore(ask.being(), crater.cells(), chests));
        }

        boolean healed = false;
        if (ask.entry().deed() instanceof Caught caught) {
            healed = PastFightPlans.giveBack(ask, plan, caught.health(), caught.golden()).any();
            PastFightPlans.endFlight(ask, plan);
        }
        for (Victim victim : crater.victims()) {
            LivingEntity other = other(ask, victim.id());
            if (other != null) healed |= heal(ask, plan, blast, victim, other);
        }
        LivingEntity exploder = ask.entry().other().map(by -> other(ask, by.id())).orElse(null);
        PastEntry burst = exploder == null ? null
                : line(exploder, entry -> entry.deed() instanceof Exploded exploded && exploded.blast().equals(blast));
        if (burst != null) sameFor(ask.of(exploder, burst), ask, plan);
        if (ground.open().isEmpty() && !healed && !ask.together()) throw new PastRefusal(ground.taken() > 0 ? Why.MOVED : Why.OVER);
        plan.costs(PastRules.current().prices().world().blastSouls() * ask.ageFactor());
        if (ask.together()) comesBack(ask, plan, crater.burst().orElseThrow(() -> new PastRefusal(Why.FORGOTTEN)));
    }

    /** Somebody else who had a part in it and is in the same world. */
    @Nullable
    private static LivingEntity other(PastAsk ask, UUID id) {
        LivingEntity other = PastBeing.find(ask.writer().server, id);
        return other == null || other == ask.being() || other.level() != ask.being().level() ? null : other;
    }

    /** What their own past tells of it, unless that says something else by a rewrite already. */
    @Nullable
    private static PastEntry line(LivingEntity other, Predicate<PastEntry> isOfIt) {
        PastLog log = PastLogs.of(other);
        PastEntry line = log == null ? null : log.newest(isOfIt);
        return line == null || line.undoneBy().isPresent() || log.isRewritten(line) ? null : line;
    }

    private static void sameFor(PastAsk its, PastAsk ask, PastPlan plan) {
        plan.says(its, ask.fact());
        if (its.being() instanceof Player) plan.with(its.being());
    }

    /** Somebody else whom it hurt. */
    private static boolean heal(PastAsk ask, PastPlan plan, UUID blast, Victim victim, LivingEntity other) {
        PastEntry line = line(other, entry -> entry.deed() instanceof Caught caught && caught.blast().equals(blast));
        if (line == null) return false;
        PastAsk its = ask.of(other, line);
        Loss loss = PastFightPlans.giveBack(its, plan, victim.health(), victim.golden());
        PastFightPlans.endFlight(its, plan);
        sameFor(its, ask, plan);
        return loss.any();
    }

    /** The one that blew itself up stands there again. */
    private static void comesBack(PastAsk ask, PastPlan plan, PastBody body) throws PastRefusal {
        PastBodies.mayReturn(ask.writer(), body, false);
        Vec3 landing = PastBodies.landing(body, ask.being());
        double souls = PastPrice.life(body, false);
        plan.costs(souls).at(BlockPos.containing(landing)).does(acts -> acts.revive(body, landing, souls));
    }

    /** What it did, from any of those who keep that. */
    static Optional<PastCrater> crater(ServerPlayer writer, LivingEntity being, UUID blast) {
        double blocks = PastRules.current().reach().kinBlocks();
        Set<LivingEntity> near = new LinkedHashSet<>(List.of(being));
        near.addAll(writer.serverLevel().players());
        near.addAll(being.level().getEntitiesOfClass(LivingEntity.class, being.getBoundingBox().inflate(blocks)));
        return near.stream().map(PastLogs::of).filter(Objects::nonNull).flatMap(log -> log.entries().stream())
                .map(entry -> switch (entry.deed()) {
                    case Exploded exploded when exploded.blast().equals(blast) -> exploded.crater();
                    case Caught caught when caught.blast().equals(blast) -> caught.crater();
                    default -> Optional.<PastCrater>empty();
                }).flatMap(Optional::stream).findFirst();
    }

    /** What can be written there, for somebody who may build in all of these places. */
    private static Look look(PastAsk ask, PastPlan plan, PastCells cells) throws PastRefusal {
        ServerPlayer writer = ask.writer();
        ServerLevel level = writer.serverLevel();
        if (cells.cells().isEmpty()) return new Look(List.of(), 0);
        if (!cells.dimension().equals(level.dimension())) throw new PastRefusal(Code.OUT_OF_REACH);
        Look look = PastBlocks.look(level, cells);
        if (look.open().isEmpty()) return look;
        for (Cell cell : cells.cells()) {
            if (TwohPastMaterials.isForbidden(cell.before()) || TwohPastMaterials.isForbidden(cell.after())) {
                throw new PastRefusal(Code.PROTECTED);
            }
            if (!writer.mayBuild() || !level.mayInteract(writer, cell.pos())) throw new PastRefusal(Code.NO_PERMISSION);
        }
        plan.at(cells.cells().getFirst().pos());
        return look;
    }

    static void blocks(PastAsk ask, PastPlan plan) throws PastRefusal {
        Blocks done = (Blocks) ask.entry().deed();
        PastCells cells = ask.option() == PastOption.BLOCKS_OTHER ? other(ask, done.cells()) : done.cells();
        Look ground = look(ask, plan, cells);
        int open = ground.open().size();
        if (open == 0) throw new PastRefusal(ground.taken() > 0 ? Why.MOVED : Why.OVER);
        if (cells.cells().stream().noneMatch(cell -> cell.before().canSurvive(ask.writer().level(), cell.pos()))) {
            throw new PastRefusal(Why.NO_ROOM);
        }
        double each = PastRules.current().prices().world().blockSouls();
        if (ask.option() == PastOption.BLOCKS_OTHER) {
            Block block = cells.cells().getFirst().before().getBlock();
            plan.costs(open * Math.max(each, TwohPastMaterials.price(ask.writer().server, block)) * ask.ageFactor())
                    .does(acts -> acts.restore(ask.being(), cells, Map.of())).says(ask, ask.fact().thing(block.getName()));
            return;
        }
        var chests = PastStores.fill(ask, plan, cells, ground.open());
        plan.costs(open * each * ask.ageFactor()).says(ask, ask.fact()).does(acts -> {
            PastCells came = acts.restore(ask.being(), cells, chests);
            if (done.work() == Work.PLACED) takesBack(acts, ask.being(), done.cells(), came);
            else if (done.work() == Work.TOOK) letsGo(acts, ask.being(), came);
        });
    }

    /** The same places with another block in them. */
    private static PastCells other(PastAsk ask, PastCells cells) throws PastRefusal {
        Block block = ask.block() == null ? null : BuiltInRegistries.BLOCK.getOptional(ask.block()).orElse(null);
        if (block == null) throw new PastRefusal(Code.WRONG_TARGET);
        Code refusal = TwohPastMaterials.refusal(ask.writer(), block);
        if (refusal != null) throw new PastRefusal(refusal);
        BlockState state = block.defaultBlockState();
        if (cells.cells().stream().allMatch(cell -> PastBlocks.isLoaded(ask.writer().serverLevel(), cell.pos())
                && ask.writer().serverLevel().getBlockState(cell.pos()).is(block))) throw new PastRefusal(Code.ALREADY_EXISTS);
        return new PastCells(cells.dimension(), cells.cells().stream()
                .map(cell -> new Cell(cell.pos(), state, cell.after(), Optional.empty())).toList());
    }

    /** What was put there is no longer there: an enderman has it in its hands again, and whatever else put it finds it on the ground. */
    private static void takesBack(PastActs acts, LivingEntity being, PastCells placed, PastCells came) throws PastRefusal {
        Map<BlockPos, BlockState> put = placed.cells().stream().collect(Collectors.toMap(Cell::pos, Cell::after));
        for (Cell cell : came.cells()) {
            BlockState gone = cell.before();
            // Somebody may have dug it out since.
            if (!gone.is(put.get(cell.pos()).getBlock())) continue;
            List<BlockPos> places = came.cells().stream().filter(one -> one == cell || one.before().is(gone.getBlock())
                    && one.pos().equals(PastGround.otherHalf(cell.pos(), gone))).map(Cell::pos).toList();
            if (being instanceof EnderMan enderman && enderman.getCarriedBlock() == null) {
                acts.exchange(places, one -> one.set(being, PastFacets.CARRIED, Optional.of(gone.getBlock().defaultBlockState())));
                continue;
            }
            ItemStack left = PastBlocks.isWholeThing(gone) ? new ItemStack(gone.getBlock()) : ItemStack.EMPTY;
            if (!left.isEmpty()) acts.exchange(places, one -> one.leave(being, left, cell.pos()));
        }
    }

    /** What is back in its place is not in its hands as well. */
    private static void letsGo(PastActs acts, LivingEntity being, PastCells came) throws PastRefusal {
        BlockState carried = being instanceof EnderMan enderman ? enderman.getCarriedBlock() : null;
        for (Cell cell : came.cells()) {
            if (carried == null || !cell.after().is(carried.getBlock())) continue;
            acts.exchange(List.of(cell.pos()), one -> one.set(being, PastFacets.CARRIED, Optional.empty()));
            return;
        }
    }
}
