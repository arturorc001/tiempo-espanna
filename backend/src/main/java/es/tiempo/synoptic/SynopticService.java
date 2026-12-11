package es.tiempo.synoptic;

import es.tiempo.forecast.DataNotReadyException;
import es.tiempo.forecast.DatasetHolder;
import es.tiempo.forecast.ForecastDataset;
import es.tiempo.forecast.GridGeometry;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class SynopticService {

    public record Chart(Instant runTime, Instant validTime, double north, double west, double step, int ni, int nj,
                        double[] msl, List<FrontAnalyzer.Center> centers, List<FrontAnalyzer.Front> fronts) {
    }

    private final DatasetHolder holder;
    private final SynopticStore store;
    private volatile String cacheKey;
    private volatile Chart cached;

    public SynopticService(DatasetHolder holder, SynopticStore store) {
        this.holder = holder;
        this.store = store;
    }

    /** Mapa sinóptico de las 12 UTC del día indicado. */
    public Chart chart(LocalDate date) {
        final ForecastDataset ds = holder.get().orElseThrow(() -> new DataNotReadyException("Datos aún no disponibles"));
        final Instant valid = date.atTime(12, 0).toInstant(ZoneOffset.UTC);
        final long hours = Duration.between(ds.runTime(), valid).toHours();
        if (hours < 0 || !ds.steps().contains((int) hours) || (hours + ds.runTime().atZone(ZoneOffset.UTC).getHour()) % 24 != 12) {
            throw new IllegalArgumentException("No hay mapa sinóptico para " + date);
        }
        final int step = (int) hours;
        final String key = ds.runTime() + "/" + step;
        final Chart hit = cached;
        if (hit != null && key.equals(cacheKey)) {
            return hit;
        }
        final Map<String, float[]> f = store.load(ds.runTime(), step);
        if (!f.keySet().containsAll(SynopticIngestService.FIELDS.keySet())) {
            throw new DataNotReadyException("Mapa de frentes aún no disponible");
        }
        final GridGeometry g = store.grid();
        final FrontAnalyzer.Result r = FrontAnalyzer.analyze(g, f.get("msl"), f.get("sp"), f.get("t850"),
                f.get("r850"), f.get("u850"), f.get("v850"));
        final double[] msl = new double[g.size()];
        for (int k = 0; k < msl.length; k++) {
            msl[k] = Math.round(f.get("msl")[k] / 10.0) / 10.0;
        }
        final Chart chart = new Chart(ds.runTime(), valid, g.north(), g.west(), g.step(), g.ni(), g.nj(), msl,
                r.centers(), r.fronts());
        cached = chart;
        cacheKey = key;
        return chart;
    }
}
