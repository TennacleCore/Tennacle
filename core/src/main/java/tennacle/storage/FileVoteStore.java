package tennacle.storage;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One line per vote, appended to {@code <dir>/<trial>.jsonl}. */
public final class FileVoteStore implements VoteStore {

    private static final Logger LOGGER = LoggerFactory.getLogger(FileVoteStore.class);
    private static final Gson GSON = new Gson();

    private final Path dir;
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "tennacle-votes");
        thread.setDaemon(true);
        return thread;
    });

    public FileVoteStore(@NotNull Path dir) {
        this.dir = dir;
    }

    @Override
    public @NotNull CompletableFuture<Void> add(@NotNull String trial, @NotNull Vote vote) {
        String line = GSON.toJson(vote) + "\n";
        return CompletableFuture.runAsync(() -> {
            Path file = file(trial);
            try {
                Files.createDirectories(dir);
                Files.writeString(file, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                LOGGER.error("could not record a vote in {}", file.getFileName(), e);
                throw new UncheckedIOException(e);
            }
        }, io);
    }

    @Override
    public @NotNull CompletableFuture<List<Vote>> all(@NotNull String trial) {
        return CompletableFuture.supplyAsync(() -> {
            Path file = file(trial);
            List<Vote> out = new ArrayList<>();
            if (!Files.exists(file)) return out;
            try {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.isBlank()) continue;
                    try {
                        out.add(GSON.fromJson(line, Vote.class));
                    } catch (JsonParseException e) {
                        LOGGER.warn("skipped a bad vote line in {}", file.getFileName());
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return out;
        }, io);
    }

    private Path file(String trial) {
        Path file = SafeName.resolve(dir, trial, ".jsonl");
        if (file == null) throw new IllegalArgumentException("not a file name: " + trial);
        return file;
    }
}
