package rotp.addons.twoh.overwrite.taken;

import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites;
import rotp.addons.twoh.overwrite.taken.TakenHitGameTests.Body;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.effect.StandEffectsTarget;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.util.functions.DamageUtil;
import top.theillusivec4.curios.api.CuriosApi;

/** What comes back with a blow: gear, effects, place and the states a Stand began. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TakenHitReturnGameTests {
    private static final String BATCH = TakenHitGameTests.BATCH;

    private TakenHitReturnGameTests() {}

    private static ItemStack chestplate(Body victim, int damage) {
        var piece = new ItemStack(Items.IRON_CHESTPLATE);
        piece.setDamageValue(damage);
        victim.setItemSlot(EquipmentSlot.CHEST, piece);
        return piece;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenWearReturnsToTheSamePieceWhereverItWent(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            var worn = chestplate(victim, 50);
            victim.hitBy(foe);
            helper.assertTrue(worn.getDamageValue() > 50, "The blow did not wear the piece");
            // A menu moves a piece as another object. Since then it was enchanted and used.
            var moved = worn.copy();
            victim.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            moved.enchant(victim.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.PROTECTION), 1);
            moved.setDamageValue(moved.getDamageValue() + 3);
            victim.getInventory().setItem(20, moved);
            var twin = new ItemStack(Items.IRON_CHESTPLATE);
            twin.setDamageValue(80);
            victim.getInventory().setItem(21, twin);
            victim.pass(5);
            helper.assertFalse(TakenHits.undo(victim).orElseThrow().gearLeft(), "The piece in the inventory was not found");
            helper.assertValueEqual(moved.getDamageValue(), 53, "Wear of the moved piece without the blow's");
            helper.assertValueEqual(twin.getDamageValue(), 80, "Wear of another piece of the same kind");
            helper.assertValueEqual(PieceMark.of(moved), 0, "Number left on the piece");

            victim.getInventory().setItem(20, ItemStack.EMPTY);
            worn = chestplate(victim, 10);
            victim.hitBy(foe);
            var lying = victim.drop(worn.copy(), false);
            victim.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            helper.assertFalse(TakenHits.undo(victim).orElseThrow().gearLeft(), "The dropped piece was not found");
            helper.assertValueEqual(lying.getItem().getDamageValue(), 10, "Wear of the dropped piece");
            lying.discard();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenWearOfADoubledOrLostPieceStays(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            var worn = chestplate(victim, 50);
            victim.hitBy(foe);
            int damage = worn.getDamageValue();
            var twin = worn.copy();
            victim.getInventory().setItem(20, twin);
            helper.assertTrue(TakenHits.undo(victim).orElseThrow().gearLeft(), "Nobody was told that the wear stays");
            helper.assertTrue(worn.getDamageValue() == damage && twin.getDamageValue() == damage, "A doubled piece got wear back");
            victim.getInventory().setItem(20, ItemStack.EMPTY);

            float full = victim.getHealth();
            worn = chestplate(victim, 50);
            victim.hitBy(foe);
            victim.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            helper.assertTrue(TakenHits.undo(victim).orElseThrow().gearLeft(), "Nobody was told that the piece is gone");
            TakenHitGameTests.same(helper, victim.getHealth(), full, "Health although the piece is gone");
            helper.assertTrue(victim.getItemBySlot(EquipmentSlot.CHEST).isEmpty() && victim.getInventory().getItem(20).isEmpty(),
                    "A lost piece came back as a new one");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBrokenPieceComesBackAsItWas(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            for (boolean replaced : new boolean[] {false, true}) {
                var worn = chestplate(victim, 0);
                worn.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
                int last = worn.getMaxDamage() - 1;
                worn.setDamageValue(last);
                victim.hitBy(foe);
                helper.assertTrue(victim.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "The piece did not break");
                if (replaced) chestplate(victim, 7);
                TakenHits.undo(victim).orElseThrow();
                var back = replaced ? victim.getInventory().getItem(0) : victim.getItemBySlot(EquipmentSlot.CHEST);
                helper.assertTrue(back.is(Items.IRON_CHESTPLATE) && back.getDamageValue() == last && back.getHoverName().getString().equals("Mine")
                        && PieceMark.of(back) == 0, "Broken piece, replaced " + replaced + ": " + back);
                if (replaced) helper.assertValueEqual(victim.getItemBySlot(EquipmentSlot.CHEST).getDamageValue(), 7, "The new piece");
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenShieldWearIsOfferedButNotBeforeLostPoints(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            float taken = victim.hitBy(foe);
            victim.pass(20);
            var shield = new ItemStack(Items.SHIELD);
            victim.setItemInHand(InteractionHand.OFF_HAND, shield);
            victim.setYHeadRot(0);
            victim.startUsingItem(InteractionHand.OFF_HAND);
            victim.live(6);
            helper.assertTrue(victim.isBlocking(), "The shield is not up");
            victim.invulnerableTime = 0;
            float before = victim.getHealth();
            foe.doHurtTarget(victim);
            victim.pass(1);
            helper.assertTrue(victim.getHealth() == before && shield.getDamageValue() > 0, "The shield did not block");
            TakenHitGameTests.same(helper, victim.offered().taken(), taken, "Points of the blow before the blocked one");
            TakenHits.undo(victim).orElseThrow();
            TakenHitGameTests.same(helper, victim.offered().taken(), 0, "Points of the blocked blow");
            TakenHits.undo(victim).orElseThrow();
            helper.assertValueEqual(shield.getDamageValue(), 0, "Wear of the shield");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenTotemComesBackWithoutWhatItGave(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            victim.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            victim.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 400, 1));
            victim.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 400, 0));
            victim.setAbsorptionAmount(1);
            victim.setHealth(3);
            victim.pass(20);
            victim.invulnerableTime = 0;
            victim.foe("First").doHurtTarget(victim);
            victim.pass(1);
            helper.assertTrue(victim.getHealth() == 1 && victim.getOffhandItem().isEmpty() && victim.hasEffect(MobEffects.REGENERATION)
                    && !victim.hasEffect(MobEffects.DIG_SPEED), "The totem was not used");
            victim.live(4);
            TakenHitGameTests.same(helper, victim.getAbsorptionAmount(), 8, "Golden hearts of the totem");
            TakenHits.undo(victim).orElseThrow();
            helper.assertTrue(victim.getOffhandItem().is(Items.TOTEM_OF_UNDYING) && victim.getOffhandItem().getCount() == 1, "The totem is gone");
            helper.assertTrue(!victim.hasEffect(MobEffects.REGENERATION) && !victim.hasEffect(MobEffects.FIRE_RESISTANCE),
                    "The totem is back and its gifts stay");
            TakenHitGameTests.same(helper, victim.getHealth(), 3, "Health before the deadly blow");
            TakenHitGameTests.same(helper, victim.getAbsorptionAmount(), 1, "Golden hearts before the deadly blow");
            var haste = victim.getEffect(MobEffects.DIG_SPEED);
            helper.assertTrue(haste != null && haste.getAmplifier() == 1 && haste.getDuration() < 400 && haste.getDuration() > 390,
                    "The effect that the totem took away: " + haste);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenGoldenHeartsComeBackWithTheirEffect(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            float full = victim.getHealth();
            victim.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 400, 0));
            victim.pass(1);
            TakenHitGameTests.same(helper, victim.getAbsorptionAmount(), 4, "Golden hearts at first");
            float taken = victim.hitBy(foe);
            victim.live(5);
            helper.assertTrue(victim.getAbsorptionAmount() == 0 && !victim.hasEffect(MobEffects.ABSORPTION), "The effect outlived its last heart");
            TakenHitGameTests.same(helper, victim.offered().back(), taken, "Points on offer");
            TakenHitGameTests.same(helper, TakenHits.undo(victim).orElseThrow().points(), taken, "Points that came back");
            victim.live(2);
            var gold = victim.getEffect(MobEffects.ABSORPTION);
            helper.assertTrue(gold != null && gold.getDuration() < 400 && gold.getDuration() > 385, "Effect behind the golden hearts: " + gold);
            TakenHitGameTests.same(helper, victim.getAbsorptionAmount(), 4, "Golden hearts after the write");
            TakenHitGameTests.same(helper, victim.getHealth(), full, "Health after the write");

            victim.removeAllEffects();
            victim.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 10, 1));
            victim.pass(1);
            victim.hitBy(foe);
            helper.assertTrue(victim.getHealth() == full && victim.getAbsorptionAmount() > 0, "Golden hearts did not take the blow");
            victim.live(12);
            helper.assertTrue(TakenHits.offer(victim).isEmpty() && TakenHits.undo(victim).isEmpty() && victim.getAbsorptionAmount() == 0,
                    "Golden hearts whose time is over are on offer");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenPointsAreOnlyThoseTheBodyCanHold(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            victim.body(40);
            victim.hitBy(victim.foe("First"));
            victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(38);
            victim.pass(1);
            var view = victim.offered();
            TakenHitGameTests.same(helper, view.back(), 3, "Points on offer under a lower maximum");
            var result = TakenHits.undo(victim).orElseThrow();
            TakenHitGameTests.same(helper, result.points(), 3, "Points that came back under a lower maximum");
            helper.assertValueEqual(result.price(), view.price(), "Price of the points that came back");
            TakenHitGameTests.same(helper, victim.getHealth(), 38, "Health under a lower maximum");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenWearReachesCurios(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            if (!CuriosSlotOverwrites.loaded()) return;
            var piece = new ItemStack(Items.SHEARS);
            CuriosApi.getCuriosInventory(victim).orElseThrow().getStacksHandler("twoh_fixture").orElseThrow().getStacks()
                    .setStackInSlot(0, piece);
            Consumer<LivingDamageEvent.Post> wearing = event -> {
                if (event.getEntity() == victim) piece.setDamageValue(piece.getDamageValue() + 4);
            };
            NeoForge.EVENT_BUS.addListener(wearing);
            try {
                victim.hitBy(victim.foe("First"));
            } finally {
                NeoForge.EVENT_BUS.unregister(wearing);
            }
            helper.assertValueEqual(piece.getDamageValue(), 4, "Wear of the worn trinket");
            helper.assertFalse(TakenHits.undo(victim).orElseThrow().gearLeft(), "The worn trinket was not found");
            helper.assertValueEqual(piece.getDamageValue(), 0, "Wear of the trinket after the write");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenEffectsEndOnlyWhileTheyAreTheBlows(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 0));
            victim.pass(1);
            victim.hitBy(foe);
            victim.live(5);
            victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 1), foe);
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 0), foe);
            victim.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 100, 0), foe);
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 0));
            victim.live(10);
            victim.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 300, 0));
            victim.live(5);
            TakenHits.undo(victim).orElseThrow();
            helper.assertFalse(victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "A late effect of the blow goes on");
            helper.assertTrue(victim.hasEffect(MobEffects.DIG_SLOWDOWN), "An effect that somebody else renewed ended");
            helper.assertTrue(victim.hasEffect(MobEffects.MOVEMENT_SPEED), "An effect of the victim's own ended");
            var weakness = victim.getEffect(MobEffects.WEAKNESS);
            helper.assertTrue(weakness != null && weakness.getAmplifier() == 0 && weakness.getDuration() <= 580 && weakness.getDuration() > 570,
                    "The effect that the blow covered: " + weakness);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHungerColdAndLoweredMaximumComeBack(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            float full = victim.getHealth();
            Consumer<LivingDamageEvent.Post> draining = event -> {
                if (event.getEntity() != victim) return;
                victim.getFoodData().setFoodLevel(9);
                victim.setTicksFrozen(120);
                victim.addEffect(new MobEffectInstance(ModStatusEffects.BLEEDING, 200, 1), foe);
            };
            NeoForge.EVENT_BUS.addListener(draining);
            try {
                victim.hitBy(foe);
            } finally {
                NeoForge.EVENT_BUS.unregister(draining);
            }
            victim.live(3);
            helper.assertTrue(victim.getMaxHealth() < full && victim.getHealth() <= victim.getMaxHealth(), "The maximum did not drop");
            TakenHits.undo(victim).orElseThrow();
            TakenHitGameTests.same(helper, victim.getMaxHealth(), full, "Maximum after the write");
            TakenHitGameTests.same(helper, victim.getHealth(), full, "Health after a blow that lowered the maximum");
            helper.assertValueEqual(victim.getFoodData().getFoodLevel(), 17, "Food after the write");
            helper.assertValueEqual(victim.getTicksFrozen(), 0, "Cold after the write");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenThrowNeverEndsInAWallOrTakesBackAWalk(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            float full = victim.getHealth();
            var home = BlockPos.containing(victim.home);
            victim.thrownBy(foe, new Vec3(4, 0, 0));
            victim.block(home, Blocks.STONE.defaultBlockState());
            victim.block(home.above(), Blocks.STONE.defaultBlockState());
            helper.assertFalse(TakenHits.undo(victim).orElseThrow().placeLeft(), "There was room beside the filled place");
            helper.assertTrue(victim.serverLevel().noBlockCollision(victim, victim.getBoundingBox())
                    && victim.position().distanceTo(victim.home) <= 3, "Landed in a wall or far away: " + victim.position());

            victim.setPos(victim.home.add(0, 2, 0));
            victim.pass(1);
            victim.thrownBy(foe, new Vec3(5, 0, 0));
            BlockPos.betweenClosed(home.offset(-3, 0, -3), home.offset(3, 6, 3))
                    .forEach(pos -> victim.block(pos.immutable(), Blocks.STONE.defaultBlockState()));
            Vec3 stood = victim.position();
            helper.assertTrue(TakenHits.undo(victim).orElseThrow().placeLeft(), "Nobody was told that there is no room");
            helper.assertTrue(victim.position().equals(stood), "Moved although there is no room");
            TakenHitGameTests.same(helper, victim.getHealth(), full, "Health although there is no room");
        });
        TakenHitGameTests.scene(helper, victim -> {
            victim.thrownBy(victim.foe("First"), new Vec3(3, 0, 0));
            victim.setPos(victim.home.add(3, 0, 4));
            victim.pass(1);
            Vec3 walked = victim.position();
            helper.assertFalse(TakenHits.undo(victim).orElseThrow().placeLeft(), "A walk was reported as a throw that stays");
            helper.assertTrue(victim.position().equals(walked), "A walk after the blow was taken back");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenThrowIsSeenThroughASlowConnection(GameTestHelper helper) {
        try (var victim = new Body(helper, "HitTaken", 0, 250)) {
            victim.stand(TheWorldOverHeavenAddon.TWOH.get());
            victim.thrownBy(victim.foe("First"), new Vec3(4, 0, 0));
            helper.assertFalse(TakenHits.undo(victim).orElseThrow().placeLeft(), "The throw could not be taken back");
            TakenHitGameTests.same(helper, victim.position().distanceTo(victim.home), 0, "Way from where the blow found the victim");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBlowThatThrewNobodyTakesNoStepsBack(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            victim.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            for (double falling : new double[] {0, 0.5}) {
                victim.setPos(victim.home);
                victim.setDeltaMovement(0, -falling, 0);
                victim.pass(1);
                victim.invulnerableTime = 0;
                helper.assertTrue(foe.doHurtTarget(victim), "The blow did not land");
                // The ground stops a fall in the tick of the blow.
                victim.setDeltaMovement(Vec3.ZERO);
                victim.pass(1);
                for (int step = 1; step <= 6; step++) {
                    victim.setPos(victim.home.add(step * 0.28, 0, 0));
                    victim.pass(1);
                }
                Vec3 walked = victim.position();
                TakenHits.undo(victim).orElseThrow();
                helper.assertTrue(victim.position().equals(walked), "Own steps were taken back with a blow that threw nobody, falling " + falling);
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenThrowOutOfAClaimStays(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            Consumer<BlockEvent.EntityPlaceEvent> claimed = event -> {
                if (event.getEntity() == victim) event.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(claimed);
            try {
                victim.thrownBy(victim.foe("First"), new Vec3(3, 0, 0));
                TwohConfig.RESPECT_LAND_PROTECTION.set(true);
                Vec3 stood = victim.position();
                helper.assertTrue(TakenHits.undo(victim).orElseThrow().placeLeft() && victim.position().equals(stood),
                        "The write set the victim into somebody else's claim");
            } finally {
                TwohConfig.RESPECT_LAND_PROTECTION.set(false);
                NeoForge.EVENT_BUS.unregister(claimed);
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenThrowToAnotherDimensionEndsWhereItBegan(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            ServerLevel origin = victim.serverLevel();
            float full = victim.getHealth();
            helper.assertTrue(foe.doHurtTarget(victim), "The blow did not land");
            victim.travel(victim.server.getLevel(Level.NETHER), new Vec3(0.5, 96, 0.5));
            victim.pass(1);
            helper.assertTrue(victim.serverLevel() != origin && !TakenHits.undo(victim).orElseThrow().placeLeft(), "The place was left");
            TakenHitGameTests.same(helper, victim.getHealth(), full, "Health after the write");
            helper.assertTrue(victim.serverLevel() == origin, "Dimension after the write: " + victim.level().dimension().location());
            TakenHitGameTests.same(helper, victim.position().distanceTo(victim.home), 0, "Way from where the blow found the victim");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenStandStatesEndWithTheirBlowOnly(GameTestHelper helper) {
        for (boolean negation : new boolean[] {true, false}) {
            try (var victim = new Body(helper, "HitTaken", 0); var attacker = new Body(helper, "HitTakenFoe", 0);
                    var other = new Body(helper, "HitTakenOther", 0)) {
                victim.stand(TheWorldOverHeavenAddon.TWOH.get());
                victim.body(200);
                var fist = attacker.summon(ModStands.STAR_PLATINUM.get());
                other.summon(ModStands.CRAZY_DIAMOND.get());
                TwohConfig.STAND_EFFECT_IMMUNITY.set(false);
                TwohConfig.CONTACT_NEGATION.set(negation);
                try {
                    victim.live(1);
                    var older = drops(other, victim);
                    victim.pass(1);
                    helper.assertTrue(StandEffectsTarget.getEffectsReadOnly(victim).anyMatch(older::equals), "The older state did not hold");
                    victim.hitBy(victim.foe("First"));
                    TakenHits.undo(victim).orElseThrow();
                    helper.assertTrue(StandEffectsTarget.getEffectsReadOnly(victim).anyMatch(older::equals),
                            "A creature's blow took a Stand's state along");

                    strike(attacker, fist, victim);
                    fist.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(victim);
                    helper.assertTrue(LivingComponentGrab.getEntityGrabbing(victim) == fist, "The grip did not hold");
                    victim.pass(1);
                    victim.setHealth(victim.getMaxHealth());
                    TakenHitGameTests.same(helper, victim.offered().back(), 0, "Points of a healed blow whose grip holds on");
                    var result = TakenHits.undo(victim).orElseThrow();
                    helper.assertTrue(LivingComponentGrab.getEntityGrabbing(victim) == null, "The grip of the blow goes on, negation " + negation);
                    helper.assertValueEqual(StandEffectsTarget.getEffectsReadOnly(victim).anyMatch(older::equals), !negation,
                            "The older state of another Stand, negation " + negation);
                    helper.assertValueEqual(result.stateLeft(), !negation, "Told that a state may stay, negation " + negation);
                } finally {
                    TwohConfig.STAND_EFFECT_IMMUNITY.set(true);
                    TwohConfig.CONTACT_NEGATION.set(true);
                }
            }
        }
        helper.succeed();
    }

    private static StandEffectInstance drops(Body user, Body target) {
        StandEffectInstance effect = ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get().create(user.level()).withTarget(target);
        StandPower.get(user).userStandEffects.addEffect(effect);
        return effect;
    }

    private static void strike(Body attacker, StandEntity fist, Body victim) {
        victim.invulnerableTime = 0;
        attacker.fights(() -> victim.hurt(DamageUtil.make(victim.serverLevel(), ModDamageTypes.STAND_ATTACK, fist, attacker), 8));
    }
}
