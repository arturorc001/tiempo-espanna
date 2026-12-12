package es.tiempo.forecast;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** Respuesta de previsión para un municipio. Unidades: °C, mm, km/h, grados meteorológicos. */
public record ForecastResult(
        MunicipalityInfo municipality,
        RunInfo run,
        int requestedDays,
        List<String> warnings,
        List<Day> days) {

    public record MunicipalityInfo(String ine, String name, String provinceCode, String province, String timeZone,
                                   double lat, double lon, double altitude, double modelAltitude,
                                   double temperatureAdjustment) {
    }

    public record RunInfo(Instant runTime, int maxStepHours, int hourlyStepLimit) {
    }

    public record Day(LocalDate date, boolean lowResolution, double tempMin, double tempMax,
                      double precipTotalMm, double snowTotalMm, List<Hour> hours) {
    }

    /**
     * Valores de una hora local. {@code precipMm} es lo acumulado en la hora que empieza a {@code time};
     * {@code snowFraction} es la parte de esa precipitación que cae como nieve (0–1).
     * {@code t850}/{@code t500} (°C), {@code z500} (gpm) y {@code z500Anomaly} (gpm, respecto a una climatología
     * simplificada) son nulos si la pasada cargada no incluye niveles de presión.
     */
    public record Hour(OffsetDateTime time, int hour, int stepResolutionHours,
                       double temperature, int fogProbability,
                       double precipMm, double snowMm, double snowFraction, String precipType,
                       int cloudCover, String sky, String skyLabel,
                       double windSpeedKmh, int windDirection, String windSector,
                       Double t850, Double t500, Double z500, Double z500Anomaly) {
    }
}
