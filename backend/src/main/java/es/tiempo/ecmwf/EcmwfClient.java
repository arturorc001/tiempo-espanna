package es.tiempo.ecmwf;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import es.tiempo.config.AppProperties;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Acceso a ECMWF Open Data (IFS 0,25° oper) con descarga por rangos de bytes según el fichero .index. */
@Component
public class EcmwfClient {

    private static final Logger log = LoggerFactory.getLogger(EcmwfClient.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH").withZone(ZoneOffset.UTC);
    private static final int RETRIES = 4;

    public record IndexEntry(String param, String levtype, String levelist, long offset, long length) {
    }

    private final AppProperties.Ecmwf cfg;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    public EcmwfClient(AppProperties props, ObjectMapper mapper) {
        this.cfg = props.ecmwf();
        this.mapper = mapper;
    }

    /** Pasos disponibles: cada 3 h hasta 144 h y cada 6 h hasta el máximo configurado. */
    public List<Integer> steps() {
        final List<Integer> steps = new ArrayList<>();
        for (int s = 0; s <= Math.min(144, cfg.maxStep()); s += 3) {
            steps.add(s);
        }
        for (int s = 150; s <= cfg.maxStep(); s += 6) {
            steps.add(s);
        }
        return steps;
    }

    public String fileUrl(Instant run, int step) {
        return "%s/%s/%sz/ifs/0p25/oper/%s%s0000-%dh-oper-fc.grib2".formatted(
                cfg.baseUrl(), DAY.format(run), HOUR.format(run), DAY.format(run), HOUR.format(run), step);
    }

    public Optional<List<IndexEntry>> fetchIndex(Instant run, int step) throws IOException, InterruptedException {
        final String url = fileUrl(run, step).replace(".grib2", ".index");
        final HttpResponse<String> resp = send(HttpRequest.newBuilder(URI.create(url)).GET()
                .timeout(Duration.ofSeconds(60)).build(), HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() == 404) {
            return Optional.empty();
        }
        if (resp.statusCode() != 200) {
            throw new IOException("HTTP " + resp.statusCode() + " en " + url);
        }
        final List<IndexEntry> entries = new ArrayList<>();
        for (String line : resp.body().split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            final JsonNode n = mapper.readTree(line);
            entries.add(new IndexEntry(n.path("param").asText(), n.path("levtype").asText(),
                                n.path("levelist").asText(""),                    n.path("_offset").asLong(), n.path("_length").asLong()));
        }
        return Optional.of(entries);
    }

    /** Una pasada está completa cuando ya se ha publicado el último paso. */
    public boolean isRunComplete(Instant run) {
        final int last = steps().get(steps().size() - 1);
        try {
            return fetchIndex(run, last).isPresent();
        } catch (IOException e) {
            log.warn("No se pudo comprobar la pasada {}: {}", run, e.toString());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public byte[] fetchRange(Instant run, int step, IndexEntry e) throws IOException, InterruptedException {
        final String url = fileUrl(run, step);
        final HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Range", "bytes=%d-%d".formatted(e.offset(), e.offset() + e.length() - 1))
                .timeout(Duration.ofSeconds(120)).GET().build();
        final HttpResponse<byte[]> resp = send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (resp.statusCode() != 206 && resp.statusCode() != 200) {
            throw new IOException("HTTP " + resp.statusCode() + " en " + url);
        }
        if (resp.body().length != e.length()) {
            throw new IOException("Tamaño inesperado (%d != %d) en %s".formatted(resp.body().length, e.length(), url));
        }
        return resp.body();
    }

    private <T> HttpResponse<T> send(HttpRequest req, HttpResponse.BodyHandler<T> handler)
            throws IOException, InterruptedException {
        IOException last = null;
        for (int attempt = 1; attempt <= RETRIES; attempt++) {
            try {
                final HttpResponse<T> resp = http.send(req, handler);
                if (resp.statusCode() < 500 && resp.statusCode() != 429) {
                    return resp;
                }
                last = new IOException("HTTP " + resp.statusCode());
            } catch (IOException ex) {
                last = ex;
            }
            Thread.sleep(1000L * attempt);
        }
        throw last;
    }
}
