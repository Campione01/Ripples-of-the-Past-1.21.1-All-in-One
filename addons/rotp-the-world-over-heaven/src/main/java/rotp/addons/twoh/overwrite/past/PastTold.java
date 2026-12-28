package rotp.addons.twoh.overwrite.past;

import java.util.List;

import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.overwrite.past.PastDeed.Blocks;
import rotp.addons.twoh.overwrite.past.PastDeed.Born;
import rotp.addons.twoh.overwrite.past.PastDeed.Built;
import rotp.addons.twoh.overwrite.past.PastDeed.Caught;
import rotp.addons.twoh.overwrite.past.PastDeed.Chased;
import rotp.addons.twoh.overwrite.past.PastDeed.Converted;
import rotp.addons.twoh.overwrite.past.PastDeed.EffectLeft;
import rotp.addons.twoh.overwrite.past.PastDeed.EffectTook;
import rotp.addons.twoh.overwrite.past.PastDeed.Exploded;
import rotp.addons.twoh.overwrite.past.PastDeed.Fed;
import rotp.addons.twoh.overwrite.past.PastDeed.Fell;
import rotp.addons.twoh.overwrite.past.PastDeed.Healed;
import rotp.addons.twoh.overwrite.past.PastDeed.Killed;
import rotp.addons.twoh.overwrite.past.PastDeed.Milked;
import rotp.addons.twoh.overwrite.past.PastDeed.Moved;
import rotp.addons.twoh.overwrite.past.PastDeed.Named;
import rotp.addons.twoh.overwrite.past.PastDeed.Shorn;
import rotp.addons.twoh.overwrite.past.PastDeed.StandGained;
import rotp.addons.twoh.overwrite.past.PastDeed.Stopped;
import rotp.addons.twoh.overwrite.past.PastDeed.Tamed;
import rotp.addons.twoh.overwrite.past.PastDeed.Thing;
import rotp.addons.twoh.overwrite.past.PastDeed.Traded;
import rotp.addons.twoh.overwrite.past.PastDeed.Work;
import rotp.addons.twoh.overwrite.past.PastDeed.Wound;

/** Makes facts of what a log keeps. */
final class PastTold {
    private PastTold() {}

    static PastFact of(PastEntry entry) {
        boolean byAnother = entry.other().isPresent();
        return (switch (entry.deed()) {
            case Built built -> PastForm.ORIGIN_BUILT.fact();
            case Born born -> PastForm.ORIGIN_BORN.fact();
            case Named named -> PastForm.NAME_CALLED.fact().thing(named.name());
            case Converted change -> PastPresent.conversion(change);
            case Traded traded -> (traded.deals() == 1 ? PastForm.TRADE_DEAL : PastForm.TRADE_DEALS).fact().number(traded.deals());
            case StandGained gained -> stand(gained);
            case Wound wound -> wound(wound, byAnother).fact().number(wound.points());
            case Healed healed -> (byAnother ? PastForm.HEALING_BY : PastForm.HEALING_SELF).fact().number(healed.health());
            case EffectTook took -> PastForm.EFFECT_TOOK.fact().thing(name(took.effect()));
            case EffectLeft left -> (left.cured() ? PastForm.EFFECT_CURED : PastForm.EFFECT_LEFT).fact().thing(name(left.effect()));
            case Killed killed -> PastForm.KILL_KILLED.fact();
            case Chased chased -> (chased.provoked() ? PastForm.CHASE_PROVOKED : PastForm.CHASE_AFTER).fact();
            case Fed fed -> (byAnother ? PastForm.CARE_FED : PastForm.CARE_ATE).fact().thing(fed.meal().getHoverName());
            case Shorn shorn -> PastForm.CARE_SHORN.fact();
            case Milked milked -> PastForm.CARE_MILKED.fact();
            case Tamed tamed -> PastForm.TAMED_BY.fact();
            case Thing thing -> thing(thing, byAnother);
            case Moved moved -> (moved.crossed() ? PastForm.MOVE_FROM : PastForm.MOVE_NEAR).fact().place(moved.dimension().location());
            case Fell fell -> PastForm.FALL_FELL.fact().number(fell.health() + fell.golden());
            case Exploded exploded -> PastForm.BLAST_BURST.fact();
            case Caught caught -> PastForm.BLAST_CAUGHT.fact().number(caught.health() + caught.golden());
            case Blocks blocks -> blocks(blocks);
            case Stopped stopped -> stopped(stopped.health() + stopped.golden());
        }).by(entry.other());
    }

