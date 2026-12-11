package es.tiempo.forecast;

import es.tiempo.forecast.ForecastResult.Day;
import es.tiempo.geo.GeoService;
import es.tiempo.geo.Municipality;
import es.tiempo.geo.Province;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Resumen diario de la capital de cada provincia (para colorear el mapa). Se cachea por pasada y fecha. */
@Service
public class OverviewService {

    public record DayValue(LocalDate date, double tempMin, double tempMax, double precipTotalMm) {
    }

    public record ProvinceOverview(String code, String name, String municipality, List<DayValue> days) {
    }

    private record Cached(Instant run, LocalDate date, List<ProvinceOverview> data) {
    }

    private final GeoService geo;
    private final ForecastService forecasts;
    private final DatasetHolder holder;
    private final Clock clock;
    private volatile Cached cache;

    public OverviewService(GeoService geo, ForecastService forecasts, DatasetHolder holder, Clock clock) {
        this.geo = geo;
        this.forecasts = forecasts;
        this.holder = holder;
        this.clock = clock;
    }

    public List<ProvinceOverview> overview() {
        final ForecastDataset ds = holder.get().orElseThrow(DataNotReadyException::new);
        final LocalDate today = LocalDate.now(clock.withZone(ZoneId.of("Europe/Madrid")));
        final Cached c = cache;
        if (c != null && c.run().equals(ds.runTime()) && c.date().equals(today)) {
            return c.data();
        }
        final List<ProvinceOverview> out = new ArrayList<>();
        for (Province p : geo.provinces()) {
            final Municipality m = geo.capital(p.code()).orElse(null);
            if (m == null) {
                continue;
            }
            final List<Day> days = forecasts.forecast(m, p, 7).days();
            out.add(new ProvinceOverview(p.code(), p.name(), m.name(), days.stream()
                    .map(d -> new DayValue(d.date(), d.tempMin(), d.tempMax(), d.precipTotalMm())).toList()));
        }
        cache = new Cached(ds.runTime(), today, List.copyOf(out));
        return cache.data();
    }
}
