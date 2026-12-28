package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates.ModifierSpec;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

/** Saves of older versions keep a record for each entry on the same attribute, and some that add nothing. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOldAttributeRecordGameTests {
    private static final ResourceLocation HEALTH = ResourceLocation.withDefaultNamespace("generic.max_health");
    private static final ResourceLocation SCALE = ResourceLocation.withDefaultNamespace("generic.scale");
    private static final ResourceLocation ARMOR = ResourceLocation.withDefaultNamespace("generic.armor");
    private static final ResourceLocation TOUGHNESS = ResourceLocation.withDefaultNamespace("generic.armor_toughness");
    private static final ResourceLocation SPEED = ResourceLocation.withDefaultNamespace("generic.movement_speed");
    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();

    private TwohOldAttributeRecordGameTests() {}

    @GameTest(template = "empty", batch = "twoh_old_attribute_records")
    public static void theRecordsOfAnOlderSaveBecomeOneWithoutAJump(GameTestHelper helper) {
        var saved = new CompoundTag();
        var body = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 2));
        body.setNoGravity(true);
        body.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        body.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        helper.assertTrue(body.save(saved), "Could not save the zombie");
        body.discard();
        var target = body.getUUID();
        var armor = record(SECOND, target, "attr/armor", Handler.ATTRIBUTE, "", 50, 5,
                new ModifierSpec(ARMOR, "add_multiplied_base", 0.5), new ModifierSpec(TOUGHNESS, "add_multiplied_base", 0.5));
        var records = List.of(
                record(FIRST, target, "attr_set", Handler.ATTR_SET, HEALTH.toString(), 30, 40, new ModifierSpec(HEALTH, "add_value", 10)),
                record(SECOND, target, "attr/max_health", Handler.ATTRIBUTE, "", 50, 50, new ModifierSpec(HEALTH, "add_multiplied_base", 0.5)),
                record(FIRST, target, "attr/scale", Handler.ATTRIBUTE, "", -50, 50, new ModifierSpec(SCALE, "add_multiplied_base", -0.5)),
                record(FIRST, target, "attr_set", Handler.ATTR_SET, SCALE.toString(), 3, 200, new ModifierSpec(SCALE, "add_value", 2)),
                armor,
                record(SECOND, target, "attr/movement_speed", Handler.ATTRIBUTE, "", 0, 1, new ModifierSpec(SPEED, "add_multiplied_base", 0)));
        var attachments = saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
        attachments.put("rotp_twoh:overwrites", StateRecord.CODEC.listOf().encodeStart(NbtOps.INSTANCE, records).getOrThrow());
        saved.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, attachments);

        var zombie = (LivingEntity) EntityType.loadEntityRecursive(saved, helper.getLevel(), entity -> entity);
        helper.assertTrue(zombie != null && helper.getLevel().addFreshEntity(zombie), "Could not load the zombie");
        checkValues(helper, zombie, false);
        helper.runAfterDelay(25, () -> {
            checkValues(helper, zombie, true);
            var now = OverwriteStates.records(zombie);
            for (var attribute : List.of(HEALTH, SCALE, ARMOR, TOUGHNESS)) {
                helper.assertValueEqual(now.stream().filter(record -> record.modifiers().stream()
                        .anyMatch(modifier -> modifier.attribute().equals(attribute))).count(), 1L, "Records on " + attribute);
            }
            helper.assertTrue(now.size() == 3 && OverwriteStates.find(zombie, armor.id()) != null, "The records in the end: " + now);
            var health = now.stream().filter(record -> record.option().equals(HEALTH.toString())).findFirst().orElseThrow();
            helper.assertTrue(health.author().equals(SECOND) && health.soulsPaid() == 90 && Math.abs(health.magnitude() - 60) < 1.0E-4,
                    "What became of the two on his health: " + health);
            helper.assertValueEqual(OverwriteStates.authored(helper.getLevel().getServer(), SECOND).stream()
                    .filter(record -> target.equals(record.target())).count(), 2L, "What the last writer can undo");
            for (var record : now) helper.assertTrue(OverwriteStates.restore(zombie, record.id()), "Undo of " + record);
            // The core lets go of his size on his next tick.
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(zombie.getMaxHealth() == 20 && zombie.getAttributeValue(Attributes.SCALE) == 1
                        && BodyScaleOverwrite.inscribed(zombie) == 1 && zombie.getArmorValue() == 10 + 2, "His own values");
                zombie.discard();
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "twoh_old_attribute_records")
    public static void aHeavensRecordKeepsBothItCoversThroughASave(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        var target = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 2));
        try {
            var armor = new ModifierSpec(ARMOR, "add_value", 3);
            var toughness = new ModifierSpec(TOUGHNESS, "add_value", 4);
            helper.assertTrue(write(author, target, "attr_set", Handler.ATTR_SET, ARMOR.toString(), null, armor)
                    && write(author, target, "attr_set", Handler.ATTR_SET, TOUGHNESS.toString(), null, toughness), "The lasting ones");
            var lasting = OverwriteStates.records(target);
            helper.assertTrue(write(author, target, "attr/armor", Handler.ATTRIBUTE, "", UUID.randomUUID(),
                    new ModifierSpec(ARMOR, "add_multiplied_base", 0.5), new ModifierSpec(TOUGHNESS, "add_multiplied_base", 0.5)),
                    "The Heaven's one");
            var records = OverwriteStates.records(target);
            helper.assertValueEqual(records.size(), 1, "Records under the Heaven's one");
            var codec = StateRecord.CODEC.listOf();
            var saved = codec.encodeStart(NbtOps.INSTANCE, records).getOrThrow();
            helper.assertValueEqual(codec.parse(NbtOps.INSTANCE, saved).getOrThrow(), records, "The same record after a save");
            helper.assertValueEqual(codec.parse(NbtOps.INSTANCE, OverwriteStates.permanentSnapshot(saved)).getOrThrow(), lasting,
                    "What a copy without the Heaven keeps");
        } finally {
            target.discard();
        }
        helper.succeed();
    }

    private static boolean write(TwohMockPlayer author, LivingEntity target, String operation, Handler handler, String option,
            UUID session, ModifierSpec... modifiers) {
        return OverwriteStates.write(author, target, id(operation), handler, option, 50, 1, false, List.of(modifiers), 0, 0, session);
    }

    /**
     * Health (20 + 10) x 1.5; size 3 x 0.5. Once he ticks, the core gives a body half again as big half again as much health
     * and armor of its own: (30 + 10) x 1.5, and three armor, two of the helmet and eight of the plate, x 1.5.
     */
    private static void checkValues(GameTestHelper helper, LivingEntity zombie, boolean ticked) {
        double size = zombie.getAttributeValue(Attributes.SCALE) * BodyScaleOverwrite.inscribed(zombie);
        helper.assertTrue(Math.abs(zombie.getMaxHealth() - (ticked ? 60 : 45)) < 1.0E-4 && Math.abs(size - 1.5) < 1.0E-4
                        && (!ticked || Math.abs(zombie.getAttributeValue(Attributes.ARMOR) - 19.5) < 1.0E-4
                        && Math.abs(zombie.getAttributeValue(Attributes.ARMOR_TOUGHNESS) - 3) < 1.0E-4),
                "Health " + zombie.getMaxHealth() + ", size " + size + ", armor "
                        + zombie.getAttributeValue(Attributes.ARMOR) + " and " + zombie.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
    }

    private static StateRecord record(UUID author, UUID target, String operation, Handler handler, String option,
            double magnitude, long souls, ModifierSpec... modifiers) {
        return new StateRecord(UUID.randomUUID(), author, "Writer", id(operation), handler, option, magnitude, target, 1, souls,
                false, List.of(modifiers));
    }
}
