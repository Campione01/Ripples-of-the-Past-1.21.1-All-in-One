package rotp.core.mrpresident;

import rotp.core.api.entity.HostIdChangedEvent;
import rotp.core.api.stand.StandDamageAuthorizers;
import rotp.core.core.JojoMod;
import rotp.core.init.ModStatusEffects;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** The rotp_mrpresident add-on's game rules for a player who holds Mr. President (its MrPresidentEvents). */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class MrPresidentPlayerEvents {
	public static final double KEY_DAMAGE = 8.0;
	public static final double KEY_ATTACK_SPEED = -2.2;
	private static final ResourceLocation BASE_ATTACK_DAMAGE = ResourceLocation.withDefaultNamespace("base_attack_damage");
	private static final ResourceLocation BASE_ATTACK_SPEED = ResourceLocation.withDefaultNamespace("base_attack_speed");
	private static final EntityDimensions TURTLE_SIZE = EntityDimensions.scalable(1.0F, 0.5F).withEyeHeight(0.35F);

	private MrPresidentPlayerEvents() {}

	@SubscribeEvent
	public static void onCommonSetup(FMLCommonSetupEvent event) {
		// a player's own key in his hand hits Stands as a weapon
		StandDamageAuthorizers.register(JojoMod.resLoc("mr_president_key"), query -> query.source().getDirectEntity() == query.attacker()
				&& MrPresidentPlayerRooms.isPlayerKey(query.attacker().getMainHandItem())
				&& MrPresidentPlayerRooms.keyFits(query.attacker().getMainHandItem(), query.attacker().getUUID()));
	}

	@SubscribeEvent
	public static void onKeyAttributes(ItemAttributeModifierEvent event) {
		if (MrPresidentPlayerRooms.isPlayerKey(event.getItemStack())) {
			event.addModifier(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE, KEY_DAMAGE,
					AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
			event.addModifier(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED, KEY_ATTACK_SPEED,
					AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
		}
	}

	@SubscribeEvent
	public static void onIncomingDamage(LivingIncomingDamageEvent event) {
		if (event.getEntity().hasEffect(ModStatusEffects.MR_PRESIDENT_TURTLE_FORM)) {
			event.setAmount(event.getAmount() * MrPresidentTurtleFormEffect.DAMAGE_TAKEN);
		}
	}

	@SubscribeEvent
	public static void onEntitySize(EntityEvent.Size event) {
		if (event.getEntity() instanceof Player player && player.isAddedToLevel()
				&& player.hasEffect(ModStatusEffects.MR_PRESIDENT_TURTLE_FORM)) {
			event.setNewSize(TURTLE_SIZE);
		}
	}

	@SubscribeEvent
	public static void onPlayerTick(PlayerTickEvent.Post event) {
		Player player = event.getEntity();
		// the effect comes and goes on each side: the size follows it there
		boolean turtle = player.hasEffect(ModStatusEffects.MR_PRESIDENT_TURTLE_FORM);
		boolean turtleSized = player.getBbWidth() == TURTLE_SIZE.width() && player.getBbHeight() == TURTLE_SIZE.height();
		if (turtle != turtleSized) {
			player.refreshDimensions();
		}
		if (player instanceof ServerPlayer serverPlayer && !MrPresidentPlayerRooms.isRoomDimension(player)
				&& MrPresidentPlayerRooms.hasMrPresident(player)) {
			if (player.tickCount % 5 == 0) {
				MrPresidentPlayerRooms.rooms(serverPlayer.server).rememberOwnerPosition(player);
			}
			if (turtle) {
				MrPresidentPlayerRooms.captureFalling(serverPlayer);
			}
		}
	}

	@SubscribeEvent
	public static void onServerTickStart(ServerTickEvent.Pre event) {
		MrPresidentRoomStateOwner.get(event.getServer()).tickRoomWork(event.getServer());
	}

	@SubscribeEvent
	public static void onServerStopping(ServerStoppingEvent event) {
		MrPresidentRoomStateOwner.get(event.getServer()).stopRoomWork();
	}

	@SubscribeEvent
	public static void onServerTick(ServerTickEvent.Post event) {
		MrPresidentRoomStateOwner.get(event.getServer()).tickKidnapped(event.getServer());
	}

	@SubscribeEvent
	public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
		Entity.RemovalReason reason = event.getEntity().getRemovalReason();
		// not whoever logs out or unloads inside, nor whoever changes dimension
		if (event.getLevel() instanceof ServerLevel level && reason != null && reason.shouldDestroy()) {
			MrPresidentRoomStateOwner.get(level.getServer()).forgetEnded(event.getEntity());
		}
	}

	@SubscribeEvent
	public static void onHostIdChanged(HostIdChangedEvent event) {
		ServerPlayer host = event.getHost();
		MrPresidentRoomStateOwner.get(host.server).playerGoesOnAs(event.getFormerId(), host.getUUID());
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player && MrPresidentPlayerRooms.hasMrPresident(player)) {
			MrPresidentPlayerRooms.expel(player.server, player.getUUID(), false);
		}
	}
}
