package rotp.addons.twoh;

import rotp.addons.twoh.blackhole.BlackHoleEntity;
import rotp.addons.twoh.blackhole.BlackHoleRuntime;

import static rotp.addons.twoh.TwohFistPunches.CHARGED;
import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import rotp.addons.twoh.overwrite.TwohScaleContributor;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.conversion.abilities.MorphAbilityService;
import rotp.core.api.creature.HandAnswers;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.api.stand.StandOxygenTanks;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.time.TimeImmunities;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntityAbility.AutoSummonMode;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(TheWorldOverHeavenAddon.MOD_ID)
public final class TheWorldOverHeavenAddon {
    public static final String MOD_ID = "rotp_twoh";
    public static final ResourceLocation STAND_ID = id("the_world_over_heaven");
    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    public static final DeferredHolder<StandType, EntityStandType> TWOH =
            STANDS.register("the_world_over_heaven", TheWorldOverHeavenAddon::createStand);

    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);
    private static final Map<String, DeferredHolder<SoundEvent, SoundEvent>> BASE_SOUNDS = Stream.of(
            "punch_voice", "barrage_voice", "the_world_shout", "barrage_stand", "time_resume",
            "time_stop", "overwrite_negate", "realm", "heavy_hit", "overwrite_offense",
            "overwrite_support", "summon", "ascension", "black_hole_charge", "black_hole_form", "black_hole_loop",
            "black_hole_consume", "black_hole_collapse", "black_hole_dissipate").collect(Collectors.toUnmodifiableMap(
                    name -> name, name -> SOUNDS.register("twoh." + name, SoundEvent::createVariableRangeEvent)));

    // The core maps the legacy name SHIFT to the user's Variation binding.
    private static final InputKey.Modifier VARIATION = InputKey.Modifier.SHIFT;

    public TheWorldOverHeavenAddon(IEventBus modBus, ModContainer container) {
        STANDS.register(modBus);
        StandOxygenTanks.register(STAND_ID, 0xF3DB35);
        SOUNDS.register(modBus);
        TwohConfig.register(container);
        TwohItems.register(modBus);
        modBus.addListener((AddPackFindersEvent event) -> {
            if (ModList.get().isLoaded("rotp_shadowtheworld")) {
                event.addPackFinders(id("packs/shadow_diary_page"), PackType.SERVER_DATA,
                        Component.literal("Shadow The World diary page"), PackSource.BUILT_IN, true, Pack.Position.TOP);
            }
        });
        modBus.addListener(EventPriority.LOWEST, (BuildCreativeModeTabContentsEvent event) -> {
            if (ModList.get().isLoaded("rotp_shadowtheworld")) {
                event.remove(TwohItems.DIARY_PAGE.toStack(), CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
            } else if (ModItems.MAIN_TAB.getKey().equals(event.getTabKey())) {
                event.accept(TwohItems.DIARY_PAGE);
            }
            if (ModItems.MAIN_TAB.getKey().equals(event.getTabKey())) TwohItems.showDiary(event);
        });
        TwohOwnedItems.register(modBus);
        rotp.addons.twoh.overwrite.NeverConsumed.register(modBus);
        rotp.addons.twoh.overwrite.ItemGrantComponents.register(modBus);
        rotp.addons.twoh.overwrite.undo.TimedItems.register(modBus, net.neoforged.neoforge.common.NeoForge.EVENT_BUS,
                ArenaItems::endOutside);
        ItemGrantService.registerDefinitions(modBus);
        TwohSoulEnergy.register(modBus);
        CorpsePower.register(modBus);
        rotp.addons.twoh.overwrite.conversion.weaknesses.MorphWeaknesses.register();
        HandAnswers.register(id("walking_chest"), rotp.addons.twoh.overwrite.conversion.body.BodyChest::opensFor);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) ->
                event.enqueueWork(() -> rotp.addons.twoh.overwrite.ExternalLedger.install(TwohPayloads::syncOverwrites)));
        rotp.addons.twoh.overwrite.race.RacePhaseTwoEvents.register();
        rotp.addons.twoh.overwrite.PositionHistory.configureMarkLookup(TwohOverwriteSession::keepsPositions);
        rotp.addons.twoh.overwrite.block.BlockOverwrites.register();
        rotp.addons.twoh.overwrite.area.AreaOverwrites.register(modBus, TwohOverwriteView::rules,
                TwohOverwriteSession::acceptQuestion);
        TwohProjectileOverwrites.register(modBus);
        TwohErosion.register(modBus);
        TwohErosion.configure(TwohConfig::erosionSettings);
        TwohVoice.register(modBus);
        TwohExecutionVoice.register(modBus);
        // Both classes define synced data IDs. Run after parallel construction, before the first registry event.
        modBus.addListener((FMLConstructModEvent event) -> event.enqueueWork(() -> {
            BlackHoleEntity.register(modBus);
            TwohLightningBolt.register(modBus);
        }));
        BlackHoleAbility.register(modBus);
        BlackHoleRuntime.register();
        TwohRealm.register(modBus);
        TwohWorldRuleConnections.installRealm();
        TwohAttacks.register(modBus);
        TwohArmament.configure(TwohConfig::armamentSettings);
        TwohArmament.registerPermanentWhile(TwohRealm::isInOwnRealm);
        TwohGrabBlinkAbility.configure(TwohConfig::grabBlinkSettings);
        TwohFistPunches.register(modBus);
        TwohFistErasure.register();
        TwohCombat.configure(() -> TwohConfig.value(TwohConfig.WIND_PRESSURE),
                () -> TwohConfig.value(TwohConfig.MELEE_POISON));
        TwohUtilityAbilities.register(modBus);
        TwohOverwriteInputs.register(modBus);
        modBus.addListener(TwohPayloads::register);
        MorphAbilityService.configureSync(TwohPayloads::sendMorph, TwohPayloads::sendMorph);
        // each player's environment-rule snapshot (ADDENDUM-52 section 3), to a client that has the channel (a game
        // test's player has no network channel to ask)
        rotp.addons.twoh.worldrules.TwohWorldRules.configureSync(player -> {
            if (player.connection != null && player.connection.getConnection().isConnected()
                    && player.connection.hasChannel(rotp.addons.twoh.net.WorldZonesPayload.TYPE)) {
                TwohPayloads.send(player, rotp.addons.twoh.worldrules.WorldRuleViews.payload(player));
            }
            if (player.connection != null && player.connection.getConnection().isConnected()
                    && player.connection.hasChannel(rotp.addons.twoh.worldrules.WorldRuleEnvironmentPayload.TYPE)) {
                TwohPayloads.send(player, rotp.addons.twoh.worldrules.WorldRuleEnvironment.payload(player));
            }
        }, TwohOverwriteSession::syncOpenPage);
        TwohAscension.register();
        TwohSoulPlunder.register();
        TwohAscensionRite.installPresentation(new TwohAscensionRite.Presentation() {
            @Override
            public void diaryStatus(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.InteractionHand hand,
                    TwohAscensionRequirements.DiaryData data, boolean open) {
                TwohPayloads.send(player, new rotp.addons.twoh.net.DiaryStatusPayload(hand, data, open));
            }
        });
        TwohDiaryProgress.register();
        TwohTimeStop.register(modBus);
        TwohTimeIntegration.register();
        TwohAwakening.register();
        rotp.addons.twoh.overwrite.revive.ReviveService.registerAttachment(modBus);
        rotp.addons.twoh.overwrite.revive.ReviveService.register();
        rotp.addons.twoh.overwrite.OverwriteStates.registerAttachments(modBus);
        modBus.addListener((FMLCommonSetupEvent event) ->
                event.enqueueWork(() -> StandUserSize.registerContributor(new TwohScaleContributor())));
        rotp.addons.twoh.overwrite.OverwriteMarks.registerAttachment(modBus);
        var gameBus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        ItemAuraEquipment.register(gameBus, () -> TwohConfig.enabled() || TwohConfig.disabledKeepsEnforcing(),
                () -> TwohConfig.value(TwohConfig.ITEM_AURA_MAX_ACTIVE));
        NeverConsumedUse.register(gameBus);
        rotp.addons.twoh.overwrite.LivingOverwriteHandlers.register(gameBus);
        rotp.addons.twoh.overwrite.stand.StandOverwriteMarks.registerEvents(gameBus);
        rotp.addons.twoh.overwrite.stand.StandOverwrites.registerEvents(gameBus);
        rotp.addons.twoh.realm.RealmOverwriteLifecycle.install(new ArenaItems());
        TwohInviolability.setRealmFactor(rotp.addons.twoh.realm.RealmPricing::processFactor);
        TwohProjectileOverwrites.setRealmPricing((player, target, mode, permanent) -> {
            var quote = rotp.addons.twoh.realm.RealmPricing.quote(player, target, mode, permanent);
            return new TwohProjectileOverwrites.RealmQuote(quote.factor(), quote.binding());
        });
        TwohProjectileStasis.setRealmActive(TwohRealm::isInSession);
        TwohItemScarcity.register(gameBus);
        TwohProjectileErasure.register(gameBus,
                () -> TwohConfig.enabled() && TwohConfig.value(TwohConfig.BARRAGE_ERASES_PROJECTILES));
        gameBus.addListener(net.neoforged.neoforge.event.AddReloadListenerEvent.class,
                event -> event.addListener(new rotp.addons.twoh.overwrite.OverwriteDefinitions.Loader()));
        gameBus.addListener(TwohPayloads::syncDefinitions);
        TwohOverwriteRuntime.register();
        rotp.addons.twoh.overwrite.stand.StandOverwriteMarks.configure(TwohConfig::allowStandOverwrite, TwohOverwriteSession::syncOpenPage);
        rotp.addons.twoh.overwrite.stand.StandOverwrites.configure(TwohConfig::allowStandOverwrite, TwohOverwriteSession::syncOpenPage);
        rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites.configure(TwohConfig::allowWorldEffectOverwrite);
        ResourceLocation journalOwner = id("overwrite_journal");
        TimeImmunities.registerRewindEntities(journalOwner, OverwriteRewind::holdsEntity);
        TimeImmunities.registerRewindBlocks(journalOwner, OverwriteRewind::holdsBlock);
        ResourceLocation beingsOwner = id("overwritten_beings");
        TimeImmunities.registerRewindEntities(beingsOwner, OverwriteRewind::leavesEntity);
        TimeImmunities.registerRewindBlocks(beingsOwner, OverwriteRewind::leavesBlock);
        HistoryPreservation.keepWorldData(TwohRewindJournal.DATA_NAME, NotedUndos.DATA_NAME, "rotp_twoh_corpse_counts", "rotp_twoh_time_flow");
        HistoryPreservation.keepWorldData(rotp.addons.twoh.realm.RealmRecovery.DATA_NAME,
                rotp.addons.twoh.worldrules.TwohWorldRules.LOCAL_DATA_NAME,
                rotp.addons.twoh.worldrules.TwohWorldRules.UNIVERSE_DATA_NAME, "rotp_twoh_gamerule_journal");
        HistoryPreservation.keepWorldData(rotp.addons.twoh.overwrite.undo.WriteLog.FILES + "*");
        rotp.addons.twoh.overwrite.OverwriteMarks.registerForHistory();
        TwohCreatedCreatures.registerForHistory();
        rotp.addons.twoh.overwrite.worldeffects.HealingHarm.register();
        TwohAuraArmor.register();
        TwohSwitch.register(modBus);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static boolean isTwoh(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && power.getPowerType() != null && STAND_ID.equals(power.getPowerType().getId());
    }

    public static void play(LivingEntity speaker, String eventName) {
        if (!speaker.level().isClientSide()) {
            speaker.level().playSound(null, speaker, sound(eventName).get(), SoundSource.PLAYERS, 1, 1);
        }
    }

    static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return BASE_SOUNDS.get(name);
    }

    private static EntityStandType createStand(ResourceLocation id) {
        return new EntityStandType(
                new StandStats.Builder().power(22, 35).speed(18, 23).range(6, 12)
                        .durability(17, 21).precision(20).randomWeight(0).build(),
                new MovesetBuilder()
                        .addHumanoidStandStuff()
                        .addAbility("punch", TwohFistPunches.LIGHT, punch -> {
                            punch.standAutoSummonMode(AutoSummonMode.DISABLED).standArmsForm(AutoSummonMode.MAIN_ARM);
                            punch.detachedLightCounterKnockback();
                            punch.laterPhaseEntryTiming();
                            punch.punchImpactSound(ModSoundEvents.THE_WORLD_PUNCH_LIGHT).standCrySound(ModSoundEvents.DIO_MUDA);
                        })
                        .addAbility("barrage", TwohUtilityAbilities.BARRAGE, barrage -> {
                            barrage.standAutoSummonMode(AutoSummonMode.DISABLED).standArmsForm(AutoSummonMode.ARMS);
                            barrage.characterShout(sound("barrage_voice"));
                            barrage.barrageHitSound(ModSoundEvents.THE_WORLD_PUNCH_BARRAGE)
                                    .barrageCrySound(ModSoundEvents.THE_WORLD_MUDA_MUDA_MUDA);
                        })
                        .addAbility("heavy_punch", TwohFistPunches.HEAVY, punch -> {
                            punch.standAutoSummonMode(AutoSummonMode.DISABLED).standArmsForm(AutoSummonMode.ARMS);
                            punch.detachedPunchKnockback();
                            punch.recoveryPhaseEntryTiming();
                        })
                        // verifyStandCrossCuttingRules follows a bare holder name to its registration.
                        .addAbility("heavy_charged", CHARGED)
                        .addAbility("guard", ModStandAbilities.GUARD,
                                guard -> guard.standAutoSummonMode(AutoSummonMode.DISABLED).standArmsForm(AutoSummonMode.ARMS))
                        .addAbility("grab", TwohUtilityAbilities.GRAB,
                                grab -> grab.standAutoSummonMode(AutoSummonMode.DISABLED))
                        .addAbility("grab_throw", ModStandAbilities.GRAB_THROW)
                        .addAbility("grab_punch", TwohFistPunches.LIGHT, punch -> {
                            punch.initIsGrabVariation();
                            punch.punchImpactSound(ModSoundEvents.THE_WORLD_PUNCH_LIGHT).standCrySound(ModSoundEvents.DIO_MUDA);
                        })
                        .addAbility("grab_barrage", TwohUtilityAbilities.BARRAGE, barrage -> {
                            barrage.initIsGrabVariation();
                            barrage.characterShout(sound("barrage_voice"));
                            barrage.barrageHitSound(ModSoundEvents.THE_WORLD_PUNCH_BARRAGE)
                                    .barrageCrySound(ModSoundEvents.THE_WORLD_MUDA_MUDA_MUDA);
                        })
                        .addAbility("grab_heavy_punch", TwohFistPunches.HEAVY, punch -> {
                            punch.initIsGrabVariation();
                        })
                        .addAbility("time_stop", ModStandAbilities.TIME_STOP, timeStop -> {
                            timeStop.setIgnoresPerformerStun();
                            timeStop.setCancelHeldOnGettingAttacked();
                        })
                        .addAbility("time_stop_blink", TwohUtilityAbilities.BLINK,
                                blink -> blink.setTeleportBehindEntity())
                        .addAbility("ts_punch", ModStandAbilities.TW_TS_PUNCH)
                        .addAbility("takedown", TwohAttacks.TAKEDOWN)
                        .addAbility("rush_attack", TwohAttacks.RUSH_ATTACK)
                        .addAbility("knife_attack", TwohAttacks.KNIFE_ATTACK)
                        .addAbility("knife_volley", TwohAttacks.KNIFE_VOLLEY)
                        .addAbility("dark_energy", TwohAttacks.DARK_ENERGY)
                        .addAbility("dark_tornado", TwohAttacks.DARK_TORNADO)
                        .addAbility("black_hole", BlackHoleAbility.BLACK_HOLE)
                        .addAbility("lightning_strike", TwohAttacks.LIGHTNING_STRIKE)
                        .addAbility("heaven_peerless", TwohArmament.PEERLESS)
                        .addAbility("whirlwind", TwohAttacks.WHIRLWIND)
                        .addAbility("overwrite_touch", TwohOverwriteInputs.TOUCH)
                        .addAbility("overwrite_page", TwohOverwriteInputs.PAGE)
                        .addAbility("overwrite_quick", TwohOverwriteInputs.QUICK)
                        .addAbility("over_heaven", TwohOverwriteInputs.ULTIMATE)
                        .addAbility("ascension", TwohUtilityAbilities.ASCENSION)
                        .addAbility(TwohRealm.ABILITY_NAME, TwohRealm.ABILITY)
                        .addAbility(TwohRealm.COPY_ABILITY_NAME, TwohRealm.COPY_ABILITY)

                        .makeControlScheme("hotbar")
                        .bind("punch", InputMethod.CLICK, InputKey.LMB)
                        .bind("barrage", InputMethod.HOLD, InputKey.LMB)
                        .bind("heavy_punch", InputMethod.CLICK, InputKey.RMB)
                        .bind("guard", InputMethod.HOLD, InputKey.RMB)
                        .bind("heavy_charged", InputMethod.HOLD, MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT)
                        .bind("grab", InputMethod.CLICK, MovesetBuilder.DEFAULT_GRAB_INPUT)
                        .bind("grab_throw", InputMethod.HOLD, MovesetBuilder.DEFAULT_GRAB_THROW_INPUT)
                        .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                        .addToHotbar("time_stop", 0, InputMethod.HOLD)
                        .addHotbarSlotVariation("time_stop_blink", "time_stop", VARIATION, InputMethod.CLICK)
                        .addToHotbar("ts_punch", 0, InputMethod.CLICK)
                        .addToHotbar("rush_attack", 0, InputMethod.CLICK)
                        .addToHotbar("knife_attack", 0, InputMethod.CLICK)
                        .addHotbarSlotVariation("knife_volley", "knife_attack", VARIATION, InputMethod.CLICK)
                        .addToHotbar("dark_energy", 0, InputMethod.CLICK)
                        .addHotbarSlotVariation("dark_tornado", "dark_energy", VARIATION, InputMethod.CLICK)
                        .addToHotbar("lightning_strike", 0, InputMethod.CLICK)
                        .addHotbarSlotVariation("whirlwind", "lightning_strike", VARIATION, InputMethod.CLICK)
                        .addToHotbar("heaven_peerless", 0, InputMethod.CLICK)
                        .addHotbarSlotVariation("black_hole", "heaven_peerless", VARIATION, InputMethod.HOLD)
                        .addToHotbar("overwrite_touch", 0, InputMethod.CLICK)
                        .addHotbarSlotVariation("overwrite_page", "overwrite_touch", VARIATION, InputMethod.CLICK)
                        .addHotbarSlotVariation("overwrite_quick", "overwrite_touch", VARIATION, InputMethod.HOLD)
                        .addToHotbar("over_heaven", 0, InputMethod.HOLD)
                        .addToHotbar(TwohRealm.ABILITY_NAME, 0, InputMethod.CLICK)
                        .addHotbarSlotVariation(TwohRealm.COPY_ABILITY_NAME, TwohRealm.ABILITY_NAME, VARIATION, InputMethod.CLICK)
                        .addToHotbar("ascension", 0, InputMethod.CLICK)
                        .finalizeControlScheme()

                        .makeControlScheme("keybinds")
                        .bind("punch", InputMethod.CLICK, InputKey.LMB)
                        .bind("barrage", InputMethod.HOLD, InputKey.LMB)
                        .bind("heavy_punch", InputMethod.CLICK, InputKey.RMB)
                        .bind("guard", InputMethod.HOLD, InputKey.RMB)
                        .bind("heavy_charged", InputMethod.HOLD, MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT)
                        .bind("grab", InputMethod.CLICK, MovesetBuilder.DEFAULT_GRAB_INPUT)
                        .bind("grab_throw", InputMethod.HOLD, MovesetBuilder.DEFAULT_GRAB_THROW_INPUT)
                        // no hotbar here: the core merges the schemes, and a second one drew the bar twice
                        .finalizeControlScheme()

                        .addSkill(StandUnlockableSkill.startingAbility("punch"))
                        .addSkill(StandUnlockableSkill.startingAbility("barrage"))
                        .addSkill(StandUnlockableSkill.startingAbility("heavy_punch"))
                        .addSkill(StandUnlockableSkill.startingAbility("heavy_charged").prerequisiteSkill("heavy_punch"))
                        .addSkill(StandUnlockableSkill.startingAbility("grab"))
                        .addSkill(StandUnlockableSkill.startingAbility("grab_throw")
                                .withAbility("grab_punch", "grab_barrage", "grab_heavy_punch").prerequisiteSkill("grab"))
                        .addSkill(StandUnlockableSkill.startingAbility("takedown").prerequisiteSkill("heavy_punch"))
                        .addSkill(StandUnlockableSkill.startingAbility("time_stop").withAbility("time_stop_blink"))
                        .addSkill(StandUnlockableSkill.startingAbility("ts_punch").prerequisiteSkill("time_stop"))
                        .addSkill(StandUnlockableSkill.startingAbility("rush_attack"))
                        .addSkill(StandUnlockableSkill.startingAbility("knife_attack").withAbility("knife_volley"))
                        .addSkill(StandUnlockableSkill.startingAbility("dark_energy").withAbility("dark_tornado"))
                        .addSkill(StandUnlockableSkill.startingAbility("black_hole"))
                        .addSkill(StandUnlockableSkill.startingAbility("lightning_strike"))
                        .addSkill(StandUnlockableSkill.startingAbility("heaven_peerless"))
                        .addSkill(StandUnlockableSkill.startingAbility("whirlwind"))
                        .addSkill(new StandUnlockableSkill("reality_overwrite")
                                .withAbility("overwrite_touch", "overwrite_page", "overwrite_quick").setIsStartingSkill())
                        .addSkill(StandUnlockableSkill.startingAbility("over_heaven"))
                        .addSkill(StandUnlockableSkill.startingAbility(TwohRealm.ABILITY_NAME))
                        .addSkill(StandUnlockableSkill.startingAbility(TwohRealm.COPY_ABILITY_NAME))
                        .addHumanoidStandSkills(),
                id, StandControlType.CLOSE_RANGE_DIRECT, 6, 12, true, true) {
                    @Override
                    public boolean keepOnDeath(StandPower standPower) {
                        return true;
                    }
                }
                .summonShout(() -> sound("the_world_shout"))
                .summonSound(() -> ModSoundEvents.THE_WORLD_SUMMON)
                .unsummonSound(() -> ModSoundEvents.THE_WORLD_UNSUMMON);
    }
}
