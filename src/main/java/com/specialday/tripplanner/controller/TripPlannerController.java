package com.specialday.tripplanner.controller;

import com.specialday.tripplanner.model.TripRequest;
import com.specialday.tripplanner.model.TripResponse;
import com.specialday.tripplanner.service.TripPlannerService;
import com.specialday.tripplanner.model.PlaceSuggestion;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/api/trips")
public class TripPlannerController {
    private final TripPlannerService tripPlannerService;

    public TripPlannerController(TripPlannerService tripPlannerService) {
        this.tripPlannerService = tripPlannerService;
    }

    @PostMapping("/plan")
    public TripResponse planTrip(
            @Valid @RequestBody TripRequest request,
            @RequestParam(name = "city", required = false) String city) {
        return tripPlannerService.plan(city == null || city.isBlank() ? request : request.withCity(city));
    }

    @GetMapping("/recommendations")
    public List<PlaceSuggestion> recommendations(
            @RequestParam(name = "city", defaultValue = "Amravati") String city,
            @RequestParam(name = "mood", defaultValue = "surprise") String mood,
            @RequestParam(name = "budget", defaultValue = "medium") String budget,
            @RequestParam(name = "latitude", required = false) Double latitude,
            @RequestParam(name = "longitude", required = false) Double longitude) {
        return tripPlannerService.recommendations(city, mood, budget, latitude, longitude);
    }
}
