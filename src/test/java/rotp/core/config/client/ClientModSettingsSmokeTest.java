package rotp.core.config.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ClientModSettingsSmokeTest {
	private static final GsonReflectionJson GSON = new GsonReflectionJson();

	private ClientModSettingsSmokeTest() {
	}

	public static void main(String[] args) throws Exception {
		try {
			missingSettingsFileWritesSeventyFivePercentOpaqueDefaults();
			loadPreservesExistingTransparencyAcrossSaveAndReload();
			loadKeepsDefaultSettingsWhenFileIsEmpty();
			anUnreadableSettingsFileIsLeftAsItIs();
			loadMigratesLegacyOpacityAndDropsTheObstructionMode();
			loadDropsTheTwoClassicSettingsWhateverTheySay();
			loadClampsOutOfRangeLegacyOpacityMigration();
			loadPrefersNewStandDisplayKeysOverLegacyValues();
			loadInvalidNewStandDisplayKeysDoNotFallBackToLegacyValues();
			loadClampsFiniteTransparencyValues();
			loadDefaultsNonFiniteStandDisplayFieldsWithoutTouchingValidFields();
			loadDefaultsAStandInViewOfTheWrongKindWithoutTouchingValidFields();
			loadInvalidStandDisplayFieldsPreserveUnrelatedSettings();
			editStandDisplayFieldsPersistExactValues();
			theFadeAtTheCameraIsOnUnlessTheFileSaysOtherwise();
			compactHotbarDefaultsAndPersistsWithoutChangingDisplaySettings();
			invalidCompactHotbarValueKeepsOtherSettings();
			attackTargetLockDefaultsAndPersistsWithoutChangingMarker();
			invalidAttackTargetLockKeepsOtherSettings();
			aFileWithTheRemovedHotbarTogglesLoadsAndDropsThem();
			loginSendsTheBroadcastSettings();
			ownAfkMenacingFirstPersonDefaultsOnAndPersistsApartFromMaster();
			rotp.core.client.ui.hud_power.CompactStandHotbarWindowSmokeTest.run();
			rotp.core.client.entityanim.barrage.BarrageAfterimageStyleSmokeTest.run();
			rotp.core.subsystems.soul.SoulAscensionStyleSmokeTest.run();
			savedJsonAssertionsRejectNestedSameNameKeys();
			savedJsonAssertionsRejectBroadcastedOwner();
			savedJsonAssertionsParseScientificNotationAsNumbers();
		}
		finally {
			resetInstance();
		}
	}

	private static void missingSettingsFileWritesSeventyFivePercentOpaqueDefaults() throws Exception {
		withSettingsFile("", settingsFile -> {
			Files.delete(settingsFile);
			ClientModSettings.init(settingsFile.toFile());
			assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 25.0F, 25.0F, StandInView.TRANSLUCENT, false, false,
					"missing settings file");
			assertSavedSettingsJson(settingsFile, 25.0F, 25.0F, StandInView.TRANSLUCENT, false, false, "missing settings file");
			assertFloatEquals(0.75F, ClientModSettings.getSettingsReadOnly().standStatsTranslucency,
					"new body defaults preserve the stats panel default");
			resetInstance();
			ClientModSettings.init(settingsFile.toFile());
			assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 25.0F, 25.0F, StandInView.TRANSLUCENT, false, false,
					"new defaults survive reload");
		});
	}

	private static void loadPreservesExistingTransparencyAcrossSaveAndReload() throws Exception {
		for (float[] values : new float[][] {{28.0F, 27.0F}, {50.0F, 50.0F}, {0.0F, 100.0F}}) {
			withSettingsFile("{\"standTransparency\":" + values[0] + ",\"standOthersTransparency\":" + values[1]
					+ ",\"standStatsTranslucency\":0.35,\"poseOnLmbRmb\":false}", settingsFile -> {
				String originalJson = Files.readString(settingsFile);
				ClientModSettings.init(settingsFile.toFile());
				assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), values[0], values[1],
						StandInView.TRANSLUCENT, false, false, "existing settings");
				if (!originalJson.equals(Files.readString(settingsFile))) {
					throw new AssertionError("Loading valid existing settings must not rewrite their file");
				}
				ClientModSettings.getInstance().save();
				assertSavedSettingsJson(settingsFile, values[0], values[1], StandInView.TRANSLUCENT, false, false, "existing settings");
				resetInstance();
				ClientModSettings.init(settingsFile.toFile());
				assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), values[0], values[1],
						StandInView.TRANSLUCENT, false, false, "existing settings survive reload");
				assertFloatEquals(0.35F, ClientModSettings.getSettingsReadOnly().standStatsTranslucency,
						"existing stats panel value survives save and reload");
			});
		}
	}

	private static void loadKeepsDefaultSettingsWhenFileIsEmpty() throws Exception {
		withSettingsFile("", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());

			assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 25.0F, 25.0F, StandInView.TRANSLUCENT, false, false,
					"empty settings file");
			assertSavedSettingsJson(settingsFile, 25.0F, 25.0F, StandInView.TRANSLUCENT, false, false, "empty settings file");
		});
	}

	private static void loadMigratesLegacyOpacityAndDropsTheObstructionMode() throws Exception {
		withSettingsFile("""
				{"standObstructionMode":"OFFICIAL_1_21_1","standOpacity":49,"standOthersOpacity":50}
				""", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());

			assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 51.0F, 50.0F, StandInView.TRANSLUCENT, false, false,
					"legacy opacity migration");
			ClientModSettings.getInstance().save();
			assertSavedSettingsJson(settingsFile, 51.0F, 50.0F, StandInView.TRANSLUCENT, false, false, "legacy opacity migration");
		});
	}

	// the owner's decision: everybody starts with the new default, also who chose otherwise before
	private static void loadDropsTheTwoClassicSettingsWhateverTheySay() throws Exception {
		for (String old : new String[] {
				"\"classicStandObstruction\":true,\"standOutline\":true",
				"\"classicStandObstruction\":true,\"standOutline\":false",
				"\"classicStandObstruction\":false,\"standOutline\":\"bad\"",
				"\"standObstructionMode\":\"CLASSIC_1_16_5\""}) {
			withSettingsFile("{" + old + ",\"standTransparency\":12,\"toggleDisableHotbars\":true}", settingsFile -> {
				ClientModSettings.init(settingsFile.toFile());
				assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 12.0F, 25.0F, StandInView.TRANSLUCENT, false, true, old);
				ClientModSettings.getInstance().save();
				assertSavedSettingsJson(settingsFile, 12.0F, 25.0F, StandInView.TRANSLUCENT, false, true, old);
			});
		}
	}

	private static void loadClampsOutOfRangeLegacyOpacityMigration() throws Exception {
		withSettingsFile("""
				{"standOpacity":-5,"standOthersOpacity":150}
				""", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());

			assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 100.0F, 0.0F, StandInView.TRANSLUCENT, false, false,
					"out-of-range legacy opacity migration");
			ClientModSettings.getInstance().save();
			assertSavedSettingsJson(settingsFile, 100.0F, 0.0F, StandInView.TRANSLUCENT, false, false, "out-of-range legacy opacity migration");
		});
	}

	private static void loadPrefersNewStandDisplayKeysOverLegacyValues() throws Exception {
		withSettingsFile("""
				{"standObstructionMode":"OFFICIAL_1_21_1","standOpacity":49,"standOthersOpacity":50,"classicStandObstruction":false,
				"standTransparency":12,"standOthersTransparency":34,"standInView":"ARMS_ONLY","standFadeInView":true}
				""", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());

			assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 12.0F, 34.0F, StandInView.ARMS_ONLY, true, false,
					"new keys override legacy");
			ClientModSettings.getInstance().save();
			assertSavedSettingsJson(settingsFile, 12.0F, 34.0F, StandInView.ARMS_ONLY, true, false, "new keys override legacy");
		});
	}

	private static void loadInvalidNewStandDisplayKeysDoNotFallBackToLegacyValues() throws Exception {
		withSettingsFile("""
				{"standTransparency":"bad","standOthersTransparency":[],"standInView":"SURPRISE",
				"standOpacity":49,"standOthersOpacity":50,"standObstructionMode":"CLASSIC_1_16_5",
				"standFadeInView":true,"toggleDisableHotbars":true}
				""", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());

			assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 25.0F, 25.0F, StandInView.TRANSLUCENT, true, true,
					"invalid new keys block legacy fallback");
			ClientModSettings.getInstance().save();
			assertSavedSettingsJson(settingsFile, 25.0F, 25.0F, StandInView.TRANSLUCENT, true, true, "invalid new keys block legacy fallback");
		});
	}

	private static void loadClampsFiniteTransparencyValues() throws Exception {
		withSettingsFile("""
				{"standTransparency":-5,"standOthersTransparency":150,"standInView":"OUTLINE"}
				""", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());

			assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 0.0F, 100.0F, StandInView.OUTLINE, false, false,
					"finite clamp");
			ClientModSettings.getInstance().save();
			assertSavedSettingsJson(settingsFile, 0.0F, 100.0F, StandInView.OUTLINE, false, false, "finite clamp");
		});
	}

	private static void loadDefaultsNonFiniteStandDisplayFieldsWithoutTouchingValidFields() throws Exception {
		withSettingsFile("""
				{"standTransparency":1e309,"standOthersTransparency":25,"toggleDisableHotbars":true}
				""", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());

			assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 25.0F, 25.0F, StandInView.TRANSLUCENT, false, true,
					"nonfinite transparency defaults");
			ClientModSettings.getInstance().save();
			assertSavedSettingsJson(settingsFile, 25.0F, 25.0F, StandInView.TRANSLUCENT, false, true, "nonfinite transparency defaults");
		});
	}

	private static void loadDefaultsAStandInViewOfTheWrongKindWithoutTouchingValidFields() throws Exception {
		for (String bad : new String[] {"[]", "{}", "3", "true", "null", "\"\""}) {
			withSettingsFile("{\"standInView\":" + bad + ",\"standTransparency\":12,\"standOthersTransparency\":34,"
					+ "\"standFadeInView\":true,\"toggleDisableHotbars\":true}", settingsFile -> {
				ClientModSettings.init(settingsFile.toFile());
				assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 12.0F, 34.0F, StandInView.TRANSLUCENT, true, true,
						"stand in view " + bad);
				ClientModSettings.getInstance().save();
				assertSavedSettingsJson(settingsFile, 12.0F, 34.0F, StandInView.TRANSLUCENT, true, true, "stand in view " + bad);
			});
		}
	}

	private static void loadInvalidStandDisplayFieldsPreserveUnrelatedSettings() throws Exception {
		withSettingsFile("""
				{"standTransparency":"bad","standOthersTransparency":[],"standInView":"ARMS_ONLY","standFadeInView":"bad",
				"toggleDisableHotbars":true}
				""", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());

			assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 25.0F, 25.0F, StandInView.ARMS_ONLY, false, true,
					"invalid stand display fields preserve unrelated settings");
			ClientModSettings.getInstance().save();
			assertSavedSettingsJson(settingsFile, 25.0F, 25.0F, StandInView.ARMS_ONLY, false, true, "invalid stand display fields preserve unrelated settings");
		});
	}

	private static void theFadeAtTheCameraIsOnUnlessTheFileSaysOtherwise() throws Exception {
		for (String file : new String[] {"", "{\"standFadeInView\":true}", "{\"standFadeInView\":true,\"standFadeAtCamera\":\"bad\"}",
				"{\"standFadeInView\":true,\"standFadeAtCamera\":false}"}) {
			boolean expected = !file.contains("false");
			withSettingsFile(file, settingsFile -> {
				ClientModSettings.init(settingsFile.toFile());
				assertBooleanEquals(expected, ClientModSettings.getSettingsReadOnly().standFadeAtCamera, "fade at the camera of " + file);
				assertBooleanEquals(!file.isEmpty(), ClientModSettings.getSettingsReadOnly().standFadeInView, "fade in view of " + file);
				ClientModSettings.getInstance().save();
				GSON.parseTopLevelObject(Files.readString(settingsFile), "fade at the camera of " + file)
						.assertPrimitiveBooleanEquals("standFadeAtCamera", expected, "fade at the camera of " + file);
			});
		}
	}

	private static void editStandDisplayFieldsPersistExactValues() throws Exception {
		for (StandInView view : StandInView.values()) {
			withSettingsFile("", settingsFile -> {
				ClientModSettings.init(settingsFile.toFile());

				ClientModSettings.edit(settings -> {
					settings.standTransparency = 33.0F;
					settings.standOthersTransparency = 44.0F;
					settings.standInView = view;
					settings.standFadeInView = true;
				}, false);

				assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 33.0F, 44.0F, view, true, false,
						"new stand display edits persist exact values");
				assertSavedSettingsJson(settingsFile, 33.0F, 44.0F, view, true, false,
						"new stand display edits persist exact values");
				resetInstance();
				ClientModSettings.init(settingsFile.toFile());
				assertStandDisplaySettings(ClientModSettings.getSettingsReadOnly(), 33.0F, 44.0F, view, true, false,
						"stand display edits survive reload");
				assertBooleanEquals(view != StandInView.TRANSLUCENT, ClientModSettings.getSettingsReadOnly().classicStandObstruction,
						"an add-on built before the choice still reads whether a Stand in the view is hidden");
				assertBooleanEquals(view == StandInView.OUTLINE, ClientModSettings.getSettingsReadOnly().standOutline,
						"and whether its outline is drawn");
			});
		}
	}

	private static void compactHotbarDefaultsAndPersistsWithoutChangingDisplaySettings() throws Exception {
		withSettingsFile("{\"standTransparency\":20,\"abilitySelectionWheel\":true}", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(false, ClientModSettings.getSettingsReadOnly().compactStandHotbar,
					"legacy file keeps the complete hotbar by default");
			ClientModSettings.edit(settings -> settings.compactStandHotbar = true, false);
			GSON.parseTopLevelObject(Files.readString(settingsFile), "compact saved")
					.assertPrimitiveBooleanEquals("compactStandHotbar", true, "compact saved");
			resetInstance();
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().compactStandHotbar,
					"compact setting survives reload");
			assertFloatEquals(20, ClientModSettings.getSettingsReadOnly().standTransparency,
					"compact setting preserves transparency");
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().abilitySelectionWheel,
					"compact setting preserves the complete selection wheel");
			ClientModSettings.edit(settings -> settings.compactStandHotbar = false, false);
			resetInstance();
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(false, ClientModSettings.getSettingsReadOnly().compactStandHotbar,
					"complete hotbar can be restored and persisted");
		});
	}

	private static void invalidCompactHotbarValueKeepsOtherSettings() throws Exception {
		withSettingsFile("{\"compactStandHotbar\":{},\"standTransparency\":25}", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(false, ClientModSettings.getSettingsReadOnly().compactStandHotbar,
					"invalid compact value uses disabled default");
			assertFloatEquals(25, ClientModSettings.getSettingsReadOnly().standTransparency,
					"invalid compact value does not reset unrelated display options");
		});
	}

	// 1.16's two hotbar toggles are gone from the settings: a file that still has them loads, and the next save drops them
	private static void aFileWithTheRemovedHotbarTogglesLoadsAndDropsThem() throws Exception {
		withSettingsFile("{\"toggleLmbHotbar\":true,\"toggleRmbHotbar\":true,\"standFadeInView\":true,\"standTransparency\":30}", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().standFadeInView, "the settings beside them load");
			assertFloatEquals(30, ClientModSettings.getSettingsReadOnly().standTransparency, "and keep their values");
			ClientModSettings.edit(settings -> settings.screenSplash = true, false);
			String saved = Files.readString(settingsFile);
			if (saved.contains("toggleLmbHotbar") || saved.contains("toggleRmbHotbar") || !saved.contains("\"standFadeInView\"")) {
				throw new AssertionError("A saved file must drop the removed hotbar toggles and keep the rest: " + saved);
			}
		});
	}

	private static void attackTargetLockDefaultsAndPersistsWithoutChangingMarker() throws Exception {
		withSettingsFile("{\"standAimMarker\":true,\"standTransparency\":20}", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(false, ClientModSettings.getSettingsReadOnly().broadcasted.standAttackTargetLock,
					"existing settings default to unlocked attacks");
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().broadcasted.standAimAssist,
					"a settings file from before the aim assist setting has it on");
			ClientModSettings.edit(settings -> settings.broadcasted.standAimAssist = false, false);
			resetInstance();
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(false, ClientModSettings.getSettingsReadOnly().broadcasted.standAimAssist,
					"the aim assist set off survives reload");
			ClientModSettings.edit(settings -> settings.broadcasted.standAttackTargetLock = true, false);
			resetInstance();
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().broadcasted.standAttackTargetLock,
					"target lock survives reload");
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().standAimMarker,
					"target lock leaves the marker enabled");
			assertFloatEquals(20, ClientModSettings.getSettingsReadOnly().standTransparency,
					"target lock preserves transparency");
			ClientModSettings.edit(settings -> settings.broadcasted.standAttackTargetLock = false, false);
			resetInstance();
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(false, ClientModSettings.getSettingsReadOnly().broadcasted.standAttackTargetLock,
					"target lock can be disabled and persisted");
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().standAimMarker,
					"disabling lock does not disable the red marker");
		});
	}

	// 1.16 ClientEventHandler.clientLoggedIn: the login handler sends the broadcast settings. Without a game the send
	// fails inside the network call, which is how this check sees that it was made.
	private static void loginSendsTheBroadcastSettings() throws Exception {
		Class<?> login = Class.forName("rotp.core.client.BroadcastedSettingsLogin");
		Method handler = null;
		for (Method method : login.getDeclaredMethods()) {
			if (method.isAnnotationPresent(net.neoforged.bus.api.SubscribeEvent.class)
					&& java.lang.reflect.Modifier.isStatic(method.getModifiers())
					&& method.getParameterCount() == 1
					&& method.getParameterTypes()[0].getName().equals(
							"net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent$LoggingIn")) {
				handler = method;
			}
		}
		if (handler == null) {
			throw new AssertionError("No static @SubscribeEvent handler of ClientPlayerNetworkEvent.LoggingIn in " + login);
		}
		Method loggingIn = handler;
		withSettingsFile("{\"broadcasted\":{\"standAimAssist\":false}}", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());
			Throwable sent = null;
			try {
				loggingIn.invoke(null, (Object) null);
			}
			catch (java.lang.reflect.InvocationTargetException failure) {
				sent = failure.getCause();
			}
			boolean broadcast = false;
			for (Throwable cause = sent; cause != null && !broadcast; cause = cause.getCause()) {
				for (StackTraceElement frame : cause.getStackTrace()) {
					if (frame.getClassName().equals(PlayerClientBroadcastedSettings.class.getName())
							&& frame.getMethodName().equals("broadcastToServer")) {
						broadcast = true;
						break;
					}
				}
			}
			if (!broadcast) {
				throw new AssertionError("The login handler did not send the broadcast settings to the server (1.16"
						+ " ClientEventHandler.clientLoggedIn did); it ended with " + sent);
			}
		});
	}

	private static void invalidAttackTargetLockKeepsOtherSettings() throws Exception {
		withSettingsFile("{\"broadcasted\":{\"standAttackTargetLock\":{},\"standAimAssist\":{}},\"standAimMarker\":true}", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(false, ClientModSettings.getSettingsReadOnly().broadcasted.standAttackTargetLock,
					"invalid target lock falls back to disabled");
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().broadcasted.standAimAssist,
					"invalid aim assist falls back to on");
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().standAimMarker,
					"invalid target lock leaves marker settings unchanged");
		});
	}

	private static void ownAfkMenacingFirstPersonDefaultsOnAndPersistsApartFromMaster() throws Exception {
		withSettingsFile("{\"menacingParticles\":true,\"standTransparency\":20}", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().ownAfkMenacingFirstPerson,
					"a settings file from before the option shows own AFK glyphs in first person");
			ClientModSettings.edit(settings -> settings.ownAfkMenacingFirstPerson = false, false);
			GSON.parseTopLevelObject(Files.readString(settingsFile), "own AFK glyph option saved")
					.assertPrimitiveBooleanEquals("ownAfkMenacingFirstPerson", false, "own AFK glyph option saved");
			resetInstance();
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(false, ClientModSettings.getSettingsReadOnly().ownAfkMenacingFirstPerson,
					"own AFK glyph option survives reload");
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().menacingParticles,
					"own AFK glyph option leaves the master menacing setting on");
			assertFloatEquals(20, ClientModSettings.getSettingsReadOnly().standTransparency,
					"own AFK glyph option preserves unrelated settings");
			ClientModSettings.edit(settings -> settings.menacingParticles = false, false);
			resetInstance();
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(false, ClientModSettings.getSettingsReadOnly().menacingParticles,
					"master menacing setting persists off");
			assertBooleanEquals(false, ClientModSettings.getSettingsReadOnly().ownAfkMenacingFirstPerson,
					"master menacing setting does not reset the own AFK glyph option");
		});
		withSettingsFile("", settingsFile -> {
			ClientModSettings.init(settingsFile.toFile());
			assertBooleanEquals(true, ClientModSettings.getSettingsReadOnly().ownAfkMenacingFirstPerson,
					"own AFK glyphs in first person default to on");
			GSON.parseTopLevelObject(Files.readString(settingsFile), "own AFK glyph option default")
					.assertPrimitiveBooleanEquals("ownAfkMenacingFirstPerson", true, "own AFK glyph option default");
		});
	}

	private static void savedJsonAssertionsRejectNestedSameNameKeys() throws Exception {
		String nestedOnlyJson = """
				{
				  "abilitySelectionWheel": true,
				  "broadcasted": {
				    "standTransparency": 33,
				    "standOthersTransparency": 44,
				    "standInView": "OUTLINE",
				    "standFadeInView": false,
				    "toggleDisableHotbars": false
				  }
				}
				""";
		assertThrowsAssertion(() -> assertSavedSettingsJsonText(nestedOnlyJson, 33.0F, 44.0F, StandInView.OUTLINE, false, false,
				"nested same-name keys"), "standTransparency");
	}

	private static void savedJsonAssertionsParseScientificNotationAsNumbers() throws Exception {
		String scientificNotationJson = """
				{
				  "abilitySelectionWheel": true,
				  "broadcasted": {},
				  "standTransparency": 3.3e1,
				  "standOthersTransparency": 4.4e1,
				  "standInView": "OUTLINE",
				  "standFadeInView": false,
				  "toggleDisableHotbars": false
				}
				""";
		assertSavedSettingsJsonText(scientificNotationJson, 33.0F, 44.0F, StandInView.OUTLINE, false, false,
				"scientific notation parse");
	}

	private static void savedJsonAssertionsRejectBroadcastedOwner() throws Exception {
		String broadcastedOwnerJson = """
				{
				  "abilitySelectionWheel": true,
				  "broadcasted": {
				    "owner": "runtime-only"
				  },
				  "standTransparency": 33,
				  "standOthersTransparency": 44,
				  "standInView": "OUTLINE",
				  "standFadeInView": false,
				  "toggleDisableHotbars": false
				}
				""";
		assertThrowsAssertion(() -> assertSavedSettingsJsonText(broadcastedOwnerJson, 33.0F, 44.0F, StandInView.OUTLINE, false, false,
				"broadcasted owner"), "broadcasted.owner");
	}

	private static void assertStandDisplaySettings(ClientModSettings.Settings settings, float expectedTransparency,
			float expectedOthersTransparency, StandInView expectedView, boolean expectedFade,
			boolean expectedToggleDisableHotbars, String caseName) {
		if (settings == null) {
			throw new AssertionError("Expected settings for " + caseName + ", got null");
		}
		assertFloatEquals(expectedTransparency, settings.standTransparency, caseName + " own transparency");
		assertFloatEquals(expectedOthersTransparency, settings.standOthersTransparency,
				caseName + " other transparency");
		if (settings.standInView != expectedView) {
			throw new AssertionError("Expected " + caseName + " stand in view to be " + expectedView + ", got " + settings.standInView);
		}
		assertBooleanEquals(expectedFade, settings.standFadeInView, caseName + " fade in view");
		assertBooleanEquals(expectedToggleDisableHotbars, settings.toggleDisableHotbars,
				caseName + " toggleDisableHotbars");
	}

	private static void assertSavedSettingsJson(Path settingsFile, float expectedTransparency,
			float expectedOthersTransparency, StandInView expectedView, boolean expectedFade,
			boolean expectedToggleDisableHotbars, String caseName) throws Exception {
		String jsonText = Files.readString(settingsFile);
		assertSavedSettingsJsonText(jsonText, expectedTransparency, expectedOthersTransparency, expectedView,
				expectedFade, expectedToggleDisableHotbars, caseName);
	}

	private static void assertSavedSettingsJsonText(String jsonText, float expectedTransparency,
			float expectedOthersTransparency, StandInView expectedView, boolean expectedFade,
			boolean expectedToggleDisableHotbars, String caseName) throws Exception {
		if (jsonText.isBlank()) {
			throw new AssertionError("Expected saved client settings JSON for " + caseName + ", got blank file");
		}
		String trimmed = jsonText.trim();
		if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
			throw new AssertionError("Expected saved client settings object for " + caseName);
		}
		GsonReflectionJsonObject json = GSON.parseTopLevelObject(jsonText, caseName);
		json.assertHasPrimitiveBoolean("abilitySelectionWheel", caseName);
		GsonReflectionJsonObject broadcasted = json.requireObject("broadcasted", caseName);
		broadcasted.assertMissing("owner", caseName, "broadcasted.owner");
		json.assertMissing("standObstructionMode", caseName);
		json.assertMissing("classicStandObstruction", caseName);
		json.assertMissing("standOutline", caseName);
		json.assertMissing("standOpacity", caseName);
		json.assertMissing("standOthersOpacity", caseName);
		json.assertPrimitiveFloatEquals("standTransparency", expectedTransparency, caseName);
		json.assertPrimitiveFloatEquals("standOthersTransparency", expectedOthersTransparency, caseName);
		json.assertPrimitiveStringEquals("standInView", expectedView.name(), caseName);
		json.assertPrimitiveBooleanEquals("standFadeInView", expectedFade, caseName);
		json.assertPrimitiveBooleanEquals("toggleDisableHotbars", expectedToggleDisableHotbars, caseName);
	}

	private static void assertFloatEquals(float expected, float actual, String caseName) {
		if (Float.compare(expected, actual) != 0) {
			throw new AssertionError("Expected " + caseName + " to be " + expected + ", got " + actual);
		}
	}

	private static void assertBooleanEquals(boolean expected, boolean actual, String caseName) {
		if (expected != actual) {
			throw new AssertionError("Expected " + caseName + " to be " + expected + ", got " + actual);
		}
	}

	private static void assertThrowsAssertion(ThrowingRunnable runnable, String expectedMessagePart) throws Exception {
		try {
			runnable.run();
		}
		catch (AssertionError error) {
			if (error.getMessage() == null || !error.getMessage().contains(expectedMessagePart)) {
				throw new AssertionError("Expected assertion containing '" + expectedMessagePart + "', got: "
						+ error.getMessage(), error);
			}
			return;
		}
		throw new AssertionError("Expected AssertionError containing '" + expectedMessagePart + "'");
	}

	/**
	 * A settings file the game cannot read when it starts (another program holds a lock on it) may be sound: it is left as
	 * it is, and nothing is saved over it that session. Its backup failed as the read did, and defaults replaced it.
	 */
	private static void anUnreadableSettingsFileIsLeftAsItIs() throws Exception {
		withSettingsFile("{\"standTransparency\":40.0,\"standOthersTransparency\":30.0}", settingsFile -> {
			byte[] before = Files.readAllBytes(settingsFile);
			try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(settingsFile,
					java.nio.file.StandardOpenOption.READ, java.nio.file.StandardOpenOption.WRITE);
					java.nio.channels.FileLock lock = channel.lock()) {
				boolean blocked;
				try {
					Files.readAllBytes(settingsFile);
					blocked = false;
				}
				catch (java.io.IOException locked) {
					blocked = true;
				}
				if (!blocked) {
					if (System.getProperty("os.name", "").startsWith("Windows")) {
						throw new AssertionError("fixture: a Windows file lock must stop a read");
					}
					System.out.println("skipped: this system's file locks do not stop a read");
					return;
				}
				ClientModSettings.init(settingsFile.toFile());
			}
			assertFloatEquals(25.0F, ClientModSettings.getSettingsReadOnly().standTransparency, "an unread file leaves the defaults");
			if (!java.util.Arrays.equals(before, Files.readAllBytes(settingsFile))) {
				throw new AssertionError("an unreadable settings file was replaced with defaults");
			}
			boolean saved = ClientModSettings.getInstance().tryEditSettings(settings -> settings.standTransparency = 10.0F);
			if (saved || !java.util.Arrays.equals(before, Files.readAllBytes(settingsFile))) {
				throw new AssertionError("an edit was saved over the settings file that could not be read");
			}
			assertFloatEquals(25.0F, ClientModSettings.getSettingsReadOnly().standTransparency, "an edit that was not saved is not applied");
		});
	}

	private static void withSettingsFile(String initialJson, ThrowingPathConsumer consumer) throws Exception {
		Path settingsFile = Files.createTempFile("client_settings", ".json");
		try {
			Files.writeString(settingsFile, initialJson);
			consumer.accept(settingsFile);
		}
		finally {
			resetInstance();
			Files.deleteIfExists(settingsFile);
		}
	}

	private static void resetInstance() throws Exception {
		Field instance = ClientModSettings.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, null);
	}

	@FunctionalInterface
	private interface ThrowingRunnable {
		void run() throws Exception;
	}

	@FunctionalInterface
	private interface ThrowingPathConsumer {
		void accept(Path path) throws Exception;
	}

	private static final class GsonReflectionJson {
		private final Method parseString;
		private final Method isJsonObject;
		private final Method getAsJsonObject;
		private final Method getObjectMember;
		private final Method hasObjectMember;
		private final Method isJsonPrimitive;
		private final Method getAsJsonPrimitive;
		private final Method primitiveIsBoolean;
		private final Method primitiveIsNumber;
		private final Method getAsBoolean;
		private final Method getAsDouble;
		private final Method getAsString;

		private GsonReflectionJson() {
			try {
				Class<?> parserClass = Class.forName("com.google.gson.JsonParser");
				Class<?> elementClass = Class.forName("com.google.gson.JsonElement");
				Class<?> objectClass = Class.forName("com.google.gson.JsonObject");
				Class<?> primitiveClass = Class.forName("com.google.gson.JsonPrimitive");
				parseString = parserClass.getMethod("parseString", String.class);
				isJsonObject = elementClass.getMethod("isJsonObject");
				getAsJsonObject = elementClass.getMethod("getAsJsonObject");
				getObjectMember = objectClass.getMethod("get", String.class);
				hasObjectMember = objectClass.getMethod("has", String.class);
				isJsonPrimitive = elementClass.getMethod("isJsonPrimitive");
				getAsJsonPrimitive = elementClass.getMethod("getAsJsonPrimitive");
				primitiveIsBoolean = primitiveClass.getMethod("isBoolean");
				primitiveIsNumber = primitiveClass.getMethod("isNumber");
				getAsBoolean = elementClass.getMethod("getAsBoolean");
				getAsDouble = elementClass.getMethod("getAsDouble");
				getAsString = elementClass.getMethod("getAsString");
			}
			catch (ReflectiveOperationException exception) {
				throw new RuntimeException("Failed to initialize Gson reflection adapter", exception);
			}
		}

		private GsonReflectionJsonObject parseTopLevelObject(String jsonText, String caseName) throws Exception {
			Object element = parseString.invoke(null, jsonText);
			if (!((Boolean) isJsonObject.invoke(element)).booleanValue()) {
				throw new AssertionError("Expected saved client settings object for " + caseName);
			}
			return new GsonReflectionJsonObject(getAsJsonObject.invoke(element), this);
		}
	}

	private static final class GsonReflectionJsonObject {
		private final Object jsonObject;
		private final GsonReflectionJson gson;

		private GsonReflectionJsonObject(Object jsonObject, GsonReflectionJson gson) {
			this.jsonObject = jsonObject;
			this.gson = gson;
		}

		private GsonReflectionJsonObject requireObject(String key, String caseName) throws Exception {
			Object member = requireMember(key, caseName);
			if (!((Boolean) gson.isJsonObject.invoke(member)).booleanValue()) {
				throw new AssertionError("Expected saved client settings " + key + " to be a top-level object for "
						+ caseName);
			}
			return new GsonReflectionJsonObject(member, gson);
		}

		private void assertHasPrimitiveBoolean(String key, String caseName) throws Exception {
			Object member = requireMember(key, caseName);
			Object primitive = requirePrimitive(member, key, caseName);
			if (!((Boolean) gson.primitiveIsBoolean.invoke(primitive)).booleanValue()) {
				throw new AssertionError("Expected saved client settings " + key + " to be a top-level boolean for "
						+ caseName);
			}
		}

		private void assertPrimitiveBooleanEquals(String key, boolean expected, String caseName) throws Exception {
			Object member = requireMember(key, caseName);
			Object primitive = requirePrimitive(member, key, caseName);
			if (!((Boolean) gson.primitiveIsBoolean.invoke(primitive)).booleanValue()) {
				throw new AssertionError("Expected saved client settings " + key + " to be a top-level boolean for "
						+ caseName);
			}
			boolean actual = ((Boolean) gson.getAsBoolean.invoke(member)).booleanValue();
			assertBooleanEquals(expected, actual, caseName + " saved " + key);
		}

		private void assertPrimitiveFloatEquals(String key, float expected, String caseName) throws Exception {
			Object member = requireMember(key, caseName);
			Object primitive = requirePrimitive(member, key, caseName);
			if (!((Boolean) gson.primitiveIsNumber.invoke(primitive)).booleanValue()) {
				throw new AssertionError("Expected saved client settings " + key + " to be a top-level number for "
						+ caseName);
			}
			double actual = ((Double) gson.getAsDouble.invoke(member)).doubleValue();
			assertFloatEquals(expected, (float) actual, caseName + " saved " + key);
		}

		private void assertPrimitiveStringEquals(String key, String expected, String caseName) throws Exception {
			Object member = requireMember(key, caseName);
			requirePrimitive(member, key, caseName);
			Object actual = gson.getAsString.invoke(member);
			if (!expected.equals(actual)) {
				throw new AssertionError("Expected " + caseName + " saved " + key + " to be " + expected + ", got " + actual);
			}
		}

		private void assertMissing(String key, String caseName) throws Exception {
			assertMissing(key, caseName, key);
		}

		private void assertMissing(String key, String caseName, String displayKey) throws Exception {
			if (((Boolean) gson.hasObjectMember.invoke(jsonObject, key)).booleanValue()) {
				throw new AssertionError("Expected saved client settings to exclude " + displayKey + " for "
						+ caseName);
			}
		}

		private Object requireMember(String key, String caseName) throws Exception {
			if (!((Boolean) gson.hasObjectMember.invoke(jsonObject, key)).booleanValue()) {
				throw new AssertionError("Expected saved client settings to include top-level " + key + " for "
						+ caseName);
			}
			Object member = gson.getObjectMember.invoke(jsonObject, key);
			if (member == null) {
				throw new AssertionError("Expected saved client settings to include non-null top-level " + key + " for "
						+ caseName);
			}
			return member;
		}

		private Object requirePrimitive(Object member, String key, String caseName) throws Exception {
			if (!((Boolean) gson.isJsonPrimitive.invoke(member)).booleanValue()) {
				throw new AssertionError("Expected saved client settings " + key + " to be a top-level primitive for "
						+ caseName);
			}
			return gson.getAsJsonPrimitive.invoke(member);
		}
	}
}
