package com.specialday.tripplanner.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.specialday.tripplanner.model.ItineraryStop;
import com.specialday.tripplanner.model.PlaceSuggestion;
import com.specialday.tripplanner.model.TripRequest;
import com.specialday.tripplanner.model.TripResponse;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class TripPlannerServiceTest {
    private final TripPlannerService service = new TripPlannerService();

    @Test
    void fourHourRoutesStayWithinTheSelectedDurationForEachCity() {
        for (CityCenter city : cities()) {
            TripResponse response = service.plan(request(city, 4, "hours"));

            assertThat(response.title()).contains(city.name());
            assertThat(response.places()).isNotEmpty();
            assertThat(response.timeline()).isNotEmpty();
            assertThat(response.timeline().stream().mapToInt(stop -> stop.travelMinutes() + stop.visitDurationMinutes()).sum())
                    .isLessThanOrEqualTo(4 * 60);
            assertThat(response.totalTravelDistance()).endsWith("km");
            if (city.name().equals("Pune")) {
                assertThat(response.places().stream().map(place -> place.zone()).distinct()).hasSize(1);
            }
        }
    }

    @Test
    void longPuneAdventurePlanIncludesTrekDetailsWithoutMixingZones() {
        TripRequest request = new TripRequest("trekking", "medium", "car", 12, "hours", 18.5204, 73.8567, "Pune");

        TripResponse response = service.plan(request);

        assertThat(response.places()).anySatisfy(place -> {
            assertThat(place.difficulty()).isNotBlank();
            assertThat(place.trekDuration()).isPositive();
            assertThat(place.safetyNote()).isNotBlank();
        });
        assertThat(response.places().stream().map(place -> place.zone()).distinct()).hasSize(1);
    }

    @Test
    void oneDayRoutesHaveTimedStopsForEachCity() {
        for (CityCenter city : cities()) {
            assertMultiDayRoute(city, 1);
        }
    }

    @Test
    void threeDayRoutesDoNotRepeatPlacesAndStayInOneZonePerDay() {
        for (CityCenter city : cities()) {
            assertMultiDayRoute(city, 3);
        }
    }

    @Test
    void cityRecommendationsAreFilteredAndIncludeOptionalTrekDetails() {
        List<PlaceSuggestion> punePlaces = service.recommendations("Pune", "trekking", "medium", null, null);
        List<PlaceSuggestion> amravatiPlaces = service.recommendations("Amravati", "surprise", "medium", null, null);

        assertThat(punePlaces).hasSize(27).allSatisfy(place -> assertThat(place.city()).isEqualTo("Pune"));
        assertThat(punePlaces).extracting(PlaceSuggestion::name)
                .contains("Sinhagad", "Rajgad", "Torna", "Lohagad", "Visapur", "Tikona", "Korigad",
                        "Pashan Lake", "Khadakwasla Dam", "Panshet Dam", "Varasgaon Dam", "Mulshi Lake",
                        "Tamhini Ghat", "Bhimashankar", "Vetal Tekdi", "Parvati Hill", "Taljai Hills",
                        "Bhamchandra Hills", "Shaniwar Wada", "Aga Khan Palace", "Dagdusheth Ganpati Temple",
                        "Pataleshwar Caves", "Koregaon Park", "FC Road", "MG Road", "Phoenix Marketcity", "Seasons Mall");
        assertThat(punePlaces).filteredOn(place -> place.category().equals("Trekking"))
                .allSatisfy(place -> {
                    assertThat(place.mood()).contains("adventure");
                    assertThat(place.difficulty()).isNotBlank();
                    assertThat(place.trekDuration()).isPositive();
                    assertThat(place.bestSeason()).isNotBlank();
                    assertThat(place.distanceFromCity()).isPositive();
                    assertThat(place.safetyNote()).isNotBlank();
                    assertThat(place.dataNote()).contains("Approximate");
                });
        assertThat(amravatiPlaces).allSatisfy(place -> assertThat(place.city()).isEqualTo("Amravati"));
    }

    @Test
    void missingCityDefaultsToAmravatiAndSupportedCitiesExposeOnlyCityMetadata() {
        TripRequest request = new TripRequest("date", "medium", "car", 4, "hours", 20.9374, 77.7796, null);

        assertThat(service.plan(request).title()).contains("Amravati");
        assertThat(service.supportedCities()).extracting(TripPlannerService.CityInfo::name)
                .containsExactly("Amravati", "Pune");
    }

    private void assertMultiDayRoute(CityCenter city, int days) {
        TripResponse response = service.plan(request(city, days, "days"));
        List<ItineraryStop> placeStops = response.timeline().stream()
                .filter(stop -> !stop.title().equals("Meal / rest break"))
                .toList();

        assertThat(placeStops).isNotEmpty();
        assertThat(placeStops.stream().map(ItineraryStop::place).distinct().count()).isEqualTo(placeStops.size());
        assertThat(placeStops.stream().map(ItineraryStop::dayNumber).collect(Collectors.toSet()))
                .containsExactlyInAnyOrderElementsOf(java.util.stream.IntStream.rangeClosed(1, days).boxed().collect(Collectors.toSet()));
        assertThat(placeStops).allSatisfy(stop -> {
            assertThat(stop.startTime()).isNotBlank();
            assertThat(stop.endTime()).isNotBlank();
            assertThat(toMinutes(stop.endTime())).isLessThanOrEqualTo(20 * 60);
        });

        for (int day = 1; day <= days; day++) {
            int currentDay = day;
            Set<String> zones = placeStops.stream().filter(stop -> stop.dayNumber() == currentDay)
                    .map(ItineraryStop::zone).collect(Collectors.toSet());
            assertThat(zones).hasSize(1);
        }
    }

    private TripRequest request(CityCenter city, int value, String unit) {
        return new TripRequest("date", "medium", "car", value, unit, city.latitude(), city.longitude(), city.name());
    }

    private List<CityCenter> cities() {
        return List.of(
                new CityCenter("Amravati", 20.9374, 77.7796),
                new CityCenter("Pune", 18.5204, 73.8567));
    }

    private int toMinutes(String time) {
        String[] parts = time.split(" ");
        String[] clock = parts[0].split(":");
        int hour = Integer.parseInt(clock[0]) % 12;
        if (parts[1].equals("PM")) hour += 12;
        return hour * 60 + Integer.parseInt(clock[1]);
    }

    private record CityCenter(String name, double latitude, double longitude) {
    }
}
