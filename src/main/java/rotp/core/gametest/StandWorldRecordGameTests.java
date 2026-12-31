package rotp.core.gametest;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.google.gson.JsonArray;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandWorldRecords;
import rotp.core.config.editor.ConfigChoices;
import rotp.core.config.editor.ConfigEditResult;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.client.ClassicConfigLayout;
import rotp.core.config.editor.client.ConfigChecklist;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.AppearedStandsData;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandWorldRecordGameTests {
	private StandWorldRecordGameTests() {}

	@GameTest(template = "empty", batch = "disc_record_settings")
	public static void editingDiscRecordsOnlyDeletesUncheckedIdentities(GameTestHelper helper) {
		var server = helper.getLevel().getServer();
		var holders = StandHolders.get(server);
		var stand = JojoMod.resLoc("test_disc_record");
		var first = UUID.randomUUID();
		var used = UUID.randomUUID();
		var later = UUID.randomUUID();
		try {
			holders.putOnDisc(first, stand);
			holders.putOnDisc(used, stand);
			var entry = StandWorldRecords.entries(server).stream()
					.filter(row -> row.key().equals(StandWorldRecords.DISCS)).findFirst().orElseThrow();
			helper.assertTrue(ConfigWidgetRules.isChecklist(entry)
					&& ConfigWidgetRules.sections(ConfigEntry.Side.SERVER, List.of(entry)).getFirst().id().equals("uniqueness")
					&& ClassicConfigLayout.categories(JojoMod.MOD_ID, ClassicConfigLayout.Tab.COMMON, List.of(entry))
							.getFirst().section().equals("uniqueness"), "Both settings layouts must offer the disc checklist");
			var checklist = new ConfigChecklist(entry);
			checklist.toggle(stand + "#" + first);
			holders.takeFromDisc(used, stand);
			holders.putOnDisc(later, stand);
			JsonArray delta = StandWorldRecords.edits(entry, checklist.value());
			var result = StandWorldRecords.edit(server, entry.key(), delta);
			helper.assertTrue(result.status() == ConfigEditResult.Status.OK && holders.getOnDisc(stand) == 1
					&& holders.discRecords().contains(stand + "#" + later), "Stale edit lost an addition or revived a used disc");
			var refreshed = StandWorldRecords.withRows(entry, result.changes().getFirst().after().getAsJsonArray());
			JsonArray more = new JsonArray();
			more.add("+" + stand);
			helper.assertTrue(StandWorldRecords.edit(server, entry.key(), more).status() == ConfigEditResult.Status.INVALID_VALUE
					&& holders.getOnDisc(stand) == 1, "A list that can only be shortened took a disc nobody has made");
			var updated = new ConfigChecklist(refreshed);
			updated.toggle(stand + "#" + later);
			StandWorldRecords.edit(server, entry.key(), StandWorldRecords.edits(refreshed, updated.value()));
			helper.assertTrue(!StandUniquenessApi.isOnExcludedDisc(server, stand) && holders.getOnDisc(stand) == 0,
					"Removing the last disc did not restore eligibility");
		}
		finally {
			holders.takeFromDisc(first, stand);
			holders.takeFromDisc(used, stand);
			holders.takeFromDisc(later, stand);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "appeared_stand_settings")
	public static void theListOfAppearedStandsIsAddedToAndShortenedByHand(GameTestHelper helper) {
		var server = helper.getLevel().getServer();
		var storage = server.overworld().getDataStorage();
		var before = AppearedStandsData.get(server);
		var stand = JojoMod.resLoc("crazy_diamond");
		try {
			storage.set(AppearedStandsData.FILE_NAME, new AppearedStandsData());
			ConfigEntry empty = appeared(server);
			ConfigChoices.Choice offered = empty.listChoices().stream().filter(choice -> choice.id().equals(stand.toString()))
					.findFirst().orElseThrow();
			helper.assertTrue(ConfigWidgetRules.sections(ConfigEntry.Side.SERVER, List.of(empty)).getFirst().id().equals("uniqueness")
					&& empty.value().getAsJsonArray().isEmpty() && offered.icon() == ConfigChoices.IconKind.STAND
					&& "stand.jojo_ripples.crazy_diamond".equals(offered.translationKey()),
					"The empty list does not offer the Stands by name and look: " + offered);
			JsonArray adding = toggled(empty, stand.toString());
			helper.assertTrue(StandWorldRecords.edit(server, empty.key(), adding).status() == ConfigEditResult.Status.OK
					&& AppearedStands.listed(server).equals(Set.of(stand)), "The Stand ticked on the page is not listed");
			ConfigEntry first = appeared(server);
			String row = first.value().getAsJsonArray().get(0).getAsString();
			helper.assertTrue(StandWorldRecords.edit(server, empty.key(), adding).status() == ConfigEditResult.Status.OK
					&& appeared(server).value().equals(first.value()), "A page from before the Stand was added has written over its row");

			var page = new ConfigChecklist(StandWorldRecords.withRows(empty, first.value().getAsJsonArray()));
			var shown = page.items().getFirst();
			helper.assertTrue(page.items().size() == empty.listChoices().size() && page.isTicked(row) && shown.id().equals(row)
					&& page.shownId(shown).equals(stand.toString()) && offered.translationKey().equals(shown.translationKey()),
					"After an edit the page does not show the row by its Stand, ticked and once: " + shown);
			JsonArray nonsense = toggled(first, row);
			nonsense.add("+no_such_mod:no_such_stand");
			helper.assertTrue(StandWorldRecords.edit(server, empty.key(), nonsense).status() == ConfigEditResult.Status.INVALID_VALUE
					&& appeared(server).value().equals(first.value()), "Half of a refused change was made");

			helper.assertTrue(!AppearedStands.isNeverAgain(server, stand) && AppearedStands.neverAgain(server, stand)
					&& !AppearedStands.neverAgain(server, stand), "It is not told once that the Stand never comes again");
			StandWorldRecords.edit(server, first.key(), toggled(first, row));
			var registries = helper.getLevel().registryAccess();
			storage.set(AppearedStandsData.FILE_NAME,
					AppearedStandsData.load(AppearedStandsData.get(server).save(new CompoundTag(), registries), registries));
			helper.assertTrue(AppearedStands.isNeverAgain(server, stand), "A page from before it was erased, or a save, took it off");
			ConfigEntry now = appeared(server);
			StandWorldRecords.edit(server, now.key(), toggled(now, now.value().getAsJsonArray().get(0).getAsString()));
			helper.assertTrue(AppearedStands.listed(server).isEmpty() && !AppearedStands.isNeverAgain(server, stand),
					"The operator cannot take it off");
		}
		finally {
			storage.set(AppearedStandsData.FILE_NAME, before);
		}
		helper.succeed();
	}

	private static ConfigEntry appeared(MinecraftServer server) {
		return StandWorldRecords.entries(server).stream().filter(entry -> entry.key().equals(StandWorldRecords.APPEARED))
				.findFirst().orElseThrow();
	}

	/** What the settings page sends when this item of the page is ticked or unticked. */
	private static JsonArray toggled(ConfigEntry page, String item) {
		var checklist = new ConfigChecklist(page);
		checklist.toggle(item);
		return StandWorldRecords.edits(page, checklist.value());
	}
}
