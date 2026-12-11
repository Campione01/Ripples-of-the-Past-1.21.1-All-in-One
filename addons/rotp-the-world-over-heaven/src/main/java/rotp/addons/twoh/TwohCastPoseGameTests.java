package rotp.addons.twoh;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The casts' clips (lane TWOH-ANIMS, owner 2026-12-03 「超越天堂釋放包括黑洞在內的各種技能時應該要有合適的對應動作」): every cast
 * asks for a clip the default skin ships (an id with no clip drew the Stand's idle: the overwrite holds, Over Heaven and
 * both realm casts did), Heaven Peerless's flare is in the add-on's own clip file, and a Reality Overwrite or Over
 * Heaven release that wrote something plays its strike as a recovery that any other move takes over at once, while a
 * release that wrote nothing ends the action as before.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCastPoseGameTests {
    static final String SKIN_CLIPS =
            "/assets/rotp_twoh/stand_skins/the_world_over_heaven/assets/rotp_twoh/animations/the_world_over_heaven.animation.json";
    static final String CAST_CLIPS = "/assets/rotp_twoh/animations/the_world_over_heaven_casts.animation.json";
    private static final short USE_KEY = 61;
    /** Past the Stand's summon lock, as the black-hole casts wait. */
    private static final int READY = 30;

    private TwohCastPoseGameTests() {}

    static Set<String> clipNames(String resource) {
        try (InputStream in = TwohCastPoseGameTests.class.getResourceAsStream(resource)) {
            if (in == null) {
                return Set.of();
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            return Set.copyOf(root.getAsJsonObject("animations").keySet());
        }
        catch (IOException e) {
            throw new IllegalStateException(resource, e);
        }
    }

    @GameTest(template = "empty", batch = "twohCastClips")
    public static void castsAskForClipsTheSkinShips(GameTestHelper helper) {
        var moveset = TheWorldOverHeavenAddon.TWOH.get().getBaseMoveset();
        Set<String> shipped = clipNames(SKIN_CLIPS);
        helper.assertTrue(!shipped.isEmpty(), "The default skin's clip file is missing");
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("overwrite_touch", "overwrite_touch");
        expected.put("reality_overwrite", "overwrite_cast");
        expected.put("over_heaven", "over_heaven_cast");
        expected.put(TwohRealm.ABILITY_NAME, "realm_cast");
        expected.put(TwohRealm.COPY_ABILITY_NAME, "realm_cast");
        expected.put("whirlwind", "whirlwind_cast");
        expected.put("knife_attack", "knife_throw");
        expected.put("knife_volley", "knife_volley");
        expected.put("dark_energy", "dark_energy_cast");
        expected.put("dark_tornado", "dark_energy_cast");
        expected.put("lightning_strike", "lightning_pose");
        expected.put("takedown", "takedown");
        expected.put("rush_attack", "rush_attack");
        expected.put("ascension", "ascension");
        expected.forEach((name, clip) -> {
            Ability ability = moveset.getAbility(name);
            helper.assertTrue(ability instanceof EntityActionAbility, name + " is not a Stand action in the moveset");
            var entityAbility = (EntityActionAbility) ability;
            String asked = entityAbility.getEntityAnim(entityAbility.createActionObj()).name();
            helper.assertTrue(clip.equals(asked), name + " asks for " + asked + ", not " + clip);
            helper.assertTrue(shipped.contains(asked), name + " asks for " + asked + ", which the default skin lacks");
        });
        for (String clip : List.of("black_hole_charge", "black_hole_release", "black_hole_collapse")) {
            helper.assertTrue(shipped.contains(clip), "The default skin lacks " + clip);
        }
        helper.assertTrue(clipNames(CAST_CLIPS).contains("heaven_peerless_cast"),
                "The add-on's cast clips lack heaven_peerless_cast");
        helper.succeed();
    }

    // G7-D3: the number keys reach the bar's first ten slots; the realm is the tenth, the mark toggle (a display
    // preference) the eleventh, reached from the wheel; the slots before keep their keys
    @GameTest(template = "empty", batch = "twohCastClips")
    public static void realmTakesTheTenthNumberKey(GameTestHelper helper) {
        var scheme = TheWorldOverHeavenAddon.TWOH.get().getDefaultMoveset().controlSchemes.get("hotbar");
        var bar = scheme.groups.values().stream().flatMap(group -> group.hotbars.stream())
                .filter(hotbar -> hotbar.slots.stream().anyMatch(slot -> slot.get(null) != null
                        && slot.get(null).containsValue("time_stop")))
                .findFirst().orElse(null);
        helper.assertTrue(bar != null, "No TWOH skill bar");
        List<String> order = List.of("time_stop", "ts_punch", "rush_attack", "knife_attack", "dark_energy",
                "lightning_strike", "heaven_peerless", "overwrite_touch", "over_heaven", TwohRealm.ABILITY_NAME,
                "mark_toggle");
        helper.assertTrue(bar.slots.size() == order.size(), "The bar has " + bar.slots.size() + " slots");
        for (int i = 0; i < order.size(); i++) {
            var base = bar.slots.get(i).get(null);
            helper.assertTrue(base != null && base.containsValue(order.get(i)),
                    "Slot " + (i + 1) + " is " + base + ", not " + order.get(i));
        }
        helper.succeed();
    }

    // its own batch: it swaps the global overwrite input handler for the test's
    @GameTest(template = "empty", batch = "twohCastRelease")
    public static void overwriteReleasePlaysItsStrikeOnlyWhenItWrites(GameTestHelper helper) {
        var caster = new Caster(helper);
        helper.runAtTickTime(READY, () -> {
            for (String name : List.of("reality_overwrite", "over_heaven")) {
                int strike = "over_heaven".equals(name) ? 14 : 8;
                String clip = "over_heaven".equals(name) ? "over_heaven_cast" : "overwrite_cast";

                caster.writes = true;
                var held = caster.press(name);
                helper.assertTrue(held.getPhase() == ActionPhase.PERFORM && clip.equals(held.getEntityAnim().name()),
                        name + " hold is not a PERFORM asking for " + clip);
                caster.advance(held, 30);
                helper.assertTrue(held.getPhase() == ActionPhase.PERFORM, name + " hold ended on its own");
                caster.release();
                helper.assertTrue(!held.isOver() && held.getPhase() == ActionPhase.RECOVERY
                        && held.getCurPhaseLength() == strike && clip.equals(held.getEntityAnim().name()),
                        name + " release that wrote did not start its " + strike + "-tick strike");
                helper.assertTrue(held.canBeCancelledInto((EntityActionType) caster.power.getAbility("punch"))
                        && !held.canBeCancelledInto(held.ability), name + " strike must give way to any other move");
                caster.advance(held, strike - 1);
                helper.assertTrue(!held.isOver(), name + " strike ended early");
                caster.advance(held, 1);
                helper.assertTrue(held.isOver(), name + " strike outlasted its " + strike + " ticks");
                caster.clearSlot();

                caster.writes = false;
                var missed = caster.press(name);
                caster.advance(missed, 5);
                caster.release();
                helper.assertTrue(missed.isOver(), name + " release that wrote nothing must end the action");
                caster.clearSlot();
            }
            helper.succeed();
        });
    }

    private static final class Caster extends ServerPlayer implements GameTestListener, TwohOverwriteInputs.Handler {
        private final GameTestHelper helper;
        private final EmbeddedChannel channel;
        private final StandPower power;
        private final StandEntity stand;
        @Nullable private final TwohOverwriteInputs.Handler previous;
        boolean writes;

        Caster(GameTestHelper helper) {
            super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), "CastPoseTest"),
                    ClientInformation.createDefault());
            this.helper = helper;
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(serverLevel().getServer(), transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            Vec3 at = helper.absoluteVec(new Vec3(2.5, 2, 2.5));
            moveTo(at.x, at.y, at.z, 0, 0);
            setNoGravity(true);
            noPhysics = true;
            helper.assertTrue(serverLevel().addFreshEntity(this), "Could not add the caster");
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power = PowerClass.STAND.attachGet(this);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                    && type.summon(this, power), "Could not summon TWOH");
            stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "No summoned Stand");
            previous = TwohOverwriteInputs.handler();
            TwohOverwriteInputs.setHandler(this);
            helper.testInfo.addListener(this);
        }

        EntityActionInstance press(String name) {
            Ability ability = power.getAbility(name);
            helper.assertTrue(ability != null && ability.checkConditions(power).isPositive(), name + " refused");
            BufferingState buffering = BufferingState.clickOnly();
            AbilityInput.keyPress(USE_KEY, ability, this, null, InputMethod.HOLD, 0, buffering, ability.getAbilityId());
            EntityActionInstance action = LivingComponentAction.getCurEntityAction(this, PowerClass.STAND);
            helper.assertTrue(buffering.isActionSuccess && action != null && action.ability == ability,
                    name + " press set no action in the Stand slot");
            return action;
        }

        void release() {
            AbilityInput.keyRelease(USE_KEY, this);
        }

        void advance(EntityActionInstance action, int ticks) {
            for (int i = 0; i < ticks && !action.isOver(); i++) {
                action._tickAction();
            }
        }

        void clearSlot() {
            LivingComponentAction.getComponent(this, PowerClass.STAND).setAction(null, SyncType.NO_SYNC);
        }

        @Override public @Nullable LivingEntity touchTarget(ServerPlayer player) { return null; }
        @Override public boolean touch(ServerPlayer player, LivingEntity target) { return false; }
        @Override public boolean openPage(ServerPlayer player) { return false; }
        @Override public boolean startCharge(ServerPlayer player) { return player == this; }
        @Override public boolean startOverHeaven(ServerPlayer player) { return player == this; }
        @Override public boolean tickCharge(ServerPlayer player) { return player == this; }
        @Override public boolean releaseCharge(ServerPlayer player, boolean fire) { return fire && writes; }

        private void close() {
            if (previous != null) {
                TwohOverwriteInputs.setHandler(previous);
            }
            release();
            power.getPowerType().forceUnsummon(this, power);
            discard();
            channel.finishAndReleaseAll();
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
