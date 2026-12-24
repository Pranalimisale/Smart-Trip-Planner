# Setup Guide

## Required Software

- JDK 17 or newer
- Maven 3.9 or newer
- A browser such as Chrome or Edge

## Start The Project

Open a terminal in this folder:

```text
C:\Users\acer.DESKTOP-BCLNPNH\Documents\Codex\2026-07-09\hey\outputs\ai-trip-planner
```

Run:

```bash
mvn spring-boot:run
```

Open:

```text
http://localhost:8080
```

## Add Google Maps

Open:

```text
src/main/resources/application.properties
```

Set:

```properties
google.maps.api-key=YOUR_GOOGLE_MAPS_API_KEY
```

Enable these APIs in Google Cloud:

- Maps JavaScript API
- Places API
- Directions API

## Main API

```http
POST /api/trips/plan
```

Example body:

```json
{
  "mood": "date",
  "budget": "medium",
  "travelMode": "car",
  "durationValue": 4,
  "durationUnit": "hours",
  "latitude": 20.9374,
  "longitude": 77.7796,
  "city": "Amravati"
}
```

`city` is optional and defaults to `Amravati`. It can also be supplied as a request parameter, for example `POST /api/trips/plan?city=Pune`.

```http
GET /api/cities
GET /api/trips/recommendations?city=Pune&mood=adventure&budget=medium
```

The Pune catalog includes approximate coordinates and planning estimates. Review the `dataNote` and trekking safety fields before relying on them for travel.
