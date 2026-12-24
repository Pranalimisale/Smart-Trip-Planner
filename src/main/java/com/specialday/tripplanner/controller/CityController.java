package com.specialday.tripplanner.controller;

import com.specialday.tripplanner.service.TripPlannerService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cities")
public class CityController {
    private final TripPlannerService tripPlannerService;

    public CityController(TripPlannerService tripPlannerService) {
        this.tripPlannerService = tripPlannerService;
    }

    @GetMapping
    public List<TripPlannerService.CityInfo> supportedCities() {
        return tripPlannerService.supportedCities();
    }
}
