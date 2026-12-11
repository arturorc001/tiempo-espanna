package es.tiempo.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @DefaultValue Ecmwf ecmwf,
        @DefaultValue Grid grid,
        @DefaultValue Ingest ingest,
        @DefaultValue Cors cors) {

    public record Ecmwf(
            @DefaultValue("https://data.ecmwf.int/forecasts") String baseUrl,
            @DefaultValue({"0", "12"}) List<Integer> runHours,
            @DefaultValue("192") int maxStep,
            @DefaultValue({"2t", "2d", "10u", "10v", "tp", "sf", "tcc", "lcc"}) List<String> parameters,
            @DefaultValue("4") int downloadThreads) {
    }

    /** Recorte de la rejilla global de 0,25° que se guarda (península, Baleares, Canarias, Ceuta y Melilla). */
    public record Grid(
            @DefaultValue("44.5") double north,
            @DefaultValue("26.5") double south,
            @DefaultValue("-19.5") double west,
            @DefaultValue("5.0") double east) {
    }

    public record Ingest(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("10m") Duration pollInterval,
            @DefaultValue("2") int keepRuns) {
    }

    public record Cors(@DefaultValue({"http://localhost:5173"}) List<String> allowedOrigins) {
    }
}
