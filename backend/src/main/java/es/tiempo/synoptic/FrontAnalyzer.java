package es.tiempo.synoptic;

import es.tiempo.forecast.GridGeometry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Inferencia automática de centros de presión y frentes a partir de campos del modelo.
 *
 * <p>Frentes: parámetro térmico de frente (Renard y Clarke; Hewson) sobre la temperatura del termómetro húmedo
 * a 850 hPa suavizada: se localiza el máximo del gradiente horizontal (TFP = 0) y se clasifica cada tramo por la
 * componente del viento de 850 hPa normal al frente (frío / cálido / estacionario). No hay oclusiones.
 */
public final class FrontAnalyzer {

    public record Center(String type, double lat, double lon, int hPa) {
    }

    /** {@code points} son [lon, lat]. El lado hacia el que avanza el frente queda a la izquierda del recorrido. */
    public record Front(String type, List<double[]> points) {
    }

    public record Result(List<Center> centers, List<Front> fronts) {
    }

    static final double MIN_GRADIENT = 2.0e-5; // K/m (2 K / 100 km)
    static final double MIN_LENGTH_KM = 800;
    static final double MIN_RUN_KM = 400;
    static final double ADVECTION_MS = 2.5;
    static final double GROUND_PA = 87000;
    static final double MIN_FRONT_LAT = 28;
    static final double KM_PER_DEG = 111.195;

    private FrontAnalyzer() {
    }

    public static Result analyze(GridGeometry g, float[] msl, float[] sp, float[] t850, float[] r850,
                                 float[] u850, float[] v850) {
        final double[] tau = new double[t850.length];
        for (int k = 0; k < tau.length; k++) {
            tau[k] = sp[k] < GROUND_PA ? Double.NaN : wetBulb(t850[k] - 273.15, r850[k]);
        }
        return new Result(centers(g, msl), fronts(g, tau, u850, v850));
    }

    /** Temperatura de bulbo húmedo (°C) por la aproximación de Stull (2011). */
    static double wetBulb(double tC, double rh) {
        final double r = Math.max(5, Math.min(99, rh));
        return tC * Math.atan(0.151977 * Math.sqrt(r + 8.313659)) + Math.atan(tC + r) - Math.atan(r - 1.676331)
                + 0.00391838 * Math.pow(r, 1.5) * Math.atan(0.023101 * r) - 4.686035;
    }

    // ---------------------------------------------------------------- centros de presión

    static List<Center> centers(GridGeometry g, float[] msl) {
        final int ni = g.ni();
        final int nj = g.nj();
        final double[] p = new double[msl.length];
        for (int k = 0; k < p.length; k++) {
            p[k] = msl[k] / 100.0;
        }
        final double[] s = smooth(p, ni, nj, 1);
        final int radius = 6;
        final List<double[]> cand = new ArrayList<>(); // tipo(+1 A, -1 B), j, i, amplitud
        for (int j = radius; j < nj - radius; j++) {
            for (int i = radius; i < ni - radius; i++) {
                final double c = s[j * ni + i];
                boolean max = true;
                boolean min = true;
                double ring = 0;
                int n = 0;
                for (int dj = -radius; dj <= radius; dj++) {
                    for (int di = -radius; di <= radius; di++) {
                        if (dj == 0 && di == 0) {
                            continue;
                        }
                        final double q = s[(j + dj) * ni + i + di];
                        if (q > c) {
                            max = false;
                        }
                        if (q < c) {
                            min = false;
                        }
                        if (Math.max(Math.abs(dj), Math.abs(di)) == radius) {
                            ring += q;
                            n++;
                        }
                    }
                }
                if (!max && !min) {
                    continue;
                }
                final double amp = Math.abs(c - ring / n);
                if (amp >= 3.0) {
                    cand.add(new double[] {max ? 1 : -1, j, i, amp});
                }
            }
        }
        cand.sort(Comparator.comparingDouble((double[] a) -> a[3]).reversed());
        final List<Center> out = new ArrayList<>();
        final List<double[]> kept = new ArrayList<>();
        for (double[] c : cand) {
            final double lat = g.north() - c[1] * g.step();
            final double lon = g.west() + c[2] * g.step();
            final boolean near = kept.stream().anyMatch(k -> k[0] == c[0] && distanceKm(lat, lon, k[1], k[2]) < 800);
            if (near) {
                continue;
            }
            kept.add(new double[] {c[0], lat, lon});
            out.add(new Center(c[0] > 0 ? "A" : "B", lat, lon, (int) Math.round(p[(int) c[1] * ni + (int) c[2]])));
        }
        return out;
    }

