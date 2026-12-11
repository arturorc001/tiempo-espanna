package es.tiempo.grib;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class Grib2ReaderTest {

    @ParameterizedTest
    @ValueSource(strings = {"tp", "lcc"})
    void decodificaCcsdsIgualQueEccodes(String name) throws IOException {
        final byte[] msg = getClass().getResourceAsStream("/" + name + ".grib2").readAllBytes();
        final List<String> ref = new String(getClass().getResourceAsStream("/" + name + ".ref.csv").readAllBytes(),
                StandardCharsets.UTF_8).lines().toList();

        final Grib2Field f = Grib2Reader.read(msg);
        assertEquals(1440, f.ni());
        assertEquals(721, f.nj());
        assertEquals(180.0, f.lon1(), 1e-9);

        final String[] head = ref.get(0).split(",");
        double sum = 0, min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (float v : f.values()) {
            sum += v;
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        final double tol = Math.max(1e-6, Math.abs(Double.parseDouble(head[2]) - Double.parseDouble(head[1])) * 1e-6);
        assertEquals(Double.parseDouble(head[1]), min, tol);
        assertEquals(Double.parseDouble(head[2]), max, tol);
        assertEquals(Double.parseDouble(head[0]), sum, Math.abs(Double.parseDouble(head[0])) * 1e-5 + 1e-3);

        for (String line : ref.subList(1, ref.size())) {
            final String[] c = line.split(",");
            assertEquals(Double.parseDouble(c[1]), f.values()[Integer.parseInt(c[0])], tol, "idx " + c[0]);
        }
    }
}
