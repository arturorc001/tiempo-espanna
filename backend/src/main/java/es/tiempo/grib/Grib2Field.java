package es.tiempo.grib;

/** Campo GRIB2 decodificado sobre una rejilla regular lat/lon (plantilla 3.0). */
public record Grib2Field(int ni, int nj, double lat1, double lon1, double lat2, double lon2,
                         double di, double dj, int scanMode, float[] values) {
}
