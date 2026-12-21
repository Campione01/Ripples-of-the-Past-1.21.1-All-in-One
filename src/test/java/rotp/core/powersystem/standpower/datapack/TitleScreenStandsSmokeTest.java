package rotp.core.powersystem.standpower.datapack;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import rotp.core.client.standskin.StandSkinsScreen;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.type.StandType;

/**
 * Before a world is joined a client has received no Stand map from a server and runs none of its own: the Stand lookups
 * the title screen's config pages make (the Stand skins tab's cycled icon, StandType.fromId) must answer with the
 * registered Stands alone, not throw.
 */
public final class TitleScreenStandsSmokeTest {

	private TitleScreenStandsSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		Object client = field("clientReceivedStands");
		Object server = field("serverLoadedStands");
		set("clientReceivedStands", null);
		set("serverLoadedStands", null);
		try {
			check(DataDrivenStandsLoader.getAllDatapackStands().count() == 0,
					"with no Stand map at all, no data pack Stand is listed");
			check(DataDrivenStandsLoader.getDatapackStand(JojoMod.resLoc("star_platinum")) == null,
					"with no Stand map at all, no data pack Stand is found by id");
			List<StandType> registered = JojoRegistries.DEFAULT_STANDS_REG.entrySet().stream()
					.map(Map.Entry::getValue).filter(StandType::isEnabled).toList();
			check(StandType.getAllEnabledStands().toList().equals(registered),
					"with no Stand map at all, the enabled Stands are the registered ones");
			StandType.fromId(JojoMod.resLoc("star_platinum"));
			StandSkinsScreen.browseIcon();
		}
		finally {
			set("clientReceivedStands", client);
			set("serverLoadedStands", server);
		}
		System.out.println("Title screen Stands smoke test passed");
	}

	private static Object field(String name) {
		try {
			Field field = DataDrivenStandsLoader.class.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(null);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError(error);
		}
	}

	private static void set(String name, Object value) {
		try {
			Field field = DataDrivenStandsLoader.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(null, value);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError(error);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
