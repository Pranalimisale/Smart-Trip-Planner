package com.specialday.tripplanner.service;

import com.specialday.tripplanner.model.ItineraryStop;
import com.specialday.tripplanner.model.PlaceSuggestion;
import com.specialday.tripplanner.model.TripRequest;
import com.specialday.tripplanner.model.TripResponse;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
public class TripPlannerService {
    private static final int DAY_START_MINUTES = 9 * 60;
    private static final int DAY_END_MINUTES = 20 * 60;

    public TripResponse plan(TripRequest request) {
        City city = cityFor(request.city());
        List<PlaceSuggestion> ranked = rankedPlaces(request, city);
        Schedule schedule = request.durationUnit().equalsIgnoreCase("days")
                ? scheduleDays(request, city, ranked)
                : scheduleHours(request, city, ranked);

        String budget = switch (request.budget().toLowerCase(Locale.ROOT)) {
            case "low" -> "Rs. 300 - Rs. 900";
            case "premium" -> "Rs. 2500+";
            default -> "Rs. 900 - Rs. 2200";
        };
        String title = "%s plan for %s".formatted(capitalize(request.mood()), city.name());
        String vibe = vibeFor(request.mood());
        String travelTime = "%s by %s".formatted(formatDuration(schedule.travelMinutes()), request.travelMode());
        String summary = request.durationUnit().equalsIgnoreCase("days")
                ? "%d-day trip · %s total including breaks".formatted(request.durationValue(), formatDuration(schedule.totalMinutes()))
                : "%s total including breaks".formatted(formatDuration(schedule.totalMinutes()));
        String distance = "%.1f km".formatted(schedule.distanceKm());
        String message = schedule.message();

        return new TripResponse(title, vibe, budget, travelTime, city.weatherTip(), schedule.places(),
                schedule.stops(), summary, distance, message);
    }

    public List<CityInfo> supportedCities() {
        return List.of(
                new CityInfo("Amravati", 20.9374, 77.7796),
                new CityInfo("Pune", 18.5204, 73.8567));
    }

    public List<PlaceSuggestion> recommendations(String cityName, String mood, String budget,
                                                 Double latitude, Double longitude) {
        City city = cityFor(cityName);
        TripRequest request = new TripRequest(
                mood == null || mood.isBlank() ? "surprise" : mood,
                budget == null || budget.isBlank() ? "medium" : budget,
                "car", 4, "hours",
                latitude == null ? city.latitude() : latitude,
                longitude == null ? city.longitude() : longitude, city.name(), false);
        return rankedPlaces(request, city);
    }

    private Schedule scheduleHours(TripRequest request, City city, List<PlaceSuggestion> ranked) {
        int limit = request.durationValue() * 60;
        int bufferMinutes = request.durationValue() >= 6 ? 30 : 15;
        int elapsed = 0;
        int travelTotal = 0;
        double distanceTotal = 0;
        double latitude = request.latitude();
        double longitude = request.longitude();
        List<PlaceSuggestion> selected = new ArrayList<>();
        List<ItineraryStop> stops = new ArrayList<>();
        List<PlaceSuggestion> candidates = ranked;
        if ("Pune".equalsIgnoreCase(city.name()) && !ranked.isEmpty()) {
            String zone = ranked.get(0).zone();
            candidates = ranked.stream().filter(place -> place.zone().equals(zone)).toList();
        }

        for (PlaceSuggestion place : candidates) {
            double legDistance = routeDistance(latitude, longitude, place.latitude(), place.longitude());
            int legMinutes = travelMinutes(legDistance, request.travelMode());
            if (elapsed + legMinutes + place.visitDurationMinutes() + bufferMinutes > limit) {
                continue;
            }

            int start = DAY_START_MINUTES + elapsed + legMinutes;
            int end = start + place.visitDurationMinutes();
            stops.add(stop(1, start, end, place, legMinutes,
                    selected.isEmpty() ? "Start nearby and keep this stop relaxed." : place.description()));
            selected.add(place);
            elapsed += legMinutes + place.visitDurationMinutes();
            travelTotal += legMinutes;
            distanceTotal += legDistance;
            latitude = place.latitude();
            longitude = place.longitude();
        }

        String message;
        if (selected.isEmpty()) {
            message = "We couldn't fit a suitable place into this duration. Try adding more time or choosing another travel mode.";
        } else {
            elapsed += bufferMinutes;
            int breakStart = DAY_START_MINUTES + elapsed - bufferMinutes;
            stops.add(new ItineraryStop(1, formatTime(breakStart), formatTime(breakStart + bufferMinutes),
                    formatTime(breakStart), "Meal / rest break", "Nearby break", "Allow time to pause, eat, and enjoy the route.",
                    "coffee", bufferMinutes, 0, "-"));
            if (limit - elapsed > 60) {
                message = "We found %d suitable stop%s that fit your time. There is still room to explore at your own pace."
                        .formatted(selected.size(), selected.size() == 1 ? "" : "s");
            } else {
                message = "";
            }
        }
        return new Schedule(List.copyOf(selected), List.copyOf(stops), elapsed, travelTotal, distanceTotal, message);
    }

