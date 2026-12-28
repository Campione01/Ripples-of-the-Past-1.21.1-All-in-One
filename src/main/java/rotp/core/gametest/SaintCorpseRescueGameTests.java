package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SaintCorpseRescueGameTests {
	private static final String BATCH = "jojo_ripples_saint_corpse_rescue";

	private SaintCorpseRescueGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aFewPartsSaveAPlayerWithoutAStand(GameTestHelper helper) throws ReflectiveOperationException {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		checkRescue(helper, scene.victim);
		scene.finish();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aFewPartsSaveACreatureWithoutAStand(GameTestHelper helper) throws ReflectiveOperationException {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		checkRescue(helper, scene.mob(EntityType.HUSK, 3.5, 2.5));
		scene.finish();
	}

	private static void checkRescue(GameTestHelper helper, LivingEntity body) throws ReflectiveOperationException {
		helper.assertFalse(StandSlots.holdsAnyStand(body), "Fixture: the body already has a Stand");
		try (TestCorpse corpse = new TestCorpse(body, 2)) {
			body.setHealth(16.0F);
			body.hurt(body.damageSources().generic(), 2.0F);
			float before = body.getHealth();
			helper.assertTrue(before < 16.0F && before > body.getMaxHealth() / 2.0F,
					"Fixture: the first hit must leave a wound above half health, got " + before);
			helper.assertTrue(corpse.queries == 0, "An ordinary wound made the core count the parts");

			body.invulnerableTime = 0;
			body.hurt(body.damageSources().generic(), 100.0F);
			helper.assertTrue(body.isAlive() && body.getHealth() == before,
					"The lethal blow left " + body.getHealth() + " health instead of " + before);
			helper.assertTrue(corpse.parts == 1, "The rescue left " + corpse.parts + " parts");

			corpse.lets = false;
			body.invulnerableTime = 0;
			body.hurt(body.damageSources().generic(), 100.0F);
			helper.assertTrue(body.isDeadOrDying() && corpse.parts == 1,
					"The core held off a death the corpse did not pay for");
			helper.assertTrue(corpse.queries == 0, "The rescue asked for the whole corpse");
		}
	}

	/** A stand-in rescue of each earlier priority, as another mod would have one; what settles a death at LOWEST is watched. */
	@GameTest(template = "empty", batch = BATCH)
	public static void aPartFallsOnlyWhereNoOtherRescueHelps(GameTestHelper helper) throws ReflectiveOperationException {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		LivingEntity body = scene.victim;
		List<LivingDeathEvent> settled = new ArrayList<>();
		Consumer<LivingDeathEvent> settles = event -> {
			if (event.getEntity() == body) settled.add(event);
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDeathEvent.class, settles);
		try (TestCorpse corpse = new TestCorpse(body, 2)) {
			for (EventPriority priority : List.of(EventPriority.HIGHEST, EventPriority.HIGH, EventPriority.NORMAL, EventPriority.LOW)) {
				Consumer<LivingDeathEvent> rescue = event -> {
					if (event.getEntity() == body) {
						event.setCanceled(true);
						body.setHealth(5.0F);
					}
				};
				NeoForge.EVENT_BUS.addListener(priority, LivingDeathEvent.class, rescue);
				try {
					strikeDown(body);
				}
				finally {
					NeoForge.EVENT_BUS.unregister(rescue);
				}
				helper.assertTrue(body.isAlive() && body.getHealth() == 5.0F && corpse.parts == 2,
						"A part fell although a rescue at " + priority + " helped: " + corpse.parts + " parts, health " + body.getHealth());
				helper.assertTrue(settled.isEmpty(), "A death taken back at " + priority + " was settled");
			}

			strikeDown(body);
			helper.assertTrue(body.isAlive() && body.getHealth() == 5.0F && corpse.parts == 1,
					"No other rescue helped, and no part fell: " + corpse.parts + " parts, health " + body.getHealth());
			helper.assertTrue(settled.isEmpty(), "A death a part had paid for was settled");

			corpse.lets = false;
			strikeDown(body);
			helper.assertTrue(body.isDeadOrDying() && settled.size() == 1, "The real death was settled " + settled.size() + " times");
		}
		finally {
			NeoForge.EVENT_BUS.unregister(settles);
		}
		scene.finish();
	}

	private static void strikeDown(LivingEntity body) {
		body.invulnerableTime = 0;
		body.hurt(body.damageSources().generic(), 100.0F);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void theWholeCorpseGuardsAStandOnlyOnceItsHolderHasOne(GameTestHelper helper)
			throws ReflectiveOperationException {
		FateAttackEvadedGameTests.Scene scene = new FateAttackEvadedGameTests.Scene(helper);
		LivingEntity holder = scene.victim;
		LivingEntity taker = scene.mob(EntityType.HUSK, 3.5, 2.5);
		try (TestCorpse corpse = new TestCorpse(holder, 10)) {
			helper.assertFalse(StandSlots.holdsAnyStand(holder), "Fixture: the holder already has a Stand");
			helper.assertFalse(SaintCorpseHolders.isStandUserWithAll(holder)
					|| SaintCorpseHolders.isStandUserWithAll(scene.level.getServer(), holder.getUUID())
					|| SaintCorpseHolders.keepsStandFrom(holder, taker),
					"The parts alone gave their holder a Stand user's protection");

			StandSlotsGameTests.give(helper, PowerClass.STAND.attachGet(holder), ModStands.STAR_PLATINUM.get());
			helper.assertTrue(SaintCorpseHolders.isStandUserWithAll(holder)
					&& SaintCorpseHolders.isStandUserWithAll(scene.level.getServer(), holder.getUUID())
					&& SaintCorpseHolders.keepsStandFrom(holder, taker),
					"The whole corpse did not protect the Stand from another's hand");
			helper.assertFalse(SaintCorpseHolders.keepsStandFrom(holder, holder), "The holder lost control of the Stand");
			helper.assertTrue(corpse.parts == 10, "Protecting the Stand cost a part");

			holder.invulnerableTime = 0;
			holder.hurt(holder.damageSources().generic(), 1000.0F);
			helper.assertTrue(holder.isAlive() && corpse.parts == 9
					&& !SaintCorpseHolders.isStandUserWithAll(holder) && !SaintCorpseHolders.keepsStandFrom(holder, taker),
					"Nine parts still guard the Stand");
		}
		scene.finish();
	}

	private static final class TestCorpse implements SaintCorpseHolders.Corpse, AutoCloseable {
		private final LivingEntity holder;
		private final Field registration;
		private int parts;
		private boolean lets = true;
		private int queries;

		TestCorpse(LivingEntity holder, int parts) throws NoSuchFieldException {
			this.holder = holder;
			this.parts = parts;
			registration = SaintCorpseHolders.class.getDeclaredField("owned");
			registration.setAccessible(true);
			SaintCorpseHolders.register(JojoMod.resLoc("gametest_corpse"), this);
		}

		@Override
		public boolean isWholeWith(LivingEntity body) {
			queries++;
			return body == holder && parts == 10;
		}

		@Override
		public boolean dropOnePart(LivingEntity body) {
			if (body != holder || !lets) {
				return false;
			}
			parts--;
			return true;
		}

		@Override
		public void close() throws IllegalAccessException {
			// Registration succeeds only on an empty server. Leave it empty for the next test.
			registration.set(null, null);
		}
	}
}
