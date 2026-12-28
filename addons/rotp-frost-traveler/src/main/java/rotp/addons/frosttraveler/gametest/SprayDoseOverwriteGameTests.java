package rotp.addons.frosttraveler.gametest;

import static rotp.addons.frosttraveler.overwrite.SprayDoseOverwriteProvider.ATTACK_DOSE;
import static rotp.addons.frosttraveler.overwrite.SprayDoseOverwriteProvider.HANDLER_ID;
import static rotp.addons.frosttraveler.overwrite.SprayDoseOverwriteProvider.HEALING_DOSE;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.frosttraveler.entity.HealSprayEntity;
import rotp.addons.frosttraveler.entity.SprayBulletEntity;
import rotp.addons.frosttraveler.overwrite.SprayDoseOverwriteProvider;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;

@GameTestHolder("frost_injection")
@PrefixGameTestTemplate(false)
public final class SprayDoseOverwriteGameTests {
    private static final SprayDoseOverwriteProvider PROVIDER = new SprayDoseOverwriteProvider();

    private SprayDoseOverwriteGameTests() {}

    @GameTest(template = "fixture_area", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void attackDoseFollowsSuppressedImpact(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            var attack = scene.fire(false, mixed());
            attack.tickCount = 7;
            scene.refuse(HEALING_DOSE, attack);
            var write = scene.clear(ATTACK_DOSE, attack, 13);
            scene.hit(attack);
            float health = scene.cow.getHealth();
            helper.assertTrue(health < 9 && health > 7.5F && !scene.cow.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                            && !scene.cow.hasEffect(MobEffects.MOVEMENT_SPEED),
                    "Suppressed attack must keep the native hit but withhold the entire mixed dose");
            scene.reloadRecipient(write);
            scene.tickBody(4);
            scene.cow.invulnerableTime = 0;
            write.undo(helper, RestoreOutcome.RESTORED);
            MobEffectInstance slow = scene.cow.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            MobEffectInstance speed = scene.cow.getEffect(MobEffects.MOVEMENT_SPEED);
            helper.assertTrue(slow != null && slow.getAmplifier() == 2 && slow.getDuration() == 96
                            && speed != null && speed.getDuration() == 16 && scene.cow.getHealth() == health,
                    "Attack undo lost a diluted layer, refreshed the duration or replayed instant damage");
            write.undo(helper, RestoreOutcome.FINISHED);
            helper.succeed();
        }
    }

    @GameTest(template = "fixture_area", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void healingDoseKeepsBaseHealAcrossImpact(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            scene.cow.setHealth(4);
            var heal = scene.fire(true, medicine());
            scene.refuse(ATTACK_DOSE, heal);
            var write = scene.clear(HEALING_DOSE, heal, 20);
            scene.hit(heal);
            helper.assertTrue(scene.cow.getHealth() == 4.5F && !scene.cow.hasEffect(MobEffects.MOVEMENT_SPEED),
                    "Clearing the healing dose must keep exactly the base 0.5 HP");
            scene.tickBody(20);
            helper.assertTrue(PROVIDER.reconcile(write.context(RestoreContext.Reason.TRACKING), write.receipt())
                            == RestoreOutcome.ACTIVE && scene.cow.getHealth() == 4.5F,
                    "Tracking replayed a heal or lost the shot after impact");
            helper.assertTrue(PROVIDER.restore(write.context(RestoreContext.Reason.EXPIRED), write.receipt())
                            == RestoreOutcome.RESTORED,
                    "The flight deadline failed to restore the surviving timed dose");
            var speed = scene.cow.getEffect(MobEffects.MOVEMENT_SPEED);
            helper.assertTrue(speed != null && speed.getDuration() == 430 && scene.cow.getHealth() == 4.5F,
                    "Expiry must restore 450 minus 20 ticks and no instant HP");
            helper.succeed();
        }
    }

