package tennacle.games.boxing;

import tennacle.games.KitLayouts;
import java.util.concurrent.CompletableFuture;
import net.minestom.server.command.CommandSender;
import tennacle.games.Careers;
import tennacle.games.map.HotArena;
import tennacle.social.party.Parties;
import tennacle.games.matchmaking.Duels;
import tennacle.looks.Look;
import tennacle.looks.Palette;
import tennacle.looks.Presentation;
import io.github.term4.grotto.Outcome;
import io.github.term4.grotto.modules.flow.Abandonment;
import io.github.term4.grotto.roster.Roster;
import io.github.term4.grotto.modules.view.Refusals;
import io.github.term4.grotto.modules.view.Sight;
import io.github.term4.bloom.mapmaking.Teams;
import tennacle.games.Presets;
import tennacle.boot.Mechanics;
import tennacle.Msg;
import tennacle.games.Flags;
import tennacle.games.Flag;
import tennacle.games.Options;
import io.github.term4.grotto.state.Scope;
import org.jetbrains.annotations.NotNull;
import tennacle.games.Match;
import tennacle.games.Hits;
import tennacle.games.Matches;
import tennacle.games.Mode;
import tennacle.games.Ruleset;

import io.github.term4.grotto.Body;
import io.github.term4.grotto.Game;
import io.github.term4.grotto.GameType;
import io.github.term4.grotto.Markers;
import io.github.term4.grotto.kit.Kit;
import io.github.term4.grotto.modules.flow.Countdown;
import io.github.term4.grotto.modules.combat.Freeze;
import io.github.term4.grotto.modules.view.HealthDisplay;
import io.github.term4.grotto.modules.view.Nametags;
import io.github.term4.grotto.modules.space.Daylight;
import io.github.term4.grotto.modules.view.Spectating;
import io.github.term4.grotto.modules.gear.Kits;
import io.github.term4.grotto.modules.outcome.LastStanding;
import io.github.term4.grotto.modules.flow.Phases;
import io.github.term4.grotto.modules.outcome.Score;
import io.github.term4.grotto.modules.outcome.Stats;
import io.github.term4.grotto.modules.flow.TimeLimit;
import io.github.term4.grotto.roster.SlotLayout;
import io.github.term4.grotto.state.StateKey;
import io.github.term4.grotto.vault.VaultKey;
import io.github.term4.polyp.MechanicsProfile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.minestom.server.codec.Codec;
import net.minestom.server.component.DataComponents;
import net.minestom.server.entity.GameMode;
import net.minestom.server.entity.Player;
import net.minestom.server.item.ItemStack;
import net.minestom.server.item.Material;
import net.minestom.server.item.component.EnchantmentList;
import net.minestom.server.item.enchant.Enchantment;
import net.minestom.server.potion.PotionEffect;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Boxing: Speed I, zero damage, first to the hit target wins. The whole gamemode IS ledger state - hits,
 * sprint (w-tap) hits, and combos live at the seats, the scoreboard displays them live, and Stats flushes
 * career totals to the vault at the end. Gameplay lives in {@link Rules}, boards in {@link Boards},
 * end screens in {@link Ends}.
 */
public final class Boxing {

    /** The one place this game's id and name are written. */
    public static final String ID = "boxing", NAME = "Boxing";

    // match truth, at the seat: the shared counters, under boxing's names
    public static final StateKey<Integer> HITS = Hits.LANDED;
    public static final StateKey<Integer> SPRINT_HITS = Hits.SPRINT;
    public static final StateKey<Integer> COMBO = Hits.COMBO;
    public static final StateKey<Integer> BEST_COMBO = Hits.BEST_COMBO;

    /** No hunger drain and only swings hurt: what boxing IS, over whichever preset the platform names. */
    static final Ruleset BASE = Ruleset.named(ID)
            .rule(Roster.RECLAIM_TICKS, 0L) // leaving is the loss
            .path("hunger/exhaustionScale", 0)
            .path("damage/enabledTypes", "only(minecraft:player_attack)")
            // captured: a duel reads health off the body, neither under the name nor in tab - on every network
            .rule(HealthDisplay.SURFACES, List.of());

    /** What each platform IS, over the base: a hit's reach and reset are its preset's, so the preset is the mode. */
    private static final Map<String, Ruleset> VARIANTS = Presets.variants(BASE);

    // career truth, in the vault
    public static final VaultKey<Integer> CAREER_HITS = VaultKey.of("boxing:career-hits", Codec.INT, 0);
    public static final VaultKey<Integer> CAREER_SPRINT = VaultKey.of("boxing:career-sprint-hits", Codec.INT, 0);
    public static final VaultKey<Integer> CAREER_COMBO = VaultKey.of("boxing:career-best-combo", Codec.INT, 0);

