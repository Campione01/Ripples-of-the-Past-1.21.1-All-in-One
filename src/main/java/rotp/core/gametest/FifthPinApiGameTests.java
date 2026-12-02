package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.time.event.UniverseResetExemptionEvent;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.condition.ConditionCheck;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FifthPinApiGameTests {
	private static final String COVERAGE_OWNER = "coverage_fixture";

	@GameTest(template = "empty")
	public static void worldEffectCoverageMatchesLiveOccurrenceAndSubject(GameTestHelper helper) {
		var level = helper.getLevel();
		var near = helper.spawn(EntityType.COW, new BlockPos(1, 1, 1));
		var far = helper.spawn(EntityType.COW, new BlockPos(4, 1, 1));
		var nether = level.getServer().getLevel(Level.NETHER);
		helper.assertTrue(nether != null, "Coverage fixture needs a second dimension");
		var elsewhere = EntityType.COW.create(nether);
		helper.assertTrue(elsewhere != null, "Coverage fixture could not create its cross-dimension subject");
		elsewhere.setPos(near.position());
		var visible = new AtomicBoolean(true);
		var suspended = new AtomicBoolean(false);
		var active = new AtomicBoolean(true);
		var queries = new AtomicInteger();
		var first = slow("first", near);
		var second = slow("second", near);
		try (var provider = WorldEffects.register(COVERAGE_OWNER, query ->
				query != level ? List.of() : active.get() ? List.of(first, second) : List.of(second))) {
			var firstRow = WorldEffects.find(level, new WorldEffects.Key(COVERAGE_OWNER, "first")).orElseThrow();
			var secondRow = WorldEffects.find(level, new WorldEffects.Key(COVERAGE_OWNER, "second")).orElseThrow();
			helper.assertFalse(firstRow.covers(near), "Legacy providers must default to no coverage");
			try (var coverage = WorldEffects.registerCoverage(COVERAGE_OWNER, (query, id, subject) -> {
				queries.incrementAndGet();
				return query == level && visible.get() && !suspended.get() &&
						subject.distanceToSqr(id.equals("first") ? near : far) < 1;
			})) {
				helper.assertTrue(firstRow.covers(near) && !firstRow.covers(far)
								&& secondRow.covers(far) && !secondRow.covers(near),
						"Coverage must keep each effect occurrence and its subject distinct");
				int before = queries.get();
				helper.assertFalse(firstRow.covers(elsewhere), "Coverage accepted a cross-dimension subject");
				helper.assertTrue(queries.get() == before, "The provider was queried for a cross-dimension subject");
				suspended.set(true);
				helper.assertFalse(firstRow.covers(near), "Coverage ignored the provider's suspension");
				suspended.set(false);
				visible.set(false);
				helper.assertFalse(firstRow.covers(near), "Coverage ignored the provider's perception gate");
				visible.set(true);
				active.set(false);
				helper.assertFalse(firstRow.covers(near), "Coverage accepted a stopped occurrence");
				helper.assertTrue(secondRow.covers(far), "Removing one occurrence ended another owner's row");
			}
		} finally {
			elsewhere.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void worldEffectCoverageCloseKeepsLegacyProvider(GameTestHelper helper) {
		String modId = "coverage_close_fixture";
		ServerLevel level = helper.getLevel();
		var target = helper.spawn(EntityType.COW, new BlockPos(1, 1, 1));
		var effect = slow("first", target);
		try (var provider = WorldEffects.register(modId, query -> query == level ? List.of(effect) : List.of())) {
			var row = WorldEffects.find(level, new WorldEffects.Key(modId, "first")).orElseThrow();
			helper.assertFalse(row.covers(target), "Legacy provider unexpectedly has coverage");
			try (var coverage = WorldEffects.registerCoverage(modId, (query, id, entity) -> entity == target)) {
				helper.assertTrue(row.covers(target), "Optional coverage did not bind to the legacy provider");
			}
			helper.assertFalse(row.covers(target), "Closing coverage left it in force");
			helper.assertTrue(WorldEffects.find(level, row.key()).isPresent(),
					"Closing coverage removed the legacy provider's effect list");
		}
		helper.succeed();
	}

	private static WorldEffects.Effect slow(String id, LivingEntity owner) {
		return new WorldEffects.Effect(id, owner, WorldEffects.Type.SLOW_FIELD, Component.literal(id),
				new WorldEffects.Magnitude(0.5, "multiplier"), null, null, null);
	}

	@GameTest(template = "empty")
	public static void universeResetNoticeIsSynchronousAndSeparateFromRewind(GameTestHelper helper) {
		var level = helper.getLevel();
		var player = new ServerPlayer(level.getServer(), level,
				new GameProfile(UUID.randomUUID(), "UniverseNoticeMock"), ClientInformation.createDefault());
		var notice = new ArrayList<UniverseResetExemptionEvent>();
		var rewinds = new AtomicInteger();
		var thread = Thread.currentThread();
		Consumer<UniverseResetExemptionEvent> receive = event -> {
			helper.assertTrue(Thread.currentThread() == thread, "Universe notice was dispatched off the server thread");
			notice.add(event);
		};
		Consumer<RewindAppliedEvent> rewind = ignored -> rewinds.incrementAndGet();
		NeoForge.EVENT_BUS.addListener(receive);
		NeoForge.EVENT_BUS.addListener(rewind);
		try {
			var source = JojoMod.resLoc("universe_test");
			var owner = UUID.randomUUID();
			var name = Component.literal("Acceleration owner");
			long point = helper.getLevel().getGameTime();
			UniverseResetExemptionEvent.post(player, source, 7, point, owner, name);
			UniverseResetExemptionEvent.post(player, source, 8, point + 1, null, null);
			helper.assertTrue(notice.size() == 2 && rewinds.get() == 0,
					"Universe exemptions did not emit their own independent notifications");
			var emitted = notice.getFirst();
			helper.assertTrue(emitted.getPlayer() == player && emitted.getSource().equals(source)
							&& emitted.getEpoch() == 7 && emitted.getRewindPoint() == point
							&& owner.equals(emitted.getOwnerId()) && name.equals(emitted.getOwnerName())
							&& !ICancellableEvent.class.isInstance(emitted),
					"Universe exemption lost its authoritative data or became cancellable");
			helper.assertTrue(notice.getLast().getEpoch() == 8 && notice.getLast().getOwnerId() == null
							&& notice.getLast().getOwnerName() == null,
					"Universe exemption fabricated an absent author");
		} finally {
			NeoForge.EVENT_BUS.unregister(receive);
			NeoForge.EVENT_BUS.unregister(rewind);
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void abilityRefusalNonInterruptingOptInKeepsLegacyBehavior(GameTestHelper helper) {
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var stand = ModStands.STAR_PLATINUM.get();
		var power = PowerClass.STAND.attachGet(user);
		power.setStand(stand);
		var pause = new Ability(ModStandAbilities.PUNCH.get(), new AbilityId(PowerClass.STAND, stand.getId(), "fixture_pause")) {
			@Override
			public boolean endsOtherHoldOnPress() {
				return false;
			}
		};
		var normal = power.getAbility("punch");
		var manual = power.getAbility("manual_control");
		var release = ModStandAbilities.GRAB_RELEASE.get().createInstance(
				new AbilityId(PowerClass.STAND, stand.getId(), "grab_release"));
		helper.assertTrue(normal != null && manual != null, "Refusal fixture is missing the core moveset");
		var legacyId = JojoMod.resLoc("ability_refusal_legacy_test");
		var optInId = JojoMod.resLoc("ability_refusal_non_interrupting_test");
		var legacyCalls = new AtomicInteger();
		var optInCalls = new AtomicInteger();
		var legacy = ConditionCheck.createNegative(Component.literal("Legacy refusal"));
		var optIn = ConditionCheck.createNegative(Component.literal("Opt-in refusal"));
		AbilityRefusals.register(legacyId, (ability, context, target) -> {
			if (target == user) {
				legacyCalls.incrementAndGet();
				return legacy;
			}
			return null;
		});
		AbilityRefusals.register(optInId, (ability, context, target) -> {
			if (target == user) {
				optInCalls.incrementAndGet();
				return ability == pause ? optIn : null;
			}
			return null;
		}, true);
		try {
			helper.assertTrue(pause.checkConditions(power) == optIn && legacyCalls.get() == 0 && optInCalls.get() == 1,
					"Non-interrupting press must ask only opted-in refusals");
			helper.assertTrue(AbilityRefusals.refusal(normal, power) == legacy && optInCalls.get() == 1,
					"Legacy refusal lost its registration priority for interrupting presses");
			helper.assertTrue(AbilityRefusals.refusal(manual, power) == null && AbilityRefusals.refusal(release, power) == null
							&& legacyCalls.get() == 1,
					"Legacy refusal changed the normal manual-control key");
			AbilityRefusals.unregister(optInId);
			helper.assertTrue(AbilityRefusals.refusal(pause, power) == null && legacyCalls.get() == 1,
					"Unregistering an opt-in refusal changed the legacy policy");
		} finally {
			AbilityRefusals.unregister(optInId);
			AbilityRefusals.unregister(legacyId);
			user.discard();
		}
		helper.succeed();
	}
}
