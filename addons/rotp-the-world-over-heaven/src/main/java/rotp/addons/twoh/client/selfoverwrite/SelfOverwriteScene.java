package rotp.addons.twoh.client.selfoverwrite;

import java.util.List;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;
import rotp.addons.twoh.client.canonfx.hit.TrueHitFx;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteLight.Look;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteLight.Place;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteLight.RimPoint;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwritePlaces.Eyes;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteShows.Show;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteKind;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteMoment;
import rotp.addons.twoh.selfoverwrite.SelfOverwritePlacement;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteRun;
import rotp.core.api.entity.PlayerForms;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * One act's light in the frame being drawn: where it is, how strong, and how it looks from this client's eyes. The
 * realistic and the classic picture both draw it.
 *
 * @param light   the charge's strength where it is drawn, 0 to 1; over 1 only in a flare
 * @param star    where the write shows its star
 * @param written where the write happened, for what it threw out; null before it
 * @param ownEyes the user themself sees it, out of their own body
 */
@OnlyIn(Dist.CLIENT)
record SelfOverwriteScene(Show show, Place charge, float light, List<RimPoint> rim, Look look, Vec3 lamp, Place star,
                          @Nullable Place written, boolean ownEyes) {
    private static final double LAMP_BLOCKS = 0.25;

    /** The act's light as {@code eyes} see it, or null when there is none to draw. */
    @Nullable
    static SelfOverwriteScene of(Show show, ClientLevel level, Eyes eyes) {
        if (!(level.getEntity(show.userId()) instanceof LivingEntity user)) {
            return null;
        }
        boolean ownEyes = seesThemself(user);
        SelfOverwriteKind kind = show.run().kind();
        // of the body as it is drawn, and of the camera of a user who sees it themself
        float drawn = ClientUtil.partialTick(user);
        if (kind == SelfOverwriteKind.BLOW) {
            return blow(show, user, eyes, drawn, ownEyes);
        }
        if (kind == SelfOverwriteKind.CHEST && ownEyes && !show.busy()) {
            // F1 hides the hands, and their light with them
            return Minecraft.getInstance().options.hideGui ? null : ownHand(show, (LocalPlayer) user, eyes, drawn);
        }
        SelfOverwriteMoment moment = show.moment();
        Place chest = show.chest != null ? show.chest : beforeBody(user, drawn);
        Vec3 lamp = chest.at(0.0, 0.0, LAMP_BLOCKS);
        if (show.posed) {
            return new SelfOverwriteScene(show, chest, SelfOverwriteLight.whenLaid(show.run().act(), moment),
                    SelfOverwritePlaces.chestRim(show.run().rightHand()), SelfOverwriteLight.OUTSIDE, lamp, chest,
                    written(show, user, chest, drawn), false);
        }
        return new SelfOverwriteScene(show, chest, moment.light(), List.of(), SelfOverwriteLight.NO_HAND, lamp, chest,
                written(show, user, chest, drawn), false);
    }

    /** The user looks out of their own body on this client. */
    static boolean seesThemself(@Nullable Entity user) {
        Minecraft mc = Minecraft.getInstance();
        return user != null && user == mc.player && user == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
    }

    private static SelfOverwriteScene ownHand(Show show, LocalPlayer user, Eyes eyes, float partialTick) {
        SelfOverwriteAct act = show.run().act();
        boolean right = show.run().rightHand();
        Matrix4f sway = SelfOverwriteHand.sway(user, partialTick);
        Matrix4f arm = new Matrix4f(sway)
                .mul(SelfOverwriteHandView.arm(act, right, show.moment().clipTicks(), show.hand()));
        Vector3f palm = SelfOverwriteHandView.palm(arm, right);
        Place write = eyes.ofHand(SelfOverwriteHandView.palm(
                sway.mul(SelfOverwriteHandView.arm(act, right, act.chargeTicks(), 1.0F)), right));
        float light = show.moment().light() + SelfOverwriteLight.OWN_FLARE * show.moment().flare();
        return new SelfOverwriteScene(show, eyes.ofHand(palm), light, SelfOverwritePlaces.ownRim(arm, palm),
                SelfOverwriteLight.OWN_EYES, eyes.lamp(), write, written(show, user, write, partialTick), true);
    }

    private static SelfOverwriteScene blow(Show show, LivingEntity user, Eyes eyes, float partialTick, boolean ownEyes) {
        SelfOverwritePlacement.Place stand = standing(user, partialTick);
        Place struck = ownEyes ? eyes.ofBlow(stand.struck())
                : SelfOverwritePlaces.atFist(stand.struck(), stand.yRot(), user.getBbHeight());
        return new SelfOverwriteScene(show, struck, 0.0F, List.of(),
                ownEyes ? SelfOverwriteLight.FIST_OWN_EYES : SelfOverwriteLight.FIST, struck.palm(), struck,
                written(show, user, struck, partialTick), ownEyes);
    }

    /** Where the Stand is, else where it would stand. */
    private static SelfOverwritePlacement.Place standing(LivingEntity user, float partialTick) {
        StandPower power = StandPower.get(user);
        StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
        if (stand == null) {
            return SelfOverwritePlacement.before(user.getPosition(partialTick), user.getViewYRot(partialTick),
                    user.getBbWidth(), user.getBbHeight());
        }
        float drawn = ClientUtil.partialTick(stand);
        return new SelfOverwritePlacement.Place(stand.getPosition(drawn),
                Mth.rotLerp(drawn, stand.yBodyRotO, stand.yBodyRot),
                SelfOverwritePlacement.strikesDown(user.getBbHeight()));
    }

    private static Place beforeBody(LivingEntity user, float partialTick) {
        boolean ownShape = user instanceof Player player && PlayerForms.form(player).isEmpty();
        return SelfOverwritePlaces.before(user.getPosition(partialTick),
                Mth.rotLerp(partialTick, user.yBodyRotO, user.yBodyRot), user.getBbWidth(), user.getBbHeight(), ownShape);
    }

    @Nullable
    private static Place written(Show show, LivingEntity user, Place place, float partialTick) {
        return show.moment().sinceWrite() >= 0.0F ? show.written(user.getPosition(partialTick), place) : null;
    }

    /** Everything but the star, which each picture has in its own way. */
    void draw(ElectricSink out) {
        SelfOverwriteRun run = show.run();
        if (run.kind() != SelfOverwriteKind.BLOW) {
            SelfOverwriteLight.charge(out, run.act(), show.moment(), light, charge, rim, look, lamp, show.seed());
        }
        if (written != null) {
            SelfOverwriteLight.written(out, show.moment(), look, written, show.seed());
        }
    }

    /** What is left of the distance to the eye: the light before the user's own eyes is drawn nearer. */
    double nearness() {
        return ownEyes ? NearSink.OWN_EYES_SHARE : 1.0;
    }

    /** Where the star stands for {@code eye}: that of a blow comes toward it, out from between fist and body. */
    Vec3 starAt(Vec3 eye) {
        Vec3 at = star.at(0.0, 0.0, look.starLift());
        return show.run().kind() == SelfOverwriteKind.BLOW && !ownEyes ? TrueHitFx.shown(at, eye) : at;
    }

    /** As a multiple of the star at {@link SelfOverwriteLight#STAR_SCALE}; 0 when there is none. */
    double starSize() {
        return look.star() * star.size();
    }
}
