package com.specialday.tripplanner.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;

public record TripRequest(
        @NotBlank String mood,
        @NotBlank String budget,
        @NotBlank String travelMode,
        @NotNull @Min(1) @Max(12) Integer durationValue,
        @NotBlank @Pattern(regexp = "(?i)hours|days") String durationUnit,
        @NotNull @Min(-90) @Max(90) Double latitude,
        @NotNull @Min(-180) @Max(180) Double longitude,
        String city,
        boolean indoorOnly
) {
    public TripRequest(String mood, String budget, String travelMode, Integer durationValue, String durationUnit,
                       Double latitude, Double longitude, String city) {
        this(mood, budget, travelMode, durationValue, durationUnit, latitude, longitude, city, false);
    }

    public TripRequest withCity(String selectedCity) {
        return new TripRequest(mood, budget, travelMode, durationValue, durationUnit, latitude, longitude, selectedCity, indoorOnly);
    }

    public TripRequest withIndoorOnly(boolean selected) {
        return new TripRequest(mood, budget, travelMode, durationValue, durationUnit, latitude, longitude, city, selected);
    }

    @AssertTrue(message = "Duration must be 2, 3, 4, 6, 8, 10, or 12 hours, or 1 to 5 days")
    public boolean isDurationAllowed() {
        if (durationValue == null || durationUnit == null) return true;
        if (durationUnit.equalsIgnoreCase("hours")) {
            return durationValue == 2 || durationValue == 3 || durationValue == 4 || durationValue == 6
                    || durationValue == 8 || durationValue == 10 || durationValue == 12;
        }
        return durationUnit.equalsIgnoreCase("days") && durationValue <= 5;
    }
}
