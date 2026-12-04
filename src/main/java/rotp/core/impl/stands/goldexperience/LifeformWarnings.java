package rotp.core.impl.stands.goldexperience;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.LifeformBudget;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformSourceConversions;
import rotp.core.network.s2c.TrGELifeformGenesPacket;
import rotp.core.network.s2c.TrGELifeformStatePacket.KindCost;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The skill bar's warning row while a creating skill is selected (design 7.12): the refusal its press would meet for the
 * chosen kind or gene (4.5), worked out from what this client was sent. Nothing while it would be created, or while the
 * client does not know yet (the kind's points come with the picker's roster).
 */
public final class LifeformWarnings {
    private LifeformWarnings() {}

    /** Create Lifeform: the chosen gene, a boss from the off-hand's item, or the chosen kind. */
    public static void forCreation(List<Component> warnings, LivingEntity user) {
        StandPower power = StandPower.get(user);
        if (power == null) return;
        GoldExperienceLifeformState state = GoldExperienceLifeformState.get(user);
        LifeformBudget budget = state.budgetFromSync();
        if (state.selectedGeneId() != null) {
            add(warnings, gene(budget, state.geneRowsFromSync(), state.selectedGeneId(), state.createsHumanoidsFromSync(),
                    LifeformCopies.profile(power).requiem(), LifeformCopies.availabilityRefusal(power)));
            return;
        }
        ItemStack offhand = user.getOffhandItem();
        if (!offhand.isEmpty() && GoldExperienceCreateLifeformAbility.canGiveLifeTo(offhand)
                && LifeformSourceConversions.forStand(power).containsKey(offhand.getItem())) {
            add(warnings, LifeformBudgets.choiceRefusal(budget, budget.cap(), false, true, true, offhand.getHoverName()));
            return;
        }
        forKind(warnings, user, null);
    }

    /** A kind to create: the one the press would take (the chosen one, else the first listed), or this one. */
    public static void forKind(List<Component> warnings, LivingEntity user, @Nullable String kindId) {
        GoldExperienceLifeformState state = GoldExperienceLifeformState.get(user);
        GoldExperienceCreateLifeformAbility.selectedLifeformSubtype(user.level(), user, kindId).ifPresent(kind ->
                add(warnings, kind(state.budgetFromSync(), state.kindCost(kind.getId().toString()),
                        state.createsHumanoidsFromSync(), kind.getDescription())));
    }

    /** Extract Gene: a Stand without genes, or Gold Experience short of full Resolve. */
    public static void forGenes(List<Component> warnings, @Nullable StandPower power) {
        String unavailable = power != null ? LifeformCopies.availabilityRefusal(power) : null;
        add(warnings, unavailable != null ? ConditionCheck.message(unavailable) : null);
    }

    @Nullable
    public static Component kind(LifeformBudget budget, @Nullable KindCost cost, boolean createsHumanoids, Component name) {
        return cost == null ? null : LifeformBudgets.choiceRefusal(budget, cost.points(), cost.humanoid(), createsHumanoids,
                false, name);
    }

    /** The chosen gene's refusal as LifeformCopies.creationCondition gives it, from its row in the sent library. */
    @Nullable
    public static Component gene(LifeformBudget budget, List<TrGELifeformGenesPacket.GeneRow> rows, UUID selected,
            boolean createsHumanoids, boolean requiem, @Nullable String unavailable) {
        if (unavailable != null) return ConditionCheck.message(unavailable);
        TrGELifeformGenesPacket.GeneRow row = rows.stream().filter(gene -> gene.gene().id().equals(selected)).findFirst()
                .orElse(null);
        // a row without a plan (points 0) is a gene the server will refuse for its target, which only it can tell
        if (row == null || row.points() <= 0 && !row.boss()) return null;
        if (row.boss() && !requiem) return ConditionCheck.message("ge_gene_boss");
        return LifeformBudgets.choiceRefusal(budget, row.points(), row.humanoid(), createsHumanoids, row.boss(),
                row.gene().name());
    }

    private static void add(List<Component> warnings, @Nullable Component warning) {
        if (warning != null) {
            MutableComponent line = warning.copy();
            warnings.add(line.withStyle(ChatFormatting.RED));
        }
    }
}
