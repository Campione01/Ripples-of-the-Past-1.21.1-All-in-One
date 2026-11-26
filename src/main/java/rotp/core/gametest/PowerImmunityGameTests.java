package rotp.core.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.core.JojoModConfig;
import rotp.core.init.ModStatusEffects;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PowerImmunityGameTests {
    private static final ResourceLocation SOURCE = JojoMod.resLoc("immunity_test_ability");

    @GameTest(template = "empty")
    public static void powerImmunityKeepsTheWinningProviderAndTheBystander(GameTestHelper helper) {
        LivingEntity holder = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
        LivingEntity source = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
        LivingEntity bystander = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 1));
        var first = new Answer(holder, Mode.VOID, Verdict.VOID);
        var second = new Answer(holder, Mode.RETURN, Verdict.RETURNED);
        try (var low = PowerEffectImmunity.register(JojoMod.resLoc("immunity_test_low"), 1, second);
                var high = PowerEffectImmunity.register(JojoMod.resLoc("immunity_test_high"), 2, first)) {
            PowerEffectImmunity.protect(holder);
            for (PowerClass<?> powerClass : PowerClass.VALUES) {
                for (Kind kind : Kind.values()) {
                    Query query = query(holder, source, powerClass, kind, false);
                    Verdict expected = kind == Kind.RESTORE ? Verdict.PASS : Verdict.VOID;
                    helper.assertTrue(PowerEffectImmunity.test(query) == expected, "preview disagreed for " + kind);
                    helper.assertTrue(first.commits == 0 || first.commits == first.resolved, "preview committed");
                    helper.assertTrue(PowerEffectImmunity.resolve(query) == expected, "effect disagreed for " + kind);
                    first.resolved += expected == Verdict.VOID ? 1 : 0;
                    helper.assertTrue(first.commits == first.resolved, "winning provider must commit exactly once");
                    helper.assertTrue(PowerEffectImmunity.resolve(query(bystander, source, powerClass, kind, false))
                            == Verdict.PASS, "bystander did not pass");
                }
            }
            helper.assertTrue(second.commits == 0, "lower priority provider committed");
            helper.assertTrue(PowerEffectImmunity.resolve(query(holder, holder, PowerClass.PLAYER_POWER, Kind.POWER, false))
                    == Verdict.PASS, "self source did not pass");
            helper.assertTrue(PowerEffectImmunity.resolve(query(holder, source, PowerClass.STAND, Kind.DISPLACEMENT, true))
                    == Verdict.PASS, "consented displacement did not pass");
            helper.assertTrue(PowerEffectImmunity.resolve(query(holder, source, PowerClass.STAND, Kind.POWER, true))
                    == Verdict.VOID, "consent allowed a power change");
        } finally {
            PowerEffectImmunity.unprotect(holder);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void powerImmunitySkipsExemptSourcesBeforeAskingReturn(GameTestHelper helper) {
        LivingEntity holder = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
        LivingEntity exempt = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
        LivingEntity regular = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 1));
        var answer = new Answer(holder, Mode.RETURN, Verdict.RETURNED);
        try (var registered = PowerEffectImmunity.register(JojoMod.resLoc("immunity_test_return"), 1, answer);
                var exclusion = HitAnswerExemptions.register(JojoMod.resLoc("immunity_test_exclusion"),
                        (target, damage) -> target == holder && damage.getEntity() == exempt)) {
            PowerEffectImmunity.protect(holder);
            helper.assertTrue(PowerEffectImmunity.resolve(query(holder, exempt, PowerClass.STAND, Kind.CONTROL, false))
                    == Verdict.PASS && answer.tests == 0, "exempt source reached RETURN");
            helper.assertTrue(PowerEffectImmunity.resolve(query(holder, regular, PowerClass.PLAYER_POWER, Kind.CONTROL, false))
                    == Verdict.RETURNED && answer.commits == 1, "the ordinary source was not returned");
        } finally {
            PowerEffectImmunity.unprotect(holder);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void powerAbilityScopeRestoresNestedFramesAfterThrow(GameTestHelper helper) {
        LivingEntity outer = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
        LivingEntity inner = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
        PowerAbilityScope.run(outer, PowerClass.STAND, SOURCE, () -> {
            helper.assertTrue(PowerAbilityScope.current() != null && PowerAbilityScope.current().user() == outer,
                    "missing outer Stand scope");
            try {
                PowerAbilityScope.run(inner, PowerClass.PLAYER_POWER, SOURCE, () -> {
                    helper.assertTrue(PowerAbilityScope.current().user() == inner
                            && PowerAbilityScope.current().powerClass() == PowerClass.PLAYER_POWER, "missing inner player-power scope");
                    throw new FixtureException();
                });
            } catch (FixtureException expected) {
                helper.assertTrue(PowerAbilityScope.current().user() == outer, "scope did not recover after throw");
            }
        });
        helper.assertTrue(PowerAbilityScope.current() == null, "scope leaked past the ability");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void powerImmunityRefusesTaggedAndAttributedStatesWithGuardsOff(GameTestHelper helper) {
        LivingEntity holder = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
        LivingEntity source = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
        LivingEntity bystander = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 1));
        ModConfigSpec.ConfigValue<Boolean> switchValue = JojoModConfig.COMMON_SPEC.getValues()
                .get(java.util.List.of("powerAbilityGuards"));
        boolean previous = switchValue.get();
        var answer = new Answer(holder, Mode.VOID, Verdict.VOID);
        try (var registration = PowerEffectImmunity.register(JojoMod.resLoc("immunity_test_effect"), 1, answer)) {
            switchValue.set(false);
            PowerEffectImmunity.protect(holder);
            helper.assertTrue(!holder.addEffect(new MobEffectInstance(ModStatusEffects.HAMON_SHOCK, 20)),
                    "source-less tagged state reached the holder");
            helper.assertTrue(bystander.addEffect(new MobEffectInstance(ModStatusEffects.HAMON_SHOCK, 20)),
                    "source-less tagged state did not reach a bystander");
            PowerAbilityScope.run(source, PowerClass.PLAYER_POWER, SOURCE, () -> helper.assertTrue(
                    !holder.addEffect(new MobEffectInstance(MobEffects.GLOWING, 20), source),
                    "attributed vanilla effect reached the holder"));
            helper.assertTrue(holder.addEffect(new MobEffectInstance(MobEffects.GLOWING, 20)),
                    "ordinary vanilla effect without a power provenance did not land");
            helper.assertTrue(answer.commits == 2, "state checks committed more than once for one effect");
        } finally {
            PowerEffectImmunity.unprotect(holder);
            switchValue.set(previous);
        }
        helper.succeed();
    }

    private static Query query(Entity entity, LivingEntity source, PowerClass<?> kind, Kind effect, boolean consented) {
        return new Query(entity, source, kind, SOURCE, effect, Intent.HARMFUL, consented, source);
    }

    private static final class FixtureException extends RuntimeException {}

    private static final class Answer implements PowerEffectImmunity.Provider {
        private final Entity holder;
        private final Mode mode;
        private final Verdict verdict;
        private int tests;
        private int commits;
        private int resolved;

        private Answer(Entity holder, Mode mode, Verdict verdict) {
            this.holder = holder;
            this.mode = mode;
            this.verdict = verdict;
        }

        @Override
        public Mode mode() { return mode; }

        @Override
        public boolean protects(Entity entity) { return entity == holder; }

        @Override
        public Verdict test(Query query) {
            tests++;
            if (query.kind() == Kind.RESTORE || query.consented() && query.kind() == Kind.DISPLACEMENT) {
                return Verdict.PASS;
            }
            return verdict;
        }

        @Override
        public Verdict commit(Query query) {
            commits++;
            return verdict;
        }
    }
}