    // ---------------------------------------------------------------- frentes

    /** {@code tau}: temperatura de referencia (NaN donde no es válida); {@code u, v}: viento en m/s. */
    static List<Front> fronts(GridGeometry g, double[] tau, float[] u, float[] v) {
        final int ni = g.ni();
        final int nj = g.nj();
        final double[] ts = smooth(tau, ni, nj, 2);
        final double[][] grad = gradient(g, ts);
        final double[] gx = grad[0];
        final double[] gy = grad[1];
        final double[] mag = new double[ts.length];
        for (int k = 0; k < mag.length; k++) {
            mag[k] = Math.hypot(gx[k], gy[k]);
        }
        final double[][] gm = gradient(g, smooth(mag, ni, nj, 1));
        final double[] f = new double[ts.length];
        for (int k = 0; k < f.length; k++) {
            f[k] = mag[k] > 0 ? (gm[0][k] * gx[k] + gm[1][k] * gy[k]) / mag[k] : Double.NaN;
        }
        final double[][] gf = gradient(g, f);
        final double[] d = new double[ts.length];
        for (int k = 0; k < d.length; k++) {
            d[k] = mag[k] > 0 ? (gf[0][k] * gx[k] + gf[1][k] * gy[k]) / mag[k] : Double.NaN;
        }

        final Map<Integer, double[]> pts = new HashMap<>();
        final Map<Integer, List<Integer>> adj = new HashMap<>();
        for (int j = 0; j < nj - 1; j++) {
            final double lat = g.north() - j * g.step();
            if (lat < MIN_FRONT_LAT) {
                continue;
            }
            for (int i = 0; i < ni - 1; i++) {
                final int[] idx = {j * ni + i, j * ni + i + 1, (j + 1) * ni + i, (j + 1) * ni + i + 1};
                if (!validCell(idx, f, mag, d)) {
                    continue;
                }
                final double tl = f[idx[0]];
                final double tr = f[idx[1]];
                final double bl = f[idx[2]];
                final double br = f[idx[3]];
                final int top = key(j, i, false, ni);
                final int bottom = key(j + 1, i, false, ni);
                final int left = key(j, i, true, ni);
                final int right = key(j, i + 1, true, ni);
                final List<Integer> cross = new ArrayList<>(4);
                if ((tl >= 0) != (tr >= 0)) {
                    pts.putIfAbsent(top, new double[] {i + tl / (tl - tr), j});
                    cross.add(top);
                }
                if ((tr >= 0) != (br >= 0)) {
                    pts.putIfAbsent(right, new double[] {i + 1, j + tr / (tr - br)});
                    cross.add(right);
                }
                if ((bl >= 0) != (br >= 0)) {
                    pts.putIfAbsent(bottom, new double[] {i + bl / (bl - br), j + 1});
                    cross.add(bottom);
                }
                if ((tl >= 0) != (bl >= 0)) {
                    pts.putIfAbsent(left, new double[] {i, j + tl / (tl - bl)});
                    cross.add(left);
                }
                if (cross.size() == 2) {
                    link(adj, cross.get(0), cross.get(1));
                } else if (cross.size() == 4) {
                    final boolean centrePositive = (tl + tr + bl + br) / 4 >= 0;
                    if ((tl >= 0) == centrePositive) {
                        link(adj, top, right);
                        link(adj, left, bottom);
                    } else {
                        link(adj, top, left);
                        link(adj, right, bottom);
                    }
                }
            }
        }

        final float[] fgx = toFloat(gx);
        final float[] fgy = toFloat(gy);
        final List<Front> out = new ArrayList<>();
        for (List<Integer> chain : chains(adj)) {
            List<double[]> line = new ArrayList<>(chain.size());
            for (int key : chain) {
                final double[] p = pts.get(key);
                line.add(new double[] {g.west() + p[0] * g.step(), g.north() - p[1] * g.step()});
            }
            if (line.size() < 4 || lengthKm(line) < MIN_LENGTH_KM) {
                continue;
            }
            line = movingAverage(movingAverage(line, 2), 2);
            out.addAll(classify(g, line, u, v, fgx, fgy));
        }
        return out;
    }

    private static boolean validCell(int[] idx, double[] f, double[] mag, double[] d) {
        double dm = 0;
        for (int k : idx) {
            if (Double.isNaN(f[k]) || Double.isNaN(mag[k]) || Double.isNaN(d[k]) || mag[k] < MIN_GRADIENT) {
                return false;
            }
            dm += d[k];
        }
        return dm < 0;
    }

