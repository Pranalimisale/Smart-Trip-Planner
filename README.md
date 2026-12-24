# AI Trip Planner

A Java Spring Boot web app that creates personalized city itineraries using mood, location, budget, travel mode, and trip duration.

## Features

- Responsive animated travel UI
- Mood, budget, trip-duration, and travel-mode planner
- City-aware recommendations for supported locations
- Separate Amravati and Pune place catalogs, with city, mood, budget, zone, and optional trek metadata
- Browser geolocation support for nearer sorting
- Backend itinerary generation API with hourly and multi-day routes
- Supported-city and city-filtered recommendations endpoints
- Local place data with visit-duration and neighborhood-zone details
- Light/dark themes, scroll reveals, staggered timeline motion, and reduced-motion support
- Date-specific Open-Meteo forecasts, itinerary weather badges, and bad-weather indoor replanning
- Place image fallback from local assets to attributed Google Place Photos, then gradient placeholders
- Google Maps JavaScript hook for real maps
- Local save/share itinerary support in the browser

## Run

```bash
mvn spring-boot:run
```

Then open:

```text
http://localhost:8080
```

## Deploy to Railway

The project is a Java 17 Spring Boot application. It reads Railway's assigned port from `PORT` and an optional Google Maps key from `GOOGLE_MAPS_API_KEY`.

1. Create a new, empty repository on GitHub (do not initialize it with another README).
2. From PowerShell, open this project folder and push it:

```powershell
cd "C:\path\to\ai-trip-planner-vscode"
git init -b main
git add .
git commit -m "Initial trip planner"
git remote add origin https://github.com/YOUR-USERNAME/YOUR-REPOSITORY.git
git push -u origin main
```

Replace the example `cd` path and GitHub URL with your own values. The repository's `.gitignore` excludes Maven output, IDE settings, logs, and `.env` files. Never commit API keys.

3. In Railway, create a project from the GitHub repository and deploy the root of the repository. Railway should detect the Maven `pom.xml`; if it asks for commands, use `mvn clean package` to build and `java -jar target/ai-trip-planner-0.0.1-SNAPSHOT.jar` to start.
4. If using Google Maps, add `GOOGLE_MAPS_API_KEY` in the Railway service's Variables, using a browser-restricted key with the required Maps JavaScript, Places, and Directions APIs enabled. The app also works without this variable, but uses the map placeholder and omits live Google results.
5. Wait for the deployment to finish, generate a public domain in Railway's networking settings, then open that URL and test both cities, a trip plan, and `/api/weather`.

## Google Maps Setup

1. Create a Google Cloud API key.
2. Enable Maps JavaScript API, Places API, and Directions API.
3. In `src/main/resources/application.properties`, set:

```properties
google.maps.api-key=YOUR_KEY_HERE
```

4. In production, restrict the key by domain and API.

The app runs without a key using a stylish placeholder map and demo recommendations.

## Trip duration

Choose a 2, 3, 4, 6, 8, 10, or 12-hour route, or a trip lasting 1 to 5 days. Multi-day routes group stops by neighborhood and avoid repeating places.

## Weather

The backend exposes `GET /api/weather?lat=...&lng=...&date=YYYY-MM-DD` using Open-Meteo, which does not require an API key. Forecast responses are cached for about 30 minutes. Dates beyond the 16-day forecast window show an unavailable forecast without preventing itinerary generation.

## Themes and place images

The theme toggle follows the system preference until the user chooses a theme, then saves that choice in browser storage. Scroll and timeline animations respect the reduced-motion preference. Place cards prefer local files under `src/main/resources/static/images/places/<city>/`, use attributed Google Place Photos when the Maps/Places key is configured, and otherwise show a category placeholder.

## City data and routing

The backend loads only the selected city's catalog when planning or requesting recommendations. Pune trail coordinates and trip details are approximate planning data and should be verified before travel. Google Places and Directions results are cached in the browser for the current page session. Directions requests run only after a trip is generated.
