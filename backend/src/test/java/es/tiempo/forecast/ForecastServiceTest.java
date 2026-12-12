package es.tiempo.forecast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.data.Offset.offset;

import es.tiempo.forecast.ForecastResult.Day;
import es.tiempo.forecast.ForecastResult.Hour;
import es.tiempo.geo.Municipality;
import es.tiempo.geo.Province;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;

/** Pruebas con una pasada sintética (campos uniformes) para verificar la lógica de derivación. */
class ForecastServiceTest {

    private static final GridGeometry GRID = GridGeometry.of(44.5, 26.5, -19.5, 5.0, 0.25);
    private static final Instant RUN = Instant.parse("2026-12-11T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-11T10:00:00Z"), ZoneOffset.UTC);
    private static final Province MADRID = new Province("28", "Madrid", ZoneId.of("Europe/Madrid"));
    private static final Province CANARIAS = new Province("38", "S.C. Tenerife", ZoneId.of("Atlantic/Canary"));

    /** Valores por paso (h) de cada parámetro; los no indicados valen 0. */
    private static final class Builder {
        final Map<String, IntToDoubleFunction> f = new HashMap<>();
        double orographyM = 0;
        boolean upper;

        Builder set(String p, IntToDoubleFunction fn) {
            f.put(p, fn);
            return this;
        }

        Builder constant(String p, double v) {
            return set(p, s -> v);
        }

        ForecastDataset build() {
            final List<Integer> steps = new ArrayList<>();
            for (int s = 0; s <= 144; s += 3) {
                steps.add(s);
            }
            for (int s = 150; s <= 192; s += 6) {
                steps.add(s);
            }
            final Map<String, Map<Integer, float[]>> fields = new HashMap<>();
            for (String p : List.of("2t", "2d", "10u", "10v", "tp", "sf", "tcc", "lcc")) {
                final Map<Integer, float[]> byStep = new HashMap<>();
                final IntToDoubleFunction fn = f.getOrDefault(p, s -> p.startsWith("2") ? 280 : 0);
                for (int s : steps) {
                    final float[] a = new float[GRID.size()];
                    java.util.Arrays.fill(a, (float) fn.applyAsDouble(s));
                    byStep.put(s, a);
                }
                fields.put(p, byStep);
            }
            if (upper) {
                for (String p : List.of("t850", "t500", "gh500")) {
                    final Map<Integer, float[]> byStep = new HashMap<>();
                    final double v = f.getOrDefault(p, s -> "t850".equals(p) ? 283.15 : "t500".equals(p) ? 253.15 : 5700).applyAsDouble(0);
                    for (int s : steps) {
                        final float[] a = new float[GRID.size()];
                        java.util.Arrays.fill(a, (float) v);
                        byStep.put(s, a);
                    }
                    fields.put(p, byStep);
                }
            }
            final float[] z = new float[GRID.size()];
            java.util.Arrays.fill(z, (float) (orographyM * 9.80665));
            return new ForecastDataset(RUN, GRID, steps, fields, z);
        }
    }

    private static ForecastService service(ForecastDataset ds) {
        final DatasetHolder h = new DatasetHolder();
        if (ds != null) {
            h.set(ds);
        }
        return new ForecastService(h, CLOCK);
    }

    private static Municipality muni(double alt) {
        return new Municipality("28079", "Madrid", "28", 40.4, -3.7, alt);
    }

    @Test
    void upperAirSeriesAreConvertedAndAnomalyUsesClimatology() {
        final Builder b = new Builder();
        b.upper = true;
        final Hour h = service(b.build()).forecast(muni(0), MADRID, 1).days().get(0).hours().get(3);
        assertThat(h.t850()).isCloseTo(10.0, offset(0.11));
        assertThat(h.t500()).isCloseTo(-20.0, offset(0.11));
        assertThat(h.z500()).isCloseTo(5700.0, offset(0.5));
        // diciembre a 40 °N: climatología ~5590 gpm
        assertThat(h.z500Anomaly()).isBetween(60.0, 160.0);
    }

    @Test
    void upperAirIsNullWhenRunHasNoPressureLevels() {
        final Hour h = service(new Builder().build()).forecast(muni(0), MADRID, 1).days().get(0).hours().get(0);
        assertThat(h.t850()).isNull();
        assertThat(h.z500Anomaly()).isNull();
    }

    @Test
    void notReadyWithoutDatasetThrows() {
        final ForecastService s = service(null);
        assertThat(s.isReady()).isFalse();
        assertThatThrownBy(() -> s.forecast(muni(600), MADRID, 1)).isInstanceOf(DataNotReadyException.class);
    }

    @Test
    void municipalityOutsideGridIsRejected() {
        final Municipality far = new Municipality("00001", "Lejos", "28", 50, 20, 0);
        assertThatThrownBy(() -> service(new Builder().build()).forecast(far, MADRID, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void firstDayStartsWhenTheRunStartsAndLaterDaysHave24Hours() {
        final ForecastResult r = service(new Builder().build()).forecast(muni(0), MADRID, 7);
        assertThat(r.days()).hasSize(7);
        assertThat(r.days().get(0).date()).isEqualTo(LocalDate.of(2026, 12, 11));
        // la pasada 00Z arranca a la 01:00 hora local y el último paso útil recorta el día 7
        assertThat(r.days().get(0).hours()).hasSize(23);
        assertThat(r.days().get(0).hours().get(0).hour()).isEqualTo(1);
        assertThat(r.days().get(1).hours()).hasSize(24);
        r.days().forEach(d -> {
            for (int i = 1; i < d.hours().size(); i++) {
                assertThat(d.hours().get(i).hour()).isEqualTo(d.hours().get(i - 1).hour() + 1);
            }
        });
    }

    @Test
    void lowResolutionFlagAndWarningOnlyAppearBeyond144Hours() {
        final ForecastService s = service(new Builder().build());
        final ForecastResult five = s.forecast(muni(0), MADRID, 5);
        assertThat(five.days()).noneMatch(Day::lowResolution);
        assertThat(five.warnings()).isEmpty();

        final ForecastResult seven = s.forecast(muni(0), MADRID, 7);
        assertThat(seven.days().get(6).lowResolution()).isTrue();
        assertThat(seven.warnings()).hasSize(1);
        assertThat(seven.days().get(6).hours()).filteredOn(h -> h.hour() >= 1).allMatch(h -> h.stepResolutionHours() == 6);
        assertThat(seven.days().get(0).hours()).allMatch(h -> h.stepResolutionHours() == 3);
    }

    @Test
    void daysAreCountedInTheMunicipalityTimeZone() {
        final ForecastResult r = service(new Builder().build()).forecast(
                new Municipality("38038", "Santa Cruz", "38", 28.46, -16.25, 0), CANARIAS, 2);
        // 00Z = 00:00 en Canarias en diciembre: el primer día tiene 24 h desde la hora 0
        assertThat(r.days().get(0).hours().get(0).hour()).isZero();
        assertThat(r.days().get(0).hours()).hasSize(24);
    }

    @Test
    void temperatureIsCorrectedByAltitudeWithStandardLapseRate() {
        final Builder b = new Builder().constant("2t", 280).constant("2d", 275);
        final ForecastService s = service(b.build());
        final ForecastResult low = s.forecast(muni(0), MADRID, 1);
        final ForecastResult high = s.forecast(muni(1000), MADRID, 1);

        final double base = 280 - 273.15;
        assertThat(low.days().get(0).hours().get(5).temperature()).isCloseTo(base, offset(0.11));
        assertThat(high.days().get(0).hours().get(5).temperature()).isCloseTo(base - 6.5, offset(0.11));
        assertThat(high.municipality().temperatureAdjustment()).isEqualTo(-6.5);
        assertThat(high.municipality().modelAltitude()).isEqualTo(0.0);
    }

    @Test
    void modelAltitudeComesFromOrographyAndMunicipalityAtSameHeightHasNoAdjustment() {
        final Builder b = new Builder();
        b.orographyM = 700;
        final ForecastResult r = service(b.build()).forecast(muni(700), MADRID, 1);
        assertThat(r.municipality().modelAltitude()).isCloseTo(700, offset(0.1));
        assertThat(r.municipality().temperatureAdjustment()).isCloseTo(0, offset(0.1));
    }

    @Test
    void rainAndSnowAreClassifiedFromTemperatureAndAccumulations() {
        // 0,1 mm/h constantes
        final Builder rain = new Builder().constant("2t", 282).set("tp", s -> s * 0.0001);
        final Hour r = service(rain.build()).forecast(muni(0), MADRID, 1).days().get(0).hours().get(5);
        assertThat(r.precipType()).isEqualTo("rain");
        assertThat(r.precipMm()).isCloseTo(0.1, offset(0.011));
        assertThat(r.snowMm()).isZero();

        final Builder snow = new Builder().constant("2t", 268).set("tp", s -> s * 0.0001).set("sf", s -> s * 0.0001);
        final ForecastResult sr = service(snow.build()).forecast(muni(0), MADRID, 1);
        final Hour sh = sr.days().get(0).hours().get(5);
        assertThat(sh.precipType()).isEqualTo("snow");
        assertThat(sh.snowFraction()).isCloseTo(1.0, offset(0.01));
        assertThat(sr.days().get(0).snowTotalMm()).isCloseTo(sr.days().get(0).precipTotalMm(), offset(0.2));
    }

    @Test
    void mountainMunicipalityUsesTemperatureToDecideSnowWhenModelSaysRain() {
        // el modelo (valle, 0 m) dice lluvia con 2 °C; el pueblo a 1500 m queda a -7,75 °C: debe nevar
        final Builder b = new Builder().constant("2t", 275.15).set("tp", s -> s * 0.0001);
        final Hour h = service(b.build()).forecast(muni(1500), MADRID, 1).days().get(0).hours().get(5);
        assertThat(h.temperature()).isLessThan(-5);
        assertThat(h.precipType()).isEqualTo("snow");
    }

    @Test
    void dailyPrecipitationTotalIsTheSumOfItsHours() {
        final Builder b = new Builder().set("tp", s -> s * 0.0002);
        final Day d = service(b.build()).forecast(muni(0), MADRID, 2).days().get(1);
        final double sum = d.hours().stream().mapToDouble(Hour::precipMm).sum();
        assertThat(d.precipTotalMm()).isCloseTo(sum, offset(0.15));
        assertThat(d.precipTotalMm()).isCloseTo(4.8, offset(0.3));
    }

    @Test
    void dryHoursReportNoPrecipitation() {
        final Hour h = service(new Builder().build()).forecast(muni(0), MADRID, 1).days().get(0).hours().get(3);
        assertThat(h.precipType()).isEqualTo("none");
        assertThat(h.precipMm()).isZero();
    }

    @Test
    void skyIsClassifiedFromTotalCloudCover() {
        assertThat(skyFor(0.10)).isEqualTo("CLEAR");
        assertThat(skyFor(0.50)).isEqualTo("PARTLY_CLOUDY");
        assertThat(skyFor(0.90)).isEqualTo("OVERCAST");
    }

    private static String skyFor(double tcc) {
        return service(new Builder().constant("tcc", tcc).build()).forecast(muni(0), MADRID, 1)
                .days().get(0).hours().get(2).sky();
    }

    @Test
    void windDirectionIsTheDirectionItComesFrom() {
        assertThat(windFor(0, -5)).containsExactly(0, 18);     // viento hacia el sur = del norte
        assertThat(windFor(-5, 0)).containsExactly(90, 18);    // hacia el oeste = del este
        assertThat(windFor(0, 5)).containsExactly(180, 18);    // del sur
        assertThat(windFor(5, 0)).containsExactly(270, 18);    // del oeste
        assertThat(windFor(-5, -5)[0]).isEqualTo(45);          // del noreste
    }

    private static int[] windFor(double u, double v) {
        final Hour h = service(new Builder().constant("10u", u).constant("10v", v).build())
                .forecast(muni(0), MADRID, 1).days().get(0).hours().get(2);
        return new int[] {h.windDirection(), (int) Math.round(h.windSpeedKmh())};
    }

    @Test
    void windSectorsMatchTheEightCompassPoints() {
        final Map<String, double[]> cases = Map.of(
                "N", new double[] {0, -5}, "E", new double[] {-5, 0}, "S", new double[] {0, 5},
                "W", new double[] {5, 0}, "NE", new double[] {-5, -5}, "SE", new double[] {-5, 5},
                "SW", new double[] {5, 5}, "NW", new double[] {5, -5});
        cases.forEach((sector, uv) -> assertThat(
                service(new Builder().constant("10u", uv[0]).constant("10v", uv[1]).build())
                        .forecast(muni(0), MADRID, 1).days().get(0).hours().get(2).windSector())
                .as(sector).isEqualTo(sector));
    }

    @Test
    void fogHeuristicBehavesPhysically() {
        // saturado, calma, nubes bajas, de noche -> alta
        assertThat(ForecastService.fogProbability(5, 5, 0.5, 0.8, 0, 3)).isGreaterThan(70);
        // aire seco -> nula
        assertThat(ForecastService.fogProbability(15, 0, 0.5, 0.8, 0, 3)).isZero();
        // el viento fuerte la reduce
        assertThat(ForecastService.fogProbability(5, 5, 10, 0.8, 0, 3))
                .isLessThan(ForecastService.fogProbability(5, 5, 0.5, 0.8, 0, 3));
        // la lluvia la reduce y el mediodía también
        assertThat(ForecastService.fogProbability(5, 5, 0.5, 0.8, 3, 3))
                .isLessThan(ForecastService.fogProbability(5, 5, 0.5, 0.8, 0, 3));
        assertThat(ForecastService.fogProbability(5, 5, 0.5, 0.8, 0, 13))
                .isLessThan(ForecastService.fogProbability(5, 5, 0.5, 0.8, 0, 3));
        // siempre en 0..100 y con techo
        assertThat(ForecastService.fogProbability(5, 5, 0, 1, 0, 3)).isBetween(0, 95);
    }

    @Test
    void allHourlyValuesStayInValidRanges() {
        final Builder b = new Builder()
                .set("2t", s -> 278 + 6 * Math.sin(s / 24.0 * 2 * Math.PI))
                .set("2d", s -> 274)
                .set("tp", s -> s * 0.00005).set("sf", s -> s * 0.00001)
                .constant("tcc", 0.6).constant("lcc", 0.3)
                .constant("10u", 3).constant("10v", -2);
        final ForecastResult r = service(b.build()).forecast(muni(300), MADRID, 7);
        for (Day d : r.days()) {
            assertThat(d.tempMin()).isLessThanOrEqualTo(d.tempMax());
            for (Hour h : d.hours()) {
                assertThat(h.fogProbability()).isBetween(0, 100);
                assertThat(h.cloudCover()).isBetween(0, 100);
                assertThat(h.snowFraction()).isBetween(0.0, 1.0);
                assertThat(h.precipMm()).isGreaterThanOrEqualTo(0);
                assertThat(h.snowMm()).isLessThanOrEqualTo(h.precipMm() + 0.01);
                assertThat(h.windDirection()).isBetween(0, 359);
                assertThat(h.windSpeedKmh()).isGreaterThanOrEqualTo(0);
            }
        }
    }
}