    private Schedule scheduleDays(TripRequest request, City city, List<PlaceSuggestion> ranked) {
        Map<String, List<PlaceSuggestion>> remainingByZone = new LinkedHashMap<>();
        for (PlaceSuggestion place : ranked) {
            remainingByZone.computeIfAbsent(place.zone(), ignored -> new ArrayList<>()).add(place);
        }

        List<PlaceSuggestion> selected = new ArrayList<>();
        List<ItineraryStop> stops = new ArrayList<>();
        int totalMinutes = 0;
        int totalTravelMinutes = 0;
        double totalDistance = 0;

        for (int day = 1; day <= request.durationValue(); day++) {
            List<PlaceSuggestion> zonePlaces = remainingByZone.values().stream()
                    .filter(places -> !places.isEmpty())
                    .max(Comparator.comparingInt(places ->
                            score(places.get(0), request.mood().toLowerCase(Locale.ROOT), request.budget().toLowerCase(Locale.ROOT))))
                    .orElse(List.of());
            if (zonePlaces.isEmpty()) {
                break;
            }

            List<PlaceSuggestion> dayPlaces = new ArrayList<>();
            int elapsed = 0;
            int dayTravel = 0;
            double dayDistance = 0;
            double latitude = city.latitude();
            double longitude = city.longitude();

            while (!zonePlaces.isEmpty()) {
                PlaceSuggestion next = nearestPlace(zonePlaces, latitude, longitude);
                double legDistance = routeDistance(latitude, longitude, next.latitude(), next.longitude());
                int legMinutes = travelMinutes(legDistance, request.travelMode());
                int breakMinutes = 30;
                if (DAY_START_MINUTES + elapsed + legMinutes + next.visitDurationMinutes() + breakMinutes > DAY_END_MINUTES) {
                    break;
                }

                int start = DAY_START_MINUTES + elapsed + legMinutes;
                int end = start + next.visitDurationMinutes();
                stops.add(stop(day, start, end, next, legMinutes, next.description()));
                dayPlaces.add(next);
                selected.add(next);
                elapsed += legMinutes + next.visitDurationMinutes();
                dayTravel += legMinutes;
                dayDistance += legDistance;
                latitude = next.latitude();
                longitude = next.longitude();
                zonePlaces.remove(next);
            }

            if (dayPlaces.isEmpty()) {
                PlaceSuggestion next = zonePlaces.get(0);
                zonePlaces.remove(next);
            } else {
                if (dayPlaces.size() > 1) {
                    int breakStart = DAY_START_MINUTES + elapsed;
                    stops.add(new ItineraryStop(day, formatTime(breakStart), formatTime(breakStart + 30),
                            formatTime(breakStart), "Meal / rest break", "Within " + dayPlaces.get(0).zone(),
                            "A short buffer for lunch or a relaxed pause.", "coffee", 30, 0, dayPlaces.get(0).zone()));
                    elapsed += 30;
                }
                totalMinutes += elapsed;
                totalTravelMinutes += dayTravel;
                totalDistance += dayDistance;
            }
        }

        long scheduledDays = stops.stream()
                .filter(stop -> !stop.title().equals("Meal / rest break"))
                .map(ItineraryStop::dayNumber)
                .distinct()
                .count();
        String message = selected.isEmpty()
                ? "We couldn't find enough places for this trip. Try another city or a shorter plan."
                : scheduledDays < request.durationValue()
                        ? "We found %d unique places across %d of your %d requested days. No places were repeated."
                                .formatted(selected.size(), scheduledDays, request.durationValue())
                        : "";
        return new Schedule(List.copyOf(selected), List.copyOf(stops), totalMinutes, totalTravelMinutes, totalDistance, message);
    }

