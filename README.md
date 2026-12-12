# Tiempo España (ECMWF IFS 0,25°)

Previsión horaria por municipio a partir de ECMWF Open Data.

- `backend/`: Java 21 + Spring Boot. Descarga cada pasada del IFS (recorte de España, rangos de bytes vía `.index`), decodifica GRIB2/CCSDS en Java puro, guarda en H2 y expone la API. Las peticiones de usuario nunca llaman a ECMWF.
- `frontend/`: React + Vite + ECharts. Mapa de provincias (Canarias en recuadro), buscador de municipios, selector de 1–7 días y 5 gráficos.
- `tools/build_municipios.py`: regenera `backend/src/main/resources/data/municipios.csv` (`ine;nombre;provincia;lat;lon;alt`).

## Ejecutar

```
cd backend  && mvn spring-boot:run     # http://localhost:8080 (la primera pasada tarda ~1 min)
cd frontend && npm install && npm run dev   # http://localhost:5173 (proxy /api -> 8080)
```

Enlace directo a un municipio: `http://localhost:5173/?ine=18087`.

## Tests

```
cd backend  && mvn test        # JUnit: rejilla, municipios, lógica de previsión, API REST, decodificador GRIB2
cd frontend && npm test        # Vitest + Testing Library: mapa, buscador, gráficos, App
```

## API

- `GET /api/status`
- `GET /api/provinces`
- `GET /api/provinces/{code}/municipalities?q=&limit=`
- `GET /api/municipalities/{ine}/forecast?days=1..7`
- `GET /api/overview` — tmín/tmáx/lluvia de 7 días en la capital de cada provincia (colorea el mapa)
- `GET /api/synoptic?date=YYYY-MM-DD` — isobaras (MSL), centros A/B y frentes inferidos a las 12 UTC del día. Los frentes se infieren automáticamente (parámetro térmico de frente sobre Tw a 850 hPa + viento a 850 hPa); es una aproximación, sin oclusiones ni análisis de meteorólogo. Dominio 72–20°N, 65°W–50°E a 0,5°.

## Notas del modelo

- Pasos de 3 h hasta 144 h y 6 h después (solo pasadas 00/12 UTC llegan a 7 días): los valores horarios se interpolan y los días 6–7 se avisan como más inciertos.
- Temperatura corregida por altitud (−6,5 K/km) respecto a la altitud del modelo en la rejilla.
- La probabilidad de niebla es un índice heurístico (no hay visibilidad en los datos abiertos).

## Niveles de presión (850/500 hPa)

La ficha del municipio incluye tres gráficos adicionales: temperatura a 850 hPa, temperatura a 500 hPa y anomalía de geopotencial a 500 hPa. Se descargan (`t` y `gh` en `pl`) tras cada pasada y se rellenan también en pasadas ya cargadas. ECMWF Open Data no incluye climatología: la anomalía se calcula contra una climatología simplificada (latitud y día del año, `Z500Climatology`), por lo que es orientativa. Si la pasada no tiene estos campos, las pestañas no se muestran.

