package server.ghostship;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.core.core.JojoMod;

/** Takes the blows of a boarded player only, and passes twice its loss on to the ship. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public class AnchorEntity extends Cow implements Enemy {
	private static EntityType<AnchorEntity> type;
	private final ShipEntity ship;

	public AnchorEntity(ShipEntity ship) {
		super(type, ship.level());
		this.ship = ship;
		getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
		setHealth(100);
	}

	/** The mod's own id, because the core knows the anchor by it. */
	@SubscribeEvent
	public static void register(RegisterEvent event) {
		event.register(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("ghost_ship", "soul_anchor"), () -> {
			type = EntityType.Builder.<AnchorEntity>createNothing(MobCategory.MONSTER).noSave().build("soul_anchor");
			return type;
		});
	}

	@SubscribeEvent
	public static void attributes(EntityAttributeCreationEvent event) {
		event.put(type, Cow.createAttributes().build());
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (!(source.getEntity() instanceof Player player) || !ship.boardingAccess.permits(ship, player)) return false;
		float before = getHealth();
		boolean accepted = super.hurt(source, amount);
		if (accepted) ship.hurtThroughAnchor(this, source, Math.max(0, before - getHealth()) * 2);
		return accepted;
	}
}
