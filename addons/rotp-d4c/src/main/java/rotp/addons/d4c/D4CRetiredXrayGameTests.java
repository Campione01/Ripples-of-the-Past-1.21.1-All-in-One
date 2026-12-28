package rotp.addons.d4c;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.network.SaintCorpseXrayGlowPayload;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CRetiredXrayGameTests {
    private D4CRetiredXrayGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_retired_xray")
    public static void d4cMovesetHasNoRightEyeXray(GameTestHelper helper) {
        var d4c = D4CAddon.D4C.get();
        String retired = D4CAddon.SAINT_CORPSE_XRAY_NAME;
        helper.assertTrue(d4c.getBaseMoveset().getAbility(retired) == null, "D4C_XRAY_MOVESET_RETIRED");
        var scheme = d4c.makeDefaultControlSchemeTemplate();
        var abilities = scheme.groups.values().stream().flatMap(group -> group.hotbars.stream())
                .flatMap(bar -> bar.slots.stream()).flatMap(slot -> slot.values().stream())
                .flatMap(inputs -> inputs.values().stream()).toList();
        helper.assertTrue(d4c.getBaseMoveset().getAbility(D4CAddon.CORPSE_FINDER_NAME) == null,
                "D4C_FINDER_MOVESET_RETIRED");
        var finder = D4CAddon.CORPSE_FINDER.get()._defaultAbilityInstance;
        helper.assertTrue(!finder.addToControlSchemeEditing() && !finder.endsOtherHoldOnPress()
                        && !finder.checkSpecificConditions(null).isPositive(), "D4C_FINDER_REGISTRY_TYPE_INERT");
        helper.assertTrue(!abilities.contains(D4CAddon.CORPSE_FINDER_NAME)
                        && abilities.contains(D4CAddon.CORPSE_EXTRACT_NAME)
                        && !abilities.contains(retired), "D4C_XRAY_WHEEL_RETIRED");
        var legacy = D4CAddon.SAINT_CORPSE_XRAY.get()._defaultAbilityInstance;
        helper.assertTrue(!legacy.addToControlSchemeEditing() && !legacy.checkSpecificConditions(null).isPositive(),
                "D4C_XRAY_REGISTRY_TYPE_INERT");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_retired_xray_item")
    public static void savedEyeXrayFlagSendsNoGlow(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> checkSavedEyeXrayFlag(helper, registry));
        helper.succeed();
    }

    private static void checkSavedEyeXrayFlag(GameTestHelper helper, D4CCorpseRegistry registry) {
        var position = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        var cow = helper.spawn(EntityType.COW, new Vec3(2.5D, 2.0D, 1.5D));
        try (var recording = new D4CRecordingServerPlayer(helper, "d4c-retired-xray", position)) {
            var player = recording.player;
            ItemStack eye = new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
            CustomData.update(DataComponents.CUSTOM_DATA, eye,
                    tag -> tag.putBoolean(D4CSaintCorpseXrayService.XRAY_ENABLED, true));
            helper.assertTrue(registry.allocateForIssue(eye, false, player), "D4C_XRAY_VALID_RIGHT_EYE_FIXTURE");
            var registries = player.registryAccess();
            ItemStack loadedEye = ItemStack.parse(registries, eye.save(registries)).orElseThrow();
            player.getInventory().setItem(0, loadedEye);
            helper.assertTrue(D4CPhase2BService.countsAsRealCorpse(player, loadedEye)
                            && loadedEye.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                                    .copyTag().getBoolean(D4CSaintCorpseXrayService.XRAY_ENABLED),
                    "D4C_XRAY_ADMITTED_LEGACY_ITEM");
            player.tickCount = 20;
            recording.clear();
            D4CGameEvents.onPlayerTick(new PlayerTickEvent.Post(player));
            helper.assertTrue(recording.payloads(SaintCorpseXrayGlowPayload.class).isEmpty(), "D4C_XRAY_NO_GLOW_PACKET");
        }
        finally {
            cow.discard();
        }
    }
}