    /** The same of a wound, told of the one who struck. */
    static PastFact struck(Wound wound, LivingEntity hurt) {
        return (wound.blows() > 1 ? PastForm.WOUND_STRUCK_OFTEN : PastForm.WOUND_STRUCK).fact().by(PastBeing.of(hurt)).number(wound.points());
    }

    /** The same when it is not so any more: a name it once had, a Stand that is gone. */
    static PastFact over(PastFact told) {
        PastForm then = switch (told.kind()) {
            case NAME -> PastForm.NAME_ONCE;
            case POWERS -> PastForm.POWERS_ONCE;
            default -> null;
        };
        return then == null ? told : new PastFact(told.kind(), then.id(), told.who(), told.number(), told.thing(), told.place());
    }

    private static PastForm wound(Wound wound, boolean byAnother) {
        if (byAnother && wound.blows() > 1) return PastForm.WOUND_FIGHT;
        boolean needsSomebody = wound.how() == PastHow.BLOW || wound.how() == PastHow.SHOT;
        return needsSomebody && !byAnother ? PastForm.WOUND_OTHER : PastForm.valueOf("WOUND_" + wound.how().name());
    }

    private static PastFact stand(StandGained gained) {
        return (switch (gained.way()) {
            case ARROW -> PastForm.POWERS_ARROW;
            case DISC -> PastForm.POWERS_DISC;
            case CORPSE -> PastForm.POWERS_CORPSE;
            case EVOLVED, ASCENDED -> PastForm.POWERS_GREW;
            case OTHER, SAME_STAND -> PastForm.POWERS_HAS;
        }).fact().thing(standName(gained.stand()));
    }

    static Component standName(ResourceLocation stand) {
        return Component.translatable(Util.makeDescriptionId("stand", stand));
    }

    private static Component name(MobEffectInstance effect) {
        return PastWords.effect(effect.getEffect().value(), effect.getAmplifier());
    }

    private static PastFact thing(Thing thing, boolean byAnother) {
        // Only a death takes several things at once.
        if (thing.stacks().size() > 1) return PastForm.THING_LOST_ALL.fact();
        ItemStack stack = thing.stacks().getFirst();
        return (switch (thing.act()) {
            case TOOK -> byAnother ? PastForm.THING_TOOK_FROM : PastForm.THING_TOOK;
            case LOST -> PastForm.THING_LOST;
            case BARTERED -> PastForm.THING_BARTERED;
        }).fact().thing(stack.getHoverName()).number(stack.getCount());
    }

    private static PastFact stopped(double lost) {
        return (lost > 0 ? PastForm.REWRITTEN_STOPPED_HURT : PastForm.REWRITTEN_STOPPED).fact().number(lost);
    }

    private static PastFact blocks(Blocks blocks) {
        List<BlockState> states = blocks.cells().cells().stream()
                .map(cell -> blocks.work() == Work.PLACED ? cell.after() : cell.before()).toList();
        Block block = states.getFirst().getBlock();
        return (switch (blocks.work()) {
            case TOOK -> PastForm.BLOCKS_TOOK;
            case PLACED -> PastForm.BLOCKS_PLACED;
            case BROKE -> PastForm.BLOCKS_BROKE;
            case ATE -> PastForm.BLOCKS_ATE;
        }).fact().thing(block.getName()).number(states.stream().filter(PastBlocks::isWholeThing).count());
    }
}
