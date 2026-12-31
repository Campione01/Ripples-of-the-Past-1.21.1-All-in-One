package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import com.google.gson.JsonArray;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandWorldRecords;
import rotp.core.config.editor.ConfigEditResult;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.client.ClassicConfigLayout;
import rotp.core.config.editor.client.ConfigChecklist;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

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
}
