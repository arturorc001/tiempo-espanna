package es.tiempo.forecast;

import es.tiempo.forecast.ForecastResult.Day;
import es.tiempo.forecast.ForecastResult.Hour;
import es.tiempo.forecast.ForecastResult.MunicipalityInfo;
import es.tiempo.forecast.ForecastResult.RunInfo;
import es.tiempo.geo.Municipality;
import es.tiempo.geo.Province;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Convierte los campos de rejilla de IFS en series horarias para un municipio:
 * interpolación bilineal en el espacio, corrección de temperatura por altitud (gradiente adiabático
 * estándar respecto a la orografía del modelo) e interpolación temporal a paso horario.
 */
@Service
public class ForecastService {

    public static final int HOURLY_STEP_LIMIT = 144;
    private static final double G = 9.80665;
    private static final double TEMP_LAPSE = 0.0065;
    private static final double DEW_LAPSE = 0.002;
    private static final String[] SECTORS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    private final DatasetHolder holder;
    private final Clock clock;

    public ForecastService(DatasetHolder holder, Clock clock) {
        this.holder = holder;
        this.clock = clock;
    }

    public boolean isReady() {
        return holder.get().isPresent();
    }

    public ForecastResult forecast(Municipality m, Province province, int days) {
        final ForecastDataset ds = holder.get().orElseThrow(DataNotReadyException::new);
        final GridGeometry grid = ds.grid();
        if (!grid.contains(m.lat(), m.lon())) {
            throw new IllegalArgumentException("Municipio fuera de la rejilla almacenada: " + m.name());
        }

        final double modelAlt = grid.bilinear(ds.orography(), m.lat(), m.lon()) / G;
        final double dz = m.altitude() - modelAlt;
        final Series s = buildSeries(ds, m, dz);

        final List<Day> result = new ArrayList<>();
        final LocalDate today = LocalDate.now(clock.withZone(province.zone()));
        final long runEpoch = ds.runTime().getEpochSecond();
        final int maxStep = ds.maxStep();
        boolean anyLow = false;

        for (int d = 0; d < days; d++) {
            final LocalDate date = today.plusDays(d);
            final ZonedDateTime end = date.plusDays(1).atStartOfDay(province.zone());
            final List<Hour> hours = new ArrayList<>();
            boolean low = false;
            double tMin = Double.MAX_VALUE, tMax = -Double.MAX_VALUE, precip = 0, snow = 0;

            for (ZonedDateTime z = date.atStartOfDay(province.zone()); z.isBefore(end); z = z.plusHours(1)) {
                final double h = (z.toInstant().getEpochSecond() - runEpoch) / 3600.0;
                if (h < 0 || h + 1 > maxStep) {
                    continue;
                }
                final Hour hour = hourAt(s, h, z, dz);
                low |= h >= HOURLY_STEP_LIMIT;
                hours.add(hour);
                tMin = Math.min(tMin, hour.temperature());
                tMax = Math.max(tMax, hour.temperature());
                precip += hour.precipMm();
                snow += hour.snowMm();
            }
            if (!hours.isEmpty()) {
                anyLow |= low;
                result.add(new Day(date, low, round1(tMin), round1(tMax), round1(precip), round1(snow), hours));
            }
        }

        final List<String> warnings = new ArrayList<>();
        if (anyLow) {
            warnings.add(("A partir de %d h desde la pasada el modelo solo ofrece datos cada 6 h y la incertidumbre "
                    + "es mayor: los valores horarios de esos días son una interpolación orientativa.")
                    .formatted(HOURLY_STEP_LIMIT));
        }
        return new ForecastResult(
                new MunicipalityInfo(m.ine(), m.name(), province.code(), province.name(), province.zone().getId(),
                        m.lat(), m.lon(), m.altitude(), round1(modelAlt), round1(-TEMP_LAPSE * dz)),
                new RunInfo(ds.runTime(), maxStep, HOURLY_STEP_LIMIT),
                days, warnings, result);
    }

