package es.tiempo.ecmwf;

import es.tiempo.config.AppProperties;
import es.tiempo.ecmwf.EcmwfClient.IndexEntry;
import es.tiempo.forecast.DatasetHolder;
import es.tiempo.forecast.ForecastStore;
import es.tiempo.grib.Grib2Field;
import es.tiempo.grib.Grib2Reader;
import es.tiempo.synoptic.SynopticIngestService;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Descarga de forma periódica la pasada más reciente (00z/12z), recorta España y la guarda en H2.
 * Las peticiones de usuario nunca llaman a ECMWF: leen siempre de la pasada cargada en memoria.
 */
@Service
public class IngestService {

    private static final Logger log = LoggerFactory.getLogger(IngestService.class);
    private static final int CANDIDATE_RUNS = 4;
    /** Nombre guardado -> {param, nivel hPa}. */
    private static final Map<String, String[]> UPPER = new java.util.LinkedHashMap<>();

    static {
        UPPER.put("t850", new String[] {"t", "850"});
        UPPER.put("t500", new String[] {"t", "500"});
        UPPER.put("gh500", new String[] {"gh", "500"});
    }

    private final EcmwfClient client;
    private final ForecastStore store;
    private final DatasetHolder holder;
    private final AppProperties props;
    private final SynopticIngestService synoptic;
    private final ReentrantLock lock = new ReentrantLock();

