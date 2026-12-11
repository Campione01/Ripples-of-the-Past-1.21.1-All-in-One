package rotp.addons.twoh.client.diary;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.diary.DiaryNotes.Stage;

import net.minecraft.resources.ResourceLocation;

/**
 * The Whitesnake line as the diary names it (diary brief 4): its three Stands, its two rites and the bone, all of Way to
 * Heaven's read by id only, and the stage a Stand is at. What each stage still asks is on page 1 (DiaryProse). Pure.
 */
final class WhitesnakeSteps {
    static final ResourceLocation WHITESNAKE = ResourceLocation.fromNamespaceAndPath("rotp_whitesnake", "whitesnake");
    static final ResourceLocation CMOON = ResourceLocation.fromNamespaceAndPath("rotp_cm", "cmoon");
    static final ResourceLocation MADE_IN_HEAVEN = ResourceLocation.fromNamespaceAndPath("rotp_mih", "made_in_heaven");
    static final ResourceLocation BONE = ResourceLocation.fromNamespaceAndPath("rotp_waytoheaven", "bone");
    static final ResourceLocation PHRASES = ResourceLocation.fromNamespaceAndPath("rotp_waytoheaven", "whitesnake_frases");
    static final ResourceLocation SINGULARITY = ResourceLocation.fromNamespaceAndPath("rotp_waytoheaven", "cmoon_heaven");
    static final List<ResourceLocation> STANDS = List.of(WHITESNAKE, CMOON, MADE_IN_HEAVEN);

    private WhitesnakeSteps() {}

    static Stage stage(@Nullable ResourceLocation standId) {
        if (WHITESNAKE.equals(standId)) {
            return Stage.WHITESNAKE;
        }
        if (CMOON.equals(standId)) {
            return Stage.CMOON;
        }
        return MADE_IN_HEAVEN.equals(standId) ? Stage.MADE_IN_HEAVEN : Stage.UNKNOWN;
    }
}
