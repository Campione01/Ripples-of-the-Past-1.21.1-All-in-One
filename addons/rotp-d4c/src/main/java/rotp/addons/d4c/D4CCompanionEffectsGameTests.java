package rotp.addons.d4c;

import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCompanionEffectsGameTests {
    private static final String BATCH = "d4c_companion_effects";

    private D4CCompanionEffectsGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void companionPassivesReleaseUnderSuppression(GameTestHelper helper) {
        withCompanion(helper, scene -> {
            Wolf wolf = scene.wolf();
            double safe = wolf.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
            double multiplier = wolf.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER);
            wolf.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 2_000, 0));
            scene.absorb(D4CAddon.SAINT_CORPSE_HEART.get());
            scene.absorb(D4CAddon.SAINT_CORPSE_RIGHT_LEG.get());
            wolf.addEffect(new MobEffectInstance(MobEffects.POISON, 100));
            wolf.addEffect(new MobEffectInstance(MobEffects.WITHER, 100));
            scene.tick();
            assertHeartAndLegs(scene, safe, multiplier, true, "D4C_COMPANION_HEART_AND_LEGS");
            var suppression = scene.suppress();
            scene.tick();
            assertHeartAndLegs(scene, safe, multiplier, false, "D4C_COMPANION_SUPPRESSION");
            helper.assertTrue(D4CNpcCustody.restore(scene.owner(), wolf, suppression), "Suppression did not revert");
            scene.tick();
            assertHeartAndLegs(scene, safe, multiplier, true, "D4C_COMPANION_PASSIVES_RESUME");
            helper.assertTrue(D4CCompanions.extract(scene.owner(), wolf, D4CAddon.SAINT_CORPSE_RIGHT_LEG.get())
                            && D4CCompanions.extract(scene.owner(), wolf, D4CAddon.SAINT_CORPSE_HEART.get()),
                    "Could not take back both parts");
            scene.tick();
            assertHeartAndLegs(scene, safe, multiplier, false, "D4C_COMPANION_RELEASES_LAST_PART");
        });
    }

    private static void assertHeartAndLegs(Scene scene, double safe, double multiplier, boolean active, String stage) {
        Wolf wolf = scene.wolf();
        var potion = wolf.getEffect(MobEffects.REGENERATION);
        scene.helper().assertTrue(potion != null && potion.getAmplifier() == 0 && potion.getDuration() == 2_000
                        && wolf.hasEffect(MobEffects.POISON) && wolf.hasEffect(MobEffects.WITHER)
                        && !wolf.hasEffect(MobEffects.MOVEMENT_SPEED) && !wolf.hasEffect(MobEffects.JUMP),
                stage + " changed the wolf's effects: " + wolf.getActiveEffects());
        scene.helper().assertTrue(PowerClass.STAND.get(wolf).getAbilityCooldownShare(100) == (active ? 85 : 100)
                        && wolf.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) == (active ? safe + 4 : safe)
                        && wolf.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER) == (active ? multiplier * 0.5 : multiplier),
                stage + " did not update cooldowns and fall protection together");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionStandStaminaFollowsActiveParts(GameTestHelper helper) {
        withCompanion(helper, scene -> {
            Wolf wolf = scene.wolf();
            var power = PowerClass.STAND.attachGet(wolf);
            wolf.getAttribute(Attributes.ARMOR).setBaseValue(8.0D);
            wolf.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(5.0D);
            double resistance = wolf.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            double punchRate = wolf.getAttributeValue(ModEntityAttributes.STAND_PUNCH_RATE);
            float capacity = power.getMaxStamina();
            float gain = power.getStaminaTickGain();
            helper.assertTrue(capacity > 0 && gain > 0, "Stand stamina control");
            scene.absorb(D4CAddon.SAINT_CORPSE_EARS.get());
            scene.absorb(D4CAddon.SAINT_CORPSE_RIGHT_ARM.get());
            helper.assertTrue(close(power.getMaxStamina(), capacity * 1.6F), "D4C_COMPANION_STAND_CAPACITY");
            helper.assertTrue(close(power.getStaminaTickGain(), gain * 1.3F), "D4C_COMPANION_STAND_GAIN");
            scene.tick();
            helper.assertTrue(Math.abs(wolf.getAttributeValue(ModEntityAttributes.STAND_PUNCH_RATE)
                    - punchRate * 1.2D) < 0.0001D, "D4C_COMPANION_STAND_PUNCH_RATE");
            var suppression = scene.suppress();
            helper.assertTrue(close(power.getMaxStamina(), capacity) && close(power.getStaminaTickGain(), gain),
                    "D4C_COMPANION_STAND_SUPPRESSION");
            scene.tick();
            helper.assertTrue(wolf.getAttributeValue(ModEntityAttributes.STAND_PUNCH_RATE) == punchRate,
                    "D4C_COMPANION_SUPPRESSED_PUNCH_RATE");
            helper.assertTrue(D4CNpcCustody.restore(scene.owner(), scene.wolf(), suppression), "Suppression did not revert");
            for (Item part : D4CSaintCorpse.parts()) {
                if (!D4CSaintCorpse.hasAbsorbed(scene.wolf(), part)) scene.absorb(part);
            }
            helper.assertTrue(close(power.getMaxStamina(), capacity * 4.0F)
                            && close(power.getStaminaTickGain(), gain * 2.5F),
                    "D4C_COMPANION_COMPLETE_STAMINA");
            scene.tick();
            helper.assertTrue(wolf.getAttributeValue(Attributes.ARMOR) == 10.0D
                            && Math.abs(wolf.getAttributeValue(Attributes.ARMOR_TOUGHNESS) - 6.0D) < 0.0001D
                            && wolf.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == resistance + 0.25D
                            && Math.abs(wolf.getAttributeValue(ModEntityAttributes.STAND_PUNCH_RATE)
                                    - punchRate * 1.2D) < 0.0001D
                            && power.getAbilityCooldownShare(100) == 85, "D4C_COMPANION_COMPLETE_PASSIVES");
            helper.assertTrue(wolf.getActiveEffects().stream().allMatch(effect -> effect.is(D4CAddon.SAINTS_CORPSE)),
                    "The complete corpse gave the wolf potion effects: " + wolf.getActiveEffects());
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionSpineRescuesOnce(GameTestHelper helper) {
        withCompanion(helper, scene -> {
            Wolf wolf = scene.wolf();
            scene.absorb(D4CAddon.SAINT_CORPSE_SPINE.get());
            wolf.hurt(wolf.damageSources().genericKill(), 1_000.0F);
            helper.assertTrue(wolf.isAlive() && wolf.getHealth() == 1.0F && wolf.hasEffect(MobEffects.ABSORPTION),
                    "D4C_COMPANION_SPINE_RESCUE");
            var next = new net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre(wolf,
                    new DamageContainer(wolf.damageSources().genericKill(), 100.0F));
            D4CGameEvents.onDamagePre(next);
            helper.assertTrue(next.getNewDamage() == 100.0F, "D4C_COMPANION_SPINE_COOLDOWN");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionSpineIgnoresAHitResistanceMakesSurvivable(GameTestHelper helper) {
        withCompanion(helper, scene -> {
            Wolf wolf = scene.wolf();
            scene.absorb(D4CAddon.SAINT_CORPSE_SPINE.get());
            wolf.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 1));
            float health = wolf.getHealth();
            wolf.hurt(wolf.damageSources().generic(), health);
            helper.assertTrue(wolf.isAlive() && wolf.getHealth() > 1.0F && !wolf.hasEffect(MobEffects.ABSORPTION),
                    "D4C_COMPANION_SPINE_SPENT_ON_A_SURVIVABLE_HIT health " + wolf.getHealth());
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionHeartExtendsTimeStopUnlessSuppressed(GameTestHelper helper) {
        withCompanion(helper, scene -> {
            scene.absorb(D4CAddon.SAINT_CORPSE_HEART.get());
            var stop = scene.timeStop();
            int extended = 40 + D4CPhase2ASpec.TIME_STOP_HEART_BONUS_TICKS;
            helper.assertTrue(stop.ticksLeft() == extended && stop.totalTicks() == extended,
                    "D4C_COMPANION_HEART_TIME_STOP");
            var suppression = scene.suppress();
            helper.assertTrue(scene.timeStop().totalTicks() == 40, "D4C_COMPANION_TIME_STOP_SUPPRESSED");
            helper.assertTrue(D4CNpcCustody.restore(scene.owner(), scene.wolf(), suppression)
                            && scene.timeStop().ticksLeft() == extended,
                    "D4C_COMPANION_TIME_STOP_RESTORED");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void guidanceFollowsMovingCompanionBetweenScans(GameTestHelper helper) {
        withCompanion(helper, scene -> {
            Wolf wolf = scene.wolf();
            ServerPlayer owner = scene.owner();
            scene.absorb(D4CAddon.SAINT_CORPSE_THORAX.get());
            var entry = scene.registry().entry(D4CAddon.SAINT_CORPSE_THORAX.get());
            helper.assertTrue(entry.holderKind() == D4CCorpseRegistry.HolderKind.NPC
                            && wolf.getUUID().equals(entry.holder()), "The wolf must hold the registered original");
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(D4CAddon.SAINT_CORPSE_HEAD.get()));
            D4CCorpseEvents.scan(owner);
            wolf.setPos(owner.getX() - 5.0D, owner.getY(), owner.getZ());
            var coarse = D4CCorpseGuidance.update(owner);
            helper.assertTrue(coarse != null && !coarse.detailed() && coarse.direction().equals("west")
                            && coarse.target().equals(wolf.blockPosition()), "D4C_COMPANION_FOLLOWS_MOVING_HOLDER");
            owner.getInventory().setItem(1, new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get()));
            D4CCorpseEvents.scan(owner);
            wolf.setPos(owner.getX() + 4.0D, owner.getY() + 3.0D, owner.getZ());
            var precise = D4CCorpseGuidance.nearestPull(owner);
            helper.assertTrue(precise != null && precise.detailed() && precise.distanceInBlocks() == 5
                            && precise.target().equals(wolf.blockPosition()), "D4C_COMPANION_RIGHT_EYE_LIVE_POSITION");
            helper.assertTrue(D4CCompanions.extract(owner, wolf, D4CAddon.SAINT_CORPSE_THORAX.get())
                            && D4CCorpseGuidance.nearestPull(owner) == null,
                    "D4C_COMPANION_GUIDANCE_ENDS_ON_RETURN");
        });
    }

    private static boolean close(float actual, float expected) {
        return Math.abs(actual - expected) < 0.001F;
    }

    private static void withCompanion(GameTestHelper helper, Consumer<Scene> test) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var owner = D4CCorpseTestPlayers.silent(helper, "CorpseOwner", new Vec3(1.5D, 2.0D, 1.5D));
            Wolf wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(3, 2, 1));
            try {
                wolf.tame(owner);
                // Pre-existing Stand keeps first-receipt awakening rolls out of these passive checks.
                PowerClass.STAND.attachGet(wolf).setStand(ModStands.STAR_PLATINUM.get());
                owner.setShiftKeyDown(true);
                test.accept(new Scene(helper, registry, owner, wolf));
            } finally {
                D4CCorpseGuidance.forget(owner.getUUID());
                wolf.discard();
            }
        });
        helper.succeed();
    }

    private record Scene(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer owner, Wolf wolf) {
        void absorb(Item item) {
            ItemStack stack = new ItemStack(item);
            helper.assertTrue(registry.allocateForIssue(stack, false, owner), "Could not issue " + item);
            owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
            helper.assertTrue(D4CCompanions.absorb(owner, wolf, stack) && owner.getMainHandItem().isEmpty(),
                    "Could not give the wolf " + item);
        }

        void tick() {
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(wolf));
        }

        CompoundTag suppress() {
            var receipt = D4CNpcCustody.suppressPassives(owner, wolf, UUID.randomUUID(),
                    owner.server.overworld().getGameTime() + 100);
            helper.assertTrue(receipt != null, "Could not suppress the wolf's corpse passives");
            return receipt;
        }

        TimeStopState.Instance timeStop() {
            var proposed = new TimeStopState.Instance(1, 40, 40, wolf.chunkPosition(), 2, wolf.getId(), "the_world");
            var event = new TimeStopLifecycleEvent.PreStart(owner.serverLevel(), proposed);
            D4CGameEvents.extendHeartBearerTimeStop(event);
            return event.getInstance();
        }
    }
}
