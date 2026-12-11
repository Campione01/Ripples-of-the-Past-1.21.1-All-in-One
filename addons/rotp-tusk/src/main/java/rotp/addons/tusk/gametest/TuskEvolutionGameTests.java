package rotp.addons.tusk.gametest;

import java.util.Optional;
import java.util.function.Consumer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.network.TuskStatePayload;
import rotp.addons.tusk.state.TuskState;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;

import static rotp.addons.tusk.TuskAddon.ACT_1;
import static rotp.addons.tusk.TuskAddon.ACT_2;
import static rotp.addons.tusk.TuskAddon.ACT_3;
import static rotp.addons.tusk.TuskAddon.ACT_4;

@GameTestHolder("rotp_t_evolution")
@PrefixGameTestTemplate(false)
public final class TuskEvolutionGameTests {
    private TuskEvolutionGameTests() {}

    @GameTest(template = "empty", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void resolveOnlyKeepsTheOldSelectionRule(GameTestHelper helper) {
        run(helper, "TuskResolveOnly", fixture -> withResolveOnly(() -> {
            TuskState state = TuskAddon.state(fixture.owner);
            for (int act = ACT_2; act <= ACT_4; act++) {
                fixture.power().setResolveLevel(act - 1);
                helper.assertTrue(!state.selectAct(act), "Resolve must still block ACT " + (act + 1));
                fixture.power().setResolveLevel(act);
                helper.assertTrue(state.selectAct(act), "RESOLVE_ONLY refused ACT " + (act + 1));
            }
        }));
    }

    @GameTest(template = "empty", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act2RequiresLessonFourOnlyWithSpin(GameTestHelper helper) {
        run(helper, "TuskLessonFour", fixture -> {
            TuskState state = TuskAddon.state(fixture.owner);
            if (spin()) {
                lesson(fixture, 3);
                helper.assertTrue(!state.selectAct(ACT_2), "ACT2 opened below Spin lesson 4");
                lesson(fixture, 4);
            }
            helper.assertTrue(state.selectAct(ACT_2), "ACT2 did not open with its conditions met");
            if (spin()) {
                lesson(fixture, 1);
                helper.assertTrue(state.selectAct(ACT_1) && state.selectAct(ACT_2), "Losing Spin revoked ACT2");
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act3RequiresCorpsePartsOnResolveEntryOnlyWithD4C(GameTestHelper helper) {
        run(helper, "TuskCorpse", fixture -> {
            TuskState state = TuskAddon.state(fixture.owner);
            if (!ModList.get().isLoaded("rotp_d4c")) {
                helper.assertTrue(state.selectAct(ACT_3), "Missing D4C still blocked ACT3");
                return;
            }
            if (spin()) {
                corpseParts(fixture, true);
                enterResolve(fixture, 2);
                helper.assertTrue(!state.selectAct(ACT_3), "Resolve and the corpse opened ACT3 before ACT2");
                fixture.owner.removeEffect(ModStatusEffects.RESOLVE);
                lesson(fixture, 4);
            }
            helper.assertTrue(state.selectAct(ACT_2), "ACT2 setup failed");
            helper.assertTrue(!state.selectAct(ACT_3), "ACT3 opened without a qualifying Resolve entry");
            corpseParts(fixture, false);
            enterResolve(fixture, 2);
            helper.assertTrue(!state.selectAct(ACT_3), "ACT3 opened without the spine");
            corpseParts(fixture, true);
            fixture.tickPlayer();
            enterResolve(fixture, 3);
            helper.assertTrue(!state.selectAct(ACT_3), "Adding the spine or refreshing Resolve opened ACT3 mid-effect");
            fixture.owner.removeEffect(ModStatusEffects.RESOLVE);
            fixture.power().setResolveLevel(1);
            enterResolve(fixture, 1);
            helper.assertTrue(fixture.power().getResolveLevel() >= 2 && state.selectAct(ACT_3),
                    "Resolve entry with the offhand spine did not open ACT3 at the newly reached Resolve level");
            fixture.owner.removeEffect(ModStatusEffects.RESOLVE);
            fixture.owner.getInventory().clearContent();
            helper.assertTrue(state.selectAct(ACT_1) && state.selectAct(ACT_3), "ACT3 was revoked after Resolve ended");
        });
    }

    @GameTest(template = "empty", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act4RequiresLessonFiveOnlyWithSpin(GameTestHelper helper) {
        run(helper, "TuskLessonFive", fixture -> {
            TuskState state = TuskAddon.state(fixture.owner);
            if (spin()) {
                lesson(fixture, 4);
                helper.assertTrue(!state.selectAct(ACT_4), "ACT4 opened below Spin lesson 5");
                lesson(fixture, 5);
            }
            fixture.power().setResolveLevel(2);
            helper.assertTrue(!state.selectAct(ACT_4), "ACT4 opened below Resolve 3");
            fixture.power().setResolveLevel(3);
            helper.assertTrue(state.selectAct(ACT_4), "ACT4 did not open with its own conditions met");
        });
    }

    @GameTest(template = "empty", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void oldSaveKeepsPreviouslyAvailableActs(GameTestHelper helper) {
        run(helper, "TuskOld", source -> {
            source.power().setResolveLevel(2);
            CompoundTag save = source.owner.saveWithoutId(new CompoundTag());
            save.remove("UUID");
            save.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).put("rotp_t:tusk_state", new CompoundTag());
            try (TuskFixture loaded = new TuskFixture(helper, "TuskOldLoaded")) {
                loaded.owner.load(save);
                loaded.positionOwner();
                loaded.tickPlayer();
                TuskState state = TuskAddon.state(loaded.owner);
                helper.assertTrue(state.selectAct(ACT_2) && state.selectAct(ACT_3),
                        "Existing save lost an ACT available under the original Resolve rule");
                helper.assertTrue(!state.selectAct(ACT_4), "Grandfathering bypassed Resolve 3");
                if (spin()) {
                    loaded.power().setResolveLevel(3);
                    helper.assertTrue(!state.selectAct(ACT_4), "Grandfathering granted a future ACT");
                }
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void unlockSendsStateAndSurvivesSaveAndRespawn(GameTestHelper helper) {
        run(helper, "TuskUnlockSync", fixture -> {
            fixture.power().setResolveLevel(1);
            fixture.drainForPayload(TuskStatePayload.class);
            if (spin()) {
                lesson(fixture, 4);
            }
            fixture.tickPlayer();
            var payload = fixture.drainPayload(TuskStatePayload.class);
            helper.assertTrue(payload != null && payload.entityId() == fixture.owner.getId(),
                    "Unlock sent no Tusk state payload for the player");
            var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(
                    io.netty.buffer.Unpooled.buffer(), fixture.owner.registryAccess());
            TuskState mirror = new TuskState(fixture.owner);
            try {
                TuskStatePayload.STREAM_CODEC.encode(buffer, payload);
                mirror.fromSyncNBT(TuskStatePayload.STREAM_CODEC.decode(buffer).state());
            } finally {
                buffer.release();
            }
            helper.assertTrue(mirror.evolution().hasUnlock(ACT_2) && !mirror.evolution().hasUnlock(ACT_3),
                    "Client state decode lost the ACT2 unlock or granted ACT3");
            CompoundTag save = fixture.owner.saveWithoutId(new CompoundTag());
            save.remove("UUID");
            try (TuskFixture loaded = new TuskFixture(helper, "TuskSyncLoaded")) {
                loaded.owner.load(save);
                loaded.positionOwner();
                if (spin()) {
                    lesson(loaded, 1);
                }
                helper.assertTrue(TuskAddon.state(loaded.owner).selectAct(ACT_2), "Save/load revoked ACT2");
                loaded.respawn();
                helper.assertTrue(TuskAddon.state(loaded.owner).evolution().hasUnlock(ACT_2),
                        "Respawn revoked ACT2");
            }
        });
    }

    private static void run(GameTestHelper helper, String name, Consumer<TuskFixture> test) {
        TuskFixture.whenTicking(helper, () -> {
            try (TuskFixture fixture = new TuskFixture(helper, name)) {
                String hosts = System.getProperty("tusk.evolutionTestHosts");
                if (hosts != null) {
                    helper.assertTrue(spin() == hosts.contains("spin")
                                    && ModList.get().isLoaded("rotp_d4c") == hosts.contains("d4c"),
                            "The GameTest loaded the wrong optional add-ons");
                }
                fixture.giveTusk(3);
                test.accept(fixture);
            }
            helper.succeed();
        });
    }

    private static boolean spin() {
        return ModList.get().isLoaded("rotp_spin");
    }

    private static void enterResolve(TuskFixture fixture, int amplifier) {
        fixture.owner.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 200, amplifier));
    }

    private static void corpseParts(TuskFixture fixture, boolean spine) {
        fixture.owner.getInventory().setItem(0, corpse("saint_corpse_left_arm"));
        fixture.owner.getInventory().setItem(1, corpse("saint_corpse_right_arm"));
        fixture.owner.setItemSlot(EquipmentSlot.OFFHAND, spine ? corpse("saint_corpse_spine") : ItemStack.EMPTY);
    }

    private static ItemStack corpse(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getHolder(ResourceLocation.fromNamespaceAndPath("rotp_d4c", id))
                .orElseThrow());
    }

    private static void lesson(TuskFixture fixture, int level) {
        try {
            var power = PowerClass.PLAYER_POWER.attachGet(fixture.owner);
            var type = JojoRegistries.PLAYER_POWER_TYPES_REG.get(ResourceLocation.parse("rotp_spin:spin"));
            if (power.getPowerType() != type && !power.trySetPowerType(type)) {
                throw new IllegalStateException("Could not give the mock player Spin");
            }
            var spin = Class.forName("rotp.addons.spin.power.SpinData");
            var data = (Optional<?>) spin.getMethod("of", LivingEntity.class).invoke(null, fixture.owner);
            spin.getMethod("setLesson", LivingEntity.class, int.class, boolean.class)
                    .invoke(data.orElseThrow(), fixture.owner, level, false);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not set the mock Spin lesson", e);
        }
    }

    private static void withResolveOnly(Runnable test) {
        var route = TuskConfig.EVOLUTION_ROUTE;
        var old = route.get();
        route.set(TuskConfig.EvolutionRoute.RESOLVE_ONLY);
        try {
            test.run();
        } finally {
            route.set(old);
        }
    }
}
