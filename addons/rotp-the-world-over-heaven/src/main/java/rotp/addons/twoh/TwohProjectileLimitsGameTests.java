package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.customobjects.entity_projectile.TommyGunBulletEntity;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohProjectileLimitsGameTests {
    private static final Set<ResourceLocation> RIGHT_ARM = Set.of(TwohCorpseLimits.part("right_arm"));
    private static final Vec3 MOTION = new Vec3(0.45, 0.1, 0);

    private TwohProjectileLimitsGameTests() {}

    @GameTest(template = "empty")
    public static void projectileStasisPacketPreservesTntIdentityAndState(GameTestHelper helper) {
        var level = helper.getLevel().dimension().location();
        var uuid = java.util.UUID.randomUUID();
        for (boolean frozen : new boolean[] { true, false }) {
            var original = new rotp.addons.twoh.net.ProjectileStasisPayload(level, 17, uuid, frozen);
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            try {
                rotp.addons.twoh.net.ProjectileStasisPayload.STREAM_CODEC.encode(buf, original);
                helper.assertTrue(rotp.addons.twoh.net.ProjectileStasisPayload.STREAM_CODEC.decode(buf).equals(original)
                        && !buf.isReadable(), "A53 projectile stasis packet lost the TNT identity or freeze state");
            } finally {
                buf.release();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohProjectileLimits")
    public static void rightArmChangesProjectileCap(GameTestHelper helper) {
        Fixture fixture = fixture(helper);
        var liveParts = new AtomicReference<>(Set.<ResourceLocation>of());
        var stasis = definition("proj_stasis");
        var limits = limits(stasis, liveParts);
        var projectiles = new ArrayList<Arrow>();
        int oldAuthor = TwohConfig.maxOverwritesPerAuthor();
        try {
            for (int index = 0; index < 65; index++) {
                projectiles.add(arrow(helper, fixture.stand().position().add(0, 1, 1), null));
            }
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(1);
            applyPaid(helper, fixture, plan(fixture, projectiles.getFirst(), stasis, limits), 3);
            helper.assertValueEqual(plan(fixture, projectiles.get(1), stasis, limits).code(), Code.LIMIT_REACHED,
                    "The finite author quota must count a written stasis");
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(TwohConfig.UNLIMITED);
            for (int index = 1; index < 8; index++) {
                applyPaid(helper, fixture, plan(fixture, projectiles.get(index), stasis, limits), 3);
            }
            helper.assertValueEqual(plan(fixture, projectiles.get(8), stasis, limits).code(), Code.LIMIT_REACHED,
                    "An arm-free caster must be stopped at eight existing stases");
            helper.assertValueEqual(TwohSoulEnergy.get(fixture.player()), 1976L, "Refusal cannot debit the ninth target");

            liveParts.set(RIGHT_ARM);
            for (int index = 8; index < 64; index++) {
                applyPaid(helper, fixture, plan(fixture, projectiles.get(index), stasis, limits), 3);
            }
            helper.assertValueEqual(plan(fixture, projectiles.get(64), stasis, limits).code(), Code.LIMIT_REACHED,
                    "The right arm must allow sixty-four stases and refuse the sixty-fifth");

            liveParts.set(Set.of());
            helper.assertValueEqual(TwohProjectileStasis.authoredCount(fixture.player()), 64L,
                    "Losing the arm must keep every written state");
            helper.assertValueEqual(plan(fixture, projectiles.get(64), stasis, limits).code(), Code.LIMIT_REACHED,
                    "Losing the arm must lower the quota for subsequent writes");
            Arrow held = projectiles.get(63);
            held.setDeltaMovement(MOTION);
            helper.assertTrue(NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(held)).isCanceled()
                    && held.getDeltaMovement().equals(Vec3.ZERO) && held.isNoGravity(),
                    "The most recent stasis must still enforce after the part is lost");
        }
        finally {
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(oldAuthor);
            projectiles.forEach(Entity::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohProjectileLimits")
    public static void rightArmChangesReverseFromAimToFourBlockSphere(GameTestHelper helper) {
        Fixture fixture = fixture(helper);
        var origin = fixture.stand().position();
        var previousOwner = EntityType.PIG.create(helper.getLevel());
        position(previousOwner, origin.add(1, 0, 3));
        helper.assertTrue(helper.getLevel().addFreshEntity(previousOwner), "Could not add the original shooter");
        var central = arrow(helper, fixture.player().getEyePosition().add(0, -0.05, 1), previousOwner);
        var rotpProjectile = new TommyGunBulletEntity(previousOwner, helper.getLevel());
        position(rotpProjectile, origin.add(3.8, 0.3, 0));
        rotpProjectile.setDeltaMovement(MOTION);
        helper.assertTrue(helper.getLevel().addFreshEntity(rotpProjectile), "Could not add the ROTP projectile");
        var ownerless = arrow(helper, origin.add(-3, 0.5, 0), null);
        var outside = arrow(helper, origin.add(4.2, 0.3, 0), previousOwner);
        var liveParts = new AtomicReference<>(Set.<ResourceLocation>of());
        var reverse = definition("proj_redirect");
        var limits = limits(reverse, liveParts);
        try {
            var single = plan(fixture, central, reverse, limits);
            helper.assertValueEqual(single.targets().size(), 1, "Only the aimed projectile is selected without the arm");
            applyPaid(helper, fixture, single, 2);
            helper.assertTrue(central.getOwner() == fixture.player() && rotpProjectile.getOwner() == previousOwner
                    && outside.getOwner() == previousOwner, "The reverse must change ownership of only the aimed arrow");
            assertAimedAt(helper, central, previousOwner);

            central.setOwner(previousOwner);
            liveParts.set(RIGHT_ARM);
            var area = plan(fixture, null, reverse, limits);
            helper.assertTrue(area.targets().containsAll(List.of(central, rotpProjectile, ownerless))
                    && area.targets().size() == 3 && !area.targets().contains(outside),
                    "The right arm must select only projectiles inside four blocks even without a crosshair target");
            applyPaid(helper, fixture, area, 6);
            helper.assertTrue(central.getOwner() == fixture.player() && rotpProjectile.getOwner() == fixture.player()
                    && ownerless.getOwner() == fixture.player() && outside.getOwner() == previousOwner,
                    "The area reverse must use the author and must leave the out-of-range projectile alone");
            assertAimedAt(helper, rotpProjectile, previousOwner);
            helper.assertTrue(ownerless.getDeltaMovement().normalize().dot(fixture.player().getViewVector(1)) > 0.999,
                    "An ownerless projectile must take the author's aim");
        }
        finally {
            central.discard();
            rotpProjectile.discard();
            ownerless.discard();
            outside.discard();
            previousOwner.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohProjectileLimits")
    public static void projectileStasisReloadsAndRestoresOriginalPhysics(GameTestHelper helper) {
        Fixture fixture = fixture(helper);
        var stasis = definition("proj_stasis");
        var limits = limits(stasis, new AtomicReference<>(Set.of()));
        var position = fixture.stand().position().add(0, 1, 1);
        var boat = EntityType.BOAT.create(helper.getLevel());
        position(boat, position);
        boat.setDeltaMovement(MOTION);
        helper.assertTrue(helper.getLevel().addFreshEntity(boat), "Unable to add the object target");
        var copy = EntityType.BOAT.create(helper.getLevel());
        try {
            applyPaid(helper, fixture, plan(fixture, boat, stasis, limits), 3);
            var state = TwohProjectileStasis.restorable(fixture.player(), boat);
            helper.assertTrue(state != null && boat.getDeltaMovement().equals(Vec3.ZERO) && boat.isNoGravity(),
                    "Stasis must write a record and immediately freeze an object");
            CompoundTag saved = boat.saveWithoutId(new CompoundTag());
            boat.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            helper.assertValueEqual(TwohProjectileStasis.authoredCount(fixture.player()), 1L,
                    "Unloading the target must preserve the authored quota slot");
            var ledger = TwohProjectileStasis.Ledger.get(helper.getLevel());
            var registries = helper.getLevel().registryAccess();
            var reloadedLedger = TwohProjectileStasis.Ledger.load(ledger.save(new CompoundTag(), registries), registries);
            helper.assertValueEqual(List.copyOf(reloadedLedger.ofAuthor(fixture.player().getUUID())),
                    TwohProjectileStasis.authored(fixture.player()), "Stasis SavedData must rebuild its author index");

            copy.load(saved);
            helper.assertTrue(helper.getLevel().addFreshEntity(copy), "Could not reload the saved object");
            var loaded = TwohProjectileStasis.restorable(fixture.player(), copy);
            helper.assertTrue(loaded != null && loaded.id().equals(state.id()), "The same stasis record must reload");
            copy.setDeltaMovement(MOTION);
            position(copy, position.add(0, 0.1, 0));
            helper.assertTrue(NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(copy)).isCanceled()
                    && copy.position().equals(position) && copy.getDeltaMovement().equals(Vec3.ZERO),
                    "Reloaded stasis must enforce its written anchor and motion");

            var restore = TwohProjectileOverwrites.prepareRestore(fixture.player(), fixture.stand(), copy,
                    definition("restore_truth"), loaded.id(), false);
            applyPaid(helper, fixture, restore, 0);
            helper.assertTrue(!copy.isNoGravity() && copy.getDeltaMovement().equals(MOTION)
                    && TwohProjectileStasis.restorable(fixture.player(), copy) == null
                    && !NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(copy)).isCanceled(),
                    "Restoring must release the target with its original gravity and velocity");
            helper.assertValueEqual(TwohProjectileStasis.authoredCount(fixture.player()), 0L, "Restore must free the quota slot");
        }
        finally {
            boat.discard();
            copy.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohProjectileLimits")
    public static void rightArmWidensInviolabilityAndLossEndsIt(GameTestHelper helper) {
        Fixture fixture = fixture(helper);
        var player = fixture.player();
        var plainAttacker = new TwohMockPlayer(helper);
        var standUser = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(standUser).setStand(ModStands.STAR_PLATINUM.get());
        var arrow = arrow(helper, fixture.stand().position().add(0, 1, 1), plainAttacker);
        var projectileHit = player.damageSources().arrow(arrow, plainAttacker);
        var liveParts = new AtomicReference<>(Set.<ResourceLocation>of());
        var inviolability = definition("negate_attacks");
        var limits = limits(inviolability, liveParts);
        try {
            TwohSoulEnergy.set(player, 100);
            applyPaid(helper, fixture, plan(fixture, player, inviolability, limits), 5);
            long baseline = TwohInviolability.process(player).id();
            var melee = incoming(player, player.damageSources().playerAttack(plainAttacker), 4);
            helper.assertTrue(!melee.isCanceled() && melee.getAmount() == 4 && TwohSoulEnergy.get(player) == 95,
                    "Without the right arm, a melee attack passes unmodified and passive armour stays off");
            helper.assertTrue(incoming(player, projectileHit, 4).isCanceled() && TwohSoulEnergy.get(player) == 77,
                    "Projectile negation must cost ten plus twice the damage");

            TwohSoulEnergy.set(player, 17);
            var unpaid = incoming(player, projectileHit, 4);
            helper.assertTrue(!unpaid.isCanceled() && unpaid.getAmount() == 4 && TwohSoulEnergy.get(player) == 17,
                    "An unpaid attack must land with its original amount with no passive armour fallback");
            helper.assertTrue(TwohInviolability.end(player, baseline), "The active process must be manually stoppable");

            liveParts.set(RIGHT_ARM);
            TwohSoulEnergy.set(player, 150);
            applyPaid(helper, fixture, plan(fixture, player, inviolability, limits), 5);
            helper.assertTrue(!TwohInviolability.end(player, baseline), "A stale process id must not stop a new process");
            var standDamage = fixture.stand().damageSources().playerAttack(standUser);
            helper.assertTrue(incoming(fixture.stand(), standDamage, 6).isCanceled() && TwohSoulEnergy.get(player) == 112,
                    "The right arm must cover an attack on the Stand and charge 1.5 times against a Stand user");
            var environmental = incoming(player, player.damageSources().fall(), 4);
            helper.assertTrue(!environmental.isCanceled() && environmental.getAmount() == 4 && TwohSoulEnergy.get(player) == 112,
                    "Environmental damage must not be billed as an attack");

            liveParts.set(Set.of());
            TwohInviolability.tick(player);
            helper.assertTrue(TwohInviolability.process(player) == null && TwohSoulEnergy.get(player) == 112,
                    "Losing the right arm must end the enhanced process without another debit");
            helper.assertTrue(incoming(player, player.damageSources().generic(), 4).isCanceled(),
                    "Passive Aura Armor must resume once the process stops");
        }
        finally {
            TwohInviolability.clear(player);
            arrow.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohProjectileLimits")
    public static void inviolabilityChargesPerSecondAndEndsWhenUnpaid(GameTestHelper helper) {
        Fixture fixture = fixture(helper);
        var player = fixture.player();
        var inviolability = definition("negate_attacks");
        TwohSoulEnergy.set(player, 6);
        applyPaid(helper, fixture, plan(fixture, player, inviolability, limits(inviolability,
                new AtomicReference<>(Set.of()))), 5);
        helper.runAfterDelay(20, () -> {
            TwohInviolability.tick(player);
            helper.assertTrue(TwohInviolability.process(player) != null && TwohSoulEnergy.get(player) == 0,
                    "The first full second must cost one soul");
        });
        helper.runAfterDelay(40, () -> {
            TwohInviolability.tick(player);
            helper.assertTrue(TwohInviolability.process(player) == null && TwohSoulEnergy.get(player) == 0,
                    "The unaffordable second must end the process without creating debt");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohProjectileLimits")
    public static void inviolableFinalSecond(GameTestHelper helper) {
        var player = fixture(helper).player();
        var clock = player.server.getWorldData().overworldData();
        long now = clock.getGameTime();
        try {
            TwohSoulEnergy.set(player, 100);
            TwohFistErasureGameTests.writeTimedProcess(helper, player, "negate_attacks", 2);
            helper.assertValueEqual(TwohSoulEnergy.get(player), 95L, "Only the opening is due on activation");
            clock.setGameTime(now + 20);
            TwohInviolability.tick(player);
            helper.assertTrue(TwohInviolability.process(player) != null && TwohSoulEnergy.get(player) == 94,
                    "The first maintenance payment must leave one second of protection");
            assertShieldSample(helper, player, 20);
            clock.setGameTime(now + 40);
            TwohInviolability.tick(player);
            helper.assertTrue(TwohInviolability.process(player) == null && TwohSoulEnergy.get(player) == 93,
                    "Post must bill the final second once before ending inviolability");

            TwohFistErasureGameTests.writeTimedProcess(helper, player, "negate_attacks", 1);
            long id = TwohInviolability.process(player).id();
            clock.setGameTime(now + 60);
            helper.assertTrue(TwohInviolability.process(player).id() == id && TwohSoulEnergy.get(player) == 88,
                    "Reading the process at the deadline must not settle it");
            assertShieldSample(helper, player, 0);
            var projectile = new Arrow(EntityType.ARROW, player.level());
            var source = player.damageSources().arrow(projectile, null);
            var hit = new LivingIncomingDamageEvent(player, new DamageContainer(source, 4));
            helper.assertTrue(!TwohInviolability.protect(hit) && !hit.isCanceled() && TwohSoulEnergy.get(player) == 87
                            && TwohInviolability.process(player) == null,
                    "A deadline hit before Post must pay only final maintenance and leave the hit unclaimed");
            TwohInviolability.tick(player);
            helper.assertValueEqual(TwohSoulEnergy.get(player), 87L, "Post duplicated the deadline payment");

            TwohFistErasureGameTests.writeTimedProcess(helper, player, "negate_attacks", Integer.MAX_VALUE);
            assertShieldSample(helper, player, Integer.MAX_VALUE * 20L);
            clock.setGameTime(now + 79);
            helper.assertTrue(!TwohInviolability.end(player, id)
                            && TwohInviolability.end(player, TwohInviolability.process(player).id()),
                    "Only the new ID may stop a restarted process");
            clock.setGameTime(now + 80);
            TwohInviolability.tick(player);
            helper.assertTrue(TwohInviolability.process(player) == null && TwohSoulEnergy.get(player) == 82,
                    "Stopping before a full second must leave only the opening charge");
        } finally {
            clock.setGameTime(now);
            TwohInviolability.clear(player);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohProjectileLimits")
    public static void inviolableBillsEverySecondItsTicksMissed(GameTestHelper helper) {
        var player = fixture(helper).player();
        var clock = player.server.getWorldData().overworldData();
        long now = clock.getGameTime();
        try {
            TwohSoulEnergy.set(player, 100);
            TwohFistErasureGameTests.writeTimedProcess(helper, player, "negate_attacks", 5);
            helper.assertValueEqual(TwohSoulEnergy.get(player), 95L, "Only the opening is due on activation");
            assertShieldSample(helper, player, 100);
            // his ticks held for three seconds (another's time stop): all three are due at his next tick
            clock.setGameTime(now + 60);
            TwohInviolability.tick(player);
            helper.assertTrue(TwohInviolability.process(player) != null && TwohSoulEnergy.get(player) == 92,
                    "Seconds missed while his ticks were held went unbilled: " + TwohSoulEnergy.get(player));
            clock.setGameTime(now + 101);
            TwohInviolability.tick(player);
            helper.assertTrue(TwohInviolability.process(player) == null && TwohSoulEnergy.get(player) == 90,
                    "A late tick at the deadline did not bill each of the last seconds once: "
                            + TwohSoulEnergy.get(player));
        } finally {
            clock.setGameTime(now);
            TwohInviolability.clear(player);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohProjectileLimits")
    public static void inviolablePaysTheDueSecondBeforeAHit(GameTestHelper helper) {
        var player = fixture(helper).player();
        var clock = player.server.getWorldData().overworldData();
        long now = clock.getGameTime();
        try {
            TwohSoulEnergy.set(player, 100);
            TwohFistErasureGameTests.writeTimedProcess(helper, player, "negate_attacks", 5);
            // one second of upkeep (1) and a 4-damage arrow (10 + 2 * 4) are 19: 18 cannot pay both
            TwohSoulEnergy.set(player, 18);
            clock.setGameTime(now + 20);
            var projectile = new Arrow(EntityType.ARROW, player.level());
            var hit = new LivingIncomingDamageEvent(player,
                    new DamageContainer(player.damageSources().arrow(projectile, null), 4));
            helper.assertTrue(TwohInviolability.protect(hit) && !hit.isCanceled() && TwohSoulEnergy.get(player) == 17
                            && TwohInviolability.process(player) != null,
                    "A hit spent the souls of the second already due: canceled " + hit.isCanceled() + ", souls "
                            + TwohSoulEnergy.get(player));
            TwohInviolability.tick(player);
            helper.assertTrue(TwohInviolability.process(player) != null && TwohSoulEnergy.get(player) == 17,
                    "The second paid before the hit was billed again");
        } finally {
            clock.setGameTime(now);
            TwohInviolability.clear(player);
        }
        helper.succeed();
    }

    private static void assertShieldSample(GameTestHelper helper, ServerPlayer player, long ticks) {
        helper.assertValueEqual(TwohInviolability.process(player).remainingTicks(), ticks,
                "The inviolability row lost its remaining ticks");
    }

    private static Fixture fixture(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        // The empty GameTest template has collidable walls and a roof.
        position(player, helper.absoluteVec(new Vec3(0.5, 4, 0.5)));
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                && type.summon(player, power), "Could not summon the TWOH fixture");
        var stand = power.getSummonedStandEntity();
        position(stand, player.position());
        player.setYRot(0);
        player.setYHeadRot(0);
        player.setXRot(0);
        TwohSoulEnergy.set(player, 2000);
        return new Fixture(player, stand);
    }

    private static Arrow arrow(GameTestHelper helper, Vec3 position, @Nullable LivingEntity owner) {
        var arrow = new Arrow(EntityType.ARROW, helper.getLevel());
        position(arrow, position);
        if (owner != null) {
            arrow.setOwner(owner);
        }
        arrow.setDeltaMovement(MOTION);
        helper.assertTrue(helper.getLevel().addFreshEntity(arrow), "Could not add the vanilla arrow");
        return arrow;
    }

    private static void position(Entity entity, Vec3 position) {
        entity.setPos(position.x, position.y, position.z);
    }

    private static OverwriteOperationDefinition definition(String path) {
        return OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id(path));
    }

    private static Function<ServerPlayer, Limits> limits(OverwriteOperationDefinition definition,
            AtomicReference<Set<ResourceLocation>> parts) {
        return player -> TwohCorpseLimits.forParts(definition.id(), parts.get());
    }

    private static TwohProjectileOverwrites.Plan plan(Fixture fixture, @Nullable Entity target,
            OverwriteOperationDefinition definition, Function<ServerPlayer, Limits> limits) {
        return TwohProjectileOverwrites.prepare(fixture.player(), fixture.stand(), target, definition,
                definition.defaultMagnitude(), definition.defaultOption(), "", false, limits);
    }

    private static void applyPaid(GameTestHelper helper, Fixture fixture, TwohProjectileOverwrites.Plan plan, long cost) {
        helper.assertValueEqual(plan.code(), Code.OK, "The real handler must accept the target");
        helper.assertValueEqual(plan.cost(), cost, "Unexpected operation quote");
        helper.assertTrue(TwohSoulEnergy.trySpend(fixture.player(), plan.cost())
                && TwohProjectileOverwrites.apply(fixture.player(), plan), "The quoted action must commit");
    }

    private static void assertAimedAt(GameTestHelper helper, Projectile projectile, Entity oldOwner) {
        var expected = oldOwner.getBoundingBox().getCenter().subtract(projectile.position()).normalize();
        helper.assertTrue(projectile.getDeltaMovement().normalize().dot(expected) > 0.999
                && Math.abs(projectile.getDeltaMovement().length() - MOTION.length()) < 1.0E-6,
                "The projectile must fly at its previous owner with its original speed");
    }

    private static LivingIncomingDamageEvent incoming(LivingEntity target, DamageSource source, float amount) {
        return NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(target, new DamageContainer(source, amount)));
    }

    private record Fixture(TwohMockPlayer player, StandEntity stand) {}
}
