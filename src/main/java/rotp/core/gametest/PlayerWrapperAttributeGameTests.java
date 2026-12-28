package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.adventure.npc.PowerUserMobEntity;
import rotp.core.core.JojoMod;
import rotp.core.init.ModEntityTypes;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_playerwrapper.ServerPlayerLivingWrapper;
import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerWrapperAttributeGameTests {
	private static final ResourceKey<Attribute> PLAYER_ONLY = ResourceKey.create(Registries.ATTRIBUTE,
			ResourceLocation.fromNamespaceAndPath("wrapper_doubles", "player_only"));
	private static final double PLAYER_VALUE = 7;
	private static final List<IAttachmentHolder> NOTED = new ArrayList<>();
	private static final AttachmentType<Integer> PLAYER_DATA = AttachmentType.builder(() -> 0)
			.sync((holder, player) -> {
				NOTED.add(holder);
				return false;
			}, ByteBufCodecs.VAR_INT).build();

	private PlayerWrapperAttributeGameTests() {}

	private static boolean enabled() {
		return Boolean.getBoolean("neoforge.gameTestServer")
				&& JojoMod.MOD_ID.equals(System.getProperty("neoforge.enabledGameTestNamespaces"));
	}

	@SubscribeEvent
	public static void register(RegisterEvent event) {
		if (enabled()) {
			event.register(Registries.ATTRIBUTE, attributes -> attributes.register(PLAYER_ONLY.location(),
					new RangedAttribute("attribute.name.wrapper_doubles.player_only", 0, 0, 100)));
			event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, attachments -> attachments.register(
					ResourceLocation.fromNamespaceAndPath("wrapper_doubles", "player_data"), PLAYER_DATA));
		}
	}

	@SubscribeEvent
	public static void addToPlayers(EntityAttributeModificationEvent event) {
		if (enabled()) {
			event.add(EntityType.PLAYER, BuiltInRegistries.ATTRIBUTE.getHolderOrThrow(PLAYER_ONLY), PLAYER_VALUE);
		}
	}

	@GameTest(template = "empty")
	public static void wrapperKeepsPlayerAttachmentsOffTheBodyNetworkId(GameTestHelper helper) {
		// An ordinary fake player reaches the sync rule. A wrapper keeps its data without sending it as the mob's.
		FakePlayer ordinary = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "AttachmentTest"));
		Player wrapper = new PowerUserMobEntity(helper.getLevel()).asPlayer();
		try {
			ordinary.setData(PLAYER_DATA, 1);
			helper.assertTrue(NOTED.contains(ordinary), "The ordinary fake player never reached the sync rule");
			NOTED.clear();
			wrapper.setData(PLAYER_DATA, 2);
			helper.assertTrue(NOTED.isEmpty(), "The wrapper offered its player data for sync under the body's id");
			helper.assertTrue(wrapper.hasData(PLAYER_DATA) && wrapper.getData(PLAYER_DATA) == 2,
					"The wrapper lost its local attachment");
		}
		finally {
			NOTED.clear();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void characterMobBorrowsPlayerAttributes(GameTestHelper helper) {
		// The character's own long-lived player shares its speed and keeps player-only modifiers.
		PowerUserMobEntity mob = new PowerUserMobEntity(helper.getLevel());
		checkAttributes(helper, mob, mob.asPlayer());
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void villagerBorrowsPlayerAttributes(GameTestHelper helper) {
		// Even an ordinary villager can be given a player's hands for a click.
		Villager villager = new Villager(EntityType.VILLAGER, helper.getLevel());
		checkAttributes(helper, villager, ServerPlayerLivingWrapper.create(villager, null));
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void standBorrowsPlayerAttributes(GameTestHelper helper) {
		// A Stand retains its own movement attributes when it borrows a player's hands.
		StandEntity stand = new StandEntity(ModEntityTypes.STAR_PLATINUM_STAND.get(), helper.getLevel());
		checkAttributes(helper, stand, ServerPlayerLivingWrapper.create(stand, null));
		helper.succeed();
	}

	private static void checkAttributes(GameTestHelper helper, LivingEntity body, Player player) {
		Holder<Attribute> extra = BuiltInRegistries.ATTRIBUTE.getHolderOrThrow(PLAYER_ONLY);
		helper.assertTrue(!body.getAttributes().hasAttribute(extra), "The body already has the player-only attribute");
		helper.assertTrue(player.getAttributeValue(extra) == PLAYER_VALUE, "The wrapper lacks the player's value");
		AttributeInstance instance = player.getAttribute(extra);
		helper.assertTrue(instance != null, "The wrapper has no player-only instance");
		helper.assertTrue(instance == player.getAttribute(extra), "A second lookup replaced the player-only instance");
		helper.assertTrue(instance.getValue() == PLAYER_VALUE, "The instance lacks the player's value");
		player.getLuck();

		Player other = ServerPlayerLivingWrapper.create(body, null);
		AttributeInstance speed = body.getAttribute(Attributes.MOVEMENT_SPEED);
		helper.assertTrue(speed != null && player.getAttribute(Attributes.MOVEMENT_SPEED) == speed,
				"The wrapper did not keep the body's speed instance");
		AttributeModifier fromPlayer = new AttributeModifier(JojoMod.resLoc("from_wrapper"), 1, AttributeModifier.Operation.ADD_VALUE);
		var modifiers = ImmutableMultimap.of(extra, fromPlayer, Attributes.MOVEMENT_SPEED, fromPlayer);
		player.getAttributes().addTransientAttributeModifiers(modifiers);
		helper.assertTrue(player.getAttributeValue(extra) == PLAYER_VALUE + 1, "The wrapper lost its own modifier");
		helper.assertTrue(other.getAttributeValue(extra) == PLAYER_VALUE && !body.getAttributes().hasAttribute(extra),
				"The player-only modifier escaped to another wrapper or its body");
		helper.assertTrue(speed.hasModifier(fromPlayer.id()), "The body missed the wrapper's speed modifier");
		player.getAttributes().removeAttributeModifiers(modifiers);
		helper.assertTrue(!speed.hasModifier(fromPlayer.id()) && player.getAttributeValue(extra) == PLAYER_VALUE,
				"Removing modifiers left one on the body or its wrapper");

		AttributeModifier fromBody = new AttributeModifier(JojoMod.resLoc("from_body"), 2, AttributeModifier.Operation.ADD_VALUE);
		speed.addTransientModifier(fromBody);
		helper.assertTrue(player.getAttributes().hasModifier(Attributes.MOVEMENT_SPEED, fromBody.id())
				&& player.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed.getValue(),
				"The wrapper missed the body's speed modifier");
	}

	@GameTest(template = "empty")
	public static void playerTickHandlerReadsTheCharacterMobsPlayerAttributes(GameTestHelper helper) {
		// A mod can read both the value and the instance on every player tick, including the mob's player.
		Holder<Attribute> extra = BuiltInRegistries.ATTRIBUTE.getHolderOrThrow(PLAYER_ONLY);
		PowerUserMobEntity mob = helper.spawn(ModEntityTypes.CHARACTER.get(), new Vec3(2.5D, 2.0D, 2.5D));
		mob.setNoAi(true);
		int[] ticks = { 0 };
		Consumer<PlayerTickEvent.Pre> listener = event -> {
			Player player = event.getEntity();
			helper.assertTrue(player.getAttributeValue(extra) == PLAYER_VALUE, "Wrong player-only value on tick");
			helper.assertTrue(player.getAttribute(extra).getValue() == PLAYER_VALUE, "Wrong player-only instance on tick");
			if (player == mob.asPlayer()) {
				ticks[0]++;
			}
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, PlayerTickEvent.Pre.class, listener);
		try {
			for (int i = 0; i < 3; i++) {
				mob.tick();
			}
			helper.assertTrue(ticks[0] == 3, "Expected three player ticks from the character mob, got " + ticks[0]);
		}
		finally {
			NeoForge.EVENT_BUS.unregister(listener);
			mob.discard();
		}
		helper.succeed();
	}
}
