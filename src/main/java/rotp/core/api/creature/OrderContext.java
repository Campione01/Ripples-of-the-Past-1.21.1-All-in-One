package rotp.core.api.creature;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/** One live order as its behaviour sees it (server). */
public interface OrderContext {
	Mob creature();

	CreatureOrderType type();

	UUID issuer();

	/** The issuer when he is online, in any level. */
	@Nullable
	ServerPlayer issuerPlayer();

	ResourceLocation profile();

	OrderParam param();

	/** The entity of an ENTITY parameter, in the creature's level, or null. */
	@Nullable
	Entity paramEntity();

	int ticksLeft();

	int ticksTotal();

	boolean isBirthOrder();

	/** Given by the core or an add-on on its own (shown as automatic), not by a player's choice. */
	boolean isImplicit();

	/** The behaviour's own data, saved with the order. */
	CompoundTag data();

	/**
	 * Asks for a slot of the creature in this order's name, in place of what this order asked for that slot before;
	 * released when the order ends or is set aside.
	 */
	ControlHandle request(ControlSlot slot, ControlBand band, Directive directive);

	/** Asks for a slot in the ORDER band. */
	default ControlHandle request(Directive directive) {
		return request(directive.slot(), ControlBand.ORDER, directive);
	}

	/** What this order holds of the slot, or null. */
	@Nullable
	ControlHandle handle(ControlSlot slot);

	void release(ControlSlot slot);
}
