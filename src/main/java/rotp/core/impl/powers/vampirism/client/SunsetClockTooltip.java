package rotp.core.impl.powers.vampirism.client;

import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.SunsetClock;
import rotp.core.mechanics.JojoDefinitions;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** By day, in a world with a sun, the tooltip of a clock tells someone the sun burns the time left to sunset. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SunsetClockTooltip {
	private SunsetClockTooltip() {}

	@SubscribeEvent
	public static void addTimeToSunset(ItemTooltipEvent event) {
		Player player = event.getEntity();
		Level level = event.getContext().level();
		if (player == null || level == null || !event.getItemStack().is(Items.CLOCK) || !level.dimensionType().natural()
				|| !JojoDefinitions.isUndeadOrVampiric(player)) {
			return;
		}
		int ticks = SunsetClock.ticksToSunset(level.getDayTime());
		if (ticks >= 0) {
			event.getToolTip().add(Component.translatable("jojo_ripples.clock.sunset_in",
					StringUtil.formatTickDuration(ticks, level.tickRateManager().tickrate())).withStyle(ChatFormatting.GRAY));
		}
	}
}
