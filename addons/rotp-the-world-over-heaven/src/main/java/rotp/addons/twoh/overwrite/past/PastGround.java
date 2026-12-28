package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.past.PastCrater.Victim;
import rotp.addons.twoh.overwrite.past.PastDeed.Caught;
import rotp.addons.twoh.overwrite.past.PastDeed.Exploded;
import rotp.addons.twoh.overwrite.past.PastDeed.Work;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.type.SummonedStand;

/**
 * What a being did to the world: the blocks it moved, and the blasts it set off or was caught in. Changes are looked at
 * when the tick is over, so only what is left of them counts. The seam to a common record of blocks is
 * {@link #changing}.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class PastGround {
    private static final Map<LivingEntity, Map<Place, Act>> ACTS = new LinkedHashMap<>();
    private static final List<Blast> BLASTS = new ArrayList<>();

    private record Place(ServerLevel level, BlockPos pos) {}

    private record Before(BlockState state, Optional<CompoundTag> contents) {
        static Before at(ServerLevel level, BlockPos pos, BlockState state) {
            var entity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
            CompoundTag tag = entity == null ? null : entity.saveWithFullMetadata(level.registryAccess());
            // What cannot be written does not come back twice either: such a chest comes back empty.
            return new Before(state, tag == null || holdsProtected(tag, level.registryAccess()) ? Optional.empty() : Optional.of(tag));
        }

        /** What has come of it by the end of the tick. */
        PastCells.Cell cell(ServerLevel level, BlockPos pos, BlockState after) {
            return new PastCells.Cell(pos, state, after, contents, Optional.empty(), PastStores.fallen(level, pos, state, contents));
        }
    }

    /** @param placed whether a hand put something there, which can also be more of the block that was there */
    private record Act(Before before, boolean placed) {}

    private static final class Blast {
        final UUID id = UUID.randomUUID();
        final ServerLevel level;
        final Vec3 center;
        final Map<BlockPos, Before> before = new LinkedHashMap<>();
        final Map<LivingEntity, Victim> victims = new LinkedHashMap<>();
        @Nullable final LivingEntity exploder;
        final Optional<PastBody> body;

        Blast(ServerLevel level, Vec3 center, @Nullable LivingEntity exploder, Optional<PastBody> body) {
            this.level = level;
            this.center = center;
            this.exploder = exploder;
            this.body = body;
        }
    }

    private PastGround() {}

    static void forget() {
        ACTS.clear();
        BLASTS.clear();
    }

    /** A block is about to change, in the level's one way to set it. Whoever ticks now did it. */
    public static void changing(Level level, BlockPos pos, BlockState next) {
        if (!PastWatch.isActing() || !(level instanceof ServerLevel server) || !server.isInWorldBounds(pos)) return;
        LivingEntity actor = PastWatch.actor();
        if (actor == null) return;
        BlockState before = level.getBlockState(pos);
        if (!isDailyWork(actor, before, next)) remember(actor, server, pos, before, false);
    }

    private static void remember(LivingEntity actor, ServerLevel level, BlockPos pos, BlockState before, boolean placed) {
        if (!PastWatch.watches(actor)) return;
        if (ACTS.isEmpty()) PastWatch.later(PastGround::settleActs);
        var cells = ACTS.computeIfAbsent(actor, act -> new LinkedHashMap<>());
        Place place = new Place(level, pos.immutable());
        // More at once is no handiwork; the way back from that is the rewind of a whole place.
        if (cells.size() < PastRules.current().join().actMaxBlocks() && !cells.containsKey(place)) {
            cells.put(place, new Act(Before.at(level, pos, before), placed));
        }
    }

    /** What comes and goes around a being by itself, or is what it does all day. */
    private static boolean isDailyWork(LivingEntity actor, BlockState before, BlockState next) {
        return before.is(next.getBlock()) || before.is(Blocks.FROSTED_ICE) || next.is(Blocks.FROSTED_ICE)
                || before.getBlock() instanceof BaseFireBlock || next.getBlock() instanceof BaseFireBlock
                || actor instanceof SnowGolem && next.is(Blocks.SNOW)
                || actor instanceof Villager && (before.getBlock() instanceof CropBlock || next.getBlock() instanceof CropBlock);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void broken(BlockEvent.BreakEvent event) {
        if (!PastWatch.isOn() || !(event.getLevel() instanceof ServerLevel level)) return;
        remember(event.getPlayer(), level, event.getPos(), event.getState(), false);
        BlockPos other = otherHalf(event.getPos(), event.getState());
        if (other != null) remember(event.getPlayer(), level, other, level.getBlockState(other), false);
    }

    /** Where the rest of a door or a bed is; null for what stands in one place. */
    @Nullable
    static BlockPos otherHalf(BlockPos pos, BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        }
        return state.getBlock() instanceof BedBlock ? pos.relative(BedBlock.getConnectedDirection(state)) : null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!PastWatch.isOn() || !(event.getEntity() instanceof Player player) || !(event.getLevel() instanceof ServerLevel level)) return;
        var snapshots = event instanceof BlockEvent.EntityMultiPlaceEvent multiple ? multiple.getReplacedBlockSnapshots()
                : List.of(event.getBlockSnapshot());
        for (var snapshot : snapshots) remember(player, level, snapshot.getPos(), snapshot.getState(), true);
    }

    /** The game makes the loot of a chest that nobody has opened as it drops it. One that is told of gets it here, to be known. */
    public static void spills(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return;
        Place place = new Place(server, pos.immutable());
        if (!isBlown(place) && ACTS.values().stream().noneMatch(cells -> cells.containsKey(place))) return;
        if (!(server.getBlockEntity(pos) instanceof RandomizableContainer chest) || chest.getLootTable() == null) return;
        chest.unpackLootTable(null);
        ACTS.values().forEach(cells -> cells.computeIfPresent(place,
                (at, act) -> new Act(Before.at(server, place.pos(), act.before().state()), act.placed())));
        BLASTS.stream().filter(blast -> blast.level == server).forEach(blast -> blast.before.computeIfPresent(place.pos(),
                (at, before) -> Before.at(server, at, before.state())));
    }

    private static void settleActs() {
        var acts = new LinkedHashMap<>(ACTS);
        ACTS.clear();
        acts.forEach((actor, cells) -> {
            if (actor.isRemoved() && !(actor instanceof Player)) return;
            var groups = new LinkedHashMap<String, List<PastCells.Cell>>();
            var works = new HashMap<String, Work>();
            ServerLevel level = null;
            for (var entry : cells.entrySet()) {
                Place place = entry.getKey();
                Before then = entry.getValue().before();
                BlockState before = then.state();
                BlockState after = place.level().getBlockState(place.pos());
                if (after == before || level != null && place.level() != level || isBlown(place)) continue;
                level = place.level();
                Work work = work(actor, before, after, entry.getValue().placed());
                String group = work.getSerializedName() + Block.getId((work == Work.PLACED ? after : before).getBlock().defaultBlockState());
                works.put(group, work);
                groups.computeIfAbsent(group, of -> new ArrayList<>()).add(then.cell(level, place.pos(), after));
            }
            int most = PastRules.current().join().batchMaxBlocks();
            for (var group : groups.entrySet()) {
                List<PastCells.Cell> all = group.getValue();
                for (int from = 0; from < all.size(); from += most) {
                    PastLogs.add(actor, Optional.empty(), new PastDeed.Blocks(works.get(group.getKey()),
                            new PastCells(level.dimension(), all.subList(from, Math.min(from + most, all.size())))));
                }
            }
        });
    }

    private static Work work(LivingEntity actor, BlockState before, BlockState after, boolean placed) {
        if (before.isAir() || (placed || before.canBeReplaced()) && !after.isAir()) return Work.PLACED;
        if (actor instanceof EnderMan) return Work.TOOK;
        boolean grazed = before.is(Blocks.GRASS_BLOCK) && after.is(Blocks.DIRT) || before.is(Blocks.SHORT_GRASS) && after.isAir();
        return actor instanceof Animal && grazed ? Work.ATE : Work.BROKE;
    }

    private static boolean isBlown(Place place) {
        return BLASTS.stream().anyMatch(blast -> blast.level == place.level() && blast.before.containsKey(place.pos()));
    }

    /** Comes before the blast hurts anybody and before it takes a block. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void explodes(ExplosionEvent.Detonate event) {
        if (!PastWatch.isOn() || !(event.getLevel() instanceof ServerLevel level)) return;
        var explosion = event.getExplosion();
        var direct = explosion.getDirectSourceEntity();
        LivingEntity exploder = StandNullificationEvent.standUserOf(
                explosion.getIndirectSourceEntity() != null ? explosion.getIndirectSourceEntity() : direct);
        // Nobody is there whose past could tell of it.
        if (exploder == null && event.getAffectedEntities().stream().noneMatch(LivingEntity.class::isInstance)) return;
        Optional<PastBody> body = direct instanceof LivingEntity living && !(living instanceof SummonedStand)
                ? PastBody.of(living) : Optional.empty();
        Blast blast = new Blast(level, explosion.center(), exploder, body);
        for (BlockPos pos : event.getAffectedBlocks()) {
            BlockState state = level.getBlockState(pos);
            if (!state.isAir()) blast.before.put(pos.immutable(), Before.at(level, pos, state));
        }
        if (BLASTS.isEmpty()) PastWatch.later(PastGround::settleBlasts);
        BLASTS.add(blast);
    }

    private static boolean isDear(LivingEntity being) {
        return being instanceof Player || OverwriteMarks.hasPositionHistoryMark(being);
    }

    /** Takes what a blast did to a being; false when no blast is known that did it. */
    static boolean caught(LivingEntity being, float health, float golden) {
        Blast blast = BLASTS.isEmpty() ? null : BLASTS.getLast();
        if (blast == null || blast.level != being.level()) return false;
        blast.victims.merge(being, new Victim(being.getUUID(), health, golden),
                (one, more) -> new Victim(one.id(), one.health() + more.health(), one.golden() + more.golden()));
        return true;
    }

    private static void settleBlasts() {
        for (Blast blast : List.copyOf(BLASTS)) settle(blast);
        BLASTS.clear();
    }

    /**
     * The crater is kept for each player and marked being in it, or else by the nearest; and by the one who set it off, who can
     * be far away by the time that somebody asks for it.
     */
    private static void settle(Blast blast) {
        var cells = new ArrayList<PastCells.Cell>();
        blast.before.forEach((pos, before) -> {
            BlockState after = blast.level.getBlockState(pos);
            if (after != before.state()) cells.add(before.cell(blast.level, pos, after));
        });
        boolean whole = cells.size() <= PastRules.current().log().blastMaxBlocks();
        boolean burst = blast.exploder != null && blast.exploder.isRemoved() && blast.body.isPresent()
                && blast.body.get().id().equals(blast.exploder.getUUID());
        Optional<PastCrater> crater = Optional.of(new PastCrater(new PastCells(blast.level.dimension(), whole ? cells : List.of()), whole,
                List.copyOf(blast.victims.values()), burst ? blast.body : Optional.empty()));
        List<LivingEntity> caught = blast.victims.keySet().stream().filter(being -> being instanceof Player || being.isAlive()).toList();
        LivingEntity exploder = blast.exploder;
        boolean tells = exploder != null && !caught.contains(exploder) && exploder.isAlive() && (!caught.isEmpty() || !cells.isEmpty())
                && PastWatch.watches(exploder);
        LivingEntity keeper = caught.stream().anyMatch(PastGround::isDear) ? null
                : caught.stream().min(Comparator.comparingDouble(being -> being.distanceToSqr(blast.center))).orElse(null);
        Optional<PastBeing> by = Optional.ofNullable(exploder).map(PastBeing::of);
        for (LivingEntity being : caught) {
            Victim lost = blast.victims.get(being);
            PastLogs.add(being, being == exploder ? Optional.empty() : by, new Caught(blast.id, lost.health(), lost.golden(),
                    being == keeper || isDear(being) ? crater : Optional.empty()));
        }
        if (tells) PastLogs.add(exploder, Optional.empty(), new Exploded(blast.id, crater));
    }

    private static boolean holdsProtected(Tag tag, HolderLookup.Provider registries) {
        if (tag instanceof ListTag list) return list.stream().anyMatch(child -> holdsProtected(child, registries));
        if (!(tag instanceof CompoundTag compound)) return false;
        if (compound.contains("id", Tag.TAG_STRING) && compound.contains("count", Tag.TAG_ANY_NUMERIC)
                && ItemStack.parse(registries, compound).filter(StandProof::protects).isPresent()) return true;
        return compound.getAllKeys().stream().anyMatch(key -> holdsProtected(compound.get(key), registries));
    }
}
