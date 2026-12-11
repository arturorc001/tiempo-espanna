package es.tiempo.forecast;

import es.tiempo.grib.Grib2Field;

/** Rejilla regular recortada (norte→sur, oeste→este) con paso de 0,25°. */
public record GridGeometry(double north, double west, double step, int ni, int nj) {

    public static GridGeometry of(double north, double south, double west, double east, double step) {
        final int ni = (int) Math.round((east - west) / step) + 1;
        final int nj = (int) Math.round((north - south) / step) + 1;
        return new GridGeometry(north, west, step, ni, nj);
    }

    public int size() {
        return ni * nj;
    }

    /** Extrae de un campo global el recorte correspondiente a esta rejilla. */
    public float[] crop(Grib2Field f) {
        if (f.scanMode() != 0) {
            throw new IllegalArgumentException("Modo de escaneo no soportado: " + f.scanMode());
        }
        final float[] out = new float[size()];
        for (int j = 0; j < nj; j++) {
            final double lat = north - j * step;
            final int row = (int) Math.round((f.lat1() - lat) / f.dj());
            for (int i = 0; i < ni; i++) {
                final double lon = west + i * step;
                final double rel = ((lon - f.lon1()) % 360 + 360) % 360;
                final int col = (int) Math.round(rel / f.di()) % f.ni();
                out[j * ni + i] = f.values()[row * f.ni() + col];
            }
        }
        return out;
    }

    public boolean contains(double lat, double lon) {
        return lat <= north && lat >= north - (nj - 1) * step && lon >= west && lon <= west + (ni - 1) * step;
    }

    /** Interpolación bilineal en (lat, lon). */
    public double bilinear(float[] a, double lat, double lon) {
        final double fy = (north - lat) / step;
        final double fx = (lon - west) / step;
        final int j0 = Math.max(0, Math.min(nj - 2, (int) Math.floor(fy)));
        final int i0 = Math.max(0, Math.min(ni - 2, (int) Math.floor(fx)));
        final double ty = Math.max(0, Math.min(1, fy - j0));
        final double tx = Math.max(0, Math.min(1, fx - i0));
        final double v00 = a[j0 * ni + i0];
        final double v01 = a[j0 * ni + i0 + 1];
        final double v10 = a[(j0 + 1) * ni + i0];
        final double v11 = a[(j0 + 1) * ni + i0 + 1];
        return (v00 * (1 - tx) + v01 * tx) * (1 - ty) + (v10 * (1 - tx) + v11 * tx) * ty;
    }
}
