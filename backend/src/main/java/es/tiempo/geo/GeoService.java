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
    public void load() throws IOException {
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

    /** Capital de provincia, usada como punto representativo del mapa de calor. */
    public Optional<Municipality> capital(String provinceCode) {
        return Optional.ofNullable(CAPITALS.get(provinceCode)).flatMap(this::municipality);
    }

    private static final Map<String, String> CAPITALS = Map.ofEntries(
            Map.entry("01", "01059"), Map.entry("02", "02003"), Map.entry("03", "03014"), Map.entry("04", "04013"),
            Map.entry("05", "05019"), Map.entry("06", "06015"), Map.entry("07", "07040"), Map.entry("08", "08019"),
            Map.entry("09", "09059"), Map.entry("10", "10037"), Map.entry("11", "11012"), Map.entry("12", "12040"),
            Map.entry("13", "13034"), Map.entry("14", "14021"), Map.entry("15", "15030"), Map.entry("16", "16078"),
            Map.entry("17", "17079"), Map.entry("18", "18087"), Map.entry("19", "19130"), Map.entry("20", "20069"),
            Map.entry("21", "21041"), Map.entry("22", "22125"), Map.entry("23", "23050"), Map.entry("24", "24089"),
            Map.entry("25", "25120"), Map.entry("26", "26089"), Map.entry("27", "27028"), Map.entry("28", "28079"),
            Map.entry("29", "29067"), Map.entry("30", "30030"), Map.entry("31", "31201"), Map.entry("32", "32054"),
            Map.entry("33", "33044"), Map.entry("34", "34120"), Map.entry("35", "35016"), Map.entry("36", "36038"),
            Map.entry("37", "37274"), Map.entry("38", "38038"), Map.entry("39", "39075"), Map.entry("40", "40194"),
            Map.entry("41", "41091"), Map.entry("42", "42173"), Map.entry("43", "43148"), Map.entry("44", "44216"),
            Map.entry("45", "45168"), Map.entry("46", "46250"), Map.entry("47", "47186"), Map.entry("48", "48020"),
            Map.entry("49", "49275"), Map.entry("50", "50297"), Map.entry("51", "51001"), Map.entry("52", "52001"));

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
