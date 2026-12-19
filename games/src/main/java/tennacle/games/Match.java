package tennacle.games;

import tennacle.games.watch.Replays;
import tennacle.looks.Palette;
import io.github.term4.canvas.hologram.Hologram;
import io.github.term4.canvas.theme.Titles;
import io.github.term4.grotto.Game;
import io.github.term4.grotto.modules.outcome.Pressure;
import io.github.term4.grotto.modules.flow.Phases;
import io.github.term4.grotto.modules.flow.Staging;
import io.github.term4.grotto.modules.flow.TimeLimit;
import io.github.term4.grotto.roster.Roster;
import io.github.term4.grotto.roster.Slot;
import io.github.term4.grotto.state.Scope;
import io.github.term4.grotto.state.StateKey;
import io.github.term4.polyp.world.WorldPolicy;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import net.minestom.server.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** The phase names every duel mode shares, and the seat helpers rules and boards keep reaching for. */
public final class Match {

    public static final String OPENING = "opening";
    public static final String LIVE = "live";
    public static final String OVER = "over";

    private Match() {}

    public static boolean live(@NotNull Game game) {
        return Phases.is(game, LIVE);
    }

    public static boolean opening(@NotNull Game game) {
        return Phases.is(game, OPENING);
    }

    /** Still filling up: a waiting room holding joins until the count. A launched match's own opening is not this. */
    public static boolean filling(@NotNull Game game) {
        Staging staging = game.module(Staging.class);
        return staging != null && staging.waiting();
    }

    /** Seats with someone in them. */
    public static int seated(@NotNull Game game) {
        int seated = 0;
        for (Slot seat : game.roster().slots()) if (game.roster().ownerOf(seat) != null) seated++;
        return seated;
    }

    /** The seats the game fills toward: the team size rule a side, else the map's. */
    public static int seats(@NotNull Game game) {
        int size = game.rules().resolve(Scope.GAME, Roster.TEAM_SIZE);
        return size > 0 ? game.roster().teams().size() * size : game.roster().slots().size();
    }

    // game.members(), not shard members: ghosts still get announcements and end-of-game cleanup; spectators watch along
    public static void each(@NotNull Game game, @NotNull Consumer<Player> action) {
        game.forEachAudience(action);
    }

    /** Every member of {@code team}, ghosts included. */
    public static void each(@NotNull Game game, @NotNull String team, @NotNull Consumer<Player> action) {
        for (Player member : game.members()) {
            if (team.equals(teamOf(game, member))) action.accept(member);
        }
    }

    /** Everyone in the game reads {@code line}, and the replay keeps it. */
    public static void say(@NotNull Game game, @NotNull Component line) {
        each(game, p -> p.sendMessage(line));
        Replays.said(game, line);
    }

    /** {@link #say} each of {@code lines}, a message each. */
    public static void say(@NotNull Game game, @NotNull List<Component> lines) {
        for (Component line : lines) say(game, line);
    }

    /** A line that reads differently per viewer (the opponent's name): each gets theirs, the replay keeps {@link #reference}'s. */
    public static void say(@NotNull Game game, @NotNull Function<Player, @Nullable Component> line) {
        each(game, p -> {
            Component mine = line.apply(p);
            if (mine != null) p.sendMessage(mine);
        });
        Player seat = reference(game);
        Component kept = seat != null ? line.apply(seat) : null;
        if (kept != null) Replays.said(game, kept);
    }

    /** {@link #say} a block a line a message, as the networks send one. */
    public static void sayLines(@NotNull Game game, @NotNull Function<Player, List<Component>> lines) {
        each(game, p -> lines.apply(p).forEach(p::sendMessage));
        Player seat = reference(game);
        if (seat != null) lines.apply(seat).forEach(line -> Replays.said(game, line));
    }

    /** Everyone in the game sees {@code title}, and the replay keeps it. */
    public static void title(@NotNull Game game, @NotNull Title title) {
        each(game, p -> p.showTitle(title));
        Replays.shown(game, title);
    }

    /** {@link Pressure#pressure} as a card prints it; {@code N/A} for a mode that never sampled. */
    public static @NotNull String pressure(@NotNull Game game, @NotNull String team) {
        Pressure pressure = game.module(Pressure.class);
        if (pressure == null || pressure.samples() == 0) return "N/A";
        return Math.round(pressure.pressure(team) * 100) + "%";
    }

