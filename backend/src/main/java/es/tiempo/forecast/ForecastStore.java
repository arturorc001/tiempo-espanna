package es.tiempo.forecast;

import es.tiempo.config.AppProperties;
import java.nio.ByteBuffer;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ForecastStore {

    public static final String OROGRAPHY = "z";

    private final JdbcTemplate jdbc;
    private final GridGeometry grid;

    public ForecastStore(JdbcTemplate jdbc, AppProperties props) {
        this.jdbc = jdbc;
        final AppProperties.Grid g = props.grid();
        this.grid = GridGeometry.of(g.north(), g.south(), g.west(), g.east(), 0.25);
    }

    public GridGeometry grid() {
        return grid;
    }

    public void createRun(Instant run) {
        jdbc.update("INSERT INTO forecast_run (run_time, complete, created_at) "
                        + "SELECT ?, FALSE, ? WHERE NOT EXISTS (SELECT 1 FROM forecast_run WHERE run_time = ?)",
                ts(run), ts(Instant.now()), ts(run));
    }

    public boolean isComplete(Instant run) {
        final Boolean b = jdbc.query("SELECT complete FROM forecast_run WHERE run_time = ?",
                rs -> rs.next() ? rs.getBoolean(1) : null, ts(run));
        return Boolean.TRUE.equals(b);
    }

    public void markComplete(Instant run) {
        jdbc.update("UPDATE forecast_run SET complete = TRUE WHERE run_time = ?", ts(run));
    }

    public boolean hasField(Instant run, String param, int step) {
        final Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM forecast_field WHERE run_time = ? AND param = ? AND step = ?",
                Integer.class, ts(run), param, step);
        return n != null && n > 0;
    }

    public void saveField(Instant run, String param, int step, float[] data) {
        final ByteBuffer bb = ByteBuffer.allocate(data.length * 4);
        bb.asFloatBuffer().put(data);
        jdbc.update("MERGE INTO forecast_field (run_time, param, step, data) KEY (run_time, param, step) "
                + "VALUES (?, ?, ?, ?)", ts(run), param, step, bb.array());
    }

    public Optional<Instant> latestCompleteRun() {
        final List<Instant> l = jdbc.query(
                "SELECT run_time FROM forecast_run WHERE complete = TRUE ORDER BY run_time DESC LIMIT 1",
                (rs, i) -> rs.getTimestamp(1).toInstant());
        return l.stream().findFirst();
    }

    @Transactional
    public void deleteOldRuns(int keep) {
        jdbc.update("DELETE FROM forecast_run WHERE run_time NOT IN "
                + "(SELECT run_time FROM forecast_run ORDER BY run_time DESC LIMIT ?)", keep);
    }

    public ForecastDataset load(Instant run) {
        final Map<String, Map<Integer, float[]>> fields = new HashMap<>();
        final TreeSet<Integer> steps = new TreeSet<>();
        final float[][] oro = new float[1][];
        jdbc.query("SELECT param, step, data FROM forecast_field WHERE run_time = ?", rs -> {
            final String param = rs.getString(1);
            final int step = rs.getInt(2);
            final byte[] raw = rs.getBytes(3);
            final float[] arr = new float[raw.length / 4];
            ByteBuffer.wrap(raw).asFloatBuffer().get(arr);
            if (OROGRAPHY.equals(param)) {
                oro[0] = arr;
            } else {
                fields.computeIfAbsent(param, k -> new HashMap<>()).put(step, arr);
                steps.add(step);
            }
        }, ts(run));
        if (oro[0] == null || steps.isEmpty()) {
            throw new IllegalStateException("Pasada incompleta en base de datos: " + run);
        }
        return new ForecastDataset(run, grid, new ArrayList<>(steps), fields, oro[0]);
    }

    private static Timestamp ts(Instant i) {
        return Timestamp.from(i);
    }
}