    private ItineraryStop stop(int day, int start, int end, PlaceSuggestion place, int travelMinutes, String note) {
        return new ItineraryStop(day, formatTime(start), formatTime(end), formatTime(start), place.name(),
                place.name(), note, "map-pin", place.visitDurationMinutes(), travelMinutes, place.zone());
    }

    private PlaceSuggestion nearestPlace(List<PlaceSuggestion> places, double latitude, double longitude) {
        return places.stream()
                .min(Comparator.comparingDouble(place ->
                        routeDistance(latitude, longitude, place.latitude(), place.longitude())))
                .orElseThrow();
    }

    private List<PlaceSuggestion> rankedPlaces(TripRequest request, City city) {
        String mood = request.mood().toLowerCase(Locale.ROOT);
        String budget = request.budget().toLowerCase(Locale.ROOT);
        List<PlaceSuggestion> places = city.places().stream()
                .filter(place -> city.name().equalsIgnoreCase(place.city()))
                .filter(place -> !request.indoorOnly() || isIndoorPlace(place))
                .map(place -> new PlaceSuggestion(place.name(), place.category(), place.description(), place.rating(),
                        "%.1f km".formatted(routeDistance(request.latitude(), request.longitude(), place.lat(), place.lng())),
                        place.image(), place.lat(), place.lng(), place.bestFor(), city.name(), place.zone(),
                        place.visitDurationMinutes() == null ? 60 : place.visitDurationMinutes(),
                        place.visitDurationMinutes() == null ? 60 : place.visitDurationMinutes(),
                        place.moods(), place.budget(), place.lat(), place.lng(),
                        place.bestTime(), place.difficulty(), place.trekDuration(), place.bestSeason(),
                        place.distanceFromCity(), place.safetyNote(), place.dataNote()))
                .sorted(Comparator.comparingInt((PlaceSuggestion place) -> -score(place, mood, budget))
                        .thenComparingDouble(place -> parseDistance(place.distance())))
                .toList();
        return places;
    }

    private boolean isIndoorPlace(LocalPlace place) {
        String category = place.category().toLowerCase(Locale.ROOT);
        String name = place.name().toLowerCase(Locale.ROOT);
        return category.contains("cafe") || category.contains("shopping") || category.contains("museum")
                || name.contains("temple") || name.contains("ganpati");
    }

    private int score(PlaceSuggestion place, String mood, String budget) {
        String searchable = (place.category() + " " + place.bestFor() + " " + place.description()).toLowerCase(Locale.ROOT);
        int score = place.rating() == null ? 0 : (int) Math.round(place.rating());
        if (searchable.contains(mood)) score += 10;
        if ("Pune".equalsIgnoreCase(place.city()) && place.mood() != null
                && place.mood().stream().anyMatch(value -> value.equalsIgnoreCase(mood))) score += 8;
        if ("Pune".equalsIgnoreCase(place.city()) && (mood.contains("trek") || mood.contains("adventure"))
                && place.category().equalsIgnoreCase("Trekking")) score += 20;
        if ((mood.contains("trek") || mood.contains("adventure"))
                && (searchable.contains("trek") || searchable.contains("nature") || searchable.contains("hill"))) score += 12;
        if (mood.contains("sunset") && searchable.contains("sunset")) score += 12;
        if (mood.contains("shopping") && searchable.contains("shopping")) score += 12;
        if (mood.contains("dessert") && (searchable.contains("dessert") || searchable.contains("cafe"))) score += 10;
        if (mood.contains("surprise")) score += 6;
        if (budget.equals("low") && searchable.contains("budget")) score += 4;
        if ((budget.equals("premium") || budget.equals("high")) && searchable.contains("premium")) score += 4;
        if (budget.equals("medium") && searchable.contains("balanced")) score += 4;
        return score;
    }

