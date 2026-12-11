package es.tiempo.synoptic;

import es.tiempo.config.AppProperties;
import es.tiempo.forecast.GridGeometry;
import java.nio.ByteBuffer;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Campos de gran escala (presión a nivel del mar y 850 hPa) de los pasos de las 12 UTC, en rejilla de 0,5°. */
@Repository
public class SynopticStore {

    private final JdbcTemplate jdbc;
    private final GridGeometry grid;

    public SynopticStore(JdbcTemplate jdbc, AppProperties props) {
        this.jdbc = jdbc;
        final AppProperties.Synoptic s = props.synoptic();
        this.grid = GridGeometry.of(s.north(), s.south(), s.west(), s.east(), s.step());
    }

    public GridGeometry grid() {
        return grid;
    }

    public boolean hasField(Instant run, String param, int step) {
        final Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM synoptic_field WHERE run_time = ? AND param = ? AND step = ?",
                Integer.class, Timestamp.from(run), param, step);
        return n != null && n > 0;
    }

    public void save(Instant run, String param, int step, float[] data) {
        final ByteBuffer bb = ByteBuffer.allocate(data.length * 4);
        bb.asFloatBuffer().put(data);
        jdbc.update("MERGE INTO synoptic_field (run_time, param, step, data) KEY (run_time, param, step) "
                + "VALUES (?, ?, ?, ?)", Timestamp.from(run), param, step, bb.array());
    }

    public Map<String, float[]> load(Instant run, int step) {
        final Map<String, float[]> out = new HashMap<>();
        jdbc.query("SELECT param, data FROM synoptic_field WHERE run_time = ? AND step = ?", rs -> {
            final byte[] raw = rs.getBytes(2);
            final float[] arr = new float[raw.length / 4];
            ByteBuffer.wrap(raw).asFloatBuffer().get(arr);
            out.put(rs.getString(1), arr);
        }, Timestamp.from(run), step);
        return out;
    }
}
