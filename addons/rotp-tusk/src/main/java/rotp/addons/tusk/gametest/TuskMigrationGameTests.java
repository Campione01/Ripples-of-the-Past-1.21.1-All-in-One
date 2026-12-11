package rotp.addons.tusk.gametest;

import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskMigrationGameTests {
    private static final String TUSK = "rotp_t:tusk";
    private static final String NAIL_STATE = "rotp_t:tusk_nail_state";
    private static final String ROTATION_STATE = "rotp_t:tusk_infinite_rotation_state";
    private static final ResourceLocation ROTATION = TuskAddon.id("infinite_rotation");
    private static final float SAVED_EXP = 50;

    private TuskMigrationGameTests() {}

    @GameTest(template = "empty", batch = "tusk_b1_m1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void legacyAct2SaveLoadsAsAct2(GameTestHelper helper) {
        loadAndCheck(helper, 1);
    }

    @GameTest(template = "empty", batch = "tusk_b1_m2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void legacyAct3SaveLoadsAsAct3(GameTestHelper helper) {
        loadAndCheck(helper, 2);
    }

    @GameTest(template = "empty", batch = "tusk_b1_m3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void legacyAct4SaveLoadsAsAct4(GameTestHelper helper) {
        loadAndCheck(helper, 3);
    }

    @GameTest(template = "empty", batch = "tusk_b1_m4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void legacyAct1SaveKeepsAct1AndOldDataLoadsQuietly(GameTestHelper helper) {
        loadAndCheck(helper, 0);
    }

    private static void loadAndCheck(GameTestHelper helper, int act) {
        TuskFixture.whenTicking(helper, () -> {
            TuskFixture source = new TuskFixture(helper, "TuskSave" + act);
            source.giveTusk(2);
            source.power().getCurTypeData().setExp(SAVED_EXP, source.power());
            helper.assertTrue(source.power().getCurTypeData().getExp() == SAVED_EXP,
                    "The source player must have 50 exp before save");
            CompoundTag save = source.owner.saveWithoutId(new CompoundTag());
            // Retain the second player's identity in the level.
            save.remove("UUID");
            CompoundTag attachments = save.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
            attachments.remove("rotp_t:tusk_state");
            save.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, attachments);
            if (act == 0) {
                writeRetiredData(save, attachments);
            }
            else {
                replaceTuskId(save, TUSK + "_act_" + (act + 1));
            }

            TuskFixture loaded = new TuskFixture(helper, "TuskLoad" + act);
            loaded.owner.load(save);
            loaded.positionOwner();
            if (act == 0) {
                var effect = BuiltInRegistries.MOB_EFFECT.getHolder(ROTATION).orElseThrow();
                helper.assertTrue(loaded.owner.hasEffect(effect), "The retired effect did not load from the save");
            }
            helper.runAfterDelay(1, loaded::tickPlayer);
            helper.runAfterDelay(2, () -> {
                loaded.tickPlayer();
                assertMigrated(helper, loaded, act);
                helper.succeed();
            });
        });
    }

    private static void assertMigrated(GameTestHelper helper, TuskFixture loaded, int act) {
        var power = loaded.power();
        String standId = power.getStandInstance().map(StandInstance::getStandId)
                .map(ResourceLocation::toString).orElse("<none>");
        helper.assertTrue(TUSK.equals(standId), "Expected " + TUSK + " after load, got " + standId);
        helper.assertTrue(TuskAddon.act(loaded.owner) == act,
                "Expected ACT index " + act + " after load, got " + TuskAddon.act(loaded.owner));
        helper.assertTrue(power.getResolveLevel() == 2,
                "Expected saved Resolve 2, got " + power.getResolveLevel());
        var data = power.getCurTypeData();
        helper.assertTrue(data != null && data.getExp() == SAVED_EXP,
                "Expected saved 50 exp, got " + (data == null ? "<no progression>" : data.getExp()));
        helper.assertTrue(loaded.summon().getAct() == act, "Summoned Tusk did not inherit ACT index " + act);
        if (act == 3) {
            var state = TuskAddon.state(loaded.owner);
            helper.assertTrue(state.selectAct(2) && TuskAddon.act(loaded.owner) == 2,
                    "Migrated ACT4 user at Resolve 2 could not select ACT3");
            helper.assertTrue(!state.selectAct(3) && TuskAddon.act(loaded.owner) == 2,
                    "Ordinary ACT4 selection must still be refused at Resolve 2");
        }
        if (act == 0) {
            var effect = BuiltInRegistries.MOB_EFFECT.getHolder(ROTATION).orElseThrow();
            helper.assertTrue(!loaded.owner.hasEffect(effect), "The retired rotation effect survived two ticks");
            CompoundTag savedAgain = loaded.owner.saveWithoutId(new CompoundTag())
                    .getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
            helper.assertTrue(!savedAgain.contains(NAIL_STATE) && !savedAgain.contains(ROTATION_STATE),
                    "Retired attachments were written into the next save");
        }
    }

    private static void writeRetiredData(CompoundTag save, CompoundTag attachments) {
        var nails = new CompoundTag();
        nails.putInt("NailCount", 4);
        attachments.put(NAIL_STATE, nails);
        var rotation = new CompoundTag();
        rotation.putInt("Stage", 1);
        attachments.put(ROTATION_STATE, rotation);
        var effect = new CompoundTag();
        effect.putString("id", ROTATION.toString());
        effect.putInt("duration", 200);
        ListTag effects = save.getList("active_effects", Tag.TAG_COMPOUND);
        effects.add(effect);
        save.put("active_effects", effects);
    }

    private static Tag replaceTuskId(Tag tag, String legacyId) {
        if (tag instanceof StringTag text && TUSK.equals(text.getAsString())) {
            return StringTag.valueOf(legacyId);
        }
        if (tag instanceof CompoundTag compound) {
            for (String key : List.copyOf(compound.getAllKeys())) {
                Tag value = replaceTuskId(compound.get(key), legacyId);
                if (TUSK.equals(key)) {
                    compound.remove(key);
                    compound.put(legacyId, value);
                }
                else {
                    compound.put(key, value);
                }
            }
        }
        else if (tag instanceof ListTag list) {
            for (int index = 0; index < list.size(); index++) {
                list.set(index, replaceTuskId(list.get(index), legacyId));
            }
        }
        return tag;
    }
}
