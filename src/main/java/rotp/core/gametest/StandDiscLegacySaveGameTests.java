package rotp.core.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Worlds and discs saved before discs had identities (r774: a count per Stand, a boolean disc mark). */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandDiscLegacySaveGameTests {
	private static final ResourceLocation STAR = JojoMod.resLoc("star_platinum");
	private static final ResourceLocation WORLD = JojoMod.resLoc("the_world");
	private static final ResourceLocation HIEROPHANT = JojoMod.resLoc("hierophant_green");

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void r774DiscCountsLoadAsUnidentifiedRecords(GameTestHelper helper) {
		var registries = helper.getLevel().registryAccess();
		CompoundTag old = new CompoundTag();
		CompoundTag holders = new CompoundTag();
		UUID holder = UUID.randomUUID();
		holders.putString(holder.toString(), WORLD.toString());
		old.put("Holders", holders);
		CompoundTag counts = new CompoundTag();
		counts.putInt(STAR.toString(), 2);
		counts.putInt(WORLD.toString(), 1);
		old.put("OnDisc", counts);

		StandHolders loaded = StandHolders.load(old, registries);
		helper.assertTrue(loaded.getOnDisc(STAR) == 2 && loaded.getOnDisc(WORLD) == 1
				&& loaded.counter.getSeenOnServer(STAR) == 2 && loaded.counter.getSeenOnServer(WORLD) == 2
				&& WORLD.equals(loaded.getHeld(holder)) && loaded.discRecords().size() == 3,
				"r774 disc counts were not kept: star " + loaded.getOnDisc(STAR) + ", world " + loaded.getOnDisc(WORLD));
		helper.assertTrue(loaded.isDirty(), "A converted r774 record must be written in the new format");
		CompoundTag saved = loaded.save(new CompoundTag(), registries);
		CompoundTag savedDiscs = saved.getCompound("OnDisc");
		helper.assertTrue(savedDiscs.size() == 3 && savedDiscs.getAllKeys().stream()
				.allMatch(key -> savedDiscs.getTagType(key) == Tag.TAG_STRING && UUID.fromString(key).version() == 3),
				"The converted records were not saved as unidentified disc records: " + savedDiscs);
		helper.assertTrue(StandHolders.load(old, registries).save(new CompoundTag(), registries).equals(saved),
				"Loading the same r774 save twice gave different records");
		StandHolders reloaded = StandHolders.load(saved, registries);
		helper.assertTrue(reloaded.getOnDisc(STAR) == 2 && reloaded.getOnDisc(WORLD) == 1 && !reloaded.isDirty(),
				"The converted records did not survive a reload");

		UUID marked = UUID.randomUUID();
		reloaded.putOnDisc(marked, STAR);
		helper.assertTrue(reloaded.takeUnidentifiedFromDisc(STAR) && reloaded.takeUnidentifiedFromDisc(STAR)
				&& !reloaded.takeUnidentifiedFromDisc(STAR) && reloaded.discRecords().contains(STAR + "#" + marked),
				"An r774 disc spent a marked disc's record");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void countOnlyRemovalKeepsMarkedDiscRecords(GameTestHelper helper) {
		StandHolders holders = new StandHolders();
		UUID marked = UUID.randomUUID();
		holders.putOnDisc(STAR);
		holders.putOnDisc(marked, STAR);
		helper.assertTrue(holders.takeFromDisc(STAR) && holders.takeFromDisc(marked, STAR) && holders.getOnDisc(STAR) == 0,
				"A count-only removal spent a marked disc's record");
		holders.putOnDisc(marked, STAR);
		helper.assertTrue(holders.takeFromDisc(STAR) && holders.getOnDisc(STAR) == 0,
				"With no unidentified record, a count-only removal still undoes the latest record");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void perPlayerCountsSurviveSerialization(GameTestHelper helper) {
		ServerDuplicateCounter counter = new ServerDuplicateCounter(ServerDuplicateCounter.UniquenessPriority.ON_SERVER);
		UUID player = UUID.randomUUID();
		counter.incrementCounter(player, STAR);
		counter.incrementCounter(player, STAR);
		ServerDuplicateCounter copy = new ServerDuplicateCounter(ServerDuplicateCounter.UniquenessPriority.ON_SERVER);
		copy.deserializeNBT(counter.serializeNBT());
		helper.assertTrue(copy.getSeenByPlayer(player, STAR) == 2 && copy.getSeenOnServer(STAR) == 2,
				"Per-player counts did not survive serialization: " + copy.getSeenByPlayer(player, STAR));
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void r774MarkedDiscRetiresOneUnidentifiedRecord(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(HIEROPHANT);
		helper.assertTrue(type != null, "Missing registered Hierophant Green");
		StandHolders holders = StandHolders.get(level.getServer());
		int before = holders.getOnDisc(HIEROPHANT);
		FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "DiscLegacyMark"));
		Pig mob = EntityType.PIG.create(level);
		Pig second = EntityType.PIG.create(level);
		PowerClass.STAND.attachGet(mob);
		ItemStack marked = StandDiscItem.withStand(new StandInstance(type));
		try {
			holders.putOnDisc(HIEROPHANT);
			StandDiscItem.markPutOut(player, marked);
			ItemStack old = StandDiscItem.withStand(new StandInstance(type));
			CustomData.update(DataComponents.CUSTOM_DATA, old, tag -> tag.putBoolean(StandDiscItem.PUT_OUT_TAG, true));
			helper.assertTrue(StandDiscItem.isPutOut(old) && holders.getOnDisc(HIEROPHANT) == before + 2,
					"An r774 marked disc does not count as holding a taken Stand");
			helper.assertTrue(StandDiscItem.giveStandFromDisc(mob, old), "A mob could not take the r774 disc");
			helper.assertTrue(!StandDiscItem.isPutOut(old) && holders.getOnDisc(HIEROPHANT) == before + 1
					&& StandDiscItem.isPutOut(marked), "Using an r774 disc did not retire exactly its own reservation");
			ItemStack stray = StandDiscItem.withStand(new StandInstance(type));
			CustomData.update(DataComponents.CUSTOM_DATA, stray, tag -> tag.putBoolean(StandDiscItem.PUT_OUT_TAG, true));
			PowerClass.STAND.attachGet(second);
			helper.assertTrue(StandDiscItem.giveStandFromDisc(second, stray), "A mob could not take the second r774 disc");
			helper.assertTrue(holders.getOnDisc(HIEROPHANT) == before + 1,
					"An r774 disc with no unidentified record left spent a marked disc's record");
			StandDiscItem.takePutOut(player, marked);
			helper.assertTrue(holders.getOnDisc(HIEROPHANT) == before, "The marked disc's own record was gone");
		}
		finally {
			StandDiscItem.takePutOut(player, marked);
			while (holders.getOnDisc(HIEROPHANT) > before && holders.takeUnidentifiedFromDisc(HIEROPHANT)) {
			}
			mob.discard();
			second.discard();
			player.discard();
		}
		helper.assertTrue(holders.getOnDisc(HIEROPHANT) == before, "The test left a Hierophant Green disc record");
		helper.succeed();
	}
}
