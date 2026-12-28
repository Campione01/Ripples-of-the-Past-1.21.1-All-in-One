package rotp.addons.twoh.overwrite.past;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.past.PastCells.Cell;
import rotp.addons.twoh.overwrite.past.PastDeed.Built;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.overwrite.Refusal.Code;

/** The rewrites of how a being came into the world: out of a cage, or built by somebody. */
final class PastOriginPlans {
    private PastOriginPlans() {}

    static void plan(PastAsk ask, PastPlan plan) throws PastRefusal {
        if (!(ask.being() instanceof Mob mob)) throw new PastRefusal(Code.WRONG_TARGET);
        switch (ask.option()) {
            case ORIGIN_BUILT_BY -> {
                if (!isConstruct(mob)) throw new PastRefusal(Code.WRONG_TARGET);
                PastTiePlans.owner(ask, plan);
                plan.does(acts -> acts.set(mob, PastFacets.BUILT, true));
            }
            case ORIGIN_ALWAYS_HERE -> alwaysHere(ask, plan, mob);
            case ORIGIN_FORMER -> fallsApart(ask, plan, mob);
            default -> throw new PastRefusal(Code.WRONG_TARGET);
        }
    }

    /** What stands up from the blocks that somebody put together. */
    static boolean isConstruct(Mob mob) {
        return mob instanceof IronGolem || mob instanceof SnowGolem || mob instanceof WitherBoss;
    }

    /** Whether it was put together from blocks: by its past, or because its kind comes in no other way. */
    static boolean isBuilt(Mob mob, @Nullable PastEntry entry) {
        return isConstruct(mob) && (entry != null ? entry.deed() instanceof Built : !(mob instanceof IronGolem golem && !golem.isPlayerCreated()));
    }

    private static void alwaysHere(PastAsk ask, PastPlan plan, Mob mob) throws PastRefusal {
        PastFact present = PastPresent.origin(mob);
        if (ask.entry() != null && !(ask.entry().deed() instanceof Built) || present.is(PastForm.ORIGIN_BORN)) {
            throw new PastRefusal(Code.WRONG_TARGET);
        }
        boolean nothingElseIsSaid = ask.standingOption() == null ? ask.entry() == null : ask.standingOption() == PastOption.ORIGIN_ALWAYS_HERE;
        if (nothingElseIsSaid && present.is(PastForm.ORIGIN_HERE)) throw new PastRefusal(Code.ALREADY_EXISTS);
        if (present.is(PastForm.ORIGIN_CAGE)) plan.does(acts -> acts.set(mob, PastFacets.SPAWNED, Optional.of(MobSpawnType.NATURAL)));
        plan.does(acts -> acts.set(mob, PastFacets.BUILT, false))
                .costs(PastRules.current().prices().shapes().cageSouls() * PastPrice.weight(ask.writer(), mob))
                .says(ask, ask.fact(), ask.entry() == null ? Optional.of(present) : Optional.empty());
    }

    /** It is no more, and what it was built of stands there. */
    private static void fallsApart(PastAsk ask, PastPlan plan, Mob mob) throws PastRefusal {
        if (!isBuilt(mob, ask.entry())) throw new PastRefusal(Code.WRONG_TARGET);
        boolean boss = BossLikeEntities.is(mob);
        if (boss) PastGates.bossGoes(ask.writer());
        if (StandProof.carriesProtected(mob)) throw new PastRefusal(Why.CORPSE_PART);
        if (ConversionService.concerns(ask.writer().server, mob.getUUID())) throw new PastRefusal(Why.OUTDONE);
        PastCells blocks = blocks(mob);
        if (blocks == null) throw new PastRefusal(Why.NO_ROOM);
        plan.does(acts -> {
            if (!PastLeash.of(mob).isNone()) acts.untie(mob);
            acts.exchange(all -> {
                all.takeOut(mob);
                all.build(mob, blocks);
            });
        }).at(mob.blockPosition())
                .costs(boss ? PastPrice.erased(ask.writer(), mob) : PastPrice.taken(ask.writer(), mob, mob.getMaxHealth()))
                .says(ask, ask.fact(), ask.entry() == null ? Optional.of(PastPresent.origin(mob)) : Optional.empty());
    }

    /** The blocks it was built of, standing where it stands, across its way of looking if there is room; null without any. */
    @Nullable
    private static PastCells blocks(Mob mob) {
        ServerLevel level = (ServerLevel) mob.level();
        Direction front = mob.getDirection();
        for (Direction side : List.of(front.getClockWise(), front)) {
            var blocks = blocks(mob, front, side).entrySet();
            if (!blocks.stream().allMatch(block -> PastBlocks.hasRoom(level, block.getKey(), block.getValue(), mob))) continue;
            return new PastCells(level.dimension(), blocks.stream().map(block ->
                    new Cell(block.getKey(), block.getValue(), level.getBlockState(block.getKey()), Optional.empty())).toList());
        }
        return null;
    }

    private static Map<BlockPos, BlockState> blocks(Mob mob, Direction front, Direction side) {
        // The game lets it stand up where its lowest block was.
        BlockPos foot = mob.blockPosition();
        BlockPos chest = foot.above();
        BlockPos head = chest.above();
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        BlockState pumpkin = Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(CarvedPumpkinBlock.FACING, front);
        BlockState body = (mob instanceof IronGolem ? Blocks.IRON_BLOCK : mob instanceof SnowGolem ? Blocks.SNOW_BLOCK : Blocks.SOUL_SAND)
                .defaultBlockState();
        blocks.put(foot, body);
        blocks.put(chest, body);
        if (mob instanceof SnowGolem golem) {
            if (golem.hasPumpkin()) blocks.put(head, pumpkin);
            return blocks;
        }
        blocks.put(chest.relative(side), body);
        blocks.put(chest.relative(side.getOpposite()), body);
        if (mob instanceof IronGolem) {
            blocks.put(head, pumpkin);
            return blocks;
        }
        // A skull that somebody puts down looks at them, so its rotation is the opposite of where it looks.
        BlockState skull = Blocks.WITHER_SKELETON_SKULL.defaultBlockState()
                .setValue(SkullBlock.ROTATION, RotationSegment.convertToSegment(front.getOpposite()));
        for (BlockPos pos : List.of(head, head.relative(side), head.relative(side.getOpposite()))) blocks.put(pos, skull);
        return blocks;
    }
}
