package com.specialday.tripplanner.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.specialday.tripplanner.model.WeatherForecast;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class WeatherService {
    private static final Logger logger = LoggerFactory.getLogger(WeatherService.class);
    private static final Duration CACHE_LIFETIME = Duration.ofMinutes(30);
    private static final int FORECAST_DAYS = 16;
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build();

    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<CacheKey, CacheEntry> cache = new ConcurrentHashMap<>();

    public WeatherService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public WeatherForecast forecast(double latitude, double longitude, LocalDate date) {
        LocalDate today = LocalDate.now();
        if (date.isBefore(today) || date.isAfter(today.plusDays(FORECAST_DAYS))) {
            return WeatherForecast.unavailable(date);
        }

        CacheKey key = new CacheKey(Math.round(latitude * 100) / 100.0,
                Math.round(longitude * 100) / 100.0, date);
        CacheEntry cached = cache.get(key);
        if (cached != null && cached.expiresAt().isAfter(LocalDateTime.now())) {
            return cached.forecast();
        }

        WeatherForecast forecast = fetchForecast(key.latitude(), key.longitude(), date);
        cache.put(key, new CacheEntry(forecast, LocalDateTime.now().plus(CACHE_LIFETIME)));
        cache.entrySet().removeIf(entry -> entry.getValue().expiresAt().isBefore(LocalDateTime.now()));
        return forecast;
    }

    private WeatherForecast fetchForecast(double latitude, double longitude, LocalDate date) {
        String url = "https://api.open-meteo.com/v1/forecast?latitude=%s&longitude=%s"
                .formatted(latitude, longitude)
                + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max,weather_code"
                + "&timezone=auto&start_date=" + encode(date.toString())
                + "&end_date=" + encode(date.toString());

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(6))
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                logger.warn("Open-Meteo returned HTTP {} for {}", response.statusCode(), date);
                return WeatherForecast.unavailable(date);
            }
            return parseForecast(response.body(), date);
        } catch (IOException exception) {
            logger.warn("Open-Meteo request failed for {}", date, exception);
            return WeatherForecast.unavailable(date);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            logger.warn("Open-Meteo request was interrupted for {}", date, exception);
            return WeatherForecast.unavailable(date);
        } catch (IllegalArgumentException exception) {
            logger.warn("Open-Meteo returned an invalid response for {}", date, exception);
            return WeatherForecast.unavailable(date);
        }
    }

    private WeatherForecast parseForecast(String body, LocalDate requestedDate) throws IOException {
        JsonNode daily = objectMapper.readTree(body).path("daily");
        JsonNode times = daily.path("time");
        int dayIndex = -1;
        for (int index = 0; index < times.size(); index++) {
            if (requestedDate.toString().equals(times.get(index).asText())) {
                dayIndex = index;
                break;
            }
        }
        if (dayIndex < 0) {
            return WeatherForecast.unavailable(requestedDate);
        }

        Double max = valueAt(daily.path("temperature_2m_max"), dayIndex);
        Double min = valueAt(daily.path("temperature_2m_min"), dayIndex);
        Integer rain = integerAt(daily.path("precipitation_probability_max"), dayIndex);
        Double wind = valueAt(daily.path("wind_speed_10m_max"), dayIndex);
        Integer code = integerAt(daily.path("weather_code"), dayIndex);
        if (max == null || rain == null || wind == null || code == null) {
            return WeatherForecast.unavailable(requestedDate);
        }

        boolean thunderstorm = code >= 95 && code <= 99;
        boolean badWeather = rain >= 60 || thunderstorm || wind >= 40;
        return new WeatherForecast(true, requestedDate, max, min, rain, wind, code,
                iconFor(code), summaryFor(code), badWeather, rain >= 40);
    }

    private Double valueAt(JsonNode values, int index) {
        JsonNode value = values.path(index);
        return value.isNumber() ? value.asDouble() : null;
    }

    private Integer integerAt(JsonNode values, int index) {
        JsonNode value = values.path(index);
        return value.isNumber() ? value.asInt() : null;
    }

    private String iconFor(int code) {
        if (code == 0) return "\u2600";
        if (code <= 3) return "\u2601";
        if (code <= 48) return "\u3030";
        if (code <= 67 || (code >= 80 && code <= 82)) return "\u2602";
        if (code >= 71 && code <= 77) return "\u2744";
        if (code >= 95) return "\u26A1";
        return "\u2601";
    }

    private String summaryFor(int code) {
        if (code == 0) return "Clear";
        if (code <= 3) return "Partly cloudy";
        if (code <= 48) return "Fog";
        if (code <= 67 || (code >= 80 && code <= 82)) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 95) return "Thunderstorm";
        return "Cloudy";
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private record CacheKey(double latitude, double longitude, LocalDate date) {
    }

    private record CacheEntry(WeatherForecast forecast, LocalDateTime expiresAt) {
    }
}
