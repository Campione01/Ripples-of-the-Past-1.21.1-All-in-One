package rotp.core.subsystems.creature;

import java.util.List;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CreatureBackpacks;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.CreatureWornSlots;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Mob;

/** Opens a follower's panel menu for its owner: its backpack's and its worn slots when he is near it, and his inventory. */
@ApiStatus.Internal
public final class FollowerMenus {
	private FollowerMenus() {}

	public static boolean open(ServerPlayer player, Mob creature) {
		CommanderProfile profile = CreaturePanels.profileFor(player, creature);
		if (creature.level() != player.level() || profile == null || !profile.creaturePage()) {
			return false;
		}
		double reach = CreaturePanels.BACKPACK_REACH;
		boolean near = creature.distanceToSqr(player) <= reach * reach;
		int slots = near ? CreatureBackpacks.slots(creature) : 0;
		// sized now: the panel sees the backpack through a view of the creature's backpack of the moment
		BackpackView backpack = slots > 0 && CreatureBackpacks.items(creature) != null ? new BackpackView(creature, slots) : null;
		List<ResourceLocation> worn = near ? CreatureWornSlots.of(creature) : List.of();
		player.openMenu(new SimpleMenuProvider((id, inventory, opener) -> new FollowerMenu(id, inventory, creature.getId(),
				creature.getUUID(), slots, worn, creature, backpack), creature.getDisplayName()), buf -> {
					buf.writeVarInt(creature.getId());
					buf.writeUUID(creature.getUUID());
					buf.writeVarInt(slots);
					buf.writeCollection(worn, ResourceLocation.STREAM_CODEC);
				});
		return player.containerMenu instanceof FollowerMenu;
	}
}
