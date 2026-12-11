package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.state.KingCrimsonReflexErase;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState.EraseKind;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.powersystem.standpower.StandPower;

/**
 * The owner's rules of 2026-12-06 for King Crimson's two passive answers, the reflex (2 s, for stamina) and the last
 * chance (4 s, free, once in ten minutes): of the two, a killing hit takes the reflex first while it is unspent and
 * needs no low health; an attack that Over Heaven makes exempt from answers is answered by neither, whether or not it
 * would kill him (the owner revised the first reading, which withheld the answer from a lethal hit only); and both
 * count as the attack missing, so none of its debuffs lands and the harmful effects he already carried are cleared, not
 * held back for the end of the erase. Every hit is real damage on a real server player, read in the callback that deals
 * it. Over Heaven itself is not loaded in this module: its hit-answer exemption is stood in for by one registered here
 * for the creature the test names.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonPassiveAnswerRulesGameTests {
    private static final String REFLEX = KingCrimsonReflexErase.REFLEX;
    private static final String LAST_CHANCE = KingCrimsonReflexErase.LAST_CHANCE;

    private KingCrimsonPassiveAnswerRulesGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_answer_order")
    public static void aKillingHitTakesTheReflexFirstAndTheLastChanceAfterItWhateverHisHealth(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-answer-order");
        ServerPlayer player = scene.player;
        StandPower power = scene.power;
        float full = power.getMaxStamina();
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            helper.assertTrue(player.getHealth() == player.getMaxHealth() && !power.isAbilityOnCooldown(REFLEX)
                            && !power.isAbilityOnCooldown(LAST_CHANCE),
                    "Setup: he is not whole with both answers ready");
            boolean landed = scene.hit(1000.0F);
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(player);
            scene.rule(!landed && player.getHealth() == 20.0F && KingCrimsonEraseFixture.erasing(player)
                            && state.eraseKind() == EraseKind.REFLEX && state.eraseLengthTicks() == 40,
                    "a killing hit on a user at full health, with both answers ready, was not escaped by the reflex's"
                            + " erase of 40 ticks: landed " + landed + ", health " + player.getHealth() + ", " + scene.erase());
            scene.rule(Math.abs(power.getStamina() - (full - 300.0F)) < 1.0F
                            && power.getAbilityCooldown(REFLEX) == 600 && power.getAbilityCooldown(LAST_CHANCE) == 0,
                    "the answer cost " + (full - power.getStamina()) + " stamina (not 300), the reflex's cooldown is "
                            + power.getAbilityCooldown(REFLEX) + " (not 600) and the last chance's "
                            + power.getAbilityCooldown(LAST_CHANCE) + " (not 0: it was not the one used)");
        }));
        helper.runAfterDelay(52, () -> scene.fixture.guarded(() -> {
            scene.rule(scene.idle(), "the reflex's erase of 2 s still runs 50 ticks on");
            scene.restore();
            boolean landed = scene.hit(1000.0F);
            scene.rule(!landed && KingCrimsonEraseFixture.erasing(player)
                            && KingCrimsonEraseFixture.state(player).eraseKind() == EraseKind.LAST_CHANCE
                            && power.getAbilityCooldown(LAST_CHANCE) == 12000 && power.isAbilityOnCooldown(REFLEX),
                    "a second killing hit, with the reflex still waiting, was not escaped by the last chance: landed "
                            + landed + ", " + scene.erase() + ", its cooldown " + power.getAbilityCooldown(LAST_CHANCE));
            scene.finish("A killing hit takes the reflex first and the last chance after it");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_answer_edge")
    public static void aKillingHitBelowTheReflexsThresholdTakesTheReflexFirstToo(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-answer-edge");
        ServerPlayer player = scene.player;
        StandPower power = scene.power;
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            // 1.5 of 20 health is nearly dead, and a hit of 1.5 is under a tenth of his health yet it kills
            player.setHealth(1.5F);
            boolean landed = scene.hit(1.5F);
            scene.rule(!landed && player.getHealth() == 1.5F && KingCrimsonEraseFixture.erasing(player)
                            && KingCrimsonEraseFixture.state(player).eraseKind() == EraseKind.REFLEX
                            && power.getAbilityCooldown(REFLEX) == 600 && power.getAbilityCooldown(LAST_CHANCE) == 0,
                    "a hit that kills a nearly dead user though it is under the reflex's threshold was not escaped by"
                            + " the reflex, with the last chance kept: landed " + landed + ", " + scene.erase()
                            + ", the reflex's cooldown " + power.getAbilityCooldown(REFLEX) + ", the last chance's "
                            + power.getAbilityCooldown(LAST_CHANCE));
            scene.finish("A killing hit under the reflex's threshold");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_answer_exempt")
    public static void anAttackExemptFromAnswersIsNotAnsweredWhateverItWouldDoToHim(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-answer-exempt");
        ServerPlayer player = scene.player;
        StandPower power = scene.power;
        Cow attacker = scene.place(EntityType.COW.create(helper.getLevel()), 6.5D, 1.5D);
        Cow other = scene.place(EntityType.COW.create(helper.getLevel()), 6.5D, 3.5D);
        UUID exempt = attacker.getUUID();
        var registration = HitAnswerExemptions.register(KingCrimsonAddon.id("gametest_answer_exempt"),
                (victim, source) -> victim == player && source.getEntity() != null && exempt.equals(source.getEntity().getUUID()));
        scene.fixture.onClose(registration::close);
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            // the control: nearly dead, a small hit of nobody's in particular is answered by the last chance
            player.setHealth(2.0F);
            boolean control = scene.hit(0.5F);
            scene.rule(!control && KingCrimsonEraseFixture.erasing(player)
                            && KingCrimsonEraseFixture.state(player).eraseKind() == EraseKind.LAST_CHANCE,
                    "Setup: a small hit on a nearly dead user was not answered by the last chance: landed " + control
                            + ", " + scene.erase());
            scene.reset();

            // the same hit from the exempt one lands
            player.setHealth(2.0F);
            boolean small = scene.hitBy(attacker, 0.5F);
            scene.rule(small && player.getHealth() < 2.0F && player.getHealth() > 0.0F && scene.idle()
                            && !power.isAbilityOnCooldown(REFLEX) && !power.isAbilityOnCooldown(LAST_CHANCE),
                    "a small hit of the exempt attacker on a nearly dead user was answered: landed " + small + ", health "
                            + player.getHealth() + ", " + scene.erase() + ", the last chance's cooldown "
                            + power.getAbilityCooldown(LAST_CHANCE));
            scene.reset();

            // a killing hit of his, which a totem lets him live through, is answered by neither
            player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            scene.hitBy(attacker, 1000.0F);
            scene.rule(player.isAlive() && player.getOffhandItem().isEmpty() && scene.idle()
                            && !power.isAbilityOnCooldown(REFLEX) && !power.isAbilityOnCooldown(LAST_CHANCE),
                    "a killing hit of the exempt attacker was answered: alive " + player.isAlive() + ", totem left "
                            + player.getOffhandItem() + ", " + scene.erase() + ", the reflex's cooldown "
                            + power.getAbilityCooldown(REFLEX) + ", the last chance's " + power.getAbilityCooldown(LAST_CHANCE));
            scene.reset();

            // the owner's revision: nor does the reflex answer it, though it kills nobody here, a heavy hit at full health
            boolean heavy = scene.hitBy(attacker, 6.0F);
            scene.rule(heavy && player.getHealth() < player.getMaxHealth() && scene.idle()
                            && !power.isAbilityOnCooldown(REFLEX) && !power.isAbilityOnCooldown(LAST_CHANCE),
                    "a heavy hit of the exempt attacker that does not kill was answered: landed " + heavy + ", health "
                            + player.getHealth() + ", " + scene.erase() + ", the reflex's cooldown "
                            + power.getAbilityCooldown(REFLEX) + ", the last chance's " + power.getAbilityCooldown(LAST_CHANCE));
            scene.reset();

            // any other attacker's heavy hit that does not kill is the reflex's as ever
            boolean landed = scene.hitBy(other, 6.0F);
            scene.rule(!landed && player.getHealth() == player.getMaxHealth() && KingCrimsonEraseFixture.erasing(player)
                            && KingCrimsonEraseFixture.state(player).eraseKind() == EraseKind.REFLEX
                            && power.getAbilityCooldown(REFLEX) == 600 && power.getAbilityCooldown(LAST_CHANCE) == 0,
                    "a heavy hit of an attacker that is not exempt was not escaped by the reflex: landed " + landed
                            + ", health " + player.getHealth() + ", " + scene.erase());
            scene.finish("An attack exempt from answers");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 320, batch = "kc_answer_clean")
    public static void bothAnswersCountAsTheAttackMissingNoDebuffOfItLandsAndHisOwnAreCleared(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-answer-clean");
        ServerPlayer player = scene.player;
        StandPower power = scene.power;
        WitherSkeleton skeleton = scene.place(EntityType.WITHER_SKELETON.create(helper.getLevel()), 6.5D, 1.5D);
        skeleton.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6.0D);
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            // the control: with both answers spent the same blow lands, and its Wither with it
            power.setAbilityCooldown(REFLEX, 600);
            power.setAbilityCooldown(LAST_CHANCE, 12000);
            boolean control = scene.strike(skeleton);
            helper.assertTrue(control && player.hasEffect(MobEffects.WITHER) && player.getHealth() < player.getMaxHealth(),
                    "Setup: a wither skeleton's blow did not land with its Wither on a user whose answers are spent: landed "
                            + control + ", effects " + player.getActiveEffects());
            scene.reset();

            scene.carry();
            boolean landed = scene.strike(skeleton);
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(player);
            scene.rule(!landed && KingCrimsonEraseFixture.erasing(player) && state.eraseKind() == EraseKind.REFLEX,
                    "a blow of 6 that the reflex should answer landed or began no reflex erase: landed " + landed + ", "
                            + scene.erase());
            scene.rule(!player.hasEffect(MobEffects.WITHER), "the blow the reflex answered put its Wither on him");
            scene.rule(scene.noHarm(), "the reflex's erase left him harmful effects he carried: " + player.getActiveEffects());
            scene.rule(player.hasEffect(MobEffects.DAMAGE_BOOST), "the reflex cleared an effect that is no harm to him");
        }));
        helper.runAfterDelay(54, () -> scene.fixture.guarded(() -> {
            scene.rule(scene.idle(), "the reflex's erase of 2 s still runs 52 ticks on");
            scene.rule(scene.noHarm() && !player.hasEffect(MobEffects.WITHER),
                    "the end of the reflex's erase gave back what the answer cleared: " + player.getActiveEffects());
            scene.rule(player.hasEffect(MobEffects.DAMAGE_BOOST), "the end of the reflex's erase took a good effect from him");

            scene.reset();
            power.setAbilityCooldown(REFLEX, 600);
            scene.carry();
            skeleton.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1000.0D);
            boolean landed = scene.strike(skeleton);
            scene.rule(!landed && KingCrimsonEraseFixture.erasing(player)
                            && KingCrimsonEraseFixture.state(player).eraseKind() == EraseKind.LAST_CHANCE,
                    "a killing blow that the last chance should answer landed or began no last-chance erase: landed "
                            + landed + ", " + scene.erase());
            scene.rule(!player.hasEffect(MobEffects.WITHER) && scene.noHarm(),
                    "the last chance's erase left a harmful effect on him: " + player.getActiveEffects());
            scene.rule(player.hasEffect(MobEffects.DAMAGE_BOOST), "the last chance cleared an effect that is no harm to him");
        }));
        helper.runAfterDelay(146, () -> scene.fixture.guarded(() -> {
            scene.rule(scene.idle(), "the last chance's erase of 4 s still runs 92 ticks on");
            scene.rule(scene.noHarm() && !player.hasEffect(MobEffects.WITHER),
                    "the end of the last chance's erase gave back what the answer cleared: " + player.getActiveEffects());
            scene.finish("Both answers count as the attack missing");
        }));
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final KingCrimsonEraseFixture fixture;
        private final ServerPlayer player;
        private final StandPower power;
        private final List<String> broken = new ArrayList<>();

        private Scene(GameTestHelper helper, String name) {
            this.helper = helper;
            fixture = new KingCrimsonEraseFixture(helper);
            fixture.floor(12, 6);
            player = fixture.player(name, 2.5D, 2.0D, 1.5D);
            power = fixture.kingCrimson(player, 4);
            boolean on = KingCrimsonConfig.REFLEX_ERASE.get();
            fixture.onClose(() -> KingCrimsonConfig.REFLEX_ERASE.set(on));
            KingCrimsonConfig.REFLEX_ERASE.set(true);
        }

        /** Something that stays where it is put. */
        private <T extends Entity> T place(T entity, double x, double z) {
            helper.assertTrue(entity != null, "Setup: no such creature");
            if (entity instanceof Mob mob) {
                mob.setNoAi(true);
                mob.setPersistenceRequired();
            }
            entity.setPos(helper.absoluteVec(new Vec3(x, 2.0D, z)));
            helper.getLevel().addFreshEntity(entity);
            return fixture.track(entity);
        }

        /** A hit that armour and absorption take from, and that no difficulty scales. */
        private boolean hit(float amount) {
            player.invulnerableTime = 0;
            return player.hurt(player.damageSources().cactus(), amount);
        }

        /** The same hit with somebody behind it, as the damage event and the exemptions read it. */
        private boolean hitBy(Entity attacker, float amount) {
            player.invulnerableTime = 0;
            return player.hurt(new DamageSource(player.damageSources().cactus().typeHolder(), attacker), amount);
        }

        /** A creature's own melee blow: its damage, then what it puts on whom it hurt. */
        private boolean strike(WitherSkeleton skeleton) {
            player.invulnerableTime = 0;
            return skeleton.doHurtTarget(player);
        }

        /** Harmful effects he carried before the blow, and a good one that no answer clears. */
        private void carry() {
            player.addEffect(new MobEffectInstance(MobEffects.POISON, 2400, 0));
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 2400, 1));
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 2400, 0));
            helper.assertTrue(player.hasEffect(MobEffects.POISON) && player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "Setup: the harmful effects he was to carry did not take");
        }

        private boolean noHarm() {
            return !player.hasEffect(MobEffects.POISON) && !player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN);
        }

        private void restore() {
            player.setHealth(player.getMaxHealth());
            power.setStamina(power.getMaxStamina());
        }

        /** As at the start: no erase, both answers ready and unpaid for, nothing on him, nothing in his hands. */
        private void reset() {
            if (!KingCrimsonEraseFixture.state(player).isIdle()) {
                KingCrimsonTemporalStateService.terminate(player);
            }
            player.removeAllEffects();
            player.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            power.setAbilityCooldown(REFLEX, 0);
            power.setAbilityCooldown(LAST_CHANCE, 0);
            restore();
            player.invulnerableTime = 0;
        }

        private boolean idle() {
            return KingCrimsonEraseFixture.state(player).isIdle();
        }

        private String erase() {
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(player);
            return state.isIdle() ? "no erase" : "a " + state.eraseKind() + " erase of " + state.eraseLengthTicks() + " ticks";
        }

        private void rule(boolean holds, String broke) {
            if (!holds) {
                broken.add(broke);
            }
        }

        private void finish(String title) {
            fixture.guarded(() -> helper.assertTrue(broken.isEmpty(), title + ": " + String.join("; ", broken)));
            fixture.succeed();
        }
    }
}
