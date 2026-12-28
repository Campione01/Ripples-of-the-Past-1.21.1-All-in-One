package rotp.addons.rokakaka;

import java.util.Set;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Wolf;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;

/** Exercise the optional protections through their saved attachments and the normal damage events. */
@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FusionProtectionsGameTests {
    private static final String READY = "rotp_d4c.phase2b.spine_ready_at";
    private static final String OVERWRITES = "rotp_twoh:overwrites";

    private FusionProtectionsGameTests() {}

    @GameTest(template = "empty")
    public static void row13WonderOfUReducesTheHitWithoutReflection(GameTestHelper test) {
        if (!ModList.get().isLoaded("rotp_wou")) {
            test.succeed();
            return;
        }
        try (var scene = new FusionScene(test)) {
            var owner = scene.player(0, 1);
            var donor = scene.player(1, 1);
            var type = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.parse("rotp_wou:wonder_of_you"));
            var power = PowerClass.STAND.attachGet(donor);
            power.setStand(type);
            test.assertTrue(power.getPowerType() == type && type.summon(donor, power), "Could not summon Wonder of U");
            var stand = power.getSummonedStandEntity();
            try {
                // Only the optional host knows how to turn on its passive.
                stand.getClass().getMethod("setPassiveEnabled", boolean.class).invoke(stand, true);
                float before = donor.getHealth();
                donor.hurt(donor.damageSources().generic(), 5);
                test.assertTrue(donor.getHealth() == before - 1, "The passive did not reduce an ordinary hit");
                donor.invulnerableTime = 0;
                scene.open(owner);
                scene.eat(donor);
                scene.matched(owner, donor);
            }
            catch (ReflectiveOperationException failure) {
                throw new AssertionError("Could not enable the Wonder of U passive", failure);
            }
            finally {
                if (power.isSummoned()) type.forceUnsummon(donor, power);
                if (stand != null && !stand.isRemoved()) stand.discard();
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void row13SacrificeDiesThroughD4cSpine(GameTestHelper test) {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            test.succeed();
            return;
        }
        try (var scene = new FusionScene(test)) {
            var owner = scene.player(0, 1);
            var donor = scene.player(1, 1);
            var control = scene.player(2, 0);
            spine(control);
            control.hurt(control.damageSources().generic(), 1000);
            test.assertTrue(control.isAlive() && control.getPersistentData().getLong(READY) > scene.level.getGameTime(),
                    "An ordinary lethal hit must spend the spine rescue");
            spine(donor);
            scene.open(owner);
            scene.eat(donor);
            scene.matched(owner, donor);
            test.assertTrue(donor.getPersistentData().getLong(READY) == 0, "The fusion spent the spine cooldown");
        }
        test.succeed();
    }

    @SuppressWarnings("unchecked")
    private static void spine(ServerPlayer player) {
        var absorbed = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(
                ResourceLocation.parse("rotp_d4c:absorbed_saint_corpse"));
        player.setData(absorbed, Set.of(ResourceLocation.parse("rotp_d4c:saint_corpse_spine")));
    }

    @GameTest(template = "empty")
    public static void row13SacrificeDiesThroughTwohUndying(GameTestHelper test) {
        if (!ModList.get().isLoaded("rotp_twoh")) {
            test.succeed();
            return;
        }
        try (var scene = new FusionScene(test)) {
            var owner = scene.player(0, 2);
            var control = scene.wolf(owner, 2);
            undying(owner, control);
            control.hurt(control.damageSources().generic(), 1000);
            test.assertTrue(control.isAlive() && control.getHealth() == control.getMaxHealth() * 0.5F
                            && !hasOverwrite(control), "An ordinary lethal hit must trigger UNDYING");
            var donor = scene.wolf(owner, 1);
            undying(owner, donor);
            test.assertTrue(hasOverwrite(donor), "Missing UNDYING on the donor");
            scene.open(owner);
            scene.queue(owner, donor);
            scene.flush();
            scene.matched(owner, donor);
            test.assertTrue(hasOverwrite(donor), "The fusion spent UNDYING before falling back to generic kill");
        }
        test.succeed();
    }

    private static boolean hasOverwrite(Wolf target) {
        return !target.saveWithoutId(new CompoundTag()).getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY)
                .getList(OVERWRITES, Tag.TAG_COMPOUND).isEmpty();
    }

    private static void undying(ServerPlayer author, Wolf target) {
        var record = new CompoundTag();
        record.putUUID("id", UUID.randomUUID());
        record.putUUID("author", author.getUUID());
        record.putString("author_name", author.getGameProfile().getName());
        record.putString("operation", "rotp_twoh:undying");
        record.putString("handler", "undying");
        record.putString("option", "");
        record.putDouble("magnitude", 0);
        record.putUUID("target", target.getUUID());
        record.putLong("created_game_time", target.level().getGameTime());
        record.putLong("souls_paid", 1000);
        record.putBoolean("hostile", false);
        record.put("modifiers", new ListTag());
        record.putDouble("effect_value", 0.5);
        var entries = new ListTag();
        entries.add(record);
        var saved = target.saveWithoutId(new CompoundTag());
        var attachments = saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
        attachments.put(OVERWRITES, entries);
        saved.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, attachments);
        target.load(saved);
    }
}
