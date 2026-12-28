package rotp.addons.anubis.ledger;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;

/**
 * What a sword remembers of its fights: its last {@link #MAX_OPPONENTS} opponents with {@link #MAX_ATTACKS} attacks each.
 * A new one pushes out whichever was met longest ago; nothing fades with time. Immutable: every lesson makes a new book.
 *
 * @param pages one for each opponent, the one met last first
 */
public record AttackBook(List<Page> pages) {
    public static final int MAX_OPPONENTS = 3;
    public static final int MAX_ATTACKS = 4;
    public static final AttackBook EMPTY = new AttackBook(List.of());

    /** @param timesMet how often the attack has come at it, at least once */
    public record Entry(Attack attack, int timesMet) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Attack.CODEC.fieldOf("attack").forGetter(Entry::attack),
                ExtraCodecs.POSITIVE_INT.fieldOf("times").forGetter(Entry::timesMet)
        ).apply(instance, Entry::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                Attack.STREAM_CODEC, Entry::attack,
                ByteBufCodecs.VAR_INT, Entry::timesMet,
                Entry::new);
    }

    /**
     * @param name what the opponent was called when the sword last met them
     * @param entries the attack met last first
     */
    public record Page(Opponent opponent, Component name, List<Entry> entries) {
        static final Codec<Page> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Opponent.CODEC.fieldOf("opponent").forGetter(Page::opponent),
                ComponentSerialization.CODEC.fieldOf("name").forGetter(Page::name),
                Entry.CODEC.listOf().fieldOf("attacks").forGetter(Page::entries)
        ).apply(instance, Page::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Page> STREAM_CODEC = StreamCodec.composite(
                Opponent.STREAM_CODEC, Page::opponent,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Page::name,
                Entry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ATTACKS)), Page::entries,
                Page::new);

        public Page {
            entries = capped(entries, MAX_ATTACKS);
        }
    }

    public static final Codec<AttackBook> CODEC = Page.CODEC.listOf().xmap(AttackBook::new, AttackBook::pages);
    public static final StreamCodec<RegistryFriendlyByteBuf, AttackBook> STREAM_CODEC =
            Page.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_OPPONENTS)).map(AttackBook::new, AttackBook::pages);

    public AttackBook {
        pages = capped(pages, MAX_OPPONENTS);
    }

    private static <T> List<T> capped(List<T> newestFirst, int most) {
        return List.copyOf(newestFirst.size() > most ? newestFirst.subList(0, most) : newestFirst);
    }

    /** How often this attack of this opponent has come at the sword, as far as it remembers; 0 for a new one. */
    public int timesMet(AttackSignature signature) {
        for (Page page : pages) {
            if (page.opponent().equals(signature.opponent())) {
                for (Entry entry : page.entries()) {
                    if (entry.attack().equals(signature.attack())) {
                        return entry.timesMet();
                    }
                }
            }
        }
        return 0;
    }

    /** The book after the attack has come at the sword once more. */
    public AttackBook met(AttackSignature signature, Component opponentName) {
        Objects.requireNonNull(opponentName, "opponentName");
        List<Page> next = new ArrayList<>(pages);
        List<Entry> entries = new ArrayList<>();
        entries.add(new Entry(signature.attack(), timesMet(signature) + 1));
        for (Page page : pages) {
            if (page.opponent().equals(signature.opponent())) {
                page.entries().stream().filter(entry -> !entry.attack().equals(signature.attack())).forEach(entries::add);
                next.remove(page);
            }
        }
        next.addFirst(new Page(signature.opponent(), opponentName, entries));
        return new AttackBook(next);
    }
}
