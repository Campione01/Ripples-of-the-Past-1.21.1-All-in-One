package rotp.addons.twoh;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohLimitBreakingGameTests {
    private static final float HEALTH = 128;
    private static final float HIT = 16;

    private TwohLimitBreakingGameTests() {}

    private enum Rule {
        CAP, PHASE, CUT, PART, REFUSE, INVULNERABLE, BONUS, FLOOR, SHIELD, TELEPORT, FORWARD, REFUSING_PART,
        RAISE_WARD
    }

    private static class Opponent extends Cow implements Enemy {
        final Rule rule;
        final Plate plate;
        LivingEntity forwardedTo;
        DamageSource seen;
        boolean bypass;
        boolean secondPhase;
        boolean acceptsHit;

        Opponent(ServerLevel level, Rule rule) {
            super(EntityType.COW, level);
            this.rule = rule;
            plate = rule == Rule.PART || rule == Rule.REFUSING_PART ? new Plate(this) : null;
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
            setHealth(HEALTH);
        }

        @Override public boolean isMultipartEntity() { return plate != null; }
        @Override public PartEntity<?>[] getParts() { return plate == null ? null : new PartEntity<?>[] {plate}; }

        @Override
        public boolean isInvulnerableTo(DamageSource source) {
            return rule == Rule.INVULNERABLE || super.isInvulnerableTo(source);
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            seen = source;
            bypass = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
            return switch (rule) {
                case CAP -> super.hurt(source, bypass ? amount : Math.min(3, amount));
                case PHASE -> bypass && super.hurt(source, amount);
                case CUT -> super.hurt(source, amount / 4);
                // A bolt targets the body. This creature routes body hits through the same plate a fist can hit.
                case PART, REFUSING_PART -> plate.hurt(source, amount);
                case REFUSE -> acceptsHit && super.hurt(source, amount);
                case INVULNERABLE -> super.hurt(source, amount);
                case BONUS -> super.hurt(source, amount * 2);
                case FLOOR -> {
                    if (secondPhase) yield super.hurt(source, amount);
                    boolean landed = super.hurt(source, Math.min(amount, getHealth() - 0.001F));
                    if (landed && isAlive() && getHealth() < 0.002F) {
                        secondPhase = true;
                        setHealth(64);
                    }
                    yield landed;
                }
                case SHIELD -> {
                    setArrowCount(getArrowCount() - 1);
                    yield false;
                }
                case TELEPORT -> {
                    setPos(position().add(4, 0, 0));
                    yield false;
                }
                case FORWARD -> forwardedTo.hurt(source, amount);
                case RAISE_WARD -> {
                    setInvulnerable(true);
                    yield false;
                }
            };
        }

        boolean throughPlate(DamageSource source, float amount) {
            seen = source;
            return super.hurt(source, amount);
        }
    }

    /** Talks and is no enemy, so its refusal stands even while it fights back; an enemy that also talks takes the blow. */
    private static final class QuestGiver extends Cow implements Npc {
        boolean bypass;

        QuestGiver(ServerLevel level) {
            super(EntityType.COW, level);
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
            setHealth(HEALTH);
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            bypass |= source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
            return false;
        }
    }

    private static final class Plate extends PartEntity<Opponent> {
        int contacts;

        Plate(Opponent owner) { super(owner); }

        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
        @Override protected void readAdditionalSaveData(CompoundTag tag) {}
        @Override protected void addAdditionalSaveData(CompoundTag tag) {}

        @Override
        public boolean hurt(DamageSource source, float amount) {
            contacts++;
            return getParent().rule != Rule.REFUSING_PART && getParent().throughPlate(source, amount / 8);
        }
    }

    private static final class Fight {
        final GameTestHelper helper;
        final TwohMockPlayer user;
        final StandEntity stand;
        final Cow foe;

        Fight(GameTestHelper helper, boolean armed) {
            this.helper = helper;
            user = TwohArmamentGameTests.owner(helper);
            foe = new Cow(EntityType.COW, helper.getLevel());
            foe.setPos(user.position().add(3, 0, 0));
            var power = StandPower.get(user);
            helper.assertTrue(TheWorldOverHeavenAddon.TWOH.get().summon(user, power), "Cannot summon TWOH");
            stand = power.getSummonedStandEntity();
            if (armed) helper.assertTrue(TwohArmament.activate(user), "Cannot activate Armament");
        }

        boolean punch(Entity contact, float amount) {
            var source = new DamageSource(DamageUtil.type(helper.getLevel(), ModDamageTypes.STAND_ATTACK), stand);
            return stand.hurtWithStandAttack(contact, source, amount);
        }

        boolean lightning(LivingEntity body, float amount) {
            var level = helper.getLevel();
            var bolt = TwohLightningBolt.create(level, body.position(), false);
            try {
                return bolt.hurtAndCheckDamage(body, TwohArmament.trueSource(level, bolt, user), amount);
            } finally {
                bolt.discard();
            }
        }

        Opponent opponent(Rule rule) {
            var body = new Opponent(helper.getLevel(), rule);
            body.setPos(user.position().add(2, 0, 0));
            body.setTarget(foe);
            helper.assertTrue(body.getTarget() == foe, "Opponent did not enter combat");
            return body;
        }
    }

    @GameTest(template = "empty", batch = "twohLimitBreaking")
    public static void ordinaryPunchKeepsCreatureRules(GameTestHelper helper) {
        exercise(helper, false, false);
    }

    @GameTest(template = "empty", batch = "twohLimitBreaking")
    public static void armedPunchBreaksCreatureLimits(GameTestHelper helper) {
        exercise(helper, true, false);
    }

    @GameTest(template = "empty", batch = "twohLimitBreaking")
    public static void armedLightningBreaksCreatureLimits(GameTestHelper helper) {
        exercise(helper, true, true);
    }

    private static void exercise(GameTestHelper helper, boolean armed, boolean lightning) {
        var fight = new Fight(helper, armed);
        for (Rule rule : new Rule[] { Rule.CAP, Rule.PHASE, Rule.CUT, Rule.PART, Rule.REFUSE,
                Rule.INVULNERABLE, Rule.BONUS }) {
            var body = fight.opponent(rule);
            float expected = switch (rule) {
                case CAP -> armed ? HIT : 3;
                case CUT -> armed ? HIT : HIT / 4;
                case PART -> armed ? HIT : HIT / 8;
                case BONUS -> HIT * 2;
                default -> armed ? HIT : 0;
            };
            boolean landed = lightning ? fight.lightning(body, HIT)
                    : fight.punch(body.plate == null ? body : body.plate, HIT);
            helper.assertTrue(landed == (expected > 0), rule + " result " + landed);
            helper.assertValueEqual(HEALTH - body.getHealth(), expected, rule + " damage");
            helper.assertTrue(body.seen != null && body.seen.is(TwohArmament.HEAVEN_TRUE) == armed,
                    rule + " wrong damage type");
            if (rule == Rule.CAP || rule == Rule.PHASE) {
                helper.assertTrue(body.bypass == armed, rule + " did not see the expected tag in hurt");
            }
            helper.assertTrue(!body.seen.is(DamageTypeTags.BYPASSES_INVULNERABILITY), rule + " leaked the bypass");
            if (body.plate != null) helper.assertValueEqual(body.plate.contacts, 1, "Plate contact count");
        }
        if (armed && !lightning) {
            var target = fight.opponent(Rule.PHASE);
            fight.user.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(10);
            fight.user.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(40);
            fight.user.attack(target);
            helper.assertTrue(target.bypass && target.seen.is(TwohArmament.HEAVEN_TRUE)
                    && target.seen.getDirectEntity() == fight.user && target.getHealth() == HEALTH - 10,
                    "The holder's melee reached the phase before the Armament conversion");
            helper.assertTrue(!target.throughPlate(target.damageSources().generic(), 10)
                    && target.getHealth() == HEALTH - 10, "A second equal hit escaped the native hurt cooldown");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohLimitBreaking")
    public static void armamentPreservesPhaseFloors(GameTestHelper helper) {
        var fight = new Fight(helper, true);
        var body = fight.opponent(Rule.FLOOR);
        body.setHealth(12);
        helper.assertTrue(fight.punch(body, HIT) && body.secondPhase, "Lethal hit skipped the next phase");
        helper.assertTrue(fight.punch(body, HIT), "Second phase rejected a fresh hit");
        helper.assertValueEqual(body.getHealth(), 64 - HIT, "Second phase damage");
        var executing = fight.opponent(Rule.FLOOR);
        executing.setHealth(8);
        helper.assertTrue(fight.lightning(executing, HIT) && executing.seen.is(TwohExecution.DAMAGE)
                && executing.secondPhase, "Execution overwrote a phase floor");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohLimitBreaking")
    public static void refusedExecutionProtectsRisingHealthScene(GameTestHelper helper) {
        var fight = new Fight(helper, true);
        var body = fight.opponent(Rule.REFUSE);
        body.setHealth(8);
        helper.assertTrue(fight.lightning(body, HIT) && body.seen.is(TwohExecution.DAMAGE)
                && body.isAlive() && body.getHealth() == 1, "A refused execution must leave one health");
        helper.assertTrue(!fight.punch(body, HIT) && body.getHealth() == 1, "Retried execution at one health");
        body.setHealth(8);
        helper.assertTrue(!fight.lightning(body, HIT) && body.seen.is(TwohExecution.DAMAGE) && body.getHealth() == 8,
                "A fresh execution interrupted a recovering creature");
        body.setHealth(32);
        helper.assertTrue(!fight.punch(body, HIT) && body.seen.is(TwohArmament.HEAVEN_TRUE) && !body.bypass
                && body.getHealth() == 32, "Rising health alone cleared the scene");
        body.acceptsHit = true;
        helper.assertTrue(fight.punch(body, 4) && body.getHealth() == 28, "The scene could not end on an accepted hit");
        body.acceptsHit = false;
        helper.assertTrue(fight.punch(body, 4) && body.bypass && body.getHealth() == 24,
                "An accepted hit did not return the creature to combat");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohLimitBreaking")
    public static void sleepingCreaturesKeepTheirDefences(GameTestHelper helper) {
        var fight = new Fight(helper, true);
        for (Rule rule : new Rule[] { Rule.PHASE, Rule.INVULNERABLE, Rule.REFUSE, Rule.CUT }) {
            var idle = new Opponent(helper.getLevel(), rule);
            boolean hit = fight.punch(idle, HIT);
            boolean accepts = rule == Rule.CUT;
            helper.assertTrue(!idle.bypass && hit == accepts, "Unprovoked creature lost its rule " + rule);
            helper.assertValueEqual(idle.getHealth(), accepts ? HEALTH - HIT : HEALTH, "Idle damage for " + rule);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohLimitBreaking")
    public static void armamentRespectsAnsweredRefusals(GameTestHelper helper) {
        var fight = new Fight(helper, true);
        var rebirth = fight.opponent(Rule.REFUSE);
        rebirth.setHealth(1);
        helper.assertTrue(!fight.punch(rebirth, HIT) && rebirth.getHealth() == 1, "Retried during rebirth");
        var ward = fight.opponent(Rule.RAISE_WARD);
        ward.setHealth(8);
        helper.assertTrue(!fight.punch(ward, HIT) && ward.seen.is(TwohExecution.DAMAGE)
                && ward.isInvulnerable() && ward.getHealth() == 8, "Retried after the creature raised its ward");
        var shield = fight.opponent(Rule.SHIELD);
        shield.setArrowCount(2);
        helper.assertTrue(!fight.punch(shield, HIT) && shield.getArrowCount() == 1 && shield.getHealth() == HEALTH,
                "Retried after a synced shield charge was spent");
        var mobile = fight.opponent(Rule.TELEPORT);
        var before = mobile.position();
        helper.assertTrue(!fight.punch(mobile, HIT) && mobile.position().equals(before.add(4, 0, 0))
                && mobile.getHealth() == HEALTH, "Retried after teleportation");
        var redirect = fight.opponent(Rule.FORWARD);
        var recipient = fight.opponent(Rule.CAP);
        recipient.setInvulnerable(true);
        redirect.forwardedTo = recipient;
        helper.assertTrue(!fight.punch(redirect, HIT) && recipient.seen == redirect.seen
                && redirect.getHealth() == HEALTH && recipient.getHealth() == HEALTH, "Retried after damage transfer");
        var multipart = fight.opponent(Rule.REFUSING_PART);
        helper.assertTrue(!fight.punch(multipart.plate, HIT) && multipart.plate.contacts == 1
                && multipart.getHealth() == HEALTH, "Retried a refusing plate on its body");
        var npc = new QuestGiver(helper.getLevel());
        TwohTestIsolation.of(helper).allow(npc);
        npc.setTarget(fight.user);
        helper.assertTrue(npc.getTarget() == fight.user && !fight.punch(npc, HIT) && !npc.bypass
                && npc.getHealth() == HEALTH, "Bypassed an NPC");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohLimitBreaking")
    public static void armamentRestoresCancelledPiglinHit(GameTestHelper helper) {
        var fight = new Fight(helper, true);
        var piglin = EntityType.PIGLIN.create(helper.getLevel());
        piglin.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, fight.foe);
        helper.assertTrue(piglin.getTarget() == fight.foe, "Piglin did not enter combat");
        var tamper = new TwohTrueDamageGameTests.DamageTamper(piglin);
        float before = piglin.getHealth();
        NeoForge.EVENT_BUS.register(tamper);
        try {
            helper.assertTrue(fight.punch(piglin, 6), "Armament did not reverse the incoming cancellation");
            helper.assertValueEqual(tamper.incoming, 1, "Expected exactly one incoming hit");
            helper.assertValueEqual(tamper.pre, 1, "Restored hit did not reach pre-absorption exactly once");
            helper.assertValueEqual(piglin.getHealth(), before - 6, "Cancelled Armament damage was not restored");
        } finally {
            NeoForge.EVENT_BUS.unregister(tamper);
            piglin.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohLimitBreaking")
    public static void armedPunchLeavesZombieTotemWorking(GameTestHelper helper) {
        var fight = new Fight(helper, true);
        var zombie = new Zombie(EntityType.ZOMBIE, helper.getLevel());
        zombie.setTarget(fight.foe);
        zombie.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        try {
            helper.assertTrue(fight.punch(zombie, 100), "Zombie rejected the hit");
            helper.assertTrue(zombie.isAlive() && zombie.getHealth() == 1 && zombie.getOffhandItem().isEmpty(),
                    "Armament suppressed the totem or never struck lethally");
        } finally {
            zombie.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohLimitBreaking")
    public static void offlineErosionHonoursStoredTeam(GameTestHelper helper) {
        var fight = new Fight(helper, true);
        var body = fight.opponent(Rule.PHASE);
        var level = helper.getLevel();
        var board = level.getScoreboard();
        String name = fight.user.getScoreboardName();
        var pulse = TwohTrueDamage.erosion(level, fight.user.getUUID(), name, null, HIT);
        var team = board.addPlayerTeam("erosion" + fight.user.getId());
        try {
            board.addPlayerToTeam(name, team);
            board.addPlayerToTeam(body.getScoreboardName(), team);
            // Exercise the core attribution check independently of the pulse's earlier permission check.
            helper.assertTrue(!LimitBreakingHits.hurt(body, pulse, HIT) && body.seen == pulse
                    && !body.bypass && body.getHealth() == HEALTH, "Offline ally received a bypass");
        } finally {
            board.removePlayerTeam(team);
        }
        helper.assertTrue(LimitBreakingHits.hurt(body, pulse, HIT) && body.bypass && body.getHealth() == HEALTH - HIT,
                "An offline enemy remained protected after leaving the team");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohLimitBreaking")
    public static void procLightningAndOfflineErosionPassPhase(GameTestHelper helper) {
        var fight = new Fight(helper, true);
        var body = fight.opponent(Rule.PHASE);
        var level = helper.getLevel();
        var bolt = TwohLightningBolt.create(level, body.position(), false);
        try {
            var source = TwohArmament.trueSource(level, bolt, fight.user);
            helper.assertTrue(TwohTrueDamage.skillHit(body, source, HIT), "Barrage bolt stopped at the phase");
            helper.assertValueEqual(body.getHealth(), HEALTH - HIT, "Barrage bolt damage");
        } finally {
            bolt.discard();
        }
        var eroded = fight.opponent(Rule.PHASE);
        eroded.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        eroded.setHealth(100);
        TwohErosion.apply(fight.user, eroded, fight.stand);
        helper.runAfterDelay(16, () -> {
            var instance = eroded.getEffect(TwohErosion.ERODED);
            helper.assertTrue(instance != null, "Erosion missing before pulse");
            instance.tick(eroded, () -> {});
            helper.assertTrue(TwohTrueDamage.isErosionPulse(eroded.seen) && eroded.seen.getEntity() == null
                    && TwohTrueDamage.owner(eroded.seen) == null, "An offline pulse lost its source semantics");
            helper.assertValueEqual(eroded.getHealth(), 99F, "Offline erosion pulse");
            helper.succeed();
        });
    }
}
