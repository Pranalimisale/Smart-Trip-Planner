package com.specialday.tripplanner.config;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ClientConfigController {
    private final String googleMapsApiKey;

    public ClientConfigController(@Value("${google.maps.api-key:}") String googleMapsApiKey) {
        this.googleMapsApiKey = googleMapsApiKey;
    }

    @GetMapping("/api/config")
    public Map<String, Object> config() {
        return Map.of(
                "googleMapsEnabled", googleMapsApiKey != null && !googleMapsApiKey.isBlank(),
                "googleMapsApiKey", googleMapsApiKey == null ? "" : googleMapsApiKey
        );
    }
}
