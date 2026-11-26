package rotp.core.api.sinner;

import rotp.core.api.sinner.SinnerQuotas.Kind;
import rotp.core.api.sinner.SinnerSoulLedger.Result;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;

/** Posted on the game bus after the dispatcher processes the first offered vessel. */
public final class SinnerSoulCreditedEvent extends Event {
	private final Player killer;
	private final LivingEntity victim;
	private final ItemStack stack;
	private final Kind kind;
	private final Result result;

	public SinnerSoulCreditedEvent(Player killer, LivingEntity victim, ItemStack stack, Kind kind, Result result) {
		this.killer = killer;
		this.victim = victim;
		this.stack = stack;
		this.kind = kind;
		this.result = result;
	}

	public Player killer() { return killer; }

	public LivingEntity victim() { return victim; }

	public ItemStack stack() { return stack; }

	public Kind kind() { return kind; }

	public Result result() { return result; }
}
