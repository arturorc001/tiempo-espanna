package es.tiempo.synoptic;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import es.tiempo.forecast.DataNotReadyException;
import es.tiempo.forecast.DatasetHolder;
import es.tiempo.forecast.ForecastDataset;
import es.tiempo.forecast.GridGeometry;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SynopticServiceTest {

    private final SynopticStore store = mock(SynopticStore.class);
    private final DatasetHolder holder = new DatasetHolder();
    private final SynopticService service = new SynopticService(holder, store);

    private void load(String run, List<Integer> steps) {
        holder.set(new ForecastDataset(Instant.parse(run), GridGeometry.of(44, 26, -19, 5, 0.25), steps, Map.of(),
                new float[0]));
    }

    @Test
    void notReadyWithoutDataset() {
        assertThatThrownBy(() -> service.chart(LocalDate.of(2026, 12, 12))).isInstanceOf(DataNotReadyException.class);
    }

    @Test
    void rejectsDatesWithoutA12UtcStep() {
        load("2026-12-11T12:00:00Z", List.of(0, 24, 48));
        assertThatThrownBy(() -> service.chart(LocalDate.of(2026, 12, 20))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.chart(LocalDate.of(2026, 12, 10))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void notReadyWhenFieldsNotIngestedYet() {
        load("2026-12-11T12:00:00Z", List.of(0, 24, 48));
        when(store.load(any(), any(Integer.class))).thenReturn(Map.of());
        assertThatThrownBy(() -> service.chart(LocalDate.of(2026, 12, 12))).isInstanceOf(DataNotReadyException.class);
    }

    @Test
    void midnightRunMapsToStep12() {
        load("2026-12-11T00:00:00Z", List.of(0, 12, 36));
        when(store.load(any(), any(Integer.class))).thenReturn(Map.of());
        assertThatThrownBy(() -> service.chart(LocalDate.of(2026, 12, 11))).isInstanceOf(DataNotReadyException.class);
    }
}
