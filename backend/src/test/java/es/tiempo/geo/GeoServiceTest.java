package es.tiempo.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GeoServiceTest {

    private static GeoService geo;

    @BeforeAll
    static void load() throws Exception {
        geo = new GeoService();
        geo.load();
    }

    @Test
    void loadsAll52ProvincesWithCanariasInItsOwnZone() {
        assertThat(geo.provinces()).hasSize(52);
        assertThat(geo.province("38").orElseThrow().zone().getId()).isEqualTo("Atlantic/Canary");
        assertThat(geo.province("35").orElseThrow().zone().getId()).isEqualTo("Atlantic/Canary");
        assertThat(geo.province("28").orElseThrow().zone().getId()).isEqualTo("Europe/Madrid");
    }

    @Test
    void everyProvinceHasMunicipalitiesInsideTheCropBox() {
        for (Province p : geo.provinces()) {
            final List<Municipality> list = geo.search(p.code(), "", 200);
            assertThat(list).as("provincia %s", p.name()).isNotEmpty();
            for (Municipality m : list) {
                assertThat(m.provinceCode()).isEqualTo(p.code());
                assertThat(m.lat()).isBetween(26.5, 44.5);
                assertThat(m.lon()).isBetween(-19.5, 5.0);
                assertThat(m.altitude()).isBetween(-5.0, 2500.0);
            }
        }
    }

    @Test
    void searchIgnoresCaseAndAccents() {
        assertThat(geo.search("18", "GRANADA", 5)).extracting(Municipality::name).contains("Granada");
        assertThat(geo.search("29", "malaga", 5)).extracting(Municipality::name).contains("Málaga");
    }

    @Test
    void searchPutsPrefixMatchesBeforeContainsMatches() {
        final List<Municipality> r = geo.search("18", "gran", 30);
        assertThat(GeoService.normalize(r.get(0).name())).startsWith("gran");
        boolean seenContains = false;
        for (Municipality m : r) {
            final boolean prefix = GeoService.normalize(m.name()).startsWith("gran");
            assertThat(seenContains && prefix).as("prefijo tras 'contiene': %s", m.name()).isFalse();
            seenContains |= !prefix;
        }
    }

    @Test
    void searchRespectsLimitAndUnknownInputs() {
        assertThat(geo.search("18", "", 3)).hasSize(3);
        assertThat(geo.search("99", "a", 10)).isEmpty();
        assertThat(geo.search("18", "zzzzqqq", 10)).isEmpty();
    }

    @Test
    void lookupByIneReturnsAltitude() {
        final Municipality g = geo.municipality("18087").orElseThrow();
        assertThat(g.name()).isEqualTo("Granada");
        assertThat(g.altitude()).isCloseTo(693, offset(50.0));
        assertThat(geo.municipality("00000")).isEmpty();
    }

    @Test
    void everyProvinceHasACapitalInsideItself() {
        for (Province p : geo.provinces()) {
            final Municipality c = geo.capital(p.code()).orElse(null);
            assertThat(c).as("capital de %s", p.name()).isNotNull();
            assertThat(c.provinceCode()).isEqualTo(p.code());
        }
        assertThat(geo.capital("18").orElseThrow().name()).isEqualTo("Granada");
        assertThat(geo.capital("38").orElseThrow().name()).contains("Tenerife");
    }

    @Test
    void normalizeStripsDiacritics() {
        assertThat(GeoService.normalize("  Ñandú Á ")).isEqualTo("nandu a");
    }
}
