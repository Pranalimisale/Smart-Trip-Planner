package com.specialday.tripplanner.model;

import java.time.LocalDate;

public record WeatherForecast(
        boolean available,
        LocalDate date,
        Double temperatureMax,
        Double temperatureMin,
        Integer rainChance,
        Double windSpeed,
        Integer weatherCode,
        String icon,
        String summary,
        boolean badWeather,
        boolean trekkingWarning
) {
    public static WeatherForecast unavailable(LocalDate date) {
        return new WeatherForecast(false, date, null, null, null, null, null, "?", "Forecast not available", false, false);
    }
}
