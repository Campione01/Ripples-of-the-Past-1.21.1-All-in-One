package rotp.addons.kingcrimson.gametest;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.ServerPayloadContext;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonClientConfig;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.KingCrimsonGameEvents;
import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import rotp.addons.kingcrimson.network.TemporalStateSyncPayload;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState;
import rotp.core.client.input.controlscheme.VariationKeyName;
import rotp.core.client.ui.hud_power.WindupIndicator;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;

/**
 * FE batch 3 (2026-11-26): what Time Erase tells its user. Its description and Blood Throw's name the player's own
 * Variation key, and the text shows that key's name where it says %1$s, in every language and in the default skin's
 * copy; its charge marks the 8-tick wind-up of 15 on the crosshair, which flashes gold at a full charge exactly when that
 * charge earns Temporary Cancel; the Epitaph opacity setting says what it does in its file.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEraseTextGameTests {
    private static final List<String> LANGUAGES = List.of("en_us", "zh_tw", "zh_cn", "ru_ru", "uk_ua");
    private static final String LANG = "/assets/rotp_kingcrimson/lang/";
    private static final String SKIN_LANG = "/assets/rotp_kingcrimson/stand_skins/kingcrimson/assets/rotp_kingcrimson/lang/";
    // What TranslatableContents reads as an argument
    private static final Pattern ARGUMENT = Pattern.compile("%(?:(\\d+)\\$)?([A-Za-z%]|$)");

    private KingCrimsonEraseTextGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_fe_text_variation")
    public static void theEraseAndBloodThrowTextsNameTheVariationKey(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(6, 6);
        ServerPlayer user = fixture.player("kc-fe-text", 2.5D, 2.0D, 2.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            String keyName = VariationKeyName.get().getString();
            List<String> unnamed = new ArrayList<>();
            for (String name : List.of("kingcrimson_timeerase", "kingcrimson_bloodthrow")) {
                String key = "rotp_kingcrimson.ability." + name + ".desc";
                Ability ability = power.getAbility(name);
                List<Component> lines = new ArrayList<>();
                ability.appendWarnings(lines, power, user);
                helper.assertTrue(lines.size() == 1 && lines.get(0).getContents() instanceof TranslatableContents text
                                && text.getKey().equals(key)
                                && text.getArgs().length == 1
                                && Component.empty().append((Component) text.getArgs()[0]).getString()
                                        .equals(keyName),
                        name + "'s description does not name the Variation key: " + lines);
                String format = Language.getInstance().getOrDefault(key);
                String shown = lines.get(0).getString();
                if (!format.contains("%1$s")) {
                    unnamed.add(name + ": the text the server shows has no %1$s");
                }
                else if (!shown.equals(format.replace("%1$s", keyName))) {
                    unnamed.add(name + " shows '" + shown + "'");
                }
                List<String> files = new ArrayList<>();
                for (String folder : List.of(LANG, SKIN_LANG)) {
                    for (String language : LANGUAGES) {
                        JsonObject texts = language(folder + language + ".json");
                        Matcher argument = ARGUMENT.matcher(texts.has(key) ? texts.get(key).getAsString() : "");
                        int arguments = 0;
                        boolean other = false;
                        while (argument.find()) {
                            arguments++;
                            other |= !argument.group().equals("%1$s");
                        }
                        if (arguments == 0 || other) {
                            files.add((folder.equals(LANG) ? "" : "skin ") + language + (other ? " (another argument)" : ""));
                        }
                    }
                }
                if (!files.isEmpty()) {
                    unnamed.add(name + " has no %1$s in " + files);
                }
            }
            helper.assertTrue(unnamed.isEmpty(), "Not shown with the Variation key's name ('" + keyName
                    + "') where the text names it: " + String.join("; ", unnamed));
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_fe_text_charge")
    public static void theChargeMarksItsWindupAndFlashesGoldOnlyWhenItEarnsTemporaryCancel(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(6, 6);
        ServerPlayer user = fixture.player("kc-fe-charge", 2.5D, 2.0D, 2.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        int limit = KingCrimsonConfig.TIME_ERASE_MAX_SUSPENSIONS.get();
        fixture.onClose(() -> KingCrimsonConfig.TIME_ERASE_MAX_SUSPENSIONS.set(limit));
        helper.runAfterDelay(2, () -> fixture.guarded(() -> fixture.holdErase(user)));
        helper.runAfterDelay(5, () -> fixture.guarded(() -> {
            KingCrimsonTimeEraseAbility erase = (KingCrimsonTimeEraseAbility) power.getAbility("kingcrimson_timeerase");
            KingCrimsonConfig.TIME_ERASE_MAX_SUSPENSIONS.set(2);
            WindupIndicator on = erase.cl_windupIndicator(user, new WindupIndicator(), 0.0F);
            helper.assertTrue(on != null && on.maxValue == KingCrimsonTimeEraseAbility.CHARGE_TICKS
                            && on.minValue == KingCrimsonTimeEraseAbility.MIN_RELEASE_TICKS && on.fullUnlocksTemporaryCancel,
                    "The charge does not mark 8 of 15 with a gold full charge: " + describe(on));
            KingCrimsonConfig.TIME_ERASE_MAX_SUSPENSIONS.set(0);
            WindupIndicator off = erase.cl_windupIndicator(user, new WindupIndicator(), 0.0F);
            helper.assertTrue(off != null && !off.fullUnlocksTemporaryCancel,
                    "With Temporary Cancel off the full charge still flashes gold: " + describe(off));
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            fixture.succeed();
        }));
    }

    /**
     * The review of 2026-12-09 (AUD-2): KC's COMMON config is not synced, so a client read Temporary Cancel from its own
     * file and could flash gold where the server earns nothing, or not where it does. The server's setting comes with
     * the temporal state, an idle one at the login of a player who never had one, and the charge follows what it said.
     * One JVM plays both sides here: the setting is changed between the server's send and the client's read.
     */
    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_fe_text_told")
    public static void theGoldFlashFollowsTheSettingTheServerSent(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(6, 6);
        ServerPlayer user = fixture.player("kc-fe-told", 2.5D, 2.0D, 2.5D);
        int limit = KingCrimsonConfig.TIME_ERASE_MAX_SUSPENSIONS.get();
        fixture.onClose(() -> {
            KingCrimsonConfig.TIME_ERASE_MAX_SUSPENSIONS.set(limit);
            TemporalStateSyncPayload.forgetToldSettings();
        });
        helper.runAfterDelay(1, () -> fixture.guarded(() -> {
            helper.assertTrue(!user.hasData(KingCrimsonAddon.TEMPORAL_STATE),
                    "Setup: the player has a temporal state before his login");
            KingCrimsonConfig.TIME_ERASE_MAX_SUSPENSIONS.set(0);
            int sent = KingCrimsonEraseFixture.listener(user).sentCount();
            KingCrimsonGameEvents.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(user));
            List<TemporalStateSyncPayload> login =
                    KingCrimsonEraseFixture.listener(user).payloadsSince(sent, TemporalStateSyncPayload.class);
            helper.assertTrue(login.size() == 1 && !login.get(0).suspensionsOn()
                            && login.get(0).modeOrdinal() == KingCrimsonTemporalState.Mode.IDLE.ordinal(),
                    "The login of a player who never had a temporal state did not tell his client the setting (off): "
                            + login);
            tell(helper, user, login.get(0));
            KingCrimsonConfig.TIME_ERASE_MAX_SUSPENSIONS.set(2);
            fixture.kingCrimson(user, 4);
        }));
        helper.runAfterDelay(3, () -> fixture.guarded(() -> fixture.holdErase(user)));
        helper.runAfterDelay(6, () -> fixture.guarded(() -> {
            KingCrimsonTimeEraseAbility erase =
                    (KingCrimsonTimeEraseAbility) StandPower.get(user).getAbility(KingCrimsonTimeEraseAbility.NAME);
            WindupIndicator toldOff = erase.cl_windupIndicator(user, new WindupIndicator(), 0.0F);
            helper.assertTrue(toldOff != null && toldOff.maxValue == KingCrimsonTimeEraseAbility.CHARGE_TICKS
                            && !toldOff.fullUnlocksTemporaryCancel,
                    "The server said Temporary Cancel is off, the client's file says on, and the charge flashes gold: "
                            + describe(toldOff));
            int sent = KingCrimsonEraseFixture.listener(user).sentCount();
            KingCrimsonAddon.syncTemporalState(user);
            List<TemporalStateSyncPayload> synced =
                    KingCrimsonEraseFixture.listener(user).payloadsSince(sent, TemporalStateSyncPayload.class);
            helper.assertTrue(synced.size() == 1 && synced.get(0).suspensionsOn(),
                    "The temporal state does not carry the server's setting (on): " + synced);
            tell(helper, user, synced.get(0));
            KingCrimsonConfig.TIME_ERASE_MAX_SUSPENSIONS.set(0);
            WindupIndicator toldOn = erase.cl_windupIndicator(user, new WindupIndicator(), 0.0F);
            helper.assertTrue(toldOn != null && toldOn.fullUnlocksTemporaryCancel,
                    "The server said Temporary Cancel is on, the client's file says off, and the charge is not gold: "
                            + describe(toldOn));
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            fixture.succeed();
        }));
    }

    // As the client reads it: through the channel's codec, to its handler.
    private static void tell(GameTestHelper helper, ServerPlayer user, TemporalStateSyncPayload payload) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), user.registryAccess());
        try {
            TemporalStateSyncPayload.STREAM_CODEC.encode(buffer, payload);
            TemporalStateSyncPayload read = TemporalStateSyncPayload.STREAM_CODEC.decode(buffer);
            helper.assertTrue(read.equals(payload) && !buffer.isReadable(),
                    "The temporal state does not read back as it was written: " + payload + " read " + read);
            TemporalStateSyncPayload.handle(read,
                    new ServerPayloadContext(user.connection, TemporalStateSyncPayload.TYPE.id()));
        }
        finally {
            buffer.release();
        }
    }

    // B13, lost and redone in R773: the toml showed only the two lines defineInRange writes, the default and the range
    @GameTest(template = "empty", timeoutTicks = 20, batch = "kc_fe_text_opacity")
    public static void theEpitaphOpacitySettingSaysWhatItDoesInItsFile(GameTestHelper helper) {
        ModConfigSpec.ValueSpec spec = KingCrimsonClientConfig.SPEC.getSpec().get("epitaphClipOpacity");
        String comment = spec != null && spec.getComment() != null ? spec.getComment() : "";
        helper.assertTrue(comment.lines().map(String::trim)
                        .anyMatch(line -> !line.isEmpty() && !line.startsWith("Default:") && !line.startsWith("Range:")),
                "epitaphClipOpacity has only its default and range in rotp_kingcrimson-client.toml: "
                        + comment.replace('\n', '|'));
        helper.succeed();
    }

    private static String describe(WindupIndicator indicator) {
        return indicator == null ? "none" : "value " + indicator.value + " of " + indicator.maxValue + ", mark "
                + indicator.minValue + ", gold " + indicator.fullUnlocksTemporaryCancel;
    }

    private static JsonObject language(String path) {
        try (var in = KingCrimsonAddon.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("no " + path);
            }
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (IOException failure) {
            throw new IllegalStateException(path, failure);
        }
    }
}
