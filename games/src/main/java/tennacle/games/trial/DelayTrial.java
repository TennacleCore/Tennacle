package tennacle.games.trial;

import io.github.term4.grotto.Game;
import io.github.term4.grotto.event.GameLaunchEvent;
import io.github.term4.grotto.event.SeatChangeEvent;
import io.github.term4.polyp.MechanicsKeys;
import io.github.term4.polyp.config.FieldValue;
import io.github.term4.polyp.config.KeySet;
import io.github.term4.polyp.mechanics.damage.DamageSnapshot;
import io.github.term4.polyp.mechanics.damage.DamageSystem;
import io.github.term4.polyp.mechanics.damage.types.melee.MeleeDamage;
import io.github.term4.polyp.platform.player.PacketDelay;
import io.github.term4.polyp.platform.player.PlayerConfig;
import net.minestom.server.MinecraftServer;
import net.minestom.server.command.builder.arguments.ArgumentType;
import net.minestom.server.command.builder.suggestion.SuggestionEntry;
import net.minestom.server.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tennacle.Msg;
import tennacle.boot.Mechanics;
import tennacle.commands.AppCommand;
import tennacle.commands.Commands;
import tennacle.games.Matches;
import tennacle.games.Mode;
import tennacle.games.Ruleset;
import tennacle.storage.VoteStore;
import tennacle.storage.VoteStore.Vote;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A blind test of Hypixel's packet delay (2026-12-17): each Hypixel-preset game runs one setup, drawn without telling
 * anyone, and its players {@code /vote yes|no} during the game or for two minutes after. {@code /votes} reads the results,
 * {@code /delay} a game's setup; a game whose rules are changed takes no more votes.
 * Temporary: removing it is this package, {@link VoteStore} with its file store, and the install line in TestServer.
 */
public final class DelayTrial {

