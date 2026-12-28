package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.GoldExperienceRequiemGameEvents;
import rotp.addons.ger.damage.GerDamageTypes;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility.StandEntityHeavyPunch;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility.StandEntityChargedHeavy;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerLimitBreakingGameTests {
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100;
    private static final float HIT = 16;
    private static final float EPS = 0.0001F;

    private GerLimitBreakingGameTests() {}

    // Expected loss from the ordinary Stand and Requiem, respectively, on the same base hit.
    private enum Rule {
        CAP(2, HIT), PHASE(0, HIT), CUT(4, HIT), PART(2, HIT), REFUSE(0, HIT), INVULNERABLE(0, HIT),
        REJECT_PART(0, 0), ONE_HEALTH(0, 0), AMPLIFY(20, 20), ARMOUR(14.72F, 14.72F), FLOOR(0, 0);

        final float ordinary;
        final float requiem;

        Rule(float ordinary, float requiem) {
            this.ordinary = ordinary;
            this.requiem = requiem;
        }
    }

    // Keep a vanilla type so that the creature has none of the add-ons' own power rules.
    private static final class Creature extends Cow implements Enemy {
        final Rule rule;
        int attempts;
        boolean secondPhase;
        boolean refusing;
        float offered;
        DamageSource source;

        Creature(Level level, Rule rule) {
            super(EntityType.COW, level);
            this.rule = rule;
            setNoAi(true);
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(128);
            if (rule == Rule.ARMOUR) getAttribute(Attributes.ARMOR).setBaseValue(10);
            setHealth(rule == Rule.ONE_HEALTH ? 1 : rule == Rule.FLOOR ? 8 : 128);
            skipDropExperience();
        }

        @Override protected boolean shouldDropLoot() { return false; }

        @Override
        public boolean isInvulnerableTo(DamageSource hit) {
            return rule == Rule.INVULNERABLE || super.isInvulnerableTo(hit);
        }

        @Override
        public boolean hurt(DamageSource hit, float amount) {
            attempts++;
            source = hit;
            offered = amount;
            switch (rule) {
                case CAP -> {
                    if (!hit.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) amount = Math.min(amount, 2);
                }
                case PHASE -> {
                    if (!hit.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
                }
                case CUT -> amount *= 0.25F;
                case REFUSE, ONE_HEALTH -> { return false; }
                case AMPLIFY -> amount *= 1.25F;
                case FLOOR -> {
                    if (secondPhase && refusing) return false;
                    if (!secondPhase) amount = Math.min(amount, getHealth() - 0.001F);
                }
                default -> {}
            }
            boolean landed = super.hurt(hit, amount);
            if (rule == Rule.FLOOR && !secondPhase && landed && isAlive() && getHealth() <= 0.002F) {
                secondPhase = true;
                if (!refusing) setHealth(64);
            }
            return landed;
        }
    }

    private static final class Shell extends PartEntity<Creature> {
        int attempts;
        DamageSource source;

        Shell(Creature parent) {
            super(parent);
            setPos(parent.position());
        }

        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
        @Override protected void readAdditionalSaveData(CompoundTag tag) {}
        @Override protected void addAdditionalSaveData(CompoundTag tag) {}

        @Override
        public boolean hurt(DamageSource hit, float amount) {
            attempts++;
            source = hit;
            return getParent().rule != Rule.REJECT_PART && getParent().hurt(hit, amount / 8);
        }
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_creature_punch")
    public static void requiemPunchPassesCreatureRules(GameTestHelper helper) {
        strikes(helper, false);
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_creature_melee")
    public static void holderMeleePassesCreatureRules(GameTestHelper helper) {
        strikes(helper, true);
    }

    private static void strikes(GameTestHelper helper, boolean melee) {
        new Sequence(helper, melee ? "creature/melee" : "creature/punch", 80) {
            @Override
            boolean step() {
                Actor ger = scene.actor();
                Actor ordinary = scene.standUser(scene.origin.add(1, 0, 0), 0, ModStands.STAR_PLATINUM.get(), true);
                Consumer<Entity> control = punch(scene, ordinary, "punch");
                Consumer<Entity> attack = melee ? fist(scene, ger) : punch(scene, ger, "ger_stand_punch");
                List<String> failures = new ArrayList<>();
                for (Rule rule : Rule.values()) {
                    exercise(scene, ordinary, control, rule, false, false, failures);
                    exercise(scene, ger, attack, rule, true, melee, failures);
                }
                helper.assertTrue(failures.isEmpty(), scene.id + " " + failures);
                return true;
            }
        }.start();
    }

    private static Consumer<Entity> fist(GerMeleeGameTestScene scene, Actor ger) {
        // The empty hand is fully charged at the half tick sampled by Player.attack.
        ger.user().getAttribute(Attributes.ATTACK_SPEED).setBaseValue(40);
        ger.user().getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(HIT);
        scene.premise(ger.user().getAttackStrengthScale(0.5F) == 1
                && ger.user().getAttributeValue(Attributes.ATTACK_DAMAGE) == HIT, "charged fist");
        return ger.user()::attack;
    }

    private static Creature foe(GerMeleeGameTestScene scene, Actor actor, Rule rule) {
        Creature body = scene.add(new Creature(scene.level, rule), scene.origin.add(0, 0, 1.5));
        body.setTarget(actor.user());
        scene.premise(body.getTarget() == actor.user(), "creature is fighting the attacker");
        return body;
    }

    private static Consumer<Entity> punch(GerMeleeGameTestScene scene, Actor actor, String name) {
        var ability = (EntityActionType) actor.power().getAbility(name);
        var action = ability.initActionOnAbilityUse(scene.level, actor.user(), actor.stand(), null);
        LivingComponentAction.getComponent(actor.stand()).setAction(action, actor.user(), SyncType.NO_SYNC);
        return contact -> EntityActionInstance.standEntityAttack(
                actor.stand(), contact, action.makePunchDamageSource(), HIT);
    }

    private static void exercise(GerMeleeGameTestScene scene, Actor actor, Consumer<Entity> attack, Rule rule,
            boolean requiem, boolean melee, List<String> failures) {
        Creature body = foe(scene, actor, rule);
        Shell shell = rule == Rule.PART || rule == Rule.REJECT_PART ? new Shell(body) : null;
        Entity contact = shell == null ? body : shell;
        float before = body.getHealth();
        attack.accept(contact);
        DamageSource hit = shell == null ? body.source : shell.source;
        boolean correctSource = hit != null && hit.getDirectEntity() == (melee ? actor.user() : actor.stand())
                && hit.is(melee ? DamageTypes.PLAYER_ATTACK : requiem ? GerDamageTypes.REQUIEM_ATTACK
                        : ModDamageTypes.STAND_ATTACK);
        int calls = rule == Rule.REJECT_PART ? 0 : 1;
        float expected = requiem ? rule.requiem : rule.ordinary;
        if (rule == Rule.FLOOR && body.secondPhase && body.getHealth() == 64) {
            body.invulnerableTime = 0;
            before = 64;
            attack.accept(contact);
            calls = 2;
            expected = HIT;
        }
        float loss = before - body.getHealth();
        if (!correctSource || body.attempts != calls || (shell != null && shell.attempts != 1)
                || (rule == Rule.FLOOR && calls != 2) || Math.abs(loss - expected) > EPS) {
            failures.add((requiem ? "GER " : "ordinary ") + rule + " loss=" + loss + "/" + expected
                    + " body calls=" + body.attempts + "/" + calls + " source=" + hit);
        }
        if (melee && rule == Rule.PART && (body.hurt(scene.level.damageSources().generic(), HIT)
                || body.getHealth() != before - HIT)) {
            failures.add("Immediate generic relay repeated the holder's hit");
        }
        body.discard();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_cancelled_hits")
    public static void cancelledRequiemAndHolderHitsStayCancelled(GameTestHelper helper) {
        new Sequence(helper, "creature/cancelled", 80) {
            @Override
            boolean step() {
                Actor ger = scene.actor();
                Creature melee = foe(scene, ger, Rule.CUT);
                Creature stand = foe(scene, ger, Rule.CUT);
                List<LivingIncomingDamageEvent> seen = new ArrayList<>();
                Consumer<LivingIncomingDamageEvent> cancel = event -> {
                    if (event.getEntity() == melee || event.getEntity() == stand) {
                        seen.add(event);
                        event.setCanceled(true);
                    }
                };
                NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, true, LivingIncomingDamageEvent.class, cancel);
                scene.onClose(() -> NeoForge.EVENT_BUS.unregister(cancel));
                fist(scene, ger).accept(melee);
                punch(scene, ger, "ger_stand_punch").accept(stand);
                helper.assertTrue(seen.size() == 2 && seen.get(0).getSource() == melee.source
                                && seen.get(1).getSource() == stand.source
                                && melee.source.is(DamageTypes.PLAYER_ATTACK) && stand.source.is(GerDamageTypes.REQUIEM_ATTACK)
                                && seen.stream().allMatch(LivingIncomingDamageEvent::isCanceled)
                                && melee.getHealth() == 128 && stand.getHealth() == 128
                                && melee.attempts == 1 && stand.attempts == 1,
                        scene.id + " events=" + seen.size() + " health=" + melee.getHealth() + "/" + stand.getHealth());
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_barrage_rebirth")
    public static void barrageSpansTheRiseIntoPhaseTwo(GameTestHelper helper) {
        new Sequence(helper, "creature/barrage-rebirth", 80) {
            private Actor ger;
            private Creature body;
            private int seen;
            private float beforeBlock;

            @Override
            boolean step() {
                if (tick == 1) {
                    ger = scene.actor();
                    body = foe(scene, ger, Rule.FLOOR);
                    body.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
                    body.setHealth(2);
                    body.refusing = true;
                    return false;
                }
                if (tick == 2) {
                    scene.pressAction(ger, body, "ger_stand_barrage", "ger_stand_barrage",
                            InputMethod.HOLD, GerMeleeGameTestScene.LMB);
                }
                if (body.attempts == seen) return false;
                seen++;
                scene.premise(body.attempts == seen && body.source.is(GerDamageTypes.REQUIEM_ATTACK)
                                && body.source.getDirectEntity() == ger.stand()
                                && body.source instanceof DamageSourceModified modified
                                && modified.jojo_ripples$barrageHitsCount() > 0 && body.offered > 2,
                        "one real barrage hit, lethal against the initial 2 health");
                float health = body.getHealth();
                switch (seen) {
                    case 1 -> {
                        helper.assertTrue(body.secondPhase && body.isAlive() && health <= 0.002F,
                                "The first hit skipped the phase floor: " + health);
                        // Recover between hits. The creature changes nothing inside either refusal.
                        body.setHealth(8);
                    }
                    case 2 -> {
                        helper.assertTrue(health == 8, "The barrage hit during the rise at 8 health: " + health);
                        body.setHealth(32);
                    }
                    case 3 -> {
                        helper.assertTrue(health == 32, "The barrage hit during the rise at 32 health: " + health);
                        body.refusing = false;
                    }
                    case 4 -> {
                        helper.assertTrue(Math.abs(32 - health - body.offered) < EPS,
                                "The creature accepted the next hit of phase two: " + health);
                        beforeBlock = health;
                        // After a hit was accepted above 1, a plain block gives way again.
                        body.refusing = true;
                    }
                    case 5 -> {
                        AbilityInput.keyRelease(GerMeleeGameTestScene.LMB, ger.user());
                        helper.assertTrue(Math.abs(beforeBlock - health - body.offered) < EPS,
                                "Phase two kept the protection after accepting a hit: " + health);
                        return true;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_death_loop_amount")
    public static void deathLoopRecoversTheRekillAmount(GameTestHelper helper) {
        new Sequence(helper, "creature/death-loop", 80) {
            private Actor ger;
            private Creature body;
            private final List<Float> amounts = new ArrayList<>();

            @Override
            boolean step() {
                if (tick == 1) {
                    ger = scene.actor();
                    body = foe(scene, ger, Rule.CUT);
                    body.setHealth(32);
                    scene.listen(LivingIncomingDamageEvent.class, event -> {
                        if (event.getEntity() == body && event.getSource().is(GerDamageTypes.DEATH_LOOP)
                                && !event.isCanceled()) amounts.add(event.getAmount());
                    });
                    GoldExperienceRequiemGameEvents.armUndieLoop(body, ger.user());
                    GoldExperienceRequiemAddon.livingState(body).recordUndieRevival(1);
                    return false;
                }
                if (body.attempts == 0) return false;
                // A direct fallback also puts the victim in the dying state. Only the event proves what landed.
                helper.assertTrue(body.attempts == 1 && body.offered == 32 && amounts.equals(List.of(32.0F))
                                && body.source.getEntity() == ger.user() && body.source.getDirectEntity() == ger.stand()
                                && GoldExperienceRequiemAddon.livingState(body).inUndieDeath(),
                        scene.id + " offered=" + body.offered + " incoming=" + amounts);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_block_blast")
    public static void heavyBlockBlastUsesRequiemExplosion(GameTestHelper helper) {
        blast(helper, false);
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_charged_block_blast")
    public static void chargedBlockBlastUsesRequiemExplosion(GameTestHelper helper) {
        blast(helper, true);
    }

    // Only the selected block is fixed. Both actions create and detonate their own explosion.
    private static void blast(GameTestHelper helper, boolean charged) {
        new Sequence(helper, charged ? "blast/charged" : "blast/heavy", 80) {
            @Override
            boolean step() {
                Actor ger = scene.actor();
                var cow = scene.cow(scene.origin.add(1.6, 0, 1.5));
                BlockPos pos = BlockPos.containing(scene.origin.add(0, 1, 2));
                var previous = scene.level.getBlockState(pos);
                scene.premise(previous.isAir(), "the test block is clear");
                scene.onClose(() -> scene.level.setBlock(pos, previous, Block.UPDATE_CLIENTS));
                scene.level.setBlock(pos, Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                ActionTarget block = new ActionTarget(pos, Direction.NORTH);
                var slot = LivingComponentAction.getComponent(ger.stand());
                float expected;
                if (charged) {
                    var action = new StandEntityChargedHeavy((EntityActionType) ger.power().getAbility("heavy_charged")) {
                        @Override protected ActionTarget getPerformTarget(StandEntity stand) { return block; }
                    };
                    slot.setAction(action, ger.user(), SyncType.NO_SYNC);
                    action.actionPerformEnd();
                    expected = Math.max(GerBasicMovesGameTests.CHARGED_BY_POWER,
                            GerBasicMovesGameTests.CHARGED_BY_BARRAGE) * 0.5F;
                } else {
                    var action = new StandEntityHeavyPunch((EntityActionType) ger.power().getAbility("ger_stand_heavy_punch")) {
                        @Override protected ActionTarget getPunchTarget(StandEntity stand) { return block; }
                    };
                    slot.setAction(action, ger.user(), SyncType.NO_SYNC);
                    action.actionPerformStart();
                    expected = GerBasicMovesGameTests.HEAVY * 0.4F;
                }
                helper.assertTrue(cow.hurts.size() == 1, scene.id + " blast hits " + cow.hurts);
                DamageSource hit = cow.sources.get(0);
                float loss = 200 - cow.getHealth();
                helper.assertTrue(hit.is(GerDamageTypes.REQUIEM_EXPLOSION) && hit.is(DamageTypeTags.IS_EXPLOSION)
                                && hit.getDirectEntity() == ger.stand() && hit.getEntity() == ger.stand()
                                && hit instanceof DamageSourceModified modified
                                && modified.jojo_ripples$standPower() == ger.power()
                                && Math.abs(cow.hurts.get(0).amount() - expected) < EPS && Math.abs(loss - expected) < EPS,
                        scene.id + " type=" + hit.typeHolder().getRegisteredName() + " hits=" + cow.hurts
                                + " loss=" + loss + "/" + expected);
                return true;
            }
        }.start();
    }
}
