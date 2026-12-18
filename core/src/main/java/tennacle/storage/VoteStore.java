package tennacle.storage;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** A trial's votes. {@link FileVoteStore} until one outlives a test. */
public interface VoteStore {

    /** {@code arm} is the setup the game ran; {@code at} in epoch millis. */
    record Vote(long at, @NotNull UUID player, @NotNull String name, @NotNull String arm, @NotNull String game,
                @NotNull String mode, boolean yes) {}

    @NotNull CompletableFuture<Void> add(@NotNull String trial, @NotNull Vote vote);

    /** Oldest first. */
    @NotNull CompletableFuture<List<Vote>> all(@NotNull String trial);
}
