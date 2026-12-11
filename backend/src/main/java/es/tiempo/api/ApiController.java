package es.tiempo.api;

import es.tiempo.forecast.DatasetHolder;
import es.tiempo.forecast.ForecastResult;
import es.tiempo.forecast.ForecastService;
import es.tiempo.forecast.OverviewService;
import es.tiempo.geo.GeoService;
import es.tiempo.geo.Municipality;
import es.tiempo.geo.Province;
import es.tiempo.synoptic.SynopticService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
@Validated
public class ApiController {

    public record ProvinceDto(String code, String name) {
    }

    public record MunicipalityDto(String ine, String name, double lat, double lon, double altitude) {
    }

    public record StatusDto(boolean ready, Instant runTime, Integer maxStepHours) {
    }

    private final GeoService geo;
    private final ForecastService forecasts;
    private final DatasetHolder holder;
    private final OverviewService overview;
    private final SynopticService synoptic;

    public ApiController(GeoService geo, ForecastService forecasts, DatasetHolder holder, OverviewService overview,
                         SynopticService synoptic) {
        this.synoptic = synoptic;
        this.overview = overview;
        this.geo = geo;
        this.forecasts = forecasts;
        this.holder = holder;
    }

    @GetMapping("/status")
    public StatusDto status() {
        return holder.get().map(d -> new StatusDto(true, d.runTime(), d.maxStep()))
                .orElse(new StatusDto(false, null, null));
    }

    @GetMapping("/overview")
    public List<OverviewService.ProvinceOverview> overview() {
        return overview.overview();
    }

    @GetMapping("/synoptic")
    public SynopticService.Chart synoptic(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return synoptic.chart(date);
    }

    @GetMapping("/provinces")
    public List<ProvinceDto> provinces() {
        return geo.provinces().stream().map(p -> new ProvinceDto(p.code(), p.name())).toList();
    }

    @GetMapping("/provinces/{code}/municipalities")
    public List<MunicipalityDto> municipalities(@PathVariable String code,
                                                @RequestParam(required = false) String q,
                                                @RequestParam(defaultValue = "20") @Min(1) @Max(200) int limit) {
        geo.province(code).orElseThrow(() -> notFound("Provincia desconocida: " + code));
        return geo.search(code, q, limit).stream()
                .map(m -> new MunicipalityDto(m.ine(), m.name(), m.lat(), m.lon(), m.altitude())).toList();
    }

    @GetMapping("/municipalities/{ine}/forecast")
    public ForecastResult forecast(@PathVariable String ine,
                                   @RequestParam(defaultValue = "3") @Min(1) @Max(7) int days) {
        final Municipality m = geo.municipality(ine).orElseThrow(() -> notFound("Municipio desconocido: " + ine));
        final Province p = geo.province(m.provinceCode()).orElseThrow();
        return forecasts.forecast(m, p, days);
    }

    private static ResponseStatusException notFound(String msg) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, msg);
    }
}
