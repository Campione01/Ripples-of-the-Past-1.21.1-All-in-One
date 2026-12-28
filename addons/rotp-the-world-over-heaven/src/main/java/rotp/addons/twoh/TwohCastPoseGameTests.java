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
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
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
import rotp.core.subsystems.target.ActionTarget;

/**
 * The casts' clips (lane TWOH-ANIMS, owner 2026-12-03: when The World Over Heaven uses any of its abilities, the black
 * hole included, it should have a fitting motion for it): every cast asks for a clip the default skin ships; Heaven
 * Peerless's flare and the pose of a world write are in the add-on's own clip file.
 * Reality Overwrite uses a strike on click. An Over Heaven release that wrote something plays a recovery that any
 * other move can take over at once.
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
        JsonObject clips = clips(resource);
        return clips == null ? Set.of() : Set.copyOf(clips.keySet());
    }

    @Nullable
    static JsonObject clips(String resource) {
        try (InputStream in = TwohCastPoseGameTests.class.getResourceAsStream(resource)) {
            if (in == null) {
                return null;
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            return root.getAsJsonObject("animations");
        }
        catch (IOException e) {
            throw new IllegalStateException(resource, e);
        }
    }

    private static JsonObject channel(JsonObject clips, String clip, String bone) {
        return clips.getAsJsonObject(clip).getAsJsonObject("bones").getAsJsonObject(bone).getAsJsonObject("rotation");
    }

    /**
     * The touch strikes on its first PERFORM tick, so its reach is the clip's first frame; the loop of a world write's
     * pose (0.6 to 1.6) meets itself with no jump of the head.
     */
    @GameTest(template = "empty", batch = "twohCastClips")
    public static void touchReachesOnItsFirstFrameAndTheWorldPoseLoopsClean(GameTestHelper helper) {
        JsonObject clips = clips(SKIN_CLIPS);
        helper.assertTrue(clips != null, "The default skin's clip file is missing");
        float reach = channel(clips, "overwrite_touch", "right_arm").getAsJsonObject("0.0").getAsJsonArray("vector")
                .get(0).getAsFloat();
        helper.assertTrue(reach < -60F, "The touch's arm must be out on its first frame, when it lands: " + reach);
        JsonObject casts = clips(CAST_CLIPS);
        helper.assertTrue(casts != null, "The add-on's cast clip file is missing");
        JsonObject head = channel(casts, "overwrite_cast", "head");
        var from = head.getAsJsonObject("0.6").getAsJsonArray("vector");
        var to = head.getAsJsonObject("1.6").getAsJsonArray("vector");
        for (int i = 0; i < 3; i++) {
            helper.assertTrue(Math.abs(from.get(i).getAsFloat() - to.get(i).getAsFloat()) < 0.01F,
                    "The head jumps at the loop of the world write's pose: " + from + " / " + to);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCastClips")
    public static void castsAskForClipsTheSkinShips(GameTestHelper helper) {
        var moveset = TheWorldOverHeavenAddon.TWOH.get().getBaseMoveset();
        Set<String> shipped = clipNames(SKIN_CLIPS);
        helper.assertTrue(!shipped.isEmpty(), "The default skin's clip file is missing");
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("overwrite_touch", "overwrite_touch");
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
        helper.assertTrue(clipNames(CAST_CLIPS).containsAll(Set.of("heaven_peerless_cast", "overwrite_cast")),
                "The add-on's cast clips lack one of its two casts: " + clipNames(CAST_CLIPS));
        helper.succeed();
    }

    // G7-D3: the realm takes the tenth slot. The mark preference is in the quick-write tab.
    @GameTest(template = "empty", batch = "twohCastClips")
    public static void realmTakesTheTenthNumberKey(GameTestHelper helper) {
        var scheme = TheWorldOverHeavenAddon.TWOH.get().getDefaultMoveset().controlSchemes.get("hotbar");
        var bar = scheme.groups.values().stream().flatMap(group -> group.hotbars.stream())
                .filter(hotbar -> hotbar.slots.stream().anyMatch(slot -> slot.get(null) != null
                        && slot.get(null).containsValue("time_stop")))
                .findFirst().orElse(null);
        helper.assertTrue(bar != null, "No TWOH skill bar");
        List<String> order = List.of("time_stop", "ts_punch", "rush_attack", "knife_attack", "dark_energy",
                "lightning_strike", "heaven_peerless", "overwrite_touch", "over_heaven", TwohRealm.ABILITY_NAME, "ascension");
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
    public static void overHeavenReleasePlaysItsStrikeOnlyWhenItWrites(GameTestHelper helper) {
        var caster = new Caster(helper);
        helper.runAtTickTime(READY, () -> {
            caster.writes = true;
            var held = caster.press("over_heaven");
            helper.assertTrue(held.getPhase() == ActionPhase.PERFORM && "over_heaven_cast".equals(held.getEntityAnim().name()),
                    "Over Heaven must play its cast clip while held");
            caster.advance(held, 30);
            helper.assertTrue(held.getPhase() == ActionPhase.PERFORM, "Over Heaven hold ended on its own");
            caster.release();
            helper.assertTrue(!held.isOver() && held.getPhase() == ActionPhase.RECOVERY
                    && held.getCurPhaseLength() == 14 && "over_heaven_cast".equals(held.getEntityAnim().name()),
                    "The successful release must start the 14-tick Over Heaven strike");
            helper.assertTrue(held.canBeCancelledInto((EntityActionType) caster.power.getAbility("punch"))
                    && !held.canBeCancelledInto(held.ability), "Over Heaven strike must give way to any other move");
            caster.advance(held, 13);
            helper.assertTrue(!held.isOver(), "Over Heaven strike ended early");
            caster.advance(held, 1);
            helper.assertTrue(held.isOver(), "Over Heaven strike outlasted its 14 ticks");
            caster.clearSlot();

            caster.writes = false;
            var missed = caster.press("over_heaven");
            caster.advance(missed, 5);
            caster.release();
            helper.assertTrue(missed.isOver(), "An Over Heaven release that wrote nothing must end the action");
            caster.clearSlot();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohCastAscension")
    public static void theUserStandsStillWhileTheyAscend(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        var caster = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(caster.connection.getConnection());
        helper.getLevel().addNewPlayer(caster);
        var power = PowerClass.STAND.attachGet(caster);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        power.setStand(type);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 45), "The caster did not enter the realm");
        try {
            helper.assertTrue(type.summon(caster, power), "The caster could not summon TWOH");
            var stand = power.getSummonedStandEntity();
            for (var id : CorpsePower.PART_IDS) {
                caster.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.getOptional(id).orElseThrow()));
            }
            caster.yBodyRot = 17;
            caster.yHeadRot = 38;
            caster.setYRot(41);
            Ability ability = power.getAbility("ascension");
            var press = BufferingState.clickOnly();
            AbilityInput.keyPress(USE_KEY, ability, caster, null, InputMethod.CLICK, 0, press, ability.getAbilityId());
            var action = LivingComponentAction.getCurEntityAction(stand);
            helper.assertTrue(press.isActionSuccess && action != null && "ascension".equals(action.getEntityAnim().name()),
                    "No ascension began");
            assertAscensionYaw(helper, caster, stand);
            for (int tick = 0; tick < 60; tick++) {
                helper.assertTrue(!action.isOver() && stand.getUserWalkSpeed(action.userWalkSpeed) == 0.0F,
                        "At tick " + tick + " of the ascension the user can walk");
                caster.yBodyRotO = caster.yBodyRot;
                caster.yHeadRotO = caster.yHeadRot;
                caster.yRotO = caster.getYRot();
                caster.yBodyRot += 1;
                caster.yHeadRot += 1;
                caster.setYRot(caster.yRotO + 1);
                action._tickAction();
                assertAscensionYaw(helper, caster, stand);
            }
            helper.assertTrue(action.isOver(), "The ascension holds its user longer than its 60 ticks");
        } finally {
            type.forceUnsummon(caster, power);
            RealmService.back(caster);
        }
        helper.succeed();
    }

    private static void assertAscensionYaw(GameTestHelper helper, ServerPlayer user, StandEntity stand) {
        helper.assertTrue(stand.yBodyRot == user.yBodyRot && stand.yBodyRotO == user.yBodyRotO
                && stand.yHeadRot == user.yHeadRot && stand.yHeadRotO == user.yHeadRotO
                && stand.getYRot() == user.getYRot() && stand.yRotO == user.yRotO, "The rite lost the user's turn");
    }

    @GameTest(template = "empty", batch = "twohCastClick")
    public static void overwriteClickStartsOneStrike(GameTestHelper helper) {
        var caster = new Caster(helper);
        helper.runAtTickTime(READY, () -> {
            var ability = caster.power.getAbility("overwrite_touch");
            var buffered = BufferingState.clickOnly();
            AbilityInput.keyPress(USE_KEY, ability, caster, null, InputMethod.CLICK, 0, buffered, ability.getAbilityId());
            var action = LivingComponentAction.getCurEntityAction(caster.stand);
            helper.assertTrue(buffered.isActionSuccess && action != null && action.ability == ability
                            && !((EntityActionAbility) ability).isActionHeld(action),
                    "The overwrite click must start a Stand strike without a hold phase");
            caster.advance(action, 1);
            helper.assertTrue(caster.strikes == 1, "The strike must reach the runtime on the first action tick");
            caster.advance(action, 10);
            helper.assertTrue(caster.strikes == 1 && action.isOver(), "The strike must fire once and finish on its own");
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
        int strikes;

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

        @Override public ActionTarget strikeTarget(ServerPlayer player, TouchPress press) { return ActionTarget.EMPTY; }
        @Override public void strike(ServerPlayer player, TouchPress press) { if (player == this) strikes++; }
        @Override public boolean openPage(ServerPlayer player) { return false; }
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
