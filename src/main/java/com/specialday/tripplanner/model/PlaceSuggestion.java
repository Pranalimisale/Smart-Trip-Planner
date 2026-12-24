package com.specialday.tripplanner.model;

import java.util.List;

public record PlaceSuggestion(
        String name,
        String category,
        String description,
        Double rating,
        String distance,
        String image,
        double latitude,
        double longitude,
        String bestFor,
        String city,
        String zone,
        Integer visitDurationMinutes,
        Integer visitDuration,
        List<String> mood,
        String budget,
        Double lat,
        Double lng,
        String bestTime,
        String difficulty,
        Double trekDuration,
        String bestSeason,
        Double distanceFromCity,
        String safetyNote,
        String dataNote
) {
}