    private static int key(int j, int i, boolean vertical, int ni) {
        return (j * ni + i) * 2 + (vertical ? 1 : 0);
    }

    private static void link(Map<Integer, List<Integer>> adj, int a, int b) {
        adj.computeIfAbsent(a, k -> new ArrayList<>(2)).add(b);
        adj.computeIfAbsent(b, k -> new ArrayList<>(2)).add(a);
    }

    private static List<List<Integer>> chains(Map<Integer, List<Integer>> adj) {
        final List<List<Integer>> out = new ArrayList<>();
        final Set<Integer> seen = new HashSet<>();
        final List<Integer> keys = new ArrayList<>(adj.keySet());
        keys.sort(Comparator.naturalOrder());
        for (int pass = 0; pass < 2; pass++) {
            for (int start : keys) {
                if (seen.contains(start) || (pass == 0 && adj.get(start).size() != 1)) {
                    continue;
                }
                final List<Integer> chain = new ArrayList<>();
                int cur = start;
                while (true) {
                    seen.add(cur);
                    chain.add(cur);
                    int next = -1;
                    for (int n : adj.get(cur)) {
                        if (!seen.contains(n)) {
                            next = n;
                            break;
                        }
                    }
                    if (next < 0) {
                        break;
                    }
                    cur = next;
                }
                out.add(chain);
            }
        }
        return out;
    }

    /** Divide una línea en tramos frío / cálido / estacionario y orienta cada tramo hacia donde avanza. */
    private static List<Front> classify(GridGeometry g, List<double[]> line, float[] u, float[] v,
                                        float[] gx, float[] gy) {
        final int n = line.size();
        final double[] adv = new double[n];
        final double[][] normal = new double[n][];
        for (int k = 0; k < n; k++) {
            final double lat = line.get(k)[1];
            final double lon = line.get(k)[0];
            final double nx = g.bilinear(gx, lat, lon);
            final double ny = g.bilinear(gy, lat, lon);
            final double m = Math.hypot(nx, ny);
            final double wu = g.bilinear(u, lat, lon);
            final double wv = g.bilinear(v, lat, lon);
            if (Double.isNaN(m) || m == 0 || Double.isNaN(wu) || Double.isNaN(wv)) {
                normal[k] = new double[] {0, 0};
                adv[k] = 0;
            } else {
                normal[k] = new double[] {nx / m, ny / m};
                adv[k] = wu * nx / m + wv * ny / m;
            }
        }
        final double[] sm = new double[n];
        for (int k = 0; k < n; k++) {
            double s = 0;
            int c = 0;
            for (int q = Math.max(0, k - 3); q <= Math.min(n - 1, k + 3); q++) {
                s += adv[q];
                c++;
            }
            sm[k] = s / c;
        }
        final int[] cls = new int[n]; // 1 frío, -1 cálido, 0 estacionario
        for (int k = 0; k < n; k++) {
            cls[k] = sm[k] > ADVECTION_MS ? 1 : sm[k] < -ADVECTION_MS ? -1 : 0;
        }

        final List<int[]> runs = new ArrayList<>(); // [inicio, fin, clase]
        int s = 0;
        for (int k = 1; k <= n; k++) {
            if (k == n || cls[k] != cls[s]) {
                runs.add(new int[] {s, k - 1, cls[s]});
                s = k;
            }
        }
        boolean changed = true;
        while (changed && runs.size() > 1) {
            changed = false;
            for (int r = 0; r < runs.size(); r++) {
                final int[] run = runs.get(r);
                if (lengthKm(line.subList(run[0], run[1] + 1)) >= MIN_RUN_KM) {
                    continue;
                }
                final int into = r > 0 ? r - 1 : r + 1;
                final int[] other = runs.get(into);
                other[0] = Math.min(other[0], run[0]);
                other[1] = Math.max(other[1], run[1]);
                runs.remove(r);
                changed = true;
                break;
            }
        }
        for (int r = 1; r < runs.size(); r++) {
            if (runs.get(r)[2] == runs.get(r - 1)[2]) {
                runs.get(r - 1)[1] = runs.get(r)[1];
                runs.remove(r);
                r--;
            }
        }

        final List<Front> out = new ArrayList<>();
        for (int[] run : runs) {
            final int end = Math.min(n - 1, run[1] + 1);
            List<double[]> part = new ArrayList<>(line.subList(run[0], end + 1));
            if (part.size() < 2) {
                continue;
            }
            if (run[2] != 0) {
                // El frío avanza hacia el lado cálido (+n); el cálido hacia el lado frío (-n).
                double side = 0;
                for (int k = run[0]; k < end; k++) {
                    final double cosLat = Math.cos(Math.toRadians(line.get(k)[1]));
                    final double tx = (line.get(k + 1)[0] - line.get(k)[0]) * cosLat;
                    final double ty = line.get(k + 1)[1] - line.get(k)[1];
                    side += tx * normal[k][1] * run[2] - ty * normal[k][0] * run[2];
                }
                if (side < 0) {
                    java.util.Collections.reverse(part);
                }
            }
            out.add(new Front(run[2] > 0 ? "cold" : run[2] < 0 ? "warm" : "stationary", round(part)));
        }
        return out;
    }