    private City cityFor(String cityName) {
        if (cityName == null || cityName.isBlank() || "Amravati".equalsIgnoreCase(cityName)) {
            return amravati();
        }
        if ("Pune".equalsIgnoreCase(cityName)) {
            return pune();
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported city: " + cityName);
    }

    private City amravati() {
        List<LocalPlace> places = List.of(
                new LocalPlace("Maltekdi Sunset Point", "Sunset", "Hill-side sunset point with a wide city view.", 4.7, "/images/places/amravati/amravati-sunset.png", 20.9457, 77.7602, "sunset date photo hill budget balanced", "West", 60),
                new LocalPlace("Tapadia City Centre Mall", "Shopping", "Popular mall for shopping, food, movies, and rainy-day plans.", 4.5, "/images/places/amravati/tcc-mall.png", 20.9329, 77.7529, "shopping indoor food date premium balanced", "Central", 90),
                new LocalPlace("After Cafe", "Cafe", "Cozy cafe-style stop for dates, friends, snacks, and evening hangouts.", 4.6, "/images/places/amravati/after-cafe.png", 20.9338, 77.7799, "cafe date dessert balanced", "Central", 60),
                new LocalPlace("Rooftop Cafe", "Cafe", "Open-air cafe mood with evening lights and date-friendly seating.", 4.4, "/images/places/amravati/rooftop-cafe.png", 20.9389, 77.7726, "cafe date dessert rooftop premium", "Central", 75),
                new LocalPlace("Modern Cafe Lounge", "Cafe", "Stylish indoor cafe for photos, coffee, and relaxed conversations.", 4.4, "/images/places/amravati/modern-cafe.png", 20.9412, 77.7861, "cafe date dessert premium", "East", 60),
                new LocalPlace("Wadali Garden Area", "Nature", "Green, calm, budget-friendly outing for walks and family time.", 4.3, "/images/places/amravati/bamboo-garden.png", 20.9242, 77.7932, "nature family budget peaceful", "East", 75),
                new LocalPlace("Ambadevi Temple", "Heritage", "Historic temple connected with the city's cultural identity.", 4.8, "/images/places/amravati/ambadevi-temple.png", 20.9332, 77.7515, "heritage peaceful family budget", "Central", 60),
                new LocalPlace("Irwin Square", "City Spot", "Central city landmark, useful as a starting meeting point.", 4.2, "/images/places/amravati/irwin-square.png", 20.9318, 77.7588, "city budget meeting quick", "Central", 45),
                new LocalPlace("Airport Viewpoint", "City Spot", "A different kind of photo stop for aviation lovers.", 4.1, "/images/places/amravati/amravati-airport.png", 20.8124, 77.7262, "surprise photo drive premium", "Airport", 45),
                new LocalPlace("Amravati", "Chikhaldara Ghat Drive", "Trekking", "Longer nature escape for hills, mist, and adventure.", 4.8,
                        "/images/places/amravati/chikhaldara-ghat.png", 21.4050, 77.3290,
                        "trekking nature hill adventure premium full day", "Chikhaldara", 180,
                        List.of("trekking", "adventure", "nature"), "high", "Start early", "moderate", 4.0,
                        "Post-monsoon and winter", null,
                        "Check local trail and road conditions, carry water, and avoid storms.",
                        "Approximate trek duration; distance from city not set. Verify coordinates and local conditions."),
                new LocalPlace("Muktagiri Jain Temple", "Heritage", "Peaceful temple trip near the hills, best for a longer spiritual route.", 4.7, "/images/places/amravati/muktagiri.png", 21.2607, 77.2965, "heritage nature peaceful full day", "Muktagiri", 120)
        ).stream().map(place -> place.withCity("Amravati")).toList();
        return new City("Amravati", 20.9374, 77.7796,
                "Check local conditions before heading out; keep indoor cafes and shopping as a rainy-day backup.", places);
    }

    private City pune() {
        // verify coordinates before production use; several outing pins and estimates are approximate.
        List<LocalPlace> places = List.of(
                trek("Sinhagad", "18.3663", "73.7559", "Sinhagad side", "hard", 4.0, 35, "Monsoon and winter", "Use marked trails, carry water, check weather and access, and avoid exposed routes during storms."),
                trek("Rajgad", "18.2466", "73.6824", "Rajgad side", "hard", 6.0, 60, "Post-monsoon and winter", "Long fort walk; start early, carry water, check current access and weather, and avoid storms."),
                trek("Torna", "18.2760", "73.6210", "Torna side", "hard", 6.0, 65, "Post-monsoon and winter", "Steep sections may be slippery; use suitable footwear and check current access and weather."),
                trek("Lohagad", "18.7100", "73.4750", "Lonavala side", "moderate", 3.0, 65, "Post-monsoon and winter", "Use marked paths, expect wet steps in monsoon, and check weather and access before travel."),
                trek("Visapur", "18.7240", "73.4900", "Lonavala side", "moderate", 4.0, 65, "Post-monsoon and winter", "Use marked paths, expect slippery sections in rain, and check local weather and access."),
                trek("Tikona", "18.6290", "73.5100", "Lonavala side", "moderate", 3.0, 55, "Post-monsoon and winter", "Some sections are steep; use suitable footwear and check weather and access."),
                trek("Korigad", "18.6300", "73.3900", "Lonavala side", "moderate", 3.0, 90, "Post-monsoon and winter", "Use marked paths and check local weather, access, and trail conditions."),
                local("Pashan Lake", "Nature", "Urban lake and green space for a relaxed nature stop.", 18.5430, 73.7850, "West Pune", 60, List.of("nature", "picnic", "birdwatching"), "low", "Early morning"),
                local("Khadakwasla Dam", "Nature", "Waterfront stop outside the central city; follow local access guidance.", 18.4420, 73.7700, "Sinhagad side", 60, List.of("nature", "picnic", "sunset"), "low", "Morning or late afternoon"),
                local("Panshet Dam", "Nature", "Dam and outdoor area; check current access and activities locally.", 18.3650, 73.6100, "Panshet side", 90, List.of("nature", "picnic", "adventure"), "medium", "Daytime"),
                local("Varasgaon Dam", "Nature", "Reservoir landscape and outdoor stop; check local access before visiting.", 18.3850, 73.7300, "Varasgaon side", 75, List.of("nature", "picnic"), "low", "Morning or late afternoon"),
                local("Mulshi Lake", "Nature", "Scenic reservoir area suited to a longer nature outing.", 18.5200, 73.5000, "Mulshi side", 120, List.of("nature", "picnic", "sunset"), "medium", "Daytime"),
                local("Tamhini Ghat", "Nature", "Mountain pass known for scenic drives; use caution in heavy rain.", 18.4700, 73.4200, "Mulshi side", 150, List.of("nature", "adventure", "viewpoint"), "medium", "Daytime"),
                local("Bhimashankar", "Nature", "Forest and temple destination requiring a longer day trip.", 19.0720, 73.5350, "Bhimashankar side", 180, List.of("nature", "heritage", "trekking"), "medium", "Start early"),
                local("Vetal Tekdi", "Viewpoint", "Popular hill and walking area within Pune.", 18.5230, 73.8200, "University side", 75, List.of("trekking", "adventure", "viewpoint", "sunset"), "low", "Early morning or sunset"),
                local("Parvati Hill", "Viewpoint", "Hilltop temple complex and viewpoint over the city.", 18.4965, 73.8445, "City center", 75, List.of("trekking", "adventure", "viewpoint", "heritage"), "low", "Morning or sunset"),
                local("Taljai Hills", "Viewpoint", "Green hill area with walking paths and city views.", 18.4800, 73.8500, "South Pune", 75, List.of("trekking", "adventure", "viewpoint", "nature"), "low", "Early morning"),
                local("Bhamchandra Hills", "Viewpoint", "Hill and temple outing near Dehu; plan as a separate excursion.", 18.7300, 73.7900, "Dehu side", 120, List.of("trekking", "adventure", "viewpoint", "heritage"), "low", "Early morning"),
                local("Shaniwar Wada", "Heritage", "Historic fortification and landmark in the old city.", 18.5195, 73.8553, "City center", 90, List.of("heritage", "history", "culture"), "low", "Morning"),
                local("Aga Khan Palace", "Heritage", "Historic palace and memorial site in Pune.", 18.5527, 73.9015, "East Pune", 90, List.of("heritage", "history", "culture"), "medium", "Morning or afternoon"),
                local("Dagdusheth Ganpati Temple", "Heritage", "Well-known Ganpati temple in the old city.", 18.5164, 73.8560, "City center", 60, List.of("heritage", "culture", "spiritual"), "low", "Morning"),
                local("Pataleshwar Caves", "Heritage", "Rock-cut cave temple and a quieter historic stop.", 18.5308, 73.8475, "City center", 60, List.of("heritage", "history", "culture"), "low", "Morning"),
                local("Koregaon Park", "Cafe", "Neighborhood with cafes and dining options; choose an individual venue locally.", 18.5362, 73.8939, "East Pune", 90, List.of("date", "cafe", "dessert", "food"), "high", "Evening"),
                local("FC Road", "Shopping", "Lively shopping and dining street with cafes.", 18.5280, 73.8415, "City center", 90, List.of("shopping", "cafe", "dessert", "food"), "medium", "Afternoon or evening"),
                local("MG Road", "Shopping", "Central shopping and dining district.", 18.5130, 73.8790, "Camp", 90, List.of("shopping", "food"), "medium", "Afternoon"),
                local("Phoenix Marketcity", "Shopping", "Large indoor shopping and dining destination.", 18.5621, 73.9167, "East Pune", 120, List.of("shopping", "food", "family"), "high", "Anytime"),
                local("Seasons Mall", "Shopping", "Indoor shopping and dining destination in Hadapsar.", 18.5010, 73.9270, "Hadapsar", 120, List.of("shopping", "food", "family"), "high", "Anytime")
        ).stream().map(place -> place.withCity("Pune")).toList();
        return new City("Pune", 18.5204, 73.8567,
                "Check local conditions before heading out; keep indoor museums, cafes, and shopping as a rainy-day backup.", places);
    }

    private LocalPlace local(String name, String category, String description, double lat, double lng, String zone,
                             int visitMinutes, List<String> moods, String budget, String bestTime) {
        return new LocalPlace("", name, category, description, 0.0, puneImage(name, false),
                lat, lng, String.join(" ", moods), zone, visitMinutes, moods, budget, bestTime,
                null, null, null, null, null,
                "Approximate location pin, visit-time estimate, and budget category; verify local details before travel.");
    }

    private LocalPlace trek(String name, String latitude, String longitude, String zone, String difficulty,
                            double durationHours, double distanceFromCity, String bestSeason, String safetyNote) {
        return new LocalPlace("", name, "Trekking", name + " is a fort trekking destination near Pune.", 0.0,
                puneImage(name, true), Double.parseDouble(latitude), Double.parseDouble(longitude),
                "trekking adventure nature fort", zone, (int) Math.round(durationHours * 60),
                List.of("trekking", "adventure", "nature", "heritage"), "low", "Start early",
                difficulty, durationHours, bestSeason, distanceFromCity, safetyNote,
                "Approximate coordinates, trek duration, and driving distance from Pune; verify route, access, and current conditions.");
    }

    private String puneImage(String name, boolean fort) {
        String fileName = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        String extension = name.equalsIgnoreCase("Torna") ? ".avif" : ".jpg";
        return "/images/places/pune/" + fileName + (fort ? "-fort" : "") + extension;
    }

    private int travelMinutes(double distanceKm, String mode) {
        double speed = switch (mode.toLowerCase(Locale.ROOT)) {
            case "walking" -> 4.5;
            case "bike" -> 22;
            case "public transport" -> 18;
            default -> 25;
        };
        return distanceKm == 0 ? 0 : (int) Math.ceil(distanceKm / speed * 60) + 5;
    }

    private double routeDistance(double fromLatitude, double fromLongitude, double toLatitude, double toLongitude) {
        double earthRadiusKm = 6371.0;
        double latDistance = Math.toRadians(toLatitude - fromLatitude);
        double lonDistance = Math.toRadians(toLongitude - fromLongitude);
        double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
                + Math.cos(Math.toRadians(fromLatitude)) * Math.cos(Math.toRadians(toLatitude))
                * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);
        return earthRadiusKm * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)) * 1.3;
    }

    private double parseDistance(String distance) {
        return Double.parseDouble(distance.replace(" km", ""));
    }

    private String formatTime(int minutes) {
        int normalized = minutes % (24 * 60);
        int hour = normalized / 60;
        int minute = normalized % 60;
        return "%02d:%02d %s".formatted(hour % 12 == 0 ? 12 : hour % 12, minute, hour < 12 ? "AM" : "PM");
    }

    private String formatDuration(int minutes) {
        return "%d hr %d min".formatted(minutes / 60, minutes % 60);
    }

    private String vibeFor(String mood) {
        return switch (mood.toLowerCase(Locale.ROOT)) {
            case "date" -> "A relaxed plan with cafes, local highlights, and easy travel";
            case "trekking", "adventure" -> "Nature, hill views, and an outdoor adventure route";
            case "sunset" -> "A golden-hour plan with scenic stops";
            case "shopping" -> "Shopping, food, and indoor comfort";
            case "dessert" -> "Cafe-hopping and sweet stops";
            default -> "A balanced plan with local highlights";
        };
    }

    private String capitalize(String value) {
        if (value == null || value.isBlank()) return "Special";
        return value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1).toLowerCase(Locale.ROOT);
    }

    private record LocalPlace(String city, String name, String category, String description, double rating, String image,
                              double lat, double lng, String bestFor, String zone, Integer visitDurationMinutes,
                              List<String> moods, String budget, String bestTime, String difficulty, Double trekDuration,
                              String bestSeason, Double distanceFromCity, String safetyNote, String dataNote) {
        private LocalPlace(String name, String category, String description, double rating, String image,
                           double lat, double lng, String bestFor, String zone, Integer visitDurationMinutes) {
            this("", name, category, description, rating, image, lat, lng, bestFor, zone, visitDurationMinutes,
                    moodsForData(category, bestFor), budgetFor(bestFor), null, null, null, null, null, null, null);
        }

        private LocalPlace withCity(String selectedCity) {
            return new LocalPlace(selectedCity, name, category, description, rating, image, lat, lng, bestFor, zone,
                    visitDurationMinutes, moods, budget, bestTime, difficulty, trekDuration, bestSeason,
                    distanceFromCity, safetyNote, dataNote);
        }

        private static List<String> moodsForData(String category, String bestFor) {
            String text = (category + " " + bestFor).toLowerCase(Locale.ROOT);
            List<String> values = new ArrayList<>();
            for (String mood : List.of("date", "trekking", "adventure", "sunset", "shopping", "dessert", "nature", "heritage")) {
                if (text.contains(mood) || (mood.equals("adventure") && text.contains("trek"))) values.add(mood);
            }
            return List.copyOf(values);
        }

        private static String budgetFor(String bestFor) {
            String text = bestFor.toLowerCase(Locale.ROOT);
            if (text.contains("budget")) return "low";
            if (text.contains("premium")) return "high";
            return "medium";
        }
    }

    private record City(String name, double latitude, double longitude, String weatherTip, List<LocalPlace> places) {
    }

    public record CityInfo(String name, double latitude, double longitude) {
    }

    private record Schedule(List<PlaceSuggestion> places, List<ItineraryStop> stops, int totalMinutes,
                            int travelMinutes, double distanceKm, String message) {
    }
}
