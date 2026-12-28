package rotp.core.gametest;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.api.stand.StandStatRank;

@GameTestHolder("rotp_body_scale")
@PrefixGameTestTemplate(false)
public final class SmallBodyRankGameTests {
	private static final BlockPos TARGET = new BlockPos(1, 2, 1);

	private SmallBodyRankGameTests() {}

	@GameTest(template = "empty")
	public static void smallBodyOutlineUsesCurrentStateAndCollision(GameTestHelper helper) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		helper.setBlock(TARGET.below(), Blocks.STONE);
		try {
			user.getAttribute(Attributes.SCALE).setBaseValue(0.5); // D
			check(helper, user, Blocks.COBWEB.defaultBlockState(), true);
			check(helper, user, snow(2), true);
			check(helper, user, snow(3), false);
			user.getAttribute(Attributes.SCALE).setBaseValue(0.8); // C
			check(helper, user, snow(5), true);
			check(helper, user, snow(6), false);
			check(helper, user, Blocks.OAK_STAIRS.defaultBlockState(), false);
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	// R775: a double slab keeps the slab tag but fills its block, so it takes the full block rank
	@GameTest(template = "empty")
	public static void smallBodyDoubleSlabTakesTheFullBlockRank(GameTestHelper helper) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		helper.setBlock(TARGET.below(), Blocks.STONE);
		try {
			user.getAttribute(Attributes.SCALE).setBaseValue(0.8); // C
			check(helper, user, Blocks.OAK_SLAB.defaultBlockState(), true);
			check(helper, user, Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP), true);
			check(helper, user, Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE), false);
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	private static BlockState snow(int layers) {
		return Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers);
	}

	@GameTest(template = "empty")
	public static void smallBodyTagsOverrideOutlineAndSlabs(GameTestHelper helper) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var blocks = helper.getLevel().registryAccess().registryOrThrow(Registries.BLOCK);
		Map<TagKey<Block>, List<Holder<Block>>> original = new IdentityHashMap<>();
		blocks.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
		var bound = new IdentityHashMap<>(original);
		bound.put(tag("full"), List.of(blocks.wrapAsHolder(Blocks.COBBLESTONE_SLAB)));
		bound.put(tag("half"), List.of(blocks.wrapAsHolder(Blocks.GOLD_BLOCK)));
		bound.put(tag("decoration"), List.of(blocks.wrapAsHolder(Blocks.CLAY)));
		try {
			blocks.bindTags(bound);
			user.getAttribute(Attributes.SCALE).setBaseValue(0.8); // C
			check(helper, user, Blocks.COBBLESTONE_SLAB.defaultBlockState(), false);
			check(helper, user, Blocks.GOLD_BLOCK.defaultBlockState(), true);
			user.getAttribute(Attributes.SCALE).setBaseValue(0.5); // D
			check(helper, user, Blocks.GOLD_BLOCK.defaultBlockState(), false);
			check(helper, user, Blocks.CLAY.defaultBlockState(), true);
		}
		finally {
			blocks.bindTags(original);
			user.discard();
		}
		helper.succeed();
	}

	private static TagKey<Block> tag(String name) {
		return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("rotp", "small_body/" + name));
	}

	private static void check(GameTestHelper helper, Player user, BlockState state, boolean allowed) {
		helper.setBlock(TARGET, state);
		boolean result = StandBlockBreaking.canBreak(helper.getLevel(), helper.absolutePos(TARGET), user);
		helper.assertTrue(result == allowed, "Unexpected permission for " + state + " at scale " + user.getScale());
	}

	@GameTest(template = "empty")
	public static void smallBodyHintIsPerPlayer(GameTestHelper helper) {
		class Miner extends FakePlayer {
			int hints;

			Miner() {
				super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SmallMiner"));
			}

			@Override
			public void displayClientMessage(Component message, boolean actionBar) {
				if (actionBar && message.equals(Component.translatable("jojo_ripples.message.too_small_to_break"))) hints++;
			}
		}
		for (int i = 0; i < 2; i++) {
			Miner player = new Miner();
			try {
				player.setGameMode(GameType.SURVIVAL);
				player.getAttribute(Attributes.SCALE).setBaseValue(0.5);
				check(helper, player, Blocks.DIRT.defaultBlockState(), false);
				check(helper, player, Blocks.STONE.defaultBlockState(), false);
				helper.assertTrue(player.hints == 1, "Expected one action bar hint per player, got " + player.hints);
			}
			finally {
				player.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyRanksAndSpeedTableSync(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<StandStatRank> full = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("standBodyScale", "smallBodyFullBlockRank"));
		ModConfigSpec.ConfigValue<Double> speedD = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("standBodyScale", "smallBodyBreakSpeedD"));
		var previous = full.get();
		double previousSpeed = speedD.get();
		var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		try {
			full.set(StandStatRank.D);
			speedD.set(0.3);
			user.getAttribute(Attributes.SCALE).setBaseValue(0.5);
			check(helper, user, Blocks.DIRT.defaultBlockState(), true);
			helper.assertTrue(StandBlockBreaking.factor(user) == 0.375F, "D should now be 0.3 / 0.8 of B");
			new JojoModConfig.Common.SyncedValues(JojoModConfig.getCommonConfigInstance(false)).writeToBuf(buffer);
			JojoModConfig.applySyncedConfig(new JojoModConfig.Common.SyncedValues(buffer));
			var client = JojoModConfig.getCommonConfigInstance(true).standBodyScale;
			helper.assertTrue(!buffer.isReadable() && client.smallBodyFullBlockRank.get() == StandStatRank.D
					&& client.smallBodyHalfBlockRank.get() == StandStatRank.C
					&& client.smallBodyDecorationRank.get() == StandStatRank.D
					&& client.smallBodyBreakSpeedD.get() == 0.3, "Mining settings did not round trip");
		}
		finally {
			full.set(previous);
			speedD.set(previousSpeed);
			JojoModConfig.resetSyncedConfig();
			buffer.release();
			user.discard();
		}
		helper.succeed();
	}
}