    public IngestService(EcmwfClient client, ForecastStore store, DatasetHolder holder, AppProperties props,
                         SynopticIngestService synoptic) {
        this.client = client;
        this.store = store;
        this.holder = holder;
        this.props = props;
        this.synoptic = synoptic;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Async
    public void onStartup() {
        store.latestCompleteRun().ifPresent(run -> {
            try {
                holder.set(store.load(run));
                log.info("Pasada cargada desde base de datos: {}", run);
            } catch (RuntimeException e) {
                log.warn("No se pudo cargar la pasada {}: {}", run, e.toString());
            }
        });
        if (props.ingest().enabled()) {
            checkForNewRun();
        }
    }

    @Scheduled(fixedDelayString = "${app.ingest.poll-interval:PT10M}", initialDelayString = "${app.ingest.poll-interval:PT10M}")
    public void scheduled() {
        if (props.ingest().enabled()) {
            checkForNewRun();
        }
    }

    public void checkForNewRun() {
        if (!lock.tryLock()) {
            return;
        }
        try {
            pollRuns();
            ensureUpper();
            ensureSynoptic();
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.error("Error al ingerir pasada de ECMWF", e);
        } finally {
            lock.unlock();
        }
    }

    private void ensureUpper() throws InterruptedException {
        final Optional<Instant> run = holder.get().map(d -> d.runTime());
        if (run.isEmpty()) {
            return;
        }
        try {
            if (ingestUpper(run.get())) {
                holder.set(store.load(run.get()));
            }
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error al ingerir niveles de presión (850/500 hPa)", e);
        }
    }

    /** Descarga t850, t500 y gh500 que falten de la pasada. Devuelve true si guardó algo. */
    boolean ingestUpper(Instant run) throws Exception {
        final List<Integer> steps = client.steps().stream()
                .filter(s -> UPPER.keySet().stream().anyMatch(n -> !store.hasField(run, n, s))).toList();
        if (steps.isEmpty()) {
            return false;
        }
        log.info("Descargando niveles de presión para {} pasos de {}", steps.size(), run);
        final ExecutorService pool = Executors.newFixedThreadPool(props.ecmwf().downloadThreads());
        try {
            final List<Future<?>> tasks = new ArrayList<>();
            for (int step : steps) {
                tasks.add(pool.submit(() -> {
                    ingestUpperStep(run, step);
                    return null;
                }));
            }
            for (Future<?> f : tasks) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }
        return true;
    }

    private void ingestUpperStep(Instant run, int step) throws IOException, InterruptedException {
        final List<IndexEntry> index = client.fetchIndex(run, step)
                .orElseThrow(() -> new IOException("Índice no disponible para paso " + step));
        for (Map.Entry<String, String[]> u : UPPER.entrySet()) {
            if (store.hasField(run, u.getKey(), step)) {
                continue;
            }
            final String[] spec = u.getValue();
            final IndexEntry entry = index.stream()
                    .filter(e -> "pl".equals(e.levtype()) && spec[0].equals(e.param()) && spec[1].equals(e.levelist()))
                    .findFirst()
                    .orElseThrow(() -> new IOException("%s no encontrado en paso %d".formatted(u.getKey(), step)));
            final Grib2Field field = Grib2Reader.read(client.fetchRange(run, step, entry));
            store.saveField(run, u.getKey(), step, store.grid().crop(field));
        }
    }

    private void ensureSynoptic() throws InterruptedException {
        final Optional<Instant> run = holder.get().map(d -> d.runTime());
        if (run.isEmpty()) {
            return;
        }
        try {
            synoptic.ensure(run.get());
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error al ingerir campos sinópticos", e);
        }
    }

    private void pollRuns() throws Exception {
        {
            for (Instant run : candidateRuns(Instant.now())) {
                final Optional<Instant> current = holder.get().map(d -> d.runTime());
                if (current.isPresent() && !run.isAfter(current.get())) {
                    return;
                }
                if (store.isComplete(run)) {
                    holder.set(store.load(run));
                    return;
                }
                if (client.isRunComplete(run)) {
                    ingest(run);
                    return;
                }
            }
            log.info("No hay ninguna pasada nueva disponible");
        }
    }

    List<Instant> candidateRuns(Instant now) {
        final List<Integer> hours = props.ecmwf().runHours().stream().sorted().toList();
        final List<Instant> runs = new ArrayList<>();
        LocalDate day = now.atOffset(ZoneOffset.UTC).toLocalDate();
        while (runs.size() < CANDIDATE_RUNS) {
            for (int i = hours.size() - 1; i >= 0; i--) {
                final Instant run = day.atTime(hours.get(i), 0).toInstant(ZoneOffset.UTC);
                if (!run.isAfter(now)) {
                    runs.add(run);
                }
            }
            day = day.minusDays(1);
        }
        return runs.subList(0, CANDIDATE_RUNS);
    }

    void ingest(Instant run) throws Exception {
        final long t0 = System.nanoTime();
        log.info("Ingiriendo pasada {}", run);
        store.createRun(run);
        final List<Integer> steps = client.steps();
        final ExecutorService pool = Executors.newFixedThreadPool(props.ecmwf().downloadThreads());
        try {
            final List<Future<?>> tasks = new ArrayList<>();
            for (int step : steps) {
                tasks.add(pool.submit(() -> {
                    ingestStep(run, step);
                    return null;
                }));
            }
            for (Future<?> f : tasks) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }
        store.markComplete(run);
        holder.set(store.load(run));
        ensureUpper();
        store.deleteOldRuns(props.ingest().keepRuns());
        log.info("Pasada {} ingerida en {} s", run, Duration.ofNanos(System.nanoTime() - t0).toSeconds());
    }

    private void ingestStep(Instant run, int step) throws IOException, InterruptedException {
        final List<String> wanted = new ArrayList<>(props.ecmwf().parameters());
        if (step == 0) {
            wanted.add(ForecastStore.OROGRAPHY);
        }
        final List<String> missing = wanted.stream().filter(p -> !store.hasField(run, p, step)).toList();
        if (missing.isEmpty()) {
            return;
        }
        final List<IndexEntry> index = client.fetchIndex(run, step)
                .orElseThrow(() -> new IOException("Índice no disponible para paso " + step));
        for (String param : missing) {
            final IndexEntry entry = index.stream()
                    .filter(e -> "sfc".equals(e.levtype()) && param.equals(e.param()))
                    .findFirst()
                    .orElseThrow(() -> new IOException("Parámetro %s no encontrado en paso %d".formatted(param, step)));
            final Grib2Field field = Grib2Reader.read(client.fetchRange(run, step, entry));
            store.saveField(run, param, step, store.grid().crop(field));
        }
        log.debug("Paso {} guardado ({})", step, Map.of("params", missing));
    }
}
