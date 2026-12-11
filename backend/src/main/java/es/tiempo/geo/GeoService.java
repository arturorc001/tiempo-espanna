package es.tiempo.geo;

import jakarta.annotation.PostConstruct;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

@Service
public class GeoService {

    private final Map<String, Province> provinces = new LinkedHashMap<>();
    private final Map<String, Municipality> municipalities = new HashMap<>();
    private final Map<String, List<Municipality>> byProvince = new HashMap<>();
    private final Map<String, String> normalizedNames = new HashMap<>();

    @PostConstruct
    void load() throws IOException {
        for (String[] c : readCsv("data/provincias.csv")) {
            provinces.put(c[0], new Province(c[0], c[1], ZoneId.of(c[2])));
        }
        for (String[] c : readCsv("data/municipios.csv")) {
            final Municipality m = new Municipality(c[0], c[1], c[2], Double.parseDouble(c[3]),
                    Double.parseDouble(c[4]), Double.parseDouble(c[5]));
            municipalities.put(m.ine(), m);
            byProvince.computeIfAbsent(m.provinceCode(), k -> new ArrayList<>()).add(m);
            normalizedNames.put(m.ine(), normalize(m.name()));
        }
        byProvince.values().forEach(l -> l.sort(Comparator.comparing(m -> normalizedNames.get(m.ine()))));
    }

    public List<Province> provinces() {
        return List.copyOf(provinces.values());
    }

    public Optional<Province> province(String code) {
        return Optional.ofNullable(provinces.get(code));
    }

    public Optional<Municipality> municipality(String ine) {
        return Optional.ofNullable(municipalities.get(ine));
    }

    /** Municipios de una provincia cuyo nombre empieza o contiene el texto buscado (sin acentos). */
    public List<Municipality> search(String provinceCode, String query, int limit) {
        final List<Municipality> all = byProvince.getOrDefault(provinceCode, List.of());
        final String q = normalize(query == null ? "" : query);
        if (q.isBlank()) {
            return all.stream().limit(limit).toList();
        }
        final List<Municipality> starts = new ArrayList<>();
        final List<Municipality> contains = new ArrayList<>();
        for (Municipality m : all) {
            final String n = normalizedNames.get(m.ine());
            if (n.startsWith(q)) {
                starts.add(m);
            } else if (n.contains(q)) {
                contains.add(m);
            }
        }
        starts.addAll(contains);
        return starts.stream().limit(limit).toList();
    }

    static String normalize(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    private static List<String[]> readCsv(String path) throws IOException {
        final List<String[]> rows = new ArrayList<>();
        try (InputStream is = new ClassPathResource(path).getInputStream();
             BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            r.readLine();
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.isBlank()) {
                    rows.add(line.split(";", -1));
                }
            }
        }
        return rows;
    }
}
