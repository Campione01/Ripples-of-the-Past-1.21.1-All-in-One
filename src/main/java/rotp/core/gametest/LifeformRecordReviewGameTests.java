package rotp.core.gametest;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.creature.OrderParam;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GELifeformRecordEvents;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.standpower.effect.UserStandEffects;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LifeformRecordReviewGameTests {
	private static final String AGED = "jojo_ripples_creature_review_records";
	private static final int AGE = GECreatedLifeformEffect.COUNTED_TICKS + 20;
	private static final int TIMEOUT = AGE + GameTestWorldAge.SPARE_TICKS;

	private LifeformRecordReviewGameTests() {}

	@GameTest(template = "empty", batch = AGED, timeoutTicks = TIMEOUT)
	public static void aPermanentRecordDetachesOnLogoutAndReattachesOnReturn(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, AGE, () -> {
			CreatureScene scene = CreatureScene.open(helper, 198);
			var owner = scene.player("RecordOwner", scene.at(0, 0));
			var power = scene.goldExperience(owner, false);
			var cow = scene.mob(EntityType.COW, scene.at(3, 0), false);
			var id = cow.getUUID();
			var record = scene.lifeformCreatedAt(power, cow, scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS);
			power.userStandEffects.tick();
			var last = record.getLastPos();
			helper.assertTrue(record.getTarget() == cow && last != null, "The fixture must have a live indexed record");
			NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
			helper.assertTrue(!record.isStopped() && record.getTarget() == null && id.equals(record.getTargetUUID())
					&& UserStandEffects.getEffectsTargetedBy(cow, ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get()).findAny().isEmpty(),
					"Logout retained a live lifeform reference or lost the saved record");
			cow.discard();
			Cow returning = reappear(scene, id, 5);
			var at = returning.position();
			helper.assertTrue(last.equals(record.getLastPos()),
					"A logged-out record still responded to the lifeform's arrival");
			NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(owner));
			helper.assertTrue(record.getTarget() == returning && at.equals(record.getLastPos())
					&& GoldExperienceLifeformRoster.rows(owner).stream().anyMatch(row -> row.id().equals(id) && !row.counts()),
					"Login did not reconnect the saved permanent record");
			returning.discard();
			helper.assertTrue(reappear(scene, id, 8).position().equals(record.getLastPos()),
					"The reconnected record was not indexed for the next arrival");
			helper.succeed();
		});
	}

	private static Cow reappear(CreatureScene scene, java.util.UUID id, int x) {
		Cow cow = EntityType.COW.create(scene.level);
		var pos = scene.at(x, 0);
		cow.setUUID(id);
		cow.moveTo(pos.x, pos.y, pos.z);
		scene.onClose(cow::discard);
		scene.helper.assertTrue(scene.level.addFreshEntity(cow), "The unloaded lifeform must return");
		return cow;
	}

	@GameTest(template = "empty", batch = AGED, timeoutTicks = TIMEOUT)
	public static void forgottenLifeformsStillDropNoXp(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, AGE, () -> {
			CreatureScene scene = CreatureScene.open(helper, 199);
			var owner = scene.player("FormXpOwner", scene.at(0, 0));
			var power = scene.goldExperience(owner, false);
			var young = scene.mob(EntityType.COW, scene.at(2, 0), false);
			scene.lifeform(power, young);
			LivingExperienceDropEvent legacy = new LivingExperienceDropEvent(young, owner, 3);
			GELifeformRecordEvents.onLifeformExperienceDrop(legacy);
			helper.assertTrue(legacy.isCanceled(), "A live record must still suppress XP for an old unstamped lifeform");

			var old = scene.mob(EntityType.COW, scene.at(4, 0), false);
			var record = scene.lifeformCreatedAt(power, old, scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS);
			power.userStandEffects.tick();
			helper.assertTrue(GoldExperienceLifeformRoster.forget(owner, old.getUUID()) == GoldExperienceLifeformRoster.Answer.FORGOTTEN,
					"The permanent fixture could not be forgotten");
			power.userStandEffects.tick();
			helper.assertTrue(record.isStopped() && old.isAlive(), "The fixture must have lost its record and kept its lifeform");
			LivingExperienceDropEvent natural = new LivingExperienceDropEvent(scene.mob(EntityType.COW, scene.at(7, 0), false), owner, 3);
			LivingExperienceDropEvent forgotten = new LivingExperienceDropEvent(old, owner, 3);
			GELifeformRecordEvents.onLifeformExperienceDrop(natural);
			GELifeformRecordEvents.onLifeformExperienceDrop(forgotten);
			helper.assertTrue(forgotten.isCanceled() && !natural.isCanceled(), "XP did not follow durable lifeform provenance");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_review_tier_change")
	public static void retainedLifeformsGetTheNewDefenceRadiusOnStandChange(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 196);
		var owner = scene.player("TierChangeOwner", scene.at(0, 0));
		var wolf = scene.mob(EntityType.WOLF, scene.at(3, 0), false);
		var power = scene.goldExperience(owner, false);
		var standId = power.getPowerType().getId();
		var tier = new AtomicReference<>(LifeformTier.GOLD_EXPERIENCE);
		LifeformTier.register(standId, powerNow -> tier.get());
		scene.onClose(() -> LifeformTier.forget(standId));
		scene.lifeform(power, wolf);
		power.userStandEffects.tick();
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.STANCE.get(), OrderParam.mode("defensive")).isOrdered()
				&& CreatureBonds.bondOf(wolf).defenceRadius() == 12.0D, "The creature must start Defensive at the GE radius");
		tier.set(new LifeformTier(32, LifeformTier.NO_LEASH, 0.5F, 0.5F, 1.5F, 32.0D, 1, 1.5F, 3.0F));
		power.userStandEffects.onStandChanged(owner);
		helper.assertTrue(CreatureBonds.bondOf(wolf).defenceRadius() == 32.0D,
				"A live Defensive order kept the previous tier's cached bond");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_review_tier_tick", timeoutTicks = TIMEOUT)
	public static void theLifeformTickLooksUpTheTierOnceAndSkipsPermanentRecords(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, AGE, () -> {
			CreatureScene scene = CreatureScene.open(helper, 196);
			var owner = scene.player("TierTickOwner", scene.at(0, 0));
			var power = scene.goldExperience(owner, false);
			var id = power.getPowerType().getId();
			var calls = new AtomicInteger();
			LifeformTier.register(id, ignored -> {
				calls.incrementAndGet();
				return LifeformTier.GOLD_EXPERIENCE;
			});
			scene.onClose(() -> LifeformTier.forget(id));
			var young = scene.mob(EntityType.COW, scene.at(3, 0), false);
			var old = scene.mob(EntityType.COW, scene.at(6, 0), false);
			scene.lifeform(power, young);
			scene.lifeformCreatedAt(power, old, scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS);
			power.userStandEffects.tick();
			calls.set(0);
			power.userStandEffects.tick();
			helper.assertTrue(calls.get() == 1 && young.isAlive() && old.isAlive(),
					"The live and permanent records resolved the tier " + calls.get() + " times");
			helper.succeed();
		});
	}
}