    private static List<double[]> round(List<double[]> pts) {
        final List<double[]> out = new ArrayList<>(pts.size());
        for (double[] p : pts) {
            out.add(new double[] {Math.round(p[0] * 100) / 100.0, Math.round(p[1] * 100) / 100.0});
        }
        return out;
    }

    // ---------------------------------------------------------------- utilidades numéricas

    /** Gradiente centrado en unidades por metro: [d/dx (este), d/dy (norte)]. NaN en bordes y huecos. */
    static double[][] gradient(GridGeometry g, double[] a) {
        final int ni = g.ni();
        final int nj = g.nj();
        final double[] gx = new double[a.length];
        final double[] gy = new double[a.length];
        java.util.Arrays.fill(gx, Double.NaN);
        java.util.Arrays.fill(gy, Double.NaN);
        final double dy = KM_PER_DEG * 1000 * g.step();
        for (int j = 1; j < nj - 1; j++) {
            final double dx = KM_PER_DEG * 1000 * g.step() * Math.cos(Math.toRadians(g.north() - j * g.step()));
            for (int i = 1; i < ni - 1; i++) {
                final int k = j * ni + i;
                gx[k] = (a[k + 1] - a[k - 1]) / (2 * dx);
                gy[k] = (a[k - ni] - a[k + ni]) / (2 * dy);
            }
        }
        return new double[][] {gx, gy};
    }

    /** Filtro binomial 3×3 que ignora los NaN. */
    static double[] smooth(double[] a, int ni, int nj, int passes) {
        double[] cur = a;
        final double[] w = {1, 2, 1};
        for (int pass = 0; pass < passes; pass++) {
            final double[] next = new double[cur.length];
            for (int j = 0; j < nj; j++) {
                for (int i = 0; i < ni; i++) {
                    final int k = j * ni + i;
                    if (Double.isNaN(cur[k])) {
                        next[k] = Double.NaN;
                        continue;
                    }
                    double sum = 0;
                    double wsum = 0;
                    for (int dj = -1; dj <= 1; dj++) {
                        for (int di = -1; di <= 1; di++) {
                            final int jj = j + dj;
                            final int ii = i + di;
                            if (jj < 0 || jj >= nj || ii < 0 || ii >= ni || Double.isNaN(cur[jj * ni + ii])) {
                                continue;
                            }
                            final double ww = w[dj + 1] * w[di + 1];
                            sum += ww * cur[jj * ni + ii];
                            wsum += ww;
                        }
                    }
                    next[k] = sum / wsum;
                }
            }
            cur = next;
        }
        return cur;
    }

    private static List<double[]> movingAverage(List<double[]> line, int half) {
        final int n = line.size();
        final List<double[]> out = new ArrayList<>(n);
        for (int k = 0; k < n; k++) {
            if (k == 0 || k == n - 1) {
                out.add(line.get(k));
                continue;
            }
            final int h = Math.min(half, Math.min(k, n - 1 - k));
            double x = 0;
            double y = 0;
            for (int q = k - h; q <= k + h; q++) {
                x += line.get(q)[0];
                y += line.get(q)[1];
            }
            out.add(new double[] {x / (2 * h + 1), y / (2 * h + 1)});
        }
        return out;
    }

    private static float[] toFloat(double[] a) {
        final float[] out = new float[a.length];
        for (int k = 0; k < a.length; k++) {
            out[k] = (float) a[k];
        }
        return out;
    }

    static double lengthKm(List<double[]> line) {
        double len = 0;
        for (int k = 1; k < line.size(); k++) {
            len += distanceKm(line.get(k - 1)[1], line.get(k - 1)[0], line.get(k)[1], line.get(k)[0]);
        }
        return len;
    }

    static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        final double dx = (lon2 - lon1) * Math.cos(Math.toRadians((lat1 + lat2) / 2));
        final double dy = lat2 - lat1;
        return Math.hypot(dx, dy) * KM_PER_DEG;
    }
}
