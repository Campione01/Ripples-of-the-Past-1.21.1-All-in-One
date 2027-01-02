package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.DOMAIN_MOVE;
import static rotp.addons.oasis.OasisAddon.MOD_ID;
import static rotp.addons.oasis.OasisAddon.SOFTEN_GROUND;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.gametest.OasisScene.Actor;
import rotp.addons.oasis.ground.Smothering;
import rotp.addons.oasis.ground.Sunken;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.util.functions.DamageUtil;

/** The square he opens: whom it takes and how deep, that one can breathe in it, and that everybody is out of it at its end. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class DomainGameTests {
    /** The press is told for tick 2, and the move goes off when it is charged. */
    private static final int OPEN = 3 + OasisSpec.DOMAIN_CHARGE_TICKS;

    private DomainGameTests() {}

    // Each in a batch of its own: two of one batch would stand in the same chunk.
    @GameTest(template = "empty", batch = "oasis_domain", timeoutTicks = 400)
    public static void foesGoUnderBreatheAndComeOut(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor foe = s.player(3, 0);
        Cow[] cow = new Cow[1];
        Mob[] own = new Mob[2];
        float[] stamina = new float[1];
        int[] air = new int[1];
        s.clientsFrom(1, 250);
        s.at(0, () -> {
            s.user.summon();
            cow[0] = s.mob(EntityType.COW, 0, 3);
            Wolf wolf = s.mob(EntityType.WOLF, 0, -3);
            wolf.tame(s.user.player);
            Horse horse = s.mob(EntityType.HORSE, -3, 0);
            horse.tameWithName(s.user.player);
            own[0] = wolf;
            own[1] = horse;
        });
        s.at(2, () -> {
            stamina[0] = s.user.power().getStamina();
            s.user.press(DOMAIN_MOVE, InputMethod.HOLD);
        });
        s.at(OPEN - 5, () -> s.check(!s.user.stand().hasDomain() && s.user.power().getStamina() >= stamina[0], "It opened or cost before it was charged"));
        s.at(OPEN + 45, () -> {
            s.user.letGo();
            s.check(s.user.stand().hasDomain(), "No domain is open");
            s.check(s.user.power().getStamina() < stamina[0], "It cost nothing");
            checkSmothers(s, foe.player, "The foe");
            checkSmothers(s, cow[0], "The cow");
            foe.checkFollowed("going under");
            for (Mob pet : own) {
                s.check(Math.abs(s.depthOf(pet) - OasisSpec.DOMAIN_OWN_SIDE_BLOCKS) < 0.01 && pet.getAirSupply() == pet.getMaxAirSupply(),
                        () -> "His own " + pet + " is " + s.depthOf(pet) + " deep, with " + pet.getAirSupply() + " of air");
            }
            s.check(s.depthOf(s.user.player) == 0, "He sank in his own domain");
            air[0] = foe.player.getAirSupply();
            foe.jump = true;
        });
        s.at(OPEN + 65, () -> {
            s.check(foe.player.getEyeY() > s.feet.getY() && foe.player.getAirSupply() > air[0],
                    () -> "With his head up he has " + foe.player.getAirSupply() + " of air after " + air[0]);
            s.check(s.depthOf(foe.player) > 1, "The key took him all the way out");
            foe.checkFollowed("breathing");
            foe.jump = false;
        });
        s.at(OPEN + 85, () -> {
            checkSmothers(s, foe.player, "The foe again");
            foe.player.setAirSupply(0);
        });
        s.at(OPEN + 110, () -> {
            s.check(foe.player.getHealth() < foe.player.getMaxHealth() && foe.player.getLastDamageSource() != null
                    && foe.player.getLastDamageSource().is(Smothering.TYPE) && foe.player.getLastDamageSource().getEntity() == s.user.player,
                    () -> "Without air he has " + foe.player.getHealth() + " health, by " + foe.player.getLastDamageSource());
            s.check(foe.player.getLastDamageSource().getLocalizedDeathMessage(foe.player).getContents() instanceof TranslatableContents text
                    && text.getKey().equals("death.attack.rotp_oasis.mud.player") && text.getArgs().length == 2, "His death would not name the wearer");
            s.check(new DamageSource(DamageUtil.type(s.level, Smothering.TYPE)).getLocalizedDeathMessage(cow[0]).getContents()
                    instanceof TranslatableContents text && text.getKey().equals("death.attack.rotp_oasis.mud") && text.getArgs().length == 1,
                    "A death by nobody would ask for a name");
            s.check(!s.user.isRefused(DOMAIN_MOVE), "It cannot be ended");
            s.user.press(DOMAIN_MOVE, InputMethod.HOLD);
        });
        s.at(OPEN + 113, () -> {
            s.user.letGo();
            s.check(!s.user.stand().hasDomain(), "A press did not end it");
            s.check(s.user.isRefused(DOMAIN_MOVE), "It can be opened again at once");
        });
        s.at(OPEN + 145, () -> {
            for (LivingEntity body : new LivingEntity[] { foe.player, cow[0], own[0], own[1] }) {
                s.check(s.isFree(body) && Math.abs(s.depthOf(body)) < 0.01, () -> body + " is still " + s.depthOf(body) + " deep");
            }
            foe.checkFollowed("coming out");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_domain_ends", timeoutTicks = 300)
    public static void aRewindAndTheSuitsEndEndIt(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Cow[] cow = new Cow[1];
        s.at(0, () -> {
            s.user.summon();
            cow[0] = s.mob(EntityType.COW, 0, 3);
        });
        s.at(2, () -> s.user.press(DOMAIN_MOVE, InputMethod.HOLD));
        s.at(OPEN + 30, () -> {
            s.user.letGo();
            checkSmothers(s, cow[0], "The cow");
            RewindAppliedEvent.post(null, s.level, s.level.getGameTime() - 10, AABB.ofSize(cow[0].position(), 8, 8, 8), OasisAddon.id("test"));
            s.check(!s.user.stand().hasDomain(), "The rewind left it open");
        });
        s.at(OPEN + 60, () -> {
            s.check(s.isFree(cow[0]), "The cow did not come out after the rewind");
            s.check(s.user.stand().openDomain(), "It does not open again");
        });
        s.at(OPEN + 90, () -> {
            checkSmothers(s, cow[0], "The cow in the second one");
            OasisAddon.OASIS.get().forceUnsummon(s.user.player, s.user.power());
        });
        s.at(OPEN + 125, () -> {
            s.check(s.isFree(cow[0]) && Math.abs(s.depthOf(cow[0])) < 0.01, "The cow did not come out as he took the suit off");
            helper.succeed();
        });
    }

    // The event comes before the player is saved, what goes with him comes after it.
    @GameTest(template = "empty", batch = "oasis_domain_leave", timeoutTicks = 200)
    public static void whoLeavesTheServerPaysItsCooldown(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        s.at(0, s.user::summon);
        s.at(2, () -> s.check(s.user.stand().openDomain(), "No domain opens"));
        s.at(5, () -> {
            OasisControllerEntity stand = s.user.stand();
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(s.user.player));
            s.check(!stand.hasDomain() && s.user.power().isAbilityOnCooldown(DOMAIN_MOVE), "He is saved without its cooldown");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_domain_cave", timeoutTicks = 200)
    public static void inACaveBelowNobodySmothers(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Cow[] cow = new Cow[1];
        int down = OasisScene.DEEP + 3;
        s.at(0, () -> {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    s.place(s.feet.offset(dx, -down - 1, 3 + dz), Blocks.OBSIDIAN);
                }
            }
            s.user.summon();
            cow[0] = s.mob(EntityType.COW, 0, 3);
        });
        s.at(2, () -> s.check(s.user.stand().openDomain(), "No domain opens"));
        s.at(35, () -> {
            checkSmothers(s, cow[0], "The cow");
            cow[0].teleportTo(cow[0].getX(), s.feet.getY() - down, cow[0].getZ());
        });
        s.at(38, () -> {
            s.check(s.depthOf(cow[0]) > OasisScene.DEEP, () -> "The scene did not come about: the cow is " + s.depthOf(cow[0]) + " deep");
            s.check(!(Sunken.find(cow[0]) instanceof Sunken sunken && sunken.eyesUnder()), "In the air of a cave it counts as under the ground");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_domain_dive", timeoutTicks = 400)
    public static void heDivesInItWithoutSoftening(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        float[] stamina = new float[1];
        s.clientsFrom(1, 230);
        s.at(0, user::summon);
        s.at(2, () -> user.press(DOMAIN_MOVE, InputMethod.HOLD));
        s.at(OPEN + 5, () -> {
            user.letGo();
            s.check(user.stand().hasDomain() && s.depthOf(user.player) == 0, "He sank without sneaking");
            user.sneak(true);
        });
        s.at(OPEN + 14, () -> user.sneak(false));
        s.at(OPEN + 18, () -> {
            s.check(s.depthOf(user.player) > 1.9 && user.stand().isInOwnGround() && !user.stand().isGroundSoft(),
                    () -> "He is " + s.depthOf(user.player) + " deep in his domain");
            s.check(user.player.getAirSupply() == user.player.getMaxAirSupply(), "He has no air in his own mud");
            user.checkFollowed("diving");
            user.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        // The round he opens and shuts down there leaves him where he is.
        s.at(OPEN + 45, () -> {
            s.check(user.stand().isGroundSoft(), "He cannot soften his round in his domain");
            user.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        s.at(OPEN + 50, () -> {
            s.check(!user.stand().isGroundSoft() && s.depthOf(user.player) > 1.9 && user.stand().isInOwnGround(),
                    () -> "His round took him along, he is " + s.depthOf(user.player) + " deep");
            user.checkFollowed("staying in");
            stamina[0] = user.power().getStamina();
            user.jump = true;
        });
        s.at(OPEN + 70, () -> {
            user.jump = false;
            s.check(user.power().getStamina() >= stamina[0], "Swimming in his domain costs besides");
        });
        s.at(OPEN + 90, () -> {
            s.check(Math.abs(s.depthOf(user.player)) < 0.01, () -> "Up again he is " + s.depthOf(user.player) + " deep");
            user.checkFollowed("coming up");
            user.sneak(true);
        });
        s.at(OPEN + 100, () -> {
            user.sneak(false);
            s.check(s.depthOf(user.player) > 1, "He did not dive again");
            s.check(user.stand().closeDomain(), "It was closed already");
        });
        s.at(OPEN + 105, () -> {
            s.check(s.isFree(user.player) && Math.abs(s.depthOf(user.player)) < 0.1, () -> "It hardened round him at " + s.depthOf(user.player));
            helper.succeed();
        });
    }

    private static void checkSmothers(OasisScene s, LivingEntity body, String who) {
        s.check(Sunken.find(body) instanceof Sunken sunken && sunken.eyesUnder() && body.getEyeY() < s.feet.getY(),
                () -> who + " has its eyes at " + body.getEyeY() + ", the ground at " + s.feet.getY());
        s.check(body.getAirSupply() < body.getMaxAirSupply(), () -> who + " has all its air");
    }
}