    // deals nothing (amount is zeroed) - it's the 1.8 block-hit sprint-reset tool
    private static final ItemStack SWORD = Kit.unbreakable(ItemStack.of(Material.DIAMOND_SWORD)
            .with(DataComponents.CUSTOM_NAME, Component.text(NAME + " Sword", NamedTextColor.YELLOW, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false))
            .with(DataComponents.ENCHANTMENTS, new EnchantmentList(Map.of(
                    Enchantment.SHARPNESS, 10, Enchantment.UNBREAKING, 10))));
    // Speed rides the kit: a player reads it as part of the gloves
    private static final Kit KIT = Kit.of(ID).item("sword", 0, SWORD)
            .layouts((g, p) -> KitLayouts.of(p, ID))
            .effect(PotionEffect.SPEED, (g, seat) -> g.rules().resolve(Scope.GAME, Rules.SPEED) ? 0 : -1, Rules.SPEED);

    private Boxing() {}

    private static final Teams.Defaults DEFAULTS = new Teams.Defaults(ID,
            io.github.term4.canvas.theme.Livery.EMPTY, java.util.List.of(io.github.term4.grotto.roster.Team.DISPLAY));

    public static void install() {
        Teams.register(DEFAULTS);
        KitLayouts.editable(NAME, KIT);
        HotArena arena = HotArena.of(ID);
        GameType type = GameType.builder(ID)
                .slots(SlotLayout.groups(Markers.SPAWN, Parties.MAX)) // a party shares its marker
                .teams(a -> tennacle.looks.Palette.teams(a, Markers.SPAWN, DEFAULTS))
                .expect(Markers.SPAWN, 2)
                .body(Body.fresh().gamemode(GameMode.ADVENTURE))
                .rule(Score.TARGET, 100)
                .rule(TimeLimit.LIMIT, 15L * 60 * 20)
                .modules(() -> Matches.byLook(Ends::hypixel, Ends::results, Ends::scrims, Ends::tennacle), // first: the snapshot precedes cleanup
                        () -> Phases.of(Match.OPENING, Match.LIVE, Match.OVER),
                        () -> Countdown.of().voice(Presentation::voice),
                        () -> Freeze.during(Match.OPENING).after(Match.OVER),
                        () -> LastStanding.decides().requireAllSeatedAt(Match.LIVE),
                        () -> Score.seats(HITS).target(Score.TARGET),
                        () -> TimeLimit.of().from(Match.OPENING).holding(Countdown.GRACE).onExpire(TimeLimit.lowestSeatScoreLoses(HITS)),
                        () -> Nametags.of().relative(),
                        Spectating::new, Sight::new, Presets::new,
                        Daylight::new,
                        () -> HealthDisplay.of().inTab(g -> Matches.lookOf(g).tabHealth()),
                        () -> Kits.of(KIT), Hits::new, Rules::new, Presentation::new, () -> Refusals.of(Look::refusal),
                        Abandonment.endWhenDeserted(Outcome::aborted),
                        () -> Matches.byLook(Boards::hypixel, Boards::minemen, Boards::scrims, Boards::tennacle),
                        () -> Stats.of()
                                .counter(HITS, CAREER_HITS)
                                .counter(SPRINT_HITS, CAREER_SPRINT)
                                .best(BEST_COMBO, CAREER_COMBO))
                .build();
        for (Ruleset ruleset : VARIANTS.values()) ruleset.check(Mechanics.polyp.profiles().global(), type);
        Mode boxing = Mode.of(ID, type, arena, MechanicsProfile::builder, BASE, VARIANTS)
                // no boxing capture - sumo's single-bold-line pattern
                .intro(Component.text("First player to land 100 hits wins!", NamedTextColor.YELLOW, TextDecoration.BOLD))
                .ghostLoser()
                .play("duels_boxing_duel", 1)
                .build();
        Duels.mode(boxing);
        Flags.register(new Flag() {
            @Override public @NotNull String name() { return "ns"; }
            @Override public @NotNull StateKey<?> requires() { return Rules.SPEED; }
            @Override public @NotNull String description() { return "no Speed"; }
            @Override public void apply(@NotNull Mode mode, @NotNull String value, @NotNull Options.Builder into) {
                if (!value.equals("true")) throw new IllegalArgumentException("-ns takes no value.");
                into.rule(Rules.SPEED, false);
            }
        });
        Flags.offer(boxing, "preset", "ns");
        Careers.card(ID, new Careers.Card(NAME, List.of(CAREER_HITS, CAREER_SPRINT, CAREER_COMBO), List.of(
                Careers.Card.count("Hits", 0), new Careers.Row("W-Taps", v -> wtap(v[0], v[1])),
                Careers.Card.count("Best Combo", 2))));
    }

    static String wtap(int hits, int sprint) {
        return hits > 0 ? Math.round(sprint * 100.0 / hits) + "%" : "N/A";
    }

}
