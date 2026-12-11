package es.tiempo.forecast;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Campos del modelo de una pasada (run) ya recortados, en memoria. Unidades originales del modelo. */
public record ForecastDataset(Instant runTime, GridGeometry grid, List<Integer> steps,
                              Map<String, Map<Integer, float[]>> fields, float[] orography) {

    public float[] field(String param, int step) {
        final Map<Integer, float[]> byStep = fields.get(param);
        return byStep == null ? null : byStep.get(step);
    }

    public int maxStep() {
        return steps.get(steps.size() - 1);
    }
}
