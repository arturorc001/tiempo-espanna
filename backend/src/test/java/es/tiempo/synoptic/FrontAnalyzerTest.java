package es.tiempo.synoptic;

import static org.assertj.core.api.Assertions.assertThat;

import es.tiempo.forecast.GridGeometry;
import java.util.List;
import org.junit.jupiter.api.Test;

class FrontAnalyzerTest {

    private static final GridGeometry G = GridGeometry.of(72, 20, -65, 50, 0.5);

    interface Field {
        double at(double lat, double lon);
    }

    private static double[] build(Field f) {
        final double[] a = new double[G.size()];
        for (int j = 0; j < G.nj(); j++) {
            for (int i = 0; i < G.ni(); i++) {
                a[j * G.ni() + i] = f.at(G.north() - j * G.step(), G.west() + i * G.step());
            }
        }
        return a;
    }

    private static float[] buildF(Field f) {
        final double[] a = build(f);
        final float[] o = new float[a.length];
        for (int k = 0; k < a.length; k++) {
            o[k] = (float) a[k];
        }
        return o;
    }

    private static double[] thermal() {
        return build((lat, lon) -> 10 - 8 * Math.tanh((lat - 45.2) / 2));
    }

    private static List<FrontAnalyzer.Front> run(float u, float v) {
        return FrontAnalyzer.fronts(G, thermal(), buildF((a, b) -> u), buildF((a, b) -> v));
    }

    @Test
    void southwardWindMakesColdFrontMovingSouth() {
        final var fronts = run(0, -8);
        assertThat(fronts).hasSize(1);
        final var f = fronts.get(0);
        assertThat(f.type()).isEqualTo("cold");
        final double meanLat = f.points().stream().mapToDouble(p -> p[1]).average().orElseThrow();
        assertThat(meanLat).isBetween(44.0, 46.5);
        // El frente avanza hacia el sur, que debe quedar a la izquierda: se recorre de este a oeste.
        assertThat(f.points().get(0)[0]).isGreaterThan(f.points().get(f.points().size() - 1)[0]);
    }

    @Test
    void northwardWindMakesWarmFrontMovingNorth() {
        final var fronts = run(0, 8);
        assertThat(fronts).hasSize(1);
        final var f = fronts.get(0);
        assertThat(f.type()).isEqualTo("warm");
        // Avanza hacia el norte (izquierda del recorrido) => de oeste a este.
        assertThat(f.points().get(0)[0]).isLessThan(f.points().get(f.points().size() - 1)[0]);
    }

    @Test
    void calmWindMakesStationaryFront() {
        final var fronts = run(0, 0);
        assertThat(fronts).hasSize(1);
        assertThat(fronts.get(0).type()).isEqualTo("stationary");
    }

    @Test
    void uniformAirHasNoFronts() {
        assertThat(FrontAnalyzer.fronts(G, build((a, b) -> 5), buildF((a, b) -> 0), buildF((a, b) -> 0))).isEmpty();
    }

    @Test
    void findsLowAndHighWithTheirPressure() {
        final float[] msl = buildF((lat, lon) -> 101300
                - 3000 * Math.exp(-(sq(lat - 55) + sq((lon + 20) * 0.6)) / 50)
                + 2500 * Math.exp(-(sq(lat - 38) + sq((lon - 20) * 0.8)) / 50));
        final var centers = FrontAnalyzer.centers(G, msl);
        assertThat(centers).hasSize(2);
        final var low = centers.stream().filter(c -> c.type().equals("B")).findFirst().orElseThrow();
        final var high = centers.stream().filter(c -> c.type().equals("A")).findFirst().orElseThrow();
        assertThat(low.hPa()).isBetween(980, 985);
        assertThat(low.lat()).isBetween(54.0, 56.0);
        assertThat(high.hPa()).isBetween(1036, 1040);
    }

    @Test
    void wetBulbIsBelowDryBulbAndEqualAtSaturation() {
        assertThat(FrontAnalyzer.wetBulb(20, 50)).isLessThan(20);
        assertThat(FrontAnalyzer.wetBulb(10, 99)).isBetween(9.0, 10.0);
    }

    private static double sq(double x) {
        return x * x;
    }
}
