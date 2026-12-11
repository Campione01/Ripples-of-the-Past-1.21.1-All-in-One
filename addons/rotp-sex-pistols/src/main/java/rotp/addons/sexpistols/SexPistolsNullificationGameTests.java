package rotp.addons.sexpistols;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.sexpistols.content.revolver.item.RevolverItem;
import rotp.addons.sexpistols.content.revolver.state.RevolverMemberAttachments;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsCoordinator;
import rotp.addons.sexpistols.registry.SexPistolsAttachments;
import rotp.addons.sexpistols.registry.SexPistolsEffects;
import rotp.addons.sexpistols.registry.SexPistolsItems;
import rotp.core.api.stand.StandNullificationEvent;

@GameTestHolder(SexPistolsIds.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SexPistolsNullificationGameTests {
    private static final int TIMEOUT = 60 + GameTestChunkTickets.WAIT_TICKS;
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private SexPistolsNullificationGameTests() {}

    // R773 XP3: the member another user loaded into his revolver comes out of it and the Joyful effect leaves a creature
    // that is no player, both in range; a user out of range and the caster's own keep theirs.
    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty", batch = "sexPistolsNullification",
            timeoutTicks = TIMEOUT)
    public static void anotherUsersAttachedMemberIsReleasedAndJoyfulEndsInRange(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            ServerLevel level = h.getLevel();
            List<Owner> owners = new ArrayList<>();
            List<Entity> cows = new ArrayList<>();
            try {
                Owner other = owner(h, owners, "sp-nullify-other", 1, 1);
                Owner caster = owner(h, owners, "sp-nullify-caster", 1, 1);
                caster.player.moveTo(other.player.getX() + 1.0D, other.player.getY(), other.player.getZ());
                Owner far = owner(h, owners, "sp-nullify-far", 5, 1);

                Cow near = cow(h, cows, other.player.position().add(0.0D, 0.0D, 1.2D));
                Cow away = cow(h, cows, far.player.position().add(0.0D, 0.0D, 1.5D));
                for (Cow cow : List.of(near, away)) {
                    cow.addEffect(new MobEffectInstance(SexPistolsEffects.JOYFUL, 400));
                }
                caster.player.addEffect(new MobEffectInstance(SexPistolsEffects.JOYFUL, 400));

                StandNullificationEvent.post(caster.player, other.player.position(), 2.0D, DISABLER);

                h.assertTrue(other.coordinator.loadedMemberMask() == 0
                                && RevolverMemberAttachments.attachedMemberMask(other.gun) == 0
                                && other.coordinator.member(level, SexPistolsIds.SEX_PISTOLS_NUMBERS[0]) != null,
                        "The member another user loaded into his revolver in range was not let out: loaded="
                                + other.coordinator.loadedMemberMask() + ", on the revolver="
                                + RevolverMemberAttachments.attachedMemberMask(other.gun));
                h.assertTrue(far.coordinator.loadedMemberMask() == 1
                                && RevolverMemberAttachments.attachedMemberMask(far.gun) == 1,
                        "A user out of range lost his loaded member: loaded=" + far.coordinator.loadedMemberMask()
                                + ", on the revolver=" + RevolverMemberAttachments.attachedMemberMask(far.gun));
                h.assertTrue(caster.coordinator.loadedMemberMask() == 1
                                && RevolverMemberAttachments.attachedMemberMask(caster.gun) == 1,
                        "The caster's own loaded member was let out: loaded=" + caster.coordinator.loadedMemberMask()
                                + ", on the revolver=" + RevolverMemberAttachments.attachedMemberMask(caster.gun));
                h.assertTrue(!near.hasEffect(SexPistolsEffects.JOYFUL),
                        "Joyful stayed on a creature in range");
                h.assertTrue(away.hasEffect(SexPistolsEffects.JOYFUL),
                        "A creature out of range lost Joyful");
                h.assertTrue(caster.player.hasEffect(SexPistolsEffects.JOYFUL),
                        "The caster lost Joyful");
                h.succeed();
            }
            finally {
                cows.forEach(Entity::discard);
                for (Owner owner : owners) {
                    owner.coordinator.cleanup(level, owner.player);
                    owner.player.connection.disconnect(Component.literal("Sex Pistols nullification test over"));
                }
            }
        });
    }

    private record Owner(ServerPlayer player, SexPistolsCoordinator coordinator, ItemStack gun) {}

    private static Owner owner(GameTestHelper helper, List<Owner> owners, String name, int x, int z) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = SexPistolsGameTests.makeCompatibleMockPlayer(helper, name);
        SexPistolsGameTests.positionPlayer(helper, player, x, 2, z);
        player.setNoGravity(true);
        SexPistolsGameTests.prepareSexPistols(helper, player);
        SexPistolsCoordinator coordinator = SexPistolsAttachments.coordinator(player);
        ItemStack gun = new ItemStack(SexPistolsItems.REVOLVER.get());
        player.setItemSlot(EquipmentSlot.MAINHAND, gun);
        player.getInventory().add(new ItemStack(SexPistolsItems.REVOLVER_AMMO.get()));
        helper.assertTrue(RevolverItem.openForStandReload(level, player, gun, true, true)
                        && RevolverItem.loadSelectedChamberIfEmpty(player, gun)
                        && RevolverItem.closeReloadMode(level, player, gun),
                "Setup: the revolver could not be loaded");
        helper.assertTrue(coordinator.markMemberLoaded(level, player, 0), "Setup: member No.1 could not be loaded");
        RevolverMemberAttachments.attach(gun, 0, 0);
        helper.assertTrue(coordinator.loadedMemberMask() == 1 && RevolverMemberAttachments.attachedMemberMask(gun) == 1,
                "Setup: member No.1 is not attached to the revolver");
        Owner owner = new Owner(player, coordinator, gun);
        owners.add(owner);
        return owner;
    }

    private static Cow cow(GameTestHelper helper, List<Entity> cows, Vec3 pos) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "Setup: no cow");
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Setup: the cow could not be added");
        cows.add(cow);
        return cow;
    }
}
