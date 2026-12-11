package es.tiempo.forecast;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/** Pasada activa en memoria; se sustituye atómicamente cuando llega una más reciente. */
@Component
public class DatasetHolder {

    private final AtomicReference<ForecastDataset> current = new AtomicReference<>();

    public Optional<ForecastDataset> get() {
        return Optional.ofNullable(current.get());
    }

    public void set(ForecastDataset dataset) {
        current.set(dataset);
    }
}
