package es.tiempo.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import es.tiempo.forecast.DataNotReadyException;
import es.tiempo.forecast.DatasetHolder;
import es.tiempo.forecast.ForecastResult;
import es.tiempo.forecast.ForecastService;
import es.tiempo.geo.GeoService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ApiController.class)
@Import({GeoService.class, DatasetHolder.class, ApiExceptionHandler.class})
class ApiControllerTest {

    @Autowired
    MockMvc mvc;

    @MockBean
    ForecastService forecasts;

    @MockBean
    es.tiempo.forecast.OverviewService overview;

    @Test
    void overviewReturnsProvinceSummaries() throws Exception {
        when(overview.overview()).thenReturn(List.of(new es.tiempo.forecast.OverviewService.ProvinceOverview(
                "18", "Granada", "Granada", List.of(new es.tiempo.forecast.OverviewService.DayValue(
                        java.time.LocalDate.of(2026, 12, 11), 3, 14, 0)))));
        mvc.perform(get("/api/overview")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("18"))
                .andExpect(jsonPath("$[0].days[0].tempMax").value(14.0));
    }

    @Test
    void overviewIs503WhenNotReady() throws Exception {
        when(overview.overview()).thenThrow(new DataNotReadyException());
        mvc.perform(get("/api/overview")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void statusReportsNotReadyBeforeFirstRun() throws Exception {
        mvc.perform(get("/api/status")).andExpect(status().isOk()).andExpect(jsonPath("$.ready").value(false));
    }

    @Test
    void provincesListsAll52() throws Exception {
        mvc.perform(get("/api/provinces")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(52))
                .andExpect(jsonPath("$[?(@.code=='18')].name").value("Granada"));
    }

    @Test
    void municipalitySearchFiltersByProvinceAndText() throws Exception {
        mvc.perform(get("/api/provinces/18/municipalities").param("q", "granada").param("limit", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Granada"))
                .andExpect(jsonPath("$[0].ine").value("18087"))
                .andExpect(jsonPath("$[0].altitude").isNumber());
    }

    @Test
    void unknownProvinceIs404AndBadLimitIs400() throws Exception {
        mvc.perform(get("/api/provinces/99/municipalities")).andExpect(status().isNotFound());
        mvc.perform(get("/api/provinces/18/municipalities").param("limit", "0")).andExpect(status().isBadRequest());
    }

    @Test
    void forecastValidatesDaysRangeAndMunicipality() throws Exception {
        mvc.perform(get("/api/municipalities/18087/forecast").param("days", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/municipalities/18087/forecast").param("days", "8")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/municipalities/00000/forecast")).andExpect(status().isNotFound());
    }

    @Test
    void forecastReturnsServiceResult() throws Exception {
        final ForecastResult res = new ForecastResult(
                new ForecastResult.MunicipalityInfo("18087", "Granada", "18", "Granada", "Europe/Madrid",
                        37.17, -3.6, 693, 1046, 2.3),
                new ForecastResult.RunInfo(Instant.parse("2026-12-11T00:00:00Z"), 192, 144), 3, List.of(), List.of());
        when(forecasts.forecast(any(), any(), anyInt())).thenReturn(res);
        mvc.perform(get("/api/municipalities/18087/forecast").param("days", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.municipality.name").value("Granada"))
                .andExpect(jsonPath("$.requestedDays").value(3))
                .andExpect(jsonPath("$.run.hourlyStepLimit").value(144));
    }

    @Test
    void forecastIs503WithRetryAfterWhenNoRunLoaded() throws Exception {
        when(forecasts.forecast(any(), any(), anyInt())).thenThrow(new DataNotReadyException());
        mvc.perform(get("/api/municipalities/18087/forecast"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "60"));
    }
}
