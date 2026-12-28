package rotp.addons.killerqueen.btd;

import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.KillerQueenConfig;
import rotp.addons.killerqueen.entity.KillerQueenGuardEntity;

@GameTestHolder(KillerQueenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BitesTheDustLimitGameTests {
    private static final float HEALTH = 200.0F;
    private static final float EXPLOSION_CAP = 2.0F;

    private BitesTheDustLimitGameTests() {}

    private enum Rule { CAP, PHASE, CUT, REFUSE, INVULNERABLE, FLOOR }

    // The same creature limits both halves of the real blast. Its ordinary explosion cap must survive.
    private static final class Boss extends Cow implements Enemy {
        final Rule rule;
        final Cow user;
        int fixedHits;
        boolean sawBypass;
        boolean secondPhase;
        float afterExplosion;

        Boss(Level level, Rule rule) {
            super(EntityType.COW, level);
            this.rule = rule;
            user = new Cow(EntityType.COW, level);
            setTarget(user);
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
            setHealth(HEALTH);
        }

        @Override
        public boolean isInvulnerableTo(DamageSource source) {
            return rule == Rule.INVULNERABLE && source.is(BitesTheDustBlast.PIERCING_DAMAGE)
                    || super.isInvulnerableTo(source);
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            if (source.is(BitesTheDustBlast.EXPLOSION_DAMAGE)) {
                boolean landed = super.hurt(source, Math.min(amount, EXPLOSION_CAP));
                afterExplosion = getHealth();
                return landed;
            }
            if (!source.is(BitesTheDustBlast.PIERCING_DAMAGE)) {
                return super.hurt(source, amount);
            }
            fixedHits++;
            sawBypass = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
            return switch (rule) {
                case CAP -> super.hurt(source, sawBypass ? amount : Math.min(amount, 3.0F));
                case PHASE -> sawBypass && super.hurt(source, amount);
                case CUT -> super.hurt(source, amount / 10.0F);
                case REFUSE -> false;
                case INVULNERABLE -> super.hurt(source, amount);
                case FLOOR -> {
                    if (secondPhase) {
                        yield super.hurt(source, amount);
                    }
                    boolean landed = super.hurt(source, Math.min(amount, getHealth() - 0.001F));
                    if (isAlive() && getHealth() <= 1.0F) {
                        secondPhase = true;
                        setHealth(HEALTH);
                    }
                    yield landed;
                }
            };
        }
    }

    private static void blast(GameTestHelper helper, Rule rule) {
        Boss boss = new Boss(helper.getLevel(), rule);
        BitesTheDustBlast.strike(boss, boss.user);
        float fixed = boss.afterExplosion - boss.getHealth();
        helper.assertTrue(boss.afterExplosion == HEALTH - EXPLOSION_CAP && boss.fixedHits == 1
                        && fixed == KillerQueenConfig.blastPiercingDamage()
                        && (rule != Rule.CAP && rule != Rule.PHASE || boss.sawBypass),
                rule + " left " + boss.afterExplosion + " after the explosion, fixed damage " + fixed
                        + " in " + boss.fixedHits + " calls, bypass " + boss.sawBypass);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "btdBodyLimits")
    public static void onlyTheFixedBlastPassesACreaturesCap(GameTestHelper helper) {
        blast(helper, Rule.CAP);
    }

    @GameTest(template = "empty", batch = "btdBodyLimits")
    public static void theFixedBlastPassesAShieldedPhase(GameTestHelper helper) {
        blast(helper, Rule.PHASE);
    }

    @GameTest(template = "empty", batch = "btdBodyLimits")
    public static void theFixedBlastRecoversASilentCut(GameTestHelper helper) {
        blast(helper, Rule.CUT);
    }

    @GameTest(template = "empty", batch = "btdBodyLimits")
    public static void theFixedBlastLandsOnceAfterAPlainRefusal(GameTestHelper helper) {
        blast(helper, Rule.REFUSE);
    }

    @GameTest(template = "empty", batch = "btdBodyLimits")
    public static void aRefusedFixedBlastLeavesTheLastHealthPoint(GameTestHelper helper) {
        Boss boss = new Boss(helper.getLevel(), Rule.REFUSE);
        boss.setHealth(40.0F);
        BitesTheDustBlast.strike(boss, boss.user);
        helper.assertTrue(boss.afterExplosion == 40.0F - EXPLOSION_CAP && boss.fixedHits == 1
                        && boss.isAlive() && boss.getHealth() == 1.0F,
                "The refused fixed hit left " + boss.getHealth() + " after an explosion leaving " + boss.afterExplosion);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "btdBodyLimits")
    public static void aCancelledFixedBlastStaysCancelled(GameTestHelper helper) {
        Boss boss = new Boss(helper.getLevel(), Rule.CUT);
        int[] events = {0};
        Consumer<LivingIncomingDamageEvent> cancel = event -> {
            if (event.getEntity() == boss && event.getSource().is(BitesTheDustBlast.PIERCING_DAMAGE)) {
                if (++events[0] == 1) {
                    event.setCanceled(true);
                }
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingIncomingDamageEvent.class, cancel);
        try {
            BitesTheDustBlast.strike(boss, boss.user);
        } finally {
            NeoForge.EVENT_BUS.unregister(cancel);
        }
        helper.assertTrue(events[0] == 1 && boss.fixedHits == 1 && boss.afterExplosion == HEALTH - EXPLOSION_CAP
                        && boss.getHealth() == boss.afterExplosion,
                "Cancelling the fixed hit left " + boss.getHealth() + " in " + events[0] + " incoming events");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "btdBodyLimits")
    public static void theFixedBlastPassesAnInvulnerabilityOverride(GameTestHelper helper) {
        blast(helper, Rule.INVULNERABLE);
    }

    @GameTest(template = "empty", batch = "btdBodyLimits")
    public static void aLethalFixedBlastLetsTheSecondPhaseBegin(GameTestHelper helper) {
        Boss boss = new Boss(helper.getLevel(), Rule.FLOOR);
        boss.setHealth(40.0F);
        BitesTheDustBlast.strike(boss, boss.user);
        helper.assertTrue(boss.secondPhase && boss.getHealth() == HEALTH,
                "The lethal blast skipped the second phase, health " + boss.getHealth());
        boss.invulnerableTime = 0;
        BitesTheDustBlast.strike(boss, boss.user);
        helper.assertTrue(boss.fixedHits == 2 && HEALTH - boss.getHealth()
                        == EXPLOSION_CAP + KillerQueenConfig.blastPiercingDamage(),
                "The next blast left the second phase at " + boss.getHealth());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "btdBodyLimits")
    public static void aZombiesTotemAnswersTheFixedBlast(GameTestHelper helper) {
        Zombie zombie = new Zombie(helper.getLevel());
        Cow user = new Cow(EntityType.COW, helper.getLevel());
        zombie.setTarget(user);
        zombie.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        BitesTheDustBlast.strike(zombie, user);
        helper.assertTrue(zombie.isAlive() && zombie.getHealth() == 1.0F && zombie.getOffhandItem().isEmpty(),
                "The fixed hit did not leave the zombie alive with a spent totem");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "btdBodyLimits")
    public static void aFightingKillerQueenGuardStillRefusesTheBlast(GameTestHelper helper) {
        Cow user = new Cow(EntityType.COW, helper.getLevel());
        KillerQueenGuardEntity guard = new KillerQueenGuardEntity(KillerQueenAddon.GUARD_ENTITY.get(), helper.getLevel());
        // Isolate the guard's own refusal from the vanilla flag. Targeting the attacker puts it in a fight.
        guard.setInvulnerable(false);
        guard.setTarget(user);
        float before = guard.getHealth();
        helper.assertTrue(guard.getTarget() == user && BitesTheDustBlast.strike(guard, user)
                        && guard.getHealth() == before,
                "The blast passed Killer Queen's own guard, health " + guard.getHealth());
        helper.succeed();
    }
}