    private Hour hourAt(Series s, double h, ZonedDateTime z, double dz) {
        final double t = hermite(s.steps, s.t, h);
        final double td = Math.min(hermite(s.steps, s.td, h), t);
        final double u = linear(s.steps, s.u, h);
        final double v = linear(s.steps, s.v, h);
        final double tcc = clamp01(linear(s.steps, s.tcc, h));
        final double lcc = clamp01(linear(s.steps, s.lcc, h));

        final int k = interval(s.steps, h);
        final int span = s.steps[k + 1] - s.steps[k];
        final double dTp = Math.max(0, s.tp[k + 1] - s.tp[k]);
        final double dSf = Math.max(0, s.sf[k + 1] - s.sf[k]);
        final double precip = dTp / span;

        double snowFraction = 0;
        if (precip >= 0.05) {
            final double byTemp = clamp01((2.5 - t) / 2.5);
            if (dTp > 0.01) {
                final double model = clamp01(dSf / dTp);
                final double w = Math.min(1, Math.abs(dz) / 300.0);
                snowFraction = (1 - w) * model + w * byTemp;
            } else {
                snowFraction = byTemp;
            }
        }
        final double snowMm = precip * snowFraction;
        final String precipType = precip < 0.05 ? "none" : snowFraction >= 0.7 ? "snow" : snowFraction <= 0.3 ? "rain" : "sleet";

        final double windMs = Math.hypot(u, v);
        final int dir = (int) Math.round((270 - Math.toDegrees(Math.atan2(v, u)) + 360) % 360) % 360;
        final String sector = SECTORS[(int) Math.round(dir / 45.0) % 8];

        final int cloud = (int) Math.round(tcc * 100);
        final String sky = cloud < 25 ? "CLEAR" : cloud < 70 ? "PARTLY_CLOUDY" : "OVERCAST";
        final String skyLabel = switch (sky) {
            case "CLEAR" -> "Despejado";
            case "PARTLY_CLOUDY" -> "Claros y nubes";
            default -> "Cubierto";
        };

        return new Hour(z.toOffsetDateTime(), z.getHour(), s.steps[k + 1] - s.steps[k],
                round1(t), fogProbability(t, td, windMs, lcc, precip, z.getHour()),
                round2(precip), round2(snowMm), round2(snowFraction), precipType,
                cloud, sky, skyLabel,
                round1(windMs * 3.6), dir, sector,
                upper(s.t850, s, h, true), upper(s.t500, s, h, true), upper(s.z500, s, h, false),
                upper(s.z500a, s, h, false));
    }

    /**
     * Índice heurístico (0–100) de niebla: IFS no ofrece visibilidad, así que se estima a partir de
     * la saturación cercana a la superficie (T–Td), viento flojo, nubosidad baja y hora del día.
     * No es una probabilidad estadística calibrada.
     */
    static int fogProbability(double t, double td, double windMs, double lcc, double precipMm, int localHour) {
        final double saturation = clamp01((2.5 - (t - td)) / 2.5);
        final double calm = clamp01((7 - windMs) / 6);
        final double lowCloud = 0.6 + 0.4 * lcc;
        final double rain = 1 - 0.5 * clamp01(precipMm / 3);
        final double diurnal = (localHour >= 22 || localHour <= 9) ? 1.0
                : (localHour <= 11 || localHour >= 19) ? 0.85 : 0.7;
        final double p = saturation * (0.35 + 0.65 * calm) * lowCloud * rain * diurnal;
        return (int) Math.round(Math.min(0.95, p) * 100);
    }

