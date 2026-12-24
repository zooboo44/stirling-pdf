package stirling.software.accounts.spaces;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Gatherers;
import java.util.stream.Stream;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.spaces.SpaceFileStore.Area;

/**
 * Clears what a crash or a failed delete left on disk. An unreferenced file is set aside first and
 * deleted days later, and comes back if a record for it turns up, so starting once with an empty or
 * wrong database does not cost anyone their files.
 */
@Slf4j
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class SpaceFileSweep {

    /** Covers another server on the same storage, whose uploads in progress are not known here. */
    static final Duration GRACE = Duration.ofHours(24);

    static final Duration ORPHAN_RETENTION = Duration.ofDays(7);

    private static final int BATCH_SIZE = 500;

    private final SpaceFileStore store;
    private final SpaceQueries queries;
    private final Clock clock;

    @Scheduled(initialDelay = 10, fixedDelay = 360, timeUnit = TimeUnit.MINUTES)
    void run() {
        Instant now = clock.instant();
        try {
            forEachName(Area.INCOMING, now.minus(GRACE), name -> store.delete(Area.INCOMING, name));
            // Listing leaves out uploads in progress, and only then are the records read. The other
            // way round, an upload that finished in between would look like an orphan.
            forEachBatch(
                    Area.FILES,
                    now.minus(GRACE),
                    batch -> {
                        Set<String> referenced = referenced(batch);
                        batch.stream()
                                .filter(name -> !referenced.contains(name))
                                .forEach(name -> store.setAside(name, now));
                    });
            forEachBatch(
                    Area.ORPHANED, Instant.MAX, batch -> referenced(batch).forEach(store::restore));
            forEachName(
                    Area.ORPHANED,
                    now.minus(ORPHAN_RETENTION),
                    name -> store.delete(Area.ORPHANED, name));
        } catch (IOException e) {
            log.warn("Could not sweep the space files: {}", e.toString());
        }
    }

    private Set<String> referenced(List<String> names) {
        return Set.copyOf(queries.findReferenced(names));
    }

    private void forEachName(Area area, Instant before, Consumer<String> action)
            throws IOException {
        try (Stream<String> names = store.settledBefore(area, before)) {
            names.forEach(action);
        }
    }

    private void forEachBatch(Area area, Instant before, Consumer<List<String>> action)
            throws IOException {
        try (Stream<String> names = store.settledBefore(area, before)) {
            names.gather(Gatherers.windowFixed(BATCH_SIZE)).forEach(action);
        }
    }
}
