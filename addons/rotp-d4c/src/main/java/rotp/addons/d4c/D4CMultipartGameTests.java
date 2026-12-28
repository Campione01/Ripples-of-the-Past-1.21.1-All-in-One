package rotp.addons.d4c;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.entity.D4CSummonKickEntity;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CMultipartGameTests {
    private D4CMultipartGameTests() {}

    @GameTest(template = "empty", batch = "d4cMultipartRapid", timeoutTicks = 100 + GameTestChunkTickets.WAIT_TICKS)
    public static void rapidPunchHitsDragonHead(GameTestHelper helper) {
        exercise(helper, "d4c_rapid_punch", true);
    }

    @GameTest(template = "empty", batch = "d4cMultipartChop", timeoutTicks = 100 + GameTestChunkTickets.WAIT_TICKS)
    public static void handChopHitsDragonTail(GameTestHelper helper) {
        exercise(helper, "d4c_hand_chop", false);
    }

    @GameTest(template = "empty", batch = "d4cMultipartLostChop", timeoutTicks = 100 + GameTestChunkTickets.WAIT_TICKS)
    public static void handChopDoesNotChargeForLostDragonTail(GameTestHelper helper) {
        exercise(helper, "d4c_hand_chop", false, true);
    }

    @GameTest(template = "empty", batch = "d4cMultipartKick", timeoutTicks = 100 + GameTestChunkTickets.WAIT_TICKS)
    public static void summonKickKeepsDragonTail(GameTestHelper helper) {
        exercise(helper, "summon_kick", false);
    }

    @GameTest(template = "empty", batch = "d4cMultipartPick", timeoutTicks = 100 + GameTestChunkTickets.WAIT_TICKS)
    public static void pullAndMarkPickDragonTail(GameTestHelper helper) {
        exercise(helper, "pick", false);
    }

    private static void exercise(GameTestHelper helper, String move, boolean head) {
        exercise(helper, move, head, false);
    }

    private static void exercise(GameTestHelper helper, String move, boolean head, boolean loseTail) {
        GameTestChunkTickets.forTest(helper).coverAround(helper.absolutePos(BlockPos.ZERO), 16)
                .whenTicking(() -> {}, h -> strike(h, move, head, loseTail));
    }

    private static void strike(GameTestHelper helper, String move, boolean head, boolean loseTail) {
        boolean kick = move.equals("summon_kick");
        try (D4CGameTestScene scene = new D4CGameTestScene(helper, "d4c-parts", kick, new Vec3(0, 10, 0))) {
            ObservedDragon dragon = new ObservedDragon(helper.getLevel());
            scene.spawned.add(dragon);
            dragon.setPos(scene.owner.position().add(0, 0, 14));
            helper.assertTrue(helper.getLevel().addFreshEntity(dragon), "Could not add the dragon");
            for (EnderDragonPart part : dragon.getSubEntities()) {
                part.setPos(dragon.position());
            }
            EnderDragonPart contact = head ? dragon.head : dragon.getSubEntities()[3];
            contact.setPos(scene.owner.getEyePosition().add(0, -0.5, 2.5));
            if (kick) {
                D4CAddon.D4C.get().forceUnsummon(scene.owner, scene.power);
                helper.assertTrue(scene.power.getSummonedStandEntity() == null, "D4C is still out before the kick");
            }
            ActionTarget pick = new ActionTarget(contact);
            LivingComponentAction owner = LivingComponentAction.getComponent(scene.owner);
            owner.setUserAimFromClient(fromWire(pick));
            helper.assertTrue(owner.entityAim.isClientEntityMissing(), "The part resolved as an ordinary entity");
            if (move.equals("pick")) {
                scene.stand.setPos(scene.owner.position().add(-2, 0, 0));
                boolean pull = D4CPhase2BService.findPullInTarget(scene.owner) == dragon;
                boolean mark = D4CPhase2BService.findLookTarget(scene.owner, 4, false) == dragon;
                helper.assertTrue(pull && mark, "Lost dragon tail on pull=" + pull + ", mark=" + mark);
                contact.setPos(dragon.position());
                helper.assertTrue(D4CPhase2BService.findPullInTarget(scene.owner) == null
                                && D4CPhase2BService.findLookTarget(scene.owner, 4, false) == null,
                        "A distant dragon remained in reach after its tail moved away");
                helper.succeed();
                return;
            }
            float before = dragon.getHealth();
            if (kick) {
                scene.power.tick();
                var ability = scene.power.getAbility(move);
                helper.assertTrue(AbilityInput.withConditionCheck(ability, scene.owner),
                        "The unsummoned kick refused the tail under the crosshair");
                float stamina = scene.power.getStamina();
                short key = 322;
                try {
                    AbilityInput.keyPress(key, ability, scene.owner, new FriendlyByteBuf(Unpooled.EMPTY_BUFFER),
                            InputMethod.CLICK, 0, BufferingState.clickOnly(), ability.getAbilityId());
                }
                finally {
                    AbilityInput.keyRelease(key, scene.owner);
                }
                var kicks = scene.around(D4CSummonKickEntity.class);
                scene.spawned.addAll(kicks);
                helper.assertTrue(scene.power.getSummonedStandEntity() == null && kicks.size() == 1,
                        "Expected one kick without summoning D4C, got " + kicks.size());
                helper.assertTrue(stamina - scene.power.getStamina() == StandAbilityStamina.effectiveCost(scene.power, 250),
                        "The kick did not pay once");
                owner.setUserAimFromClient(ActionTarget.EMPTY);
                D4CSummonKickEntity phantom = kicks.getFirst();
                for (int i = 0; i < 25 && !phantom.isRemoved(); i++) {
                    phantom.tick();
                }
                // A mob attack does not bypass the dragon's native damage restriction.
                helper.assertTrue(dragon.getHealth() == before, "The phantom bypassed dragon immunity");
            }
            else {
                LivingComponentAction slot = LivingComponentAction.getComponent(scene.stand);
                ActionTarget sent = StandEntityPunchAbility.clientStandAim(scene.stand, scene.owner, scene.owner, pick);
                slot.entityAim.setTargetFromClient(fromWire(sent), helper.getLevel());
                helper.assertTrue(scene.click(move, (short) 323), move + " did not start " + scene.keys());
                var action = scene.stand.getCurStandAction();
                helper.assertTrue(action.getPhase() == ActionPhase.WINDUP
                                && action.getTaskTarget(helper.getLevel()).getEntity() == contact,
                        move + " did not keep the client's " + contact.name + " at the press");
                scene.stand.updatePosition(scene.owner);
                // Looking away during windup must not turn a lost press into a successful fresh ray.
                scene.owner.setYRot(180);
                scene.owner.setYHeadRot(180);
                owner.setUserAimFromClient(ActionTarget.EMPTY);
                slot.entityAim.setTargetFromClient(ActionTarget.EMPTY, helper.getLevel());
                float stamina = scene.power.getStamina();
                if (loseTail) {
                    contact.setPos(dragon.position());
                }
                for (int i = 0; i < 30 && dragon.parts == 0 && dragon.direct == 0 && !action.isOver(); i++) {
                    if (!loseTail) {
                        helper.assertTrue(action.getTaskTarget(helper.getLevel()).getEntity() == contact,
                                move + " lost the pressed part before contact at tick " + i);
                    }
                    slot.tick();
                }
                if (loseTail) {
                    helper.assertTrue((action.isOver() || action.getPhase() == ActionPhase.RECOVERY)
                                    && dragon.parts == 0 && dragon.direct == 0 && dragon.getHealth() == before
                                    && scene.power.getStamina() == stamina,
                            "Lost dragon tail still hit or charged " + (stamina - scene.power.getStamina()));
                    helper.succeed();
                    return;
                }
                helper.assertTrue(dragon.getHealth() < before, move + " did no damage");
                float cost = head ? D4CPhase2BSpec.RAPID_STAMINA : 50;
                helper.assertTrue(stamina - scene.power.getStamina() == StandAbilityStamina.effectiveCost(scene.power, cost),
                        move + " did not pay once at contact");
            }
            // The rapid opening strike and the first even-tick strike both land on tick zero.
            int expected = move.equals("d4c_rapid_punch") ? 2 : 1;
            helper.assertTrue(dragon.parts == expected && dragon.last == contact && dragon.direct == 0,
                    move + " expected " + expected + " hits on " + contact.name + ", got " + dragon.parts
                            + " part calls, last " + dragon.last + ", direct calls " + dragon.direct);
        }
        helper.succeed();
    }

    private static ActionTarget fromWire(ActionTarget sent) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.encode(buffer, sent);
            return ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.decode(buffer);
        }
        finally {
            buffer.release();
        }
    }

    // Count both entries since vanilla direct damage delegates to the body part.
    private static final class ObservedDragon extends EnderDragon {
        int direct;
        int parts;
        EnderDragonPart last;

        ObservedDragon(Level level) {
            super(EntityType.ENDER_DRAGON, level);
        }

        @Override
        public boolean hurt(EnderDragonPart part, DamageSource source, float amount) {
            parts++;
            last = part;
            return super.hurt(part, source, amount);
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            direct++;
            return super.hurt(source, amount);
        }
    }
}
