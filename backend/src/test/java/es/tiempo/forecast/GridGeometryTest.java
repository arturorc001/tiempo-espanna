package es.tiempo.forecast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.data.Offset.offset;

import org.junit.jupiter.api.Test;

class GridGeometryTest {

    private final GridGeometry grid = GridGeometry.of(44.5, 26.5, -19.5, 5.0, 0.25);

    @Test
    void dimensionsMatchCropBox() {
        assertThat(grid.ni()).isEqualTo(99);
        assertThat(grid.nj()).isEqualTo(73);
        assertThat(grid.size()).isEqualTo(99 * 73);
    }

    @Test
    void containsOnlyPointsInsideTheBox() {
        assertThat(grid.contains(40.4, -3.7)).isTrue();
        assertThat(grid.contains(28.1, -15.4)).isTrue();
        assertThat(grid.contains(45.0, 0)).isFalse();
        assertThat(grid.contains(40, 10)).isFalse();
    }

    @Test
    void bilinearReproducesALinearField() {
        final float[] a = new float[grid.size()];
        for (int j = 0; j < grid.nj(); j++) {
            for (int i = 0; i < grid.ni(); i++) {
                a[j * grid.ni() + i] = (float) (10 * (44.5 - j * 0.25) + (-19.5 + i * 0.25));
            }
        }
        assertThat(grid.bilinear(a, 40.0, -4.0)).isCloseTo(10 * 40.0 - 4.0, offset(1e-3));
        assertThat(grid.bilinear(a, 37.1234, -3.5678)).isCloseTo(10 * 37.1234 - 3.5678, offset(1e-3));
    }

    @Test
    void bilinearAtCellCenterIsMeanOfFourCorners() {
        final float[] a = new float[grid.size()];
        a[0] = 0;
        a[1] = 4;
        a[grid.ni()] = 8;
        a[grid.ni() + 1] = 12;
        assertThat(grid.bilinear(a, 44.5 - 0.125, -19.5 + 0.125)).isCloseTo(6.0, offset(1e-6));
    }

    private static es.tiempo.grib.Grib2Field field(int scanMode) {
        final float[] v = new float[100 * 74];
        for (int r = 0; r < 74; r++) {
            for (int c = 0; c < 100; c++) {
                v[r * 100 + c] = r * 1000 + c;
            }
        }
        return new es.tiempo.grib.Grib2Field(100, 74, 45, -20, 26.75, 4.75, 0.25, 0.25, scanMode, v);
    }

    @Test
    void cropPicksTheRightCells() {
        final GridGeometry small = GridGeometry.of(44.5, 44.0, -19.5, -19.0, 0.25);
        final float[] out = small.crop(field(0));
        assertThat(out).hasSize(9);
        assertThat(out[0]).isEqualTo(2 * 1000 + 2);
        assertThat(out[2]).isEqualTo(2 * 1000 + 4);
        assertThat(out[8]).isEqualTo(4 * 1000 + 4);
    }

    @Test
    void cropRejectsUnsupportedScanMode() {
        assertThatThrownBy(() -> grid.crop(field(64))).isInstanceOf(IllegalArgumentException.class);
    }
}