    private static final Logger LOGGER = LoggerFactory.getLogger(DelayTrial.class);
    private static final String NAME = "delay-trial";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.US).withZone(ZoneId.systemDefault());

    enum Arm {
        HIT("hit", "Hit hold (old)", Ruleset.named("trial")
                .path("player/packetDelay", "only()").path("damage/hitHold", "next_packet")),
        STREAM("stream", "Stream delay (Nagle)", null),
        NONE("none", "No delay (control)", Ruleset.named("trial").path("player/packetDelay", "only()"));

        final String id;
        final String label;
        final @Nullable Ruleset rules;

        Arm(String id, String label, @Nullable Ruleset rules) {
            this.id = id;
            this.label = label;
            this.rules = rules;
        }

        static @Nullable Arm of(String id) {
            for (Arm arm : values()) if (arm.id.equalsIgnoreCase(id)) return arm;
            return null;
        }
    }

    private static final long VOTE_AFTER_END_MS = 120_000;

    /** {@code ended} is 0 while the game runs. */
    private static final class Entry {
        final Arm arm;
        final String mode;
        final Set<UUID> seated = ConcurrentHashMap.newKeySet();
        volatile long ended;
        volatile boolean edited;

        Entry(Arm arm, String mode) {
            this.arm = arm;
            this.mode = mode;
        }

        boolean open(long now) {
            return ended == 0 || now - ended < VOTE_AFTER_END_MS;
        }
    }

    private static final Map<String, Entry> ENTRIES = new ConcurrentHashMap<>();
    private static final List<Vote> VOTES = new CopyOnWriteArrayList<>();
    private static final Map<Arm, AtomicInteger> GAMES = new EnumMap<>(Arm.class);
    private static final List<Arm> BAG = new ArrayList<>();
    private static final Random RANDOM = new Random();
    private static VoteStore store;

    static {
        for (Arm arm : Arm.values()) GAMES.put(arm, new AtomicInteger());
    }

    private DelayTrial() {}

    public static void install(@NotNull VoteStore votes) {
        open(votes);
        MinecraftServer.getGlobalEventHandler().addListener(GameLaunchEvent.class, e -> {
            if (Matches.mechanicsNameOf(e.game()).startsWith("hypixel")) enter(e.game(), draw());
        });
    }

    /** The votes and commands, with no game entered. */
    static void open(VoteStore votes) {
        store = votes;
        votes.all(NAME).thenAccept(VOTES::addAll).exceptionally(t -> {
            LOGGER.error("could not read the trial's votes", t);
            return null;
        });
        MinecraftServer.getGlobalEventHandler().addListener(SeatChangeEvent.class, e -> {
            Entry entry = ENTRIES.get(e.game().id());
            if (entry != null && e.taken()) entry.seated.add(e.player().getUuid());
        });
        Matches.grotto().onGameEnd((game, outcome) -> ended(game));
        Matches.onEdit(game -> {
            Entry entry = ENTRIES.get(game.id());
            if (entry != null) entry.edited = true;
        });
        registerVote();
        registerVotes();
        registerDelay();
    }

    static void enter(Game game, Arm arm) {
        if (arm.rules != null) {
            try {
                Matches.modify(game, arm.rules);
            } catch (RuntimeException e) {
                LOGGER.warn("delay trial: game {} kept its preset", game.code(), e);
                return;
            }
        }
        Mode mode = Matches.modeOf(game);
        ENTRIES.put(game.id(), new Entry(arm, mode != null ? mode.name() : game.type().id()));
        GAMES.get(arm).incrementAndGet();
        LOGGER.info("delay trial: game {} runs {}", game.code(), arm.id);
    }

    // every setup once per three games, in a random order
    private static synchronized Arm draw() {
        if (BAG.isEmpty()) {
            Collections.addAll(BAG, Arm.values());
            Collections.shuffle(BAG, RANDOM);
        }
        return BAG.removeLast();
    }

    // the left included: most leave before the end
    private static void ended(Game game) {
        Entry entry = ENTRIES.get(game.id());
        if (entry == null) return;
        entry.ended = System.currentTimeMillis();
        long now = entry.ended;
        ENTRIES.values().removeIf(e -> !e.open(now));
        if (entry.edited) return;
        for (UUID id : entry.seated) {
            Player p = MinecraftServer.getConnectionManager().getOnlinePlayerByUuid(id);
            if (p == null) continue;
            Msg.say(p, "How did the fights in that game feel? ",
                    Msg.link(Msg.good("[Good]"), "/vote yes " + game.id(), "Vote good"), " ",
                    Msg.link(Msg.err0("[Worse]"), "/vote no " + game.id(), "Vote worse than before"),
                    " (open for 2 minutes)");
        }
    }

    private static void registerVote() {
        AppCommand vote = Commands.player("vote", "Say how the fights in this game feel.")
                .usage("/vote yes", "they feel good")
                .usage("/vote no", "they feel worse than before");
        var choice = ArgumentType.Word("choice").from("yes", "no");
        var gameId = ArgumentType.Word("game");
        vote.setDefaultExecutor((sender, ctx) -> Commands.usage(sender, vote));
        vote.addSyntax((sender, ctx) -> {
            if (!(sender instanceof Player p)) return;
            Game game = Game.of(p);
            if (game == null) {
                Msg.fail(p, "Vote during a game.");
                return;
            }
            cast(p, game.id(), ctx.get(choice).equals("yes"));
        }, choice);
        vote.addSyntax((sender, ctx) -> {
            if (sender instanceof Player p) cast(p, ctx.get(gameId), ctx.get(choice).equals("yes"));
        }, choice, gameId);
        Commands.register(vote);
    }

    private static void cast(Player p, String game, boolean yes) {
        Entry entry = ENTRIES.get(game);
        long now = System.currentTimeMillis();
        if (entry == null || !entry.seated.contains(p.getUuid())) {
            Msg.fail(p, "That game isn't part of the test.");
            return;
        }
        if (entry.edited) {
            Msg.fail(p, "That game's rules were changed, so it takes no votes.");
            return;
        }
        if (!entry.open(now)) {
            Msg.fail(p, "Voting on that game has closed.");
            return;
        }
        Vote v = new Vote(now, p.getUuid(), p.getUsername(), entry.arm.id, game, entry.mode, yes);
        VOTES.add(v);
        store.add(NAME, v).exceptionally(t -> {
            LOGGER.error("could not record {}'s vote", p.getUsername(), t);
            return null;
        });
        Msg.ok(p, "Thanks, your vote is in.");
    }

    private static void registerVotes() {
        AppCommand votes = Commands.staff("votes", "The delay test's votes.")
                .usage("/votes", "each setup's votes")
                .usage("/votes <hit|stream|none>", "one setup's votes, player by player")
                .usage("/votes <player>", "one player's votes on each setup");
        var what = ArgumentType.Word("what");
        what.setSuggestionCallback((sender, ctx, suggestion) -> {
            for (Arm arm : Arm.values()) suggestion.addEntry(new SuggestionEntry(arm.id));
            for (String name : voters()) suggestion.addEntry(new SuggestionEntry(name));
        });
        votes.setDefaultExecutor((sender, ctx) -> summary(sender));
        votes.addSyntax((sender, ctx) -> {
            String word = ctx.get(what);
            Arm arm = Arm.of(word);
            if (arm != null) byPlayer(sender, arm);
            else ofPlayer(sender, word);
        }, what);
        Commands.register(votes);
    }

    private static void registerDelay() {
        AppCommand delay = Commands.staff("delay", "The packet delay the game you're in or watching runs.")
                .usage("/delay", "its setup and both settings");
        delay.setDefaultExecutor((sender, ctx) -> {
            if (!(sender instanceof Player p)) return;
            Game playing = Game.of(p);
            Game game = playing != null ? playing : Matches.grotto().spectating(p);
            if (game == null) {
                Msg.fail(p, "You're not in a game or watching one.");
                return;
            }
            Entry entry = ENTRIES.get(game.id());
            Msg.tag(p, "delay", entry == null ? "Not part of the vote."
                    : entry.edited ? "Started as " + entry.arm.label + ", then its rules were changed. Voting is off."
                    : entry.arm.label + ", drawn for the vote.");
            PlayerConfig config = Mechanics.polyp.profiles().resolve(p, MechanicsKeys.PLAYER);
            PacketDelay all = config == null ? null
                    : FieldValue.resolve(config.packetDelay, new PlayerConfig.PlayerContext(p));
            DamageSystem damage = Mechanics.polyp.module(DamageSystem.class);
            PacketDelay hits = damage == null ? null : damage.holdFor(DamageSnapshot.of(p, MeleeDamage.INSTANCE));
            Msg.tag(p, "delay", "All your packets (player/packetDelay): ", Msg.v(describe(all)));
            Msg.tag(p, "delay", "Hits on you (damage/hitHold): ", Msg.v(describe(hits)));
        });
        Commands.register(delay);
    }

    private static String describe(@Nullable PacketDelay delay) {
        if (delay == null || delay.holdsNothing()) return "off";
        return delay.rule().name().toLowerCase(Locale.ROOT)
                + (delay.timeoutMs() == PacketDelay.NEXT_TICK ? ", until the next tick" : ", up to " + delay.timeoutMs() + " ms")
                + (delay.packets() instanceof KeySet.Listed listed ? ", " + listed : "");
    }

    private record Tally(int yes, int no, @Nullable Vote last) {
        int total() {
            return yes + no;
        }
    }

    private static List<Vote> sorted() {
        List<Vote> all = new ArrayList<>(VOTES);
        all.sort(Comparator.comparingLong(Vote::at));
        return all;
    }

    /** Each player's votes on {@code arm}, in the order they first voted. */
    private static Map<UUID, Tally> tallies(List<Vote> all, Arm arm) {
        Map<UUID, Tally> out = new LinkedHashMap<>();
        for (Vote v : all) {
            if (!v.arm().equals(arm.id)) continue;
            Tally t = out.getOrDefault(v.player(), new Tally(0, 0, null));
            out.put(v.player(), new Tally(t.yes() + (v.yes() ? 1 : 0), t.no() + (v.yes() ? 0 : 1), v));
        }
        return out;
    }

    private static void summary(net.minestom.server.command.CommandSender to) {
        List<Vote> all = sorted();
        if (all.isEmpty()) {
            Msg.tag(to, "votes", "No votes yet. Games since the restart: ", gamesLine(), ".");
            return;
        }
        Msg.tag(to, "votes", all.size() + " votes since " + DAY.format(Instant.ofEpochMilli(all.getFirst().at())),
                ". Games since the restart: ", gamesLine(), ".");
        for (Arm arm : Arm.values()) {
            Map<UUID, Tally> players = tallies(all, arm);
            int yes = 0, no = 0, lastYes = 0, mixed = 0;
            for (Tally t : players.values()) {
                yes += t.yes();
                no += t.no();
                if (t.last().yes()) lastYes++;
                if (t.yes() > 0 && t.no() > 0) mixed++;
            }
            Msg.tag(to, "votes", Msg.link(arm.label, "/votes " + arm.id, "player by player"), ": ",
                    Msg.v(players.size()), " players, ", Msg.good(lastYes), " good and ", Msg.err0(players.size() - lastYes),
                    " worse by their last vote (", percent(lastYes, players.size()), "). All votes ",
                    Msg.good(yes), " / ", Msg.err0(no), mixed > 0 ? ", " + mixed + " voted both ways" : "", ".");
        }
    }

    private static void byPlayer(net.minestom.server.command.CommandSender to, Arm arm) {
        Map<UUID, Tally> players = tallies(sorted(), arm);
        Msg.tag(to, "votes", arm.label, ": ", Msg.v(players.size()), players.size() == 1 ? " player" : " players",
                ", ", Msg.v(GAMES.get(arm).get()), " games since the restart.");
        for (Tally t : players.values()) {
            Vote last = t.last();
            Msg.tag(to, "votes", Msg.link(last.name(), "/votes " + last.name(), "their votes on each setup"), ": ",
                    Msg.good(t.yes()), " good, ", Msg.err0(t.no()), " worse, last ", last.yes() ? Msg.good("good") : Msg.err0("worse"),
                    t.yes() > 0 && t.no() > 0 ? " (both ways)" : "");
        }
    }

    private static void ofPlayer(net.minestom.server.command.CommandSender to, String name) {
        List<Vote> theirs = sorted().stream().filter(v -> v.name().equalsIgnoreCase(name)).toList();
        if (theirs.isEmpty()) {
            Msg.err(to, "votes", "No votes from ", Msg.v(name), ". Setups are hit, stream and none.");
            return;
        }
        Msg.tag(to, "votes", theirs.getLast().name(), ": ", Msg.v(theirs.size()), theirs.size() == 1 ? " vote" : " votes");
        for (Arm arm : Arm.values()) {
            List<Vote> on = theirs.stream().filter(v -> v.arm().equals(arm.id)).toList();
            if (on.isEmpty()) continue;
            StringBuilder trail = new StringBuilder();
            for (Vote v : on) trail.append(v.yes() ? '+' : '-');
            long yes = on.stream().filter(Vote::yes).count();
            Msg.tag(to, "votes", arm.label, ": ", Msg.good(yes), " good, ", Msg.err0(on.size() - yes), " worse, in order ",
                    Msg.v(trail), " over ", Msg.v(on.stream().map(Vote::game).distinct().count()), " games");
        }
    }

    private static String gamesLine() {
        StringBuilder out = new StringBuilder();
        for (Arm arm : Arm.values()) {
            if (!out.isEmpty()) out.append(", ");
            out.append(arm.id).append(' ').append(GAMES.get(arm).get());
        }
        return out.toString();
    }

    private static String percent(int part, int whole) {
        return whole == 0 ? "no votes" : Math.round(100.0 * part / whole) + "% good";
    }

    private static List<String> voters() {
        return VOTES.stream().map(Vote::name).distinct().toList();
    }
}
