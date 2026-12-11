package es.tiempo.forecast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import es.tiempo.forecast.ForecastResult.Day;
import es.tiempo.geo.GeoService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OverviewServiceTest {

    @Test
    void failsWithoutDataset() throws Exception {
        final GeoService geo = new GeoService();
        geo.load();
        final OverviewService s = new OverviewService(geo, mock(ForecastService.class), new DatasetHolder(),
                Clock.fixed(Instant.parse("2026-12-11T10:00:00Z"), ZoneOffset.UTC));
        assertThatThrownBy(s::overview).isInstanceOf(DataNotReadyException.class);
    }

    @Test
    void summarisesEveryProvinceAndCachesPerRun() throws Exception {
        final GeoService geo = new GeoService();
        geo.load();
        final ForecastService fs = mock(ForecastService.class);
        final Day d = new Day(LocalDate.of(2026, 12, 11), false, 2, 12, 1.5, 0, List.of());
        when(fs.forecast(any(), any(), anyInt())).thenReturn(new ForecastResult(null, null, 7, List.of(), List.of(d)));
        final DatasetHolder h = new DatasetHolder();
        h.set(new ForecastDataset(Instant.parse("2026-12-11T00:00:00Z"), GridGeometry.of(44.5, 26.5, -19.5, 5, 0.25),
                List.of(0), Map.of(), new float[0]));
        final OverviewService s = new OverviewService(geo, fs, h,
                Clock.fixed(Instant.parse("2026-12-11T10:00:00Z"), ZoneOffset.UTC));

        final var first = s.overview();
        assertThat(first).hasSize(52);
        assertThat(first.get(0).days().get(0).tempMax()).isEqualTo(12);
        s.overview();
        verify(fs, times(52)).forecast(any(), any(), anyInt()); // la segunda llamada usa la caché
    }
}
