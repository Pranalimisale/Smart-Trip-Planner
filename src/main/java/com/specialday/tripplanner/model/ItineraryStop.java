package com.specialday.tripplanner.model;

public record ItineraryStop(
        int dayNumber,
        String startTime,
        String endTime,
        String time,
        String title,
        String place,
        String note,
        String icon,
        int visitDurationMinutes,
        int travelMinutes,
        String zone
) {
}