    /** The seat whose view a replay keeps when a line reads differently per viewer: the first one filled. */
    public static @Nullable Player reference(@NotNull Game game) {
        return game.firstMember(p -> game.roster().slotOf(p) != null);
    }

    /** Whose numbers a per-viewer line shows: the viewer's own seat, else the game's reference seat. A watcher
     *  holds none, and a board of zeroes tells them nothing about the game they came to watch. */
    public static @Nullable Player viewed(@NotNull Game game, @Nullable Player viewer) {
        return viewer != null && game.roster().slotOf(viewer) != null ? viewer : reference(game);
    }

    /** Ticks of play: from the match clock's start where a time limit runs one, else from the live phase, else all. */
    public static long playTime(@NotNull Game game) {
        long started = TimeLimit.started(game);
        if (started < 0) started = Phases.enteredAt(game, LIVE);
        return started < 0 ? game.tick() : Math.max(0, game.tick() - started);
    }

    /** The one other side in a 1v1 (ghosts included, so boards hold through the linger), or {@code null}. */
    public static @Nullable Player opponent(@NotNull Game game, @NotNull Player me) {
        Slot mine = game.roster().slotOf(me);
        if (mine == null) return null;
        return game.firstMember(p -> {
            Slot theirs = game.roster().slotOf(p);
            return theirs != null && !theirs.team().equals(mine.team());
        });
    }

    public static @NotNull String opponentName(@NotNull Game game, @NotNull Player me) {
        Player them = opponent(game, me);
        return them != null ? them.getUsername() : "";
    }

    /** Spawns scenery into {@code game}: nothing hits, shoots, pushes or blasts it. */
    public static @NotNull Hologram.Spawn scenery(@NotNull Game game) {
        return (entity, at) -> {
            entity.setTag(WorldPolicy.INERT, true);
            game.shard().spawn(entity, at);
        };
    }

    /** The player's team id, or {@code ""} when they hold no seat. */
    public static @NotNull String teamOf(@NotNull Game game, @NotNull Player player) {
        Slot seat = game.roster().slotOf(player);
        return seat != null ? seat.team() : "";
    }

    public static @NotNull TextColor teamColor(@NotNull Game game, @NotNull Player player) {
        return game.roster().team(teamOf(game, player)).color();
    }

    /** The player's team as its color's name ("RED"), or {@code ""} when they hold no seat. */
    public static @NotNull String teamName(@NotNull Game game, @NotNull Player player) {
        String team = teamOf(game, player);
        return team.isEmpty() ? "" : Palette.name(game.roster().team(team));
    }

    /** A per-seat counter for {@code player}; a seatless player (spectator), or none, reads 0. */
    public static int seatStat(@NotNull Game game, @Nullable Player player, @NotNull StateKey<Integer> key) {
        Slot seat = player != null ? game.roster().slotOf(player) : null;
        return seat == null ? 0 : seatStat(game, seat, key);
    }

    public static int seatStat(@NotNull Game game, @NotNull Slot seat, @NotNull StateKey<Integer> key) {
        return game.state().get(Scope.slot(seat.index()), key);
    }

    /** Bumps a per-seat counter for {@code player}; a seatless player (spectator) counts nothing. */
    public static void addSeat(@NotNull Game game, @NotNull Player player, @NotNull StateKey<Integer> key) {
        Slot seat = game.roster().slotOf(player);
        if (seat == null) return;
        Scope scope = Scope.slot(seat.index());
        game.state().set(scope, key, game.state().get(scope, key) + 1);
    }

    /** Title times in GAME ticks, stretched to wall clock so a rate-scaled game's titles track its beats. */
    public static Title.Times times(@NotNull Game game, int fadeIn, int stay, int fadeOut) {
        int rate = game.tickRate();
        if (rate == net.minestom.server.property.ServerProperties.SERVER_TICKS_PER_SECOND.get()) return Titles.times(fadeIn, stay, fadeOut);
        double ms = 1000.0 / rate;
        return Title.Times.times(java.time.Duration.ofMillis(Math.round(fadeIn * ms)),
                java.time.Duration.ofMillis(Math.round(stay * ms)),
                java.time.Duration.ofMillis(Math.round(fadeOut * ms)));
    }
}
