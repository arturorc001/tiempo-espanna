"""Genera backend/src/main/resources/data/municipios.csv.

Fuentes: Wikidata (municipios vigentes con código INE, coordenadas y altitud) y, para los que no
tienen altitud, el modelo digital del terreno de Open-Meteo. Si se dispone del Nomenclátor del
CNIG/IGN, basta con generar un CSV con las mismas columnas y sustituir el fichero.

Columnas: ine;nombre;provincia;lat;lon;alt
"""
import csv
import json
import pathlib
import sys
import time
import urllib.parse
import urllib.request

OUT = pathlib.Path(__file__).resolve().parent.parent / "backend/src/main/resources/data/municipios.csv"
UA = "tiempo-espanna/0.1 (proyecto personal)"

SPARQL = """
SELECT ?ine ?label ?coord ?alt WHERE {
  ?m wdt:P31/wdt:P279* wd:Q2074737; wdt:P772 ?ine; wdt:P625 ?coord.
  OPTIONAL { ?m wdt:P2044 ?alt }
  ?m rdfs:label ?label FILTER(LANG(?label) = "es")
  FILTER NOT EXISTS { ?m wdt:P576 ?end }
}
"""

# Ceuta y Melilla no son municipios "al uso" en Wikidata
EXTRA = {
    "51001": ("Ceuta", 35.8894, -5.3198, 10.0),
    "52001": ("Melilla", 35.2923, -2.9381, 10.0),
}


def http_json(url, data=None):
    req = urllib.request.Request(url, data=data, headers={"User-Agent": UA, "Accept": "application/sparql-results+json"})
    with urllib.request.urlopen(req, timeout=300) as r:
        return json.load(r)


def fetch_wikidata():
    url = "https://query.wikidata.org/sparql?" + urllib.parse.urlencode({"query": SPARQL})
    rows = http_json(url)["results"]["bindings"]
    out = {}
    for r in rows:
        ine = r["ine"]["value"].strip().zfill(5)
        if not ine.isdigit() or not (1 <= int(ine[:2]) <= 52):
            continue
        lon, lat = r["coord"]["value"].removeprefix("Point(").removesuffix(")").split()
        alt = float(r["alt"]["value"]) if "alt" in r else None
        cur = out.get(ine)
        if cur is None or (cur[3] is None and alt is not None):
            out[ine] = (r["label"]["value"], float(lat), float(lon), alt)
    return out


def fill_elevations(data):
    missing = [k for k, v in data.items() if v[3] is None]
    print(f"{len(missing)} municipios sin altitud en Wikidata; consultando DEM", file=sys.stderr)
    for i in range(0, len(missing), 100):
        chunk = missing[i:i + 100]
        qs = urllib.parse.urlencode({
            "latitude": ",".join(f"{data[k][1]:.5f}" for k in chunk),
            "longitude": ",".join(f"{data[k][2]:.5f}" for k in chunk),
        })
        for attempt in range(5):
            try:
                elev = http_json("https://api.open-meteo.com/v1/elevation?" + qs)["elevation"]
                break
            except Exception as ex:  # noqa: BLE001
                print("reintento DEM:", ex, file=sys.stderr)
                time.sleep(5 * (attempt + 1))
        else:
            raise RuntimeError("No se pudo obtener la altitud")
        for k, e in zip(chunk, elev):
            n, lat, lon, _ = data[k]
            data[k] = (n, lat, lon, float(e))
        time.sleep(0.3)


def main():
    data = fetch_wikidata()
    for k, (n, lat, lon, alt) in EXTRA.items():
        data.setdefault(k, (n, lat, lon, alt))
    fill_elevations(data)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with open(OUT, "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f, delimiter=";")
        w.writerow(["ine", "nombre", "provincia", "lat", "lon", "alt"])
        for ine in sorted(data):
            n, lat, lon, alt = data[ine]
            w.writerow([ine, n, ine[:2], f"{lat:.5f}", f"{lon:.5f}", f"{alt:.0f}"])
    print(f"{len(data)} municipios escritos en {OUT}", file=sys.stderr)


if __name__ == "__main__":
    main()
