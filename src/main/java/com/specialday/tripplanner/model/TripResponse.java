package com.specialday.tripplanner.model;

import java.util.List;

public record TripResponse(
        String title,
        String vibe,
        String estimatedBudget,
        String estimatedTravelTime,
        String weatherTip,
        List<PlaceSuggestion> places,
        List<ItineraryStop> timeline,
        String totalDuration,
        String totalTravelDistance,
        String message
) {
}