    private Series buildSeries(ForecastDataset ds, Municipality m, double dz) {
        final GridGeometry g = ds.grid();
        final int n = ds.steps().size();
        final Series s = new Series(n);
        for (int i = 0; i < n; i++) {
            final int step = ds.steps().get(i);
            s.steps[i] = step;
            s.t[i] = g.bilinear(ds.field("2t", step), m.lat(), m.lon()) - 273.15 - TEMP_LAPSE * dz;
            s.td[i] = g.bilinear(ds.field("2d", step), m.lat(), m.lon()) - 273.15 - DEW_LAPSE * dz;
            s.u[i] = g.bilinear(ds.field("10u", step), m.lat(), m.lon());
            s.v[i] = g.bilinear(ds.field("10v", step), m.lat(), m.lon());
            s.tcc[i] = g.bilinear(ds.field("tcc", step), m.lat(), m.lon());
            s.lcc[i] = g.bilinear(ds.field("lcc", step), m.lat(), m.lon());
            s.tp[i] = g.bilinear(ds.field("tp", step), m.lat(), m.lon()) * 1000;
            s.sf[i] = g.bilinear(ds.field("sf", step), m.lat(), m.lon()) * 1000;
        }
        s.hasUpper = ds.steps().stream().allMatch(st -> ds.field("t850", st) != null && ds.field("t500", st) != null
                && ds.field("gh500", st) != null);
        if (s.hasUpper) {
            for (int i = 0; i < n; i++) {
                final int step = s.steps[i];
                s.t850[i] = g.bilinear(ds.field("t850", step), m.lat(), m.lon()) - 273.15;
                s.t500[i] = g.bilinear(ds.field("t500", step), m.lat(), m.lon()) - 273.15;
                s.z500[i] = g.bilinear(ds.field("gh500", step), m.lat(), m.lon());
                final Instant valid = ds.runTime().plusSeconds(step * 3600L);
                s.z500a[i] = s.z500[i] - Z500Climatology.mean(m.lat(), valid.atZone(ZoneOffset.UTC).getDayOfYear());
            }
        }
        return s;
    }

    private static Double upper(double[] y, Series s, double h, boolean smooth) {
        if (!s.hasUpper) {
            return null;
        }
        return round1(smooth ? hermite(s.steps, y, h) : linear(s.steps, y, h));
    }

    private static int interval(int[] steps, double h) {
        int k = 0;
        while (k < steps.length - 2 && steps[k + 1] <= h) {
            k++;
        }
        return k;
    }

    private static double linear(int[] steps, double[] y, double h) {
        final int k = interval(steps, h);
        final double f = (h - steps[k]) / (steps[k + 1] - steps[k]);
        return y[k] + f * (y[k + 1] - y[k]);
    }

    /** Spline cúbica de Hermite (tangentes por diferencias finitas) para curvas suaves de T y Td. */
    private static double hermite(int[] steps, double[] y, double h) {
        final int k = interval(steps, h);
        final double dt = steps[k + 1] - steps[k];
        final double f = (h - steps[k]) / dt;
        final double m0 = k > 0 ? (y[k + 1] - y[k - 1]) / (steps[k + 1] - steps[k - 1]) : (y[k + 1] - y[k]) / dt;
        final double m1 = k + 2 < steps.length ? (y[k + 2] - y[k]) / (steps[k + 2] - steps[k]) : (y[k + 1] - y[k]) / dt;
        final double f2 = f * f;
        final double f3 = f2 * f;
        return (2 * f3 - 3 * f2 + 1) * y[k] + (f3 - 2 * f2 + f) * dt * m0
                + (-2 * f3 + 3 * f2) * y[k + 1] + (f3 - f2) * dt * m1;
    }

    private static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static final class Series {
        final int[] steps;
        final double[] t, td, u, v, tcc, lcc, tp, sf, t850, t500, z500, z500a;
        boolean hasUpper;

        Series(int n) {
            steps = new int[n];
            t = new double[n];
            td = new double[n];
            u = new double[n];
            v = new double[n];
            tcc = new double[n];
            lcc = new double[n];
            tp = new double[n];
            sf = new double[n];
            t850 = new double[n];
            t500 = new double[n];
            z500 = new double[n];
            z500a = new double[n];
        }
    }
}