    @GameTest(template = "fixture_area", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void attackDoseClearsOneShotAndKeepsHiddenEffects(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            scene.refuse(ATTACK_DOSE, scene.cow);
            scene.cow.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 300));
            scene.hit(scene.fire(false, PotionContents.EMPTY.withEffectAdded(
                    new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 1600, 1))));
            scene.hit(scene.fire(false, mixed()));
            float health = scene.cow.getHealth();
            scene.refuse(HEALING_DOSE, scene.cow);
            var write = scene.clear(ATTACK_DOSE, scene.cow, 20);
            var slow = scene.cow.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            helper.assertTrue(slow != null && slow.getAmplifier() == 1 && slow.getDuration() == 200
                            && slow.hiddenEffect != null && slow.hiddenEffect.getDuration() == 300
                            && !scene.cow.hasEffect(MobEffects.MOVEMENT_SPEED),
                    "Clearing the newest shot touched an earlier dose or the original hidden layer");
            scene.tickBody(2);
            scene.cow.invulnerableTime = 0;
            write.undo(helper, RestoreOutcome.RESTORED);
            slow = scene.cow.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            helper.assertTrue(slow != null && slow.getAmplifier() == 2 && slow.getDuration() == 98
                            && slow.hiddenEffect != null && slow.hiddenEffect.getDuration() == 198
                            && slow.hiddenEffect.hiddenEffect != null && slow.hiddenEffect.hiddenEffect.getDuration() == 298
                            && scene.cow.getHealth() == health,
                    "Recipient undo failed to reconstruct the aged hidden chain or replayed damage");
            write.undo(helper, RestoreOutcome.SUPERSEDED);
            helper.succeed();
        }
    }

    @GameTest(template = "fixture_area", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void healingDoseRestoresFlightThenOnlyTimedMedicine(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            scene.cow.setHealth(4);
            scene.refuse(HEALING_DOSE, scene.cow);
            var heal = scene.fire(true, medicine());
            var flight = scene.clear(HEALING_DOSE, heal, 20);
            flight.undo(helper, RestoreOutcome.RESTORED);
            helper.assertTrue(PROVIDER.apply(flight.apply(), flight.plan()) instanceof Refusal,
                    "A stale flight generation could clear the same shot again");
            scene.hit(heal);
            helper.assertTrue(scene.cow.getHealth() == 5.5F && scene.cow.hasEffect(MobEffects.MOVEMENT_SPEED),
                    "Restoring a live shot must permit its one normal delivery");
            var body = scene.clear(HEALING_DOSE, scene.cow, 20);
            helper.assertTrue(!scene.cow.hasEffect(MobEffects.MOVEMENT_SPEED) && scene.cow.getHealth() == 5.5F,
                    "Clearing a landed dose must only remove timed effects");
            scene.tickBody(3);
            body.undo(helper, RestoreOutcome.RESTORED);
            var speed = scene.cow.getEffect(MobEffects.MOVEMENT_SPEED);
            helper.assertTrue(speed != null && speed.getDuration() == 447 && scene.cow.getHealth() == 5.5F,
                    "Recipient undo replayed instant healing or reset the native remaining duration");
            var empty = scene.fire(true, PotionContents.EMPTY);
            scene.refuse(HEALING_DOSE, empty);
            scene.hit(empty);
            helper.assertTrue(scene.cow.getHealth() == 6, "A refused empty dose disturbed normal healing");
            helper.succeed();
        }
    }

    @GameTest(template = "fixture_area", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void anAttackHitThatHurtsNothingCarriesNoDose(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            scene.cow.setInvulnerable(true);
            scene.hit(scene.fire(false, mixed()));
            helper.assertTrue(scene.cow.getHealth() == 9 && !scene.cow.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                            && !scene.cow.hasEffect(MobEffects.MOVEMENT_SPEED),
                    "A hit the target refused still delivered the dose: health " + scene.cow.getHealth()
                            + ", effects " + scene.cow.getActiveEffects());
            helper.succeed();
        }
    }

    @GameTest(template = "fixture_area", templateNamespace = "frost_injection", required = true, timeoutTicks = 40)
    public static void eachSavedDoseIsEncodedOnce(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            var slow = PotionContents.EMPTY.withEffectAdded(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 800));
            scene.hit(scene.fire(false, slow));
            ListTag saved = savedDoses(helper, scene.cow);
            helper.assertTrue(saved.size() == 1, "setup: the first dose was not saved");
            CompoundTag first = saved.getCompound(0);
            scene.hit(scene.fire(false, slow));
            saved = savedDoses(helper, scene.cow);
            helper.assertTrue(saved.size() == 2, "setup: the second dose was not saved");
            helper.assertTrue(saved.getCompound(0) == first,
                    "Saving the history after the second dose encoded the first one again");
            helper.succeed();
        }
    }

    private static ListTag savedDoses(GameTestHelper helper, Cow cow) {
        ListTag chains = cow.getPersistentData().getCompound("rotp_zcs:SprayHistory").getList("Chains", Tag.TAG_COMPOUND);
        helper.assertTrue(chains.size() == 1, "setup: expected one saved spray chain, found " + chains.size());
        return chains.getCompound(0).getList("Applications", Tag.TAG_COMPOUND);
    }

    private static PotionContents mixed() {
        return PotionContents.EMPTY.withEffectAdded(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 800, 2))
                .withEffectAdded(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40))
                .withEffectAdded(new MobEffectInstance(MobEffects.HARM, 1));
    }

    private static PotionContents medicine() {
        return new PotionContents(Potions.SWIFTNESS).withEffectAdded(new MobEffectInstance(MobEffects.HEAL, 1));
    }

    private record Write(ApplyContext apply, WritePlan.Ready plan, Receipt receipt) {
        private RestoreContext context(RestoreContext.Reason reason) {
            WriteRequest request = apply.request();
            long now = reason == RestoreContext.Reason.EXPIRED ? apply.expiresAt().orElseThrow() : apply.gameTime();
            return new RestoreContext(request.server(), apply.recordId(), request.writer().getUUID(),
                    request.operationId(), HANDLER_ID, plan.effective(), plan.participants(), plan.dependency(),
                    apply.gameTime(), apply.expiresAt(), Optional.empty(), now, Optional.empty(), reason);
        }

        private void undo(GameTestHelper helper, RestoreOutcome expected) {
            var actual = PROVIDER.restore(context(RestoreContext.Reason.MANUAL), receipt);
            helper.assertTrue(actual == expected, "Expected " + expected + " for dose restoration, got " + actual);
        }
    }

    private static final class Scene implements AutoCloseable {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final FakePlayer writer;
        private final List<Entity> shots = new ArrayList<>();
        private Cow cow;

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            writer = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "SprayWriter"));
            writer.setPos(helper.absoluteVec(new Vec3(1.5, 12, 1.5)));
            writer.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(writer), "Could not register spray writer");
            cow = EntityType.COW.create(level);
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.setPos(helper.absoluteVec(new Vec3(3.5, 12, 1.5)));
            cow.setHealth(9);
            helper.assertTrue(level.addFreshEntity(cow), "Could not register spray recipient");
        }

        private ModdedProjectileEntity fire(boolean healing, PotionContents contents) {
            ModdedProjectileEntity shot = healing ? new HealSprayEntity(writer, level, contents)
                    : new SprayBulletEntity(writer, level, contents);
            shot.setPos(writer.getEyePosition());
            helper.assertTrue(level.addFreshEntity(shot), "Could not spawn spray");
            shots.add(shot);
            return shot;
        }

        private void hit(ModdedProjectileEntity shot) {
            shot.setDeltaMovement(cow.getBoundingBox().getCenter().subtract(shot.position()));
            shot.tick();
            helper.assertTrue(shot.isRemoved(), "The real spray did not hit");
        }

        private void tickBody(int ticks) {
            for (int i = 0; i < ticks; i++) {
                level.tickNonPassenger(cow);
            }
        }

        private WriteRequest request(ResourceLocation operation, Entity target) {
            boolean projectile = target instanceof ModdedProjectileEntity;
            SubjectRef.Kind kind = projectile ? SubjectRef.Kind.PROJECTILE : SubjectRef.Kind.MOB;
            return new WriteRequest(level, writer, level.getGameTime(), operation, HANDLER_ID,
                    new SubjectRef.Entity(kind, level.dimension().location(), target.getUUID()),
                    projectile ? WriteRequest.Route.CROSSHAIR : WriteRequest.Route.MARK,
                    new WriteRequest.Parameters(0, "", "", false, Map.of()),
                    new TierView(Set.of(), Map.of("duration_ticks", 20D), Map.of(), false), WriteRequest.Evidence.NONE);
        }

        private void refuse(ResourceLocation operation, Entity entity) {
            helper.assertTrue(PROVIDER.plan(request(operation, entity)) instanceof Refusal,
                    "Invalid dose was offered for overwrite");
        }

        private Write clear(ResourceLocation operation, Entity entity, int duration) {
            WriteRequest request = request(operation, entity);
            WritePlan quote = PROVIDER.plan(request);
            helper.assertTrue(quote instanceof WritePlan.Ready && quote.equals(PROVIDER.plan(request)),
                    "Dose preview refused a live dose or changed its generation");
            WritePlan.Ready ready = (WritePlan.Ready) quote;
            helper.assertTrue(ready.durationTicks() == duration, "Wrong flight or effect deadline");
            ApplyContext apply = new ApplyContext(request, UUID.randomUUID(), request.gameTime(),
                    OptionalLong.of(request.gameTime() + duration), Optional.empty());
            var result = PROVIDER.apply(apply, ready);
            helper.assertTrue(result instanceof Receipt && PROVIDER.apply(apply, ready) instanceof Refusal,
                    "Commit must produce one receipt and reject a stale duplicate");
            Receipt receipt = (Receipt) result;
            return new Write(apply, ready, new Receipt(receipt.version(), receipt.data()));
        }

        private void reloadRecipient(Write write) {
            CompoundTag saved = cow.saveWithoutId(new CompoundTag());
            cow.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            write.undo(helper, RestoreOutcome.UNAVAILABLE);
            cow = EntityType.COW.create(level);
            cow.load(saved);
            helper.assertTrue(level.addFreshEntity(cow), "Could not reload the impacted recipient");
            helper.assertTrue(PROVIDER.reconcile(write.context(RestoreContext.Reason.LOAD), write.receipt())
                            == RestoreOutcome.ACTIVE,
                    "Reload did not reconnect the pending shot");
        }

        @Override
        public void close() {
            shots.forEach(Entity::discard);
            cow.discard();
            writer.discard();
        }
    }
}
