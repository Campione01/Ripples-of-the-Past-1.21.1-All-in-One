package rotp.core.gametest;

import rotp.core.JojoModLivingVariables;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.entity.HamonSendoOverdriveEntity;
import rotp.core.init.ModEntityTypes;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The living variables a save carries, and what they put back on load. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LivingVariablesSaveGameTests {
	private LivingVariablesSaveGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void anUnappliedBodyHealthFractionIsSavedAgain(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Pig pig = EntityType.PIG.create(level);
		try {
			JojoModLivingVariables vars = JojoModLivingVariables.get(pig);
			CompoundTag loaded = new CompoundTag();
			loaded.putFloat("BodyHealthFraction", 0.5F);
			vars.deserializeNBT(level.registryAccess(), loaded);
			// saved again before its first tick, as an entity in a chunk that does not tick
			CompoundTag saved = vars.serializeNBT(level.registryAccess());
			helper.assertTrue(saved.contains("BodyHealthFraction") && saved.getFloat("BodyHealthFraction") == 0.5F,
					"A loaded body health fraction was dropped by the next save: " + saved);
		}
		finally {
			pig.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void anExpiredDyingBodyKeepsItsPenaltiesAfterLoading(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Pig pig = EntityType.PIG.create(level);
		try {
			CompoundTag loaded = new CompoundTag();
			loaded.putInt("DeadBody", 0);
			loaded.putInt("DeadBodyDuration", 200);
			JojoModLivingVariables.get(pig).deserializeNBT(level.registryAccess(), loaded);
			var speed = pig.getAttribute(Attributes.MOVEMENT_SPEED);
			helper.assertTrue(speed != null && speed.getModifier(JojoMod.resLoc("dying_body_movement_speed")) != null,
					"A dying body whose timer ran out lost its slowness on loading");
		}
		finally {
			pig.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void loadingABodyThatIsNotDyingAddsNoAttribute(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Pig pig = EntityType.PIG.create(level);
		try {
			ListTag before = pig.getAttributes().save();
			JojoModLivingVariables.get(pig).deserializeNBT(level.registryAccess(), new CompoundTag());
			ListTag after = pig.getAttributes().save();
			// a save that put an untouched attribute next to the others no longer equals the state it was taken from
			helper.assertTrue(after.equals(before),
					"Loading a body that is not dying added attributes to its save: " + before + " -> " + after);
		}
		finally {
			pig.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aSendoWaveWithNoImmunityBlocksNoOtherWave(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Pig pig = EntityType.PIG.create(level);
		HamonSendoOverdriveEntity first = ModEntityTypes.SENDO_HAMON_OVERDRIVE.get().create(level);
		HamonSendoOverdriveEntity second = ModEntityTypes.SENDO_HAMON_OVERDRIVE.get().create(level);
		try {
			JojoModLivingVariables vars = JojoModLivingVariables.get(pig);
			helper.assertTrue(vars.tryHurtFromSendoOverdrive(first, 0), "Fixture: the first wave could not hurt");
			helper.assertTrue(vars.tryHurtFromSendoOverdrive(second, 4),
					"A wave that gave no immunity kept every later wave off for good");
		}
		finally {
			pig.discard();
			first.discard();
			second.discard();
		}
		helper.succeed();
	}
}
