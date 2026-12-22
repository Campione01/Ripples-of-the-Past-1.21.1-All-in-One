package rotp.core.config.editor.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

import net.minecraft.resources.ResourceLocation;
import rotp.core.config.editor.client.ConfigWidgetRules.Block;
import rotp.core.config.editor.client.ConfigWidgetRules.Group;
import rotp.core.config.editor.client.ConfigWidgetRules.StandBlock;

/** Where an add-on's own page (AddonSettingsPages) has its row among the settings, also where the add-on has no setting. */
public final class AddonPageRules {
	private AddonPageRules() {}

	/** The add-ons' blocks with an empty one for each add-on that only has a page there, all by the name shown. */
	public static List<Block> blocks(List<Block> blocks, Collection<String> pageMods, Function<String, String> nameOf) {
		List<Block> all = new ArrayList<>(blocks);
		pageMods.stream().distinct().filter(mod -> blocks.stream().noneMatch(block -> block.modId().equals(mod)))
				.forEach(mod -> all.add(new Block(mod, List.of())));
		all.sort(Comparator.comparing((Block block) -> nameOf.apply(block.modId()), String.CASE_INSENSITIVE_ORDER).thenComparing(Block::modId));
		return List.copyOf(all);
	}

	/** The Stands' cards with an empty one for each Stand that only has a page (on the title screen no server lists its rows). */
	public static List<StandBlock> cards(List<StandBlock> cards, Collection<ResourceLocation> pageStands) {
		List<StandBlock> all = new ArrayList<>(cards);
		pageStands.stream().distinct().filter(stand -> cards.stream().noneMatch(card -> card.standId().equals(stand)))
				.forEach(stand -> all.add(new StandBlock(stand, List.of(), null, 0)));
		return List.copyOf(all);
	}

	/**
	 * A card's groups with the one its pages go to, made in its place when no setting is in it: this player's own pages end
	 * the client display group, a world's the special one.
	 */
	public static List<Group> cardGroups(List<Group> groups, boolean clientPages, boolean serverPages) {
		List<Group> all = new ArrayList<>(groups);
		if (clientPages) {
			addGroup(all, StandConfigBindings.CLIENT_DISPLAY);
		}
		if (serverPages) {
			addGroup(all, StandConfigBindings.SPECIAL);
		}
		return List.copyOf(all);
	}

	private static void addGroup(List<Group> groups, String path) {
		int place = ConfigWidgetRules.CARD_GROUPS.indexOf(path);
		int at = 0;
		while (at < groups.size()) {
			int other = ConfigWidgetRules.CARD_GROUPS.indexOf(groups.get(at).path());
			if (other == place) {
				return;
			}
			if (other < 0 || other > place) {
				break;
			}
			at++;
		}
		groups.add(at, new Group(path, List.of()));
	}
}
