package es.tiempo.forecast;

/**
 * Climatología simplificada del geopotencial a 500 hPa (gpm) en función de la latitud y el día del año.
 * Los datos abiertos de ECMWF no incluyen climatología, así que la anomalía es orientativa
 * (ajustada a valores típicos de 30–50 °N: ~5580 gpm en enero y ~5840 gpm en julio a 40 °N).
 */
public final class Z500Climatology {

    private Z500Climatology() {
    }

    public static double mean(double lat, int dayOfYear) {
        final double l = Math.max(20, Math.min(65, lat)) - 40;
        final double annual = 5710 - 17.5 * l - 0.45 * l * l;
        final double amplitude = Math.max(60, Math.min(200, 130 + 3 * l));
        return annual - amplitude * Math.cos(2 * Math.PI * (dayOfYear - 15) / 365.0);
    }
}
