package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.net.MorphAbilityPayload;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphAbilityGameTests {
    private MorphAbilityGameTests() {}

    @GameTest(template = "empty", batch = "m4SlotGate")
    public static void morphServerValidatesSlotOwnershipAndCooldown(GameTestHelper helper) {
        var other = new TwohMockPlayer(helper);
        helper.assertTrue(!MorphAbilityService.cast(other, 0), "M4 accepted a request without a form");
        helper.assertTrue(PlayerForms.set(other, new PlayerForms.Form(
                ResourceLocation.fromNamespaceAndPath("m4_fixture", "foreign"), EntityType.SNOW_GOLEM, true, false)),
                "M4 fixture could not install foreign form");
        helper.assertTrue(!MorphAbilityService.cast(other, 0), "M4 accepted a foreign form");

        var caster = MorphAbilityFixtures.morph(helper, EntityType.SNOW_GOLEM);
        helper.assertTrue(!MorphAbilityService.cast(caster, -1) && !MorphAbilityService.cast(caster, 1)
                && !MorphAbilityService.cast(caster, 2), "M4 accepted an invalid or empty slot");
        helper.assertTrue(MorphAbilityService.cast(caster, 0), "M4 refused the valid ability slot");
        helper.assertTrue(!MorphAbilityService.cast(caster, 0), "M4 skipped the server cooldown");
        var state = MorphAbilityService.snapshot(caster);
        helper.assertTrue(state.usable() && state.secondary() == null && state.primary() != null
                && state.primary().abilityId().equals(ResourceLocation.fromNamespaceAndPath("rotp_twoh", "shoot_projectile"))
                && state.primary().remainingTicks() == 10 && state.primary().cooldownTicks() == 10,
                "M4 snapshot did not report the active slot and its cooldown");

        helper.runAfterDelay(10, () -> {
            helper.assertTrue(MorphAbilityService.cast(caster, 0), "M4 did not restore a ready slot");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "m4TimeStop")
    public static void morphCastRefusesFrozenPlayers(GameTestHelper helper) {
        var holder = new TwohMockPlayer(helper);
        var caster = MorphAbilityFixtures.morph(helper, EntityType.SNOW_GOLEM);
        var time = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        int id = -holder.getId();
        holder.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
        helper.assertTrue(time.tryPutInstance(new TimeStopState.Instance(id, 200, 200,
                new ChunkPos(caster.blockPosition()), 2, holder.getId(), "m4_test", holder.getId(), 0)),
                "M4 time-stop fixture did not start");
        try {
            helper.assertTrue(TimeStopState.shouldFreezeOnServer(caster), "M4 caster fixture did not freeze");
            helper.assertTrue(!MorphAbilityService.snapshot(caster).usable(), "M4 displayed a frozen slot as usable");
            helper.assertTrue(!MorphAbilityService.cast(caster, 0), "M4 cast while frozen");
        } finally {
            time.removeInstance(id);
            holder.removeEffect(ModStatusEffects.TIME_STOP);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4ChangedForm")
    public static void morphDelayedCastStopsWhenTheFormIsCleared(GameTestHelper helper) {
        var caster = MorphAbilityFixtures.morph(helper, EntityType.BLAZE);
        List<SmallFireball> balls = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> observer = event -> {
            if (event.getEntity() instanceof SmallFireball ball && ball.getOwner() == caster) {
                balls.add(ball);
            }
        };
        NeoForge.EVENT_BUS.addListener(observer);
        cleanup(helper, () -> {
            NeoForge.EVENT_BUS.unregister(observer);
            balls.forEach(SmallFireball::discard);
        });
        helper.assertTrue(MorphAbilityService.cast(caster, 0), "M4 could not start the volley");
        helper.runAfterDelay(3, () -> helper.assertTrue(ConversionMorphs.clear(caster), "M4 form clear failed"));
        helper.runAfterDelay(15, () -> {
            helper.assertValueEqual(balls.size(), 1, "M4 stale form emitted additional fireballs");
            helper.assertTrue(MorphAbilityService.snapshot(caster).primary() == null,
                    "M4 removed form retained the visible slot");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "m4Infection")
    public static void morphZombieKillConvertsVillagerOnHard(GameTestHelper helper) {
        var caster = MorphAbilityFixtures.morph(helper, EntityType.ZOMBIE);
        var level = helper.getLevel();
        var victim = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 3, 2, 1);
        TwohTestIsolation.of(helper).guard(victim);
        var bounds = new AABB(victim.position(), victim.position()).inflate(2);
        var server = level.getServer();
        var previous = level.getDifficulty();
        try {
            server.setDifficulty(Difficulty.HARD, true);
            helper.assertTrue(!MorphAbilityService.cast(caster, 0), "M4 infection appeared as a pressable slot");
            victim.hurt(level.damageSources().playerAttack(caster), 100);
            helper.assertValueEqual(level.getEntitiesOfClass(ZombieVillager.class, bounds).size(), 1,
                    "M4 hard zombie kill did not convert the villager");
        } finally {
            server.setDifficulty(previous, true);
            level.getEntitiesOfClass(ZombieVillager.class, bounds).forEach(ZombieVillager::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void morphAbilityWireKeepsTwoSlotsAndCastCue(GameTestHelper helper) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var use = new MorphAbilityPayload.Use(1);
            MorphAbilityPayload.Use.STREAM_CODEC.encode(buffer, use);
            helper.assertValueEqual(MorphAbilityPayload.Use.STREAM_CODEC.decode(buffer), use, "M4 slot request wire");
            buffer.clear();
            var slot = new MorphAbilityPayload.Slot(ResourceLocation.fromNamespaceAndPath("rotp_twoh", "beam"), 17, 100);
            var state = new MorphAbilityPayload.State(null, slot, false);
            MorphAbilityPayload.State.STREAM_CODEC.encode(buffer, state);
            helper.assertValueEqual(MorphAbilityPayload.State.STREAM_CODEC.decode(buffer), state, "M4 two-slot state wire");
            buffer.clear();
            var cue = new MorphAbilityPayload.Effect(MorphAbilityPayload.Cue.BEAM_START, 23, 42,
                    new Vec3(1, 2, 3), new Vec3(4, 5, 6), 80);
            MorphAbilityPayload.Effect.STREAM_CODEC.encode(buffer, cue);
            helper.assertValueEqual(MorphAbilityPayload.Effect.STREAM_CODEC.decode(buffer), cue, "M4 beam FX wire");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4NativeProjectileImmunity")
    public static void morphNativePotionImpactKeepsThePowerEffectScope(GameTestHelper helper) {
        var caster = MorphAbilityFixtures.morph(helper, EntityType.WITCH);
        caster.setPos(caster.position().add(0, 8, 0));
        Vec3 origin = caster.position();
        var level = helper.getLevel();
        Cow protectedCow = poisonTarget(helper, origin.add(4, 0, 0));
        Cow control = poisonTarget(helper, origin.add(4, 0, 1));
        var protector = ResourceLocation.fromNamespaceAndPath("m4_fixture", "native_potion");
        boolean[] asked = {false};
        var registration = PowerEffectImmunity.register(protector, 100, new PowerEffectImmunity.Provider() {
            @Override public PowerEffectImmunity.Mode mode() { return PowerEffectImmunity.Mode.VOID; }
            @Override public boolean protects(Entity target) { return target == protectedCow; }
            @Override public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
                return query.target() == protectedCow && query.sourceUser() == caster
                        && query.kind() == PowerEffectImmunity.Kind.STATE
                        ? PowerEffectImmunity.Verdict.VOID : PowerEffectImmunity.Verdict.PASS;
            }
            @Override public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) {
                asked[0] = true;
                return test(query);
            }
        });
        PowerEffectImmunity.protect(protector, protectedCow);
        try {
            MorphAbilityFixtures.aim(caster, protectedCow.getBoundingBox().getCenter());
            helper.assertTrue(MorphAbilityService.cast(caster, 0), "M4 could not cast the native impact witness");
            var potions = level.getEntitiesOfClass(ThrownPotion.class, new AABB(origin, origin).inflate(8),
                    potion -> potion.getOwner() == caster);
            helper.assertValueEqual(potions.size(), 1, "M4 owned potion count");
            var potion = potions.getFirst();
            potion.setPos(protectedCow.position().add(0, 0.3, 0));
            potion.hitTargetOrDeflectSelf(new EntityHitResult(protectedCow));
            helper.assertTrue(asked[0] && !protectedCow.hasEffect(MobEffects.POISON),
                    "M4 native potion lost its C12 state scope at impact");
            helper.assertTrue(control.hasEffect(MobEffects.POISON), "M4 native potion did not affect an unprotected target");
        } finally {
            PowerEffectImmunity.unprotect(protector, protectedCow);
            registration.close();
            protectedCow.discard();
            control.discard();
        }
        helper.succeed();
    }

    private static Cow poisonTarget(GameTestHelper helper, Vec3 position) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "M4 could not create the poison target");
        cow.setPos(position);
        cow.setNoGravity(true);
        cow.removeFreeWill();
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "M4 could not spawn the poison target");
        return cow;
    }


    static void cleanup(GameTestHelper helper, Runnable action) {
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { action.run(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { action.run(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
    }
}
