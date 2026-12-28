package rotp.addons.twoh.worldrules;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler;

/** The rules that turn a harm into healing, among those that spare everybody the same harm. */
final class HealingRules {
    private HealingRules() {}

    /**
     * Whether one of them holds for this harm where the victim is. As with the rules that spare it, what somebody does
     * himself is not under his own rule.
     */
    static boolean hold(ServerLevel level, LivingEntity victim, @Nullable Entity attacker, DamageSource source) {
        Entity responsible = TwohWorldRules.responsible(attacker);
        WorldRuleZone first = first(null, WorldRuleSavedData.local(level), level, victim.blockPosition(), responsible, source);
        first = first(first, WorldRuleSavedData.global(level.getServer().overworld()), level, victim.blockPosition(), responsible,
                source);
        return first != null && WorldRuleCatalog.get(first.rule()).handler() == Handler.HEAL
                && TwohWorldRules.enforcing(level) && !TwohWorldRules.exempt(attacker, responsible, victim);
    }

    private static @Nullable WorldRuleZone first(@Nullable WorldRuleZone first, WorldRuleSavedData written, ServerLevel level,
            BlockPos pos, @Nullable Entity responsible, DamageSource source) {
        for (WorldRuleZone zone : written.entries()) {
            if (first != null && WorldRuleEnvironment.PRIORITY.compare(zone, first) >= 0 || !zone.covers(level.dimension(), pos)
                    || responsible != null && zone.owner().equals(responsible.getUUID())
                    || zone.realm() != null && !TwohWorldRules.realmContains(level, pos, zone.realm())) continue;
            WorldRuleDefinition rule = WorldRuleCatalog.get(zone.rule());
            if (rule != null && rule.enabled() && rule.isAbout(source)) first = zone;
        }
        return first;
    }
}
