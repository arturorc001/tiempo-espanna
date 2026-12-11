package es.tiempo.synoptic;

import es.tiempo.config.AppProperties;
import es.tiempo.ecmwf.EcmwfClient;
import es.tiempo.ecmwf.EcmwfClient.IndexEntry;
import es.tiempo.grib.Grib2Field;
import es.tiempo.grib.Grib2Reader;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Descarga, para una pasada, los campos de gran escala de los pasos que caen a las 12 UTC. */
@Service
public class SynopticIngestService {

    private static final Logger log = LoggerFactory.getLogger(SynopticIngestService.class);
    static final int LEVEL = 850;

    /** nombre almacenado → [levtype, param]. */
    static final Map<String, String[]> FIELDS = new LinkedHashMap<>();

    static {
        FIELDS.put("msl", new String[] {"sfc", "msl"});
        FIELDS.put("sp", new String[] {"sfc", "sp"});
        FIELDS.put("t850", new String[] {"pl", "t"});
        FIELDS.put("r850", new String[] {"pl", "r"});
        FIELDS.put("u850", new String[] {"pl", "u"});
        FIELDS.put("v850", new String[] {"pl", "v"});
    }

    private final EcmwfClient client;
    private final SynopticStore store;
    private final AppProperties props;

    public SynopticIngestService(EcmwfClient client, SynopticStore store, AppProperties props) {
        this.client = client;
        this.store = store;
        this.props = props;
    }

    /** Pasos de la pasada cuya hora válida son las 12 UTC. */
    public List<Integer> validSteps(Instant run) {
        final int hour = run.atZone(ZoneOffset.UTC).getHour();
        return client.steps().stream().filter(s -> (hour + s) % 24 == 12).toList();
    }

    public void ensure(Instant run) throws Exception {
        if (!props.synoptic().enabled()) {
            return;
        }
        final List<Integer> steps = validSteps(run).stream()
                .filter(s -> FIELDS.keySet().stream().anyMatch(p -> !store.hasField(run, p, s))).toList();
        if (steps.isEmpty()) {
            return;
        }
        log.info("Ingiriendo campos sinópticos de {} ({} pasos)", run, steps.size());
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
        log.info("Campos sinópticos de {} listos", run);
    }

    private void ingestStep(Instant run, int step) throws IOException, InterruptedException {
        final List<String> missing = FIELDS.keySet().stream().filter(p -> !store.hasField(run, p, step)).toList();
        if (missing.isEmpty()) {
            return;
        }
        final List<IndexEntry> index = client.fetchIndex(run, step)
                .orElseThrow(() -> new IOException("Índice no disponible para paso " + step));
        for (String name : missing) {
            final String[] spec = FIELDS.get(name);
            final IndexEntry entry = index.stream()
                    .filter(e -> spec[0].equals(e.levtype()) && spec[1].equals(e.param())
                            && ("sfc".equals(spec[0]) || String.valueOf(LEVEL).equals(e.levelist())))
                    .findFirst()
                    .orElseThrow(() -> new IOException("Campo %s no encontrado en paso %d".formatted(name, step)));
            final Grib2Field field = Grib2Reader.read(client.fetchRange(run, step, entry));
            store.save(run, name, step, store.grid().crop(field));
        }
    }
}
