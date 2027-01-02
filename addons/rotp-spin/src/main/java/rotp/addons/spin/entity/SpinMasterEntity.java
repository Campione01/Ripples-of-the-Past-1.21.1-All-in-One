package rotp.addons.spin.entity;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.command.SpinCommands;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.power.SpinData;
import rotp.addons.spin.power.SpinPage;
import rotp.addons.spin.power.SpinTeachers;
import rotp.addons.spin.world.SpinMasterSites;
import rotp.addons.spin.world.SpinMasterSpawns;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.entity_playerwrapper.EntityAsPlayerWrapper;

/** Npc, as the core's Hamon Master: that is what tells the core he is a person, who bleeds and can be drained. */
public final class SpinMasterEntity extends PathfinderMob implements Npc {
    public static final String LEGACY_ID = "rotp_spin:gyro_teacher";
    private boolean established;
    private boolean admitted;
    private boolean bringHorse;

    public SpinMasterEntity(EntityType<? extends SpinMasterEntity> type, Level level) {
        super(type, level);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(SpinConfig.MASTER_HEALTH.get());
        setHealth(getMaxHealth());
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SpinConfig.MASTER_MOVEMENT_SPEED.get());
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes();
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, SpinConfig.MASTER_STROLL_SPEED.get()));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, SpinConfig.MASTER_LOOK_RANGE.get().floatValue()));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        // borrowed hands cannot learn, and nobody hears the answer
        if (player instanceof EntityAsPlayerWrapper) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            teach(serverPlayer);
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.VILLAGER_YES, getSoundSource(), 1.0F, 1.0F);
        }
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    private void teach(ServerPlayer player) {
        var data = SpinData.of(player).orElse(null);
        if (data != null) {
            var status = Component.translatable("rotp_spin.message.master_status", data.lesson(),
                    Component.translatable("rotp_spin.lesson." + data.lesson()), data.ballHits(), data.hijacks(),
                    data.goldenHits()).withStyle(ChatFormatting.YELLOW);
            if (SpinTeachers.canTeach(this, player) && data.page(player).skills().stream()
                    .anyMatch(row -> row.status() == SpinPage.SkillStatus.READY)) {
                status.append(" ").append(Component.translatable("rotp_spin.message.master_learn_all")
                        .withStyle(style -> style.withColor(ChatFormatting.GREEN).withUnderlined(true)
                                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, SpinCommands.LEARN_ALL_COMMAND))));
            }
            player.sendSystemMessage(status);
            return;
        }
        PlayerPower power = PlayerPower.get(player);
        if (power != null && power.trySetPowerType(SpinAddon.SPIN.get())) {
            player.sendSystemMessage(Component.translatable("rotp_spin.message.master_spin_given").withStyle(ChatFormatting.GOLD));
        }
    }

    // World generation serializes a candidate before the server thread admits it.
    // A returning or transferred master has already spent its one admission.
    public boolean admitSpawn(ServerLevel level) {
        if (established) return true;
        // An egg, a dispenser or a command places a master on purpose. Only arrivals keep the sites apart.
        MobSpawnType type = getSpawnType();
        admitted = type == MobSpawnType.SPAWN_EGG || type == MobSpawnType.DISPENSER || type == MobSpawnType.COMMAND
                || SpinMasterSites.get(level).allows(blockPosition());
        return admitted;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (admitted && level() instanceof ServerLevel server) {
            admitted = false;
            established = true;
            SpinMasterSites.get(server).record(blockPosition());
            bringHorse = SpinConfig.MASTER_SPAWN_WITH_HORSE.get() && (getSpawnType() == MobSpawnType.NATURAL
                    || getSpawnType() == MobSpawnType.CHUNK_GENERATION || getSpawnType() == MobSpawnType.STRUCTURE);
        }
    }

    @Override
    public void tick() {
        // A chunk may not yet be FULL in the join callback.
        if (bringHorse && level() instanceof ServerLevel server) {
            bringHorse = false;
            SpinMasterSpawns.spawnHorse(server, this, getSpawnType());
        }
        super.tick();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("EstablishedMaster", established);
        tag.putBoolean("BringHorse", bringHorse);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // Gyro teachers saved before the rename load through the registry alias. They already stood in the world.
        established = tag.getBoolean("EstablishedMaster") || !tag.contains("EstablishedMaster")
                && LEGACY_ID.equals(tag.getString("id"));
        bringHorse = tag.getBoolean("BringHorse");
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }
}
