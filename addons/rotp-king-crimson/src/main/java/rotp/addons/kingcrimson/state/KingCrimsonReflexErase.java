package rotp.addons.kingcrimson.state;

import rotp.core.api.damage.LateDefences;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.stand.StandAbilityFatigue;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.network.s2c.TrSetStandEntityPacket;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.fate.FateDamageSource;
import rotp.core.subsystems.timestop.TimeStopState;

import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.mixin.epitaph.LivingStateAccessor;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState.EraseKind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * King Crimson's passive, which takes the place of Epitaph's dodge. The owner, 2026-11-07: "這個建議改成被動技能，玩家受傷大於最大
 * 生命值10%時刪除一次時間進行規避（自動召喚緋紅之王替身並進入兩秒時間刪除狀態...），冷卻和消耗要比原設計更長，同時致死傷害（或瀕死時受到的傷害）會無視
 * 當前冷卻零消耗自動釋放一次持續四秒的時間刪除，這個冷卻獨立計算，十分鐘一次".
 * <ul>
 * <li>The reflex: a hit that would take more than a share of his max health from his health bar is cancelled and he
 * erases time for 2 s, for stamina and with a cooldown of its own.</li>
 * <li>The last chance: a hit that would kill him, or any hit when he is nearly dead, is cancelled and he erases time
 * for 4 s, for nothing, whatever the reflex's cooldown says, once in ten minutes.</li>
 * </ul>
 * Both cooldowns sit in the Stand's own cooldown table, under the names of the two passive skills: saved with the
 * Stand, kept through death and relog, counted as every Stand cooldown is and sent to the client. Neither starts the
 * key's cooldown or waits on it. Nothing saves from what pierces an erase, from the void or /kill, in someone's time
 * stop or during an erase; a death the core's fate ledger brings about is the one piercing hit it does answer, and the
 * one that an erase or a Time Skip of his already running avoids (below).
 * <p>
 * The core's mode with no cooldowns (the owner, 2026-11-12): the reflex waits for nothing there, as every skill; it
 * stores no cooldown and the core's fatigue prices its repeats as those of a small practical skill. The last chance
 * keeps its ten minutes in both modes: it is no second life to repeat.
 * <p>
 * The owner, 2026-12-06, verbatim (the lane's DECISIONS.md keeps it whole):
 * "這裏緋紅之王替身使者會在命運節點即將到來前自動觸發墓誌銘預測到自身未來，從而可以提前時刪規避（或者是被動時刪直接規避致死傷害從而不受傷），
 * 超越天堂玩家的攻擊可以讓緋紅之王的致死傷害時刪自動規避不發動。另外緋紅之王的傷害自動規避被動不是有兩次嗎，
 * 如果第一次的還未觸發，則遇到致死傷害優先觸發第一次那個，並且這個致死傷害規避無需紅王玩家殘血，只要傷害量足以致死即可，
 * 兩次時刪觸發時都相當於攻擊未命中，因此對應的debuff等也不會附著在緋紅之王玩家身上，緋紅之王玩家自身原有debuff也自動清除".
 * Read here: a killing hit takes the reflex first while it is unspent and the last chance after it, whatever his
 * health; an attack that Over Heaven makes exempt from answers (HitAnswerExemptions) is answered by neither, whether or
 * not it would kill him (the owner revised the first reading, which withheld the answer from a lethal hit only: "超越天堂的
 * 任何攻擊，紅王的被動時刪都閃不掉，不管這一擊會不會打死他"); and both erases count as the attack missing: it lands nothing,
 * and the harmful effects he carried (the vanilla harmful category) are cleared for good, where the key's erase only
 * holds them back.
 * <p>
 * A fated death (the core's ledger, damage type jojo_ripples:fate) carries the tags that let a hit through invulnerable
 * states, and every other hit that does is left alone here. The owner's "被動時刪直接規避致死傷害從而不受傷" is of it first of
 * all: it is a killing hit whatever his defences leave of it (the core forces the death where the hit is cancelled), it
 * goes to the same two answers in the same order and under the same exemption, and where an erase began the core is told
 * the hit was avoided, so that it forces nothing on a player who is out of the world for the moment. One that comes while
 * he already erases (the owner: "從而可以提前時刪規避", and in the original an attack in the erase misses), or in the ten ticks
 * of his Time Skip, is avoided by that erase or skip, the core told the same, and the passive is neither asked nor spent;
 * in an erase an attack that Over Heaven makes exempt still lands on him, and so does whatever else pierces an erase
 * without being fate (Requiem's death loop, an operator's kill), which this rule does not touch.
 */
@EventBusSubscriber(modid = KingCrimsonAddon.MOD_ID)
public final class KingCrimsonReflexErase {
    public static final String REFLEX = "kingcrimson_reflex_erase";
    public static final String LAST_CHANCE = "kingcrimson_last_chance_erase";

    private KingCrimsonReflexErase() {}

    // After every other handler has had the hit: what is left of it is what would land.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && event.getAmount() > 0.0F
                && (erasesFatedDeath(player, event.getSource()) || escapes(player, event.getSource(), event.getAmount()))) {
            if (event.getSource() instanceof FateDamageSource fated) {
                fated.avoid();
            }
            event.setCanceled(true);
        }
    }

    /**
     * A fated death that comes while he erases time, the key's erase or the passive's, or in the ten ticks of his Time Skip,
     * which the coordinator counts as an erase (2026-12-07): the death does not land on him, as nothing does. The passive is
     * not asked and nothing of it is spent. What pierces an erase without being fate lands as it does. So does an attack that
     * Over Heaven makes exempt, but in an erase only: its holder acts freely there (the core's TimeEraseWitnesses, which his
     * add-on answers) and his hit reaches the eraser, while a skip stops what invulnerability stops, a hit of his as any other.
     */
    private static boolean erasesFatedDeath(ServerPlayer player, DamageSource source) {
        return FateLedger.isFate(source)
                && (skipsTime(player)
                        || (KingCrimsonTemporalStateService.isErasing(player) && !HitAnswerExemptions.isExempt(player, source)));
    }

    private static boolean skipsTime(ServerPlayer player) {
        return player.hasData(KingCrimsonAddon.TEMPORAL_STATE)
                && KingCrimsonAddon.temporalState(player).isSkipping(player.level().getGameTime());
    }

    private static boolean escapes(ServerPlayer player, DamageSource source, float amount) {
        boolean fate = FateLedger.isFate(source);
        if (!fate && (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || KingCrimsonEraseReach.pierces(source))
                || !passiveReady(player)) {
            return false;
        }
        StandPower power = StandPower.get(player);
        float hit = fate ? amount : afterDefences(player, source, amount);
        if (hit <= 0.0F) {
            return false;
        }
        // Over Heaven's attack is answered by neither erase, whatever it would do to him.
        if (HitAnswerExemptions.isExempt(player, source)) {
            return false;
        }
        float absorbed = player.getAbsorptionAmount();
        float maxHealth = player.getMaxHealth();
        // A fated death kills whatever his defences would leave of it.
        boolean kills = (fate ? hit : LateDefences.past(player, source, hit)) >= player.getHealth() + absorbed;
        boolean nearlyDead = player.getHealth() <= maxHealth * KingCrimsonConfig.lastChanceEraseHealthShare();
        boolean reflexReady = (StandAbilityFatigue.applies(power) || !power.isAbilityOnCooldown(REFLEX))
                && StandAbilityStamina.canPay(power, KingCrimsonConfig.reflexEraseStamina());
        // The first of the two answers is the reflex: a killing hit takes it while it is unspent, however small the
        // hit is next to his health.
        if (kills && reflexReady) {
            return fire(player, power, EraseKind.REFLEX);
        }
        if ((kills || nearlyDead) && !power.isAbilityOnCooldown(LAST_CHANCE)) {
            return fire(player, power, EraseKind.LAST_CHANCE);
        }
        return hit - absorbed > maxHealth * KingCrimsonConfig.reflexEraseThreshold()
                && reflexReady
                && fire(player, power, EraseKind.REFLEX);
    }

    /**
     * Whether the passive could answer him now, whatever hits him: it is switched on, he is King Crimson's user with the
     * skill unlocked and free to begin an erase. The Epitaph that comes ahead of a fate asks the same of him.
     */
    static boolean passiveReady(ServerPlayer player) {
        if (!KingCrimsonConfig.reflexErase()
                || !KingCrimsonAddon.isKingCrimsonUser(player)
                || TimeStopState.shouldFreezeOnServer(player)
                || !KingCrimsonTemporalStateService.canStartPassiveErase(player)) {
            return false;
        }
        StandPower power = StandPower.get(player);
        Ability reflex = power != null ? power.getAbility(REFLEX) : null;
        // Unlocked with Time Erase itself, at the same Resolve level.
        return reflex != null && reflex.isAbilityUnlocked(power) && power.canUsePower();
    }

    // The passive is spent whether or not the erase begins: one returned to zero (Gold Experience Requiem) never does,
    // and then the hit lands.
    private static boolean fire(ServerPlayer player, StandPower power, EraseKind kind) {
        summonQuietly(player, power);
        // He was not doing whatever he was doing: time went by without him.
        player.stopUsingItem();
        boolean began = KingCrimsonTemporalStateService.beginTimeErase(player, kind);
        if (began) {
            // The donor's sound of Epitaph's future skip, which this passive replaced: his alone, as the erase's start is.
            player.playNotifySound(KingCrimsonAddon.EPITAPH_TIMESKIP.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        }
        if (kind == EraseKind.REFLEX) {
            Ability reflex = power.getAbility(REFLEX);
            StandAbilityStamina.consume(reflex, power, KingCrimsonConfig.reflexEraseStamina(), false);
            if (StandAbilityFatigue.applies(power)) {
                // No wait is stored in the mode with no cooldowns: the core is told the use and prices its repeat.
                // Told by name: a hit often comes inside another ability's use, where a raised cooldown would
                // count as that ability's lock.
                StandAbilityFatigue.recordUse(power, reflex, KingCrimsonConfig.reflexEraseCooldownTicks());
            } else {
                power.setAbilityCooldown(REFLEX, KingCrimsonConfig.reflexEraseCooldownTicks());
            }
        } else {
            // The last chance's wait holds in the mode with no cooldowns too: a lock, and no use whose skipped
            // cooldown the core's fatigue would price. Set from a damage event, it would count as one.
            StandAbilityFatigue.withoutFatigue(
                    () -> power.setAbilityCooldown(LAST_CHANCE, KingCrimsonConfig.lastChanceEraseCooldownTicks()));
        }
        return began;
    }

    // "自動召喚緋紅之王替身": the Stand comes out with him and stays out afterward. No shout and no summon sound: nobody
    // around is told that an erase began (the core's summon would play both).
    private static void summonQuietly(ServerPlayer player, StandPower power) {
        if (power.getSummonedStandEntity() != null || !(power.getPowerType() instanceof EntityStandType type)
                || !type.summon(player, power, stand -> {}, false)) {
            return;
        }
        StandEntity stand = power.getSummonedStandEntity();
        if (stand == null) {
            return;
        }
        if (!player.level().addFreshEntity(stand)) {
            power.setSummonedStand(null);
            stand.discard();
            return;
        }
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
                new TrSetStandEntityPacket(player.getId(), stand.getId()));
    }

    /**
     * What vanilla's own defences leave of a hit, in the order LivingEntity.hurt and actuallyHurt take them: the
     * shield, a helmet under a falling block, the invulnerability frames, armour, Resistance, protection enchantments.
     * Absorption is not taken off: the caller reads it. What is cut later, in the damage event, is not counted here;
     * whoever asks whether the hit kills takes it off with the core's LateDefences, which does not know other mods' cuts.
     */
    static float afterDefences(LivingEntity body, DamageSource source, float amount) {
        if (body.isInvulnerableTo(source) || body.isDamageSourceBlocked(source)) {
            return 0.0F;
        }
        if (source.is(DamageTypeTags.DAMAGES_HELMET) && !body.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
            amount *= 0.75F;
        }
        if (body.invulnerableTime > 10 && !source.is(DamageTypeTags.BYPASSES_COOLDOWN)) {
            float last = ((LivingStateAccessor) body).kingCrimson$lastHurt();
            if (amount <= last) {
                return 0.0F;
            }
            amount -= last;
        }
        if (!source.is(DamageTypeTags.BYPASSES_ARMOR)) {
            amount = CombatRules.getDamageAfterAbsorb(body, amount, source, body.getArmorValue(),
                    (float) body.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        }
        if (!source.is(DamageTypeTags.BYPASSES_EFFECTS)) {
            int resistance = NativeGifts.resistanceLevel(body);
            if (resistance > 0 && !source.is(DamageTypeTags.BYPASSES_RESISTANCE)) {
                amount = Math.max(amount * (25 - resistance * 5) / 25.0F, 0.0F);
            }
            if (amount > 0.0F && !source.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)
                    && body.level() instanceof ServerLevel level) {
                float protection = EnchantmentHelper.getDamageProtection(level, body, source);
                if (protection > 0.0F) {
                    amount = CombatRules.getDamageAfterMagicAbsorb(amount, protection);
                }
            }
        }
        return Math.max(amount, 0.0F);
    }
}
