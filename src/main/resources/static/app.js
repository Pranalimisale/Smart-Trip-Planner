const AMRAVATI = {
    latitude: 20.9374,
    longitude: 77.7796,
    city: "Amravati"
};

const state = {
    latitude: AMRAVATI.latitude,
    longitude: AMRAVATI.longitude,
    city: AMRAVATI.city,
    latestPlan: null,
    googleMapsEnabled: false,
    map: null,
    markers: [],
    placesCache: new Map(),
    directionsCache: new Map(),
    directionsService: null,
    directionsRenderer: null,
    cityCenters: new Map([
        [AMRAVATI.city, AMRAVATI],
        ["Pune", { city: "Pune", latitude: 18.5204, longitude: 73.8567 }]
    ]),
    pendingDirections: null,
    photoCache: new Map(),
    indoorOnly: false
};

const form = document.querySelector("#tripForm");
const locationBtn = document.querySelector("#locationBtn");
const locationStatus = document.querySelector("#locationStatus");
const surpriseBtn = document.querySelector("#surpriseBtn");
const saveBtn = document.querySelector("#saveBtn");
const shareBtn = document.querySelector("#shareBtn");
const citySelect = document.querySelector("#citySelect");
const durationUnitInputs = document.querySelectorAll("input[name='durationUnit']");
const hoursDuration = document.querySelector("#hoursDuration");
const daysDuration = document.querySelector("#daysDuration");
const hoursValue = document.querySelector("select[name='hoursValue']");
const daysValue = document.querySelector("select[name='daysValue']");
const tripDate = document.querySelector("#tripDate");
const themeToggle = document.querySelector("#themeToggle");
const weatherWarning = document.querySelector("#weatherWarning");
const weatherWarningDetails = document.querySelector("#weatherWarningDetails");
const indoorPlanBtn = document.querySelector("#indoorPlanBtn");
const chooseAnotherDayBtn = document.querySelector("#chooseAnotherDayBtn");

setDefaultTripDate();
initThemeToggle();
initScrollReveal();

document.addEventListener("error", (event) => {
    if (event.target.matches?.(".place-image")) handlePlaceImageError(event.target);
}, true);

form.addEventListener("submit", async (event) => {
    event.preventDefault();
    state.indoorOnly = false;
    slideTransition(document.querySelector("#planner"));
    await generatePlan(true);
});

durationUnitInputs.forEach((input) => input.addEventListener("change", () => {
    const daysSelected = input.value === "days" && input.checked;
    hoursDuration.hidden = daysSelected;
    daysDuration.hidden = !daysSelected;
    hoursValue.disabled = daysSelected;
    daysValue.disabled = !daysSelected;
    slideTransition(document.querySelector("#planner .duration-fieldset"));
}));

citySelect.addEventListener("change", () => {
    slideTransition(document.querySelector("#planner"));
    const selectedCity = state.cityCenters.get(citySelect.value);
    if (!selectedCity) {
        locationStatus.textContent = "The selected city is not available yet.";
        return;
    }
    state.city = selectedCity.city;
    state.latitude = selectedCity.latitude;
    state.longitude = selectedCity.longitude;
    locationStatus.textContent = `${state.city} center is active. Use your location to sort by nearby places.`;
    document.querySelector("#liveStatus").textContent = `Generate a route to discover live places near ${state.city}.`;
    document.querySelector("#livePlaces").innerHTML = "";
    renderMarkers([]);
    if (state.directionsRenderer) state.directionsRenderer.set("directions", null);
    state.pendingDirections = null;
    updateMapCenter();
});

locationBtn.addEventListener("click", () => {
    if (!navigator.geolocation) {
        locationStatus.textContent = "Geolocation is not supported in this browser.";
        return;
    }

    locationStatus.textContent = "Finding your location...";
    navigator.geolocation.getCurrentPosition(
        (position) => {
            state.latitude = position.coords.latitude;
            state.longitude = position.coords.longitude;
            locationStatus.textContent = "Location added. Places will be sorted by distance from you.";
            updateMapCenter();
        },
        () => {
            locationStatus.textContent = `${state.city} center is still active because location permission was blocked.`;
            const selectedCity = state.cityCenters.get(state.city);
            if (!selectedCity) return;
            state.latitude = selectedCity.latitude;
            state.longitude = selectedCity.longitude;
            updateMapCenter();
        }
    );
});

surpriseBtn.addEventListener("click", async () => {
    document.querySelector("input[name='mood'][value='surprise']").checked = true;
    state.indoorOnly = false;
    slideTransition(document.querySelector("#planner"));
    document.querySelector("#planner").scrollIntoView({ behavior: "smooth" });
    await generatePlan(true);
});

indoorPlanBtn.addEventListener("click", async () => {
    state.indoorOnly = true;
    await generatePlan(true);
});

chooseAnotherDayBtn.addEventListener("click", () => {
    document.querySelector("#planner").scrollIntoView({ behavior: "smooth", block: "center" });
    tripDate.focus();
    if (typeof tripDate.showPicker === "function") tripDate.showPicker();
});

saveBtn.addEventListener("click", () => {
    if (!state.latestPlan) return;
    const saved = JSON.parse(localStorage.getItem("savedTrips") || "[]");
    saved.unshift({ ...state.latestPlan, savedAt: new Date().toLocaleString() });
    localStorage.setItem("savedTrips", JSON.stringify(saved.slice(0, 6)));
    renderSaved();
});

shareBtn.addEventListener("click", async () => {
    if (!state.latestPlan) return;
    const topStops = state.latestPlan.places.slice(0, 4).map((place) => place.name).join(", ");
    const summary = `${state.latestPlan.title}\nBudget: ${state.latestPlan.estimatedBudget}\nTravel: ${state.latestPlan.estimatedTravelTime}\nPlaces: ${topStops}`;
    if (navigator.share) {
        await navigator.share({ title: state.latestPlan.title, text: summary });
        return;
    }
    await navigator.clipboard.writeText(summary);
    shareBtn.textContent = "Copied summary";
    setTimeout(() => shareBtn.textContent = "Share summary", 1600);
});

async function generatePlan(userInitiated = true) {
    const data = new FormData(form);
    const payload = {
        mood: data.get("mood"),
        budget: data.get("budget"),
        travelMode: data.get("travelMode"),
        durationValue: Number(data.get(data.get("durationUnit") === "days" ? "daysValue" : "hoursValue")),
        durationUnit: data.get("durationUnit"),
        city: data.get("city") || state.city,
        latitude: state.latitude,
        longitude: state.longitude,
        indoorOnly: state.indoorOnly
    };

    const button = form.querySelector("button[type='submit']");
    button.textContent = "Planning your route...";
    button.disabled = true;

    try {
        const response = await fetch("/api/trips/plan", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payload)
        });

        if (!response.ok) {
            throw new Error("Could not create itinerary");
        }

        state.latestPlan = await response.json();
        const weatherByDate = await loadWeatherForPlan(payload, state.latestPlan, tripDate.value);
        renderPlan(state.latestPlan, payload.city, weatherByDate);
        renderPlacePreview(state.latestPlan, weatherByDate);
        discoverLivePlaces(payload.mood);
        if (userInitiated) loadDirections(state.latestPlan, payload.travelMode);
        updateWeatherWarning(state.latestPlan, weatherByDate);
        initScrollReveal(document.querySelector("#results"));
        document.querySelector("#results").scrollIntoView({ behavior: "smooth" });
    } catch (error) {
        document.querySelector("#resultTitle").textContent = "Something went wrong";
        document.querySelector("#resultVibe").textContent = error.message;
    } finally {
        button.textContent = "Generate itinerary";
        button.disabled = false;
    }
}

function renderPlan(plan, selectedCity, weatherByDate) {
    const heading = document.querySelector("#resultTitle");
    heading.textContent = plan.title.replace(/ for .+$/, "");
    document.querySelector("#resultVibe").textContent = `${selectedCity}: ${plan.vibe}`;
    document.querySelector("#budgetText").textContent = plan.estimatedBudget;
    document.querySelector("#travelText").textContent = plan.estimatedTravelTime;
    document.querySelector("#totalDurationText").textContent = plan.totalDuration;
    document.querySelector("#totalDistanceText").textContent = plan.totalTravelDistance;
    document.querySelector("#weatherText").textContent = plan.weatherTip;
    if (plan.message) document.querySelector("#resultVibe").textContent += ` ${plan.message}`;

    const timeline = document.querySelector("#timeline");
    const days = new Map();
    plan.timeline.forEach((stop) => {
        if (!days.has(stop.dayNumber)) days.set(stop.dayNumber, []);
        days.get(stop.dayNumber).push(stop);
    });
    timeline.innerHTML = days.size
        ? [...days.entries()].map(([dayNumber, stops]) => `
            <section class="timeline-day reveal">
                ${days.size > 1 || plan.totalDuration.includes("day")
                    ? `<h3 class="day-heading">Day ${dayNumber} ${weatherBadge(weatherByDate.get(dateForDay(tripDate.value, dayNumber)))}</h3>` : ""}
                ${stops.map((stop) => `
                    <article class="reveal-item">
                        <time>${stop.startTime} - ${stop.endTime}</time>
                        <div>
                            <h3>${stop.title}</h3>
                            <p><strong>${stop.place}</strong> - ${stop.note}</p>
                            ${stop.zone && stop.zone !== "—" ? `<small>${stop.zone} · ${stop.visitDurationMinutes} min visit${stop.travelMinutes ? ` · ${stop.travelMinutes} min travel` : ""}</small>` : ""}
                            ${weatherBadge(weatherByDate.get(dateForDay(tripDate.value, stop.dayNumber)))}
                        </div>
                    </article>
                `).join("")}
            </section>
        `).join("")
        : `<p class="route-message">${plan.message || "No suitable stops were found. Try adjusting your trip duration."}</p>`;

    const placeDay = new Map();
    plan.timeline.forEach((stop) => {
        if (stop.title !== "Meal / rest break" && !placeDay.has(stop.place)) placeDay.set(stop.place, stop.dayNumber);
    });
    const placesContainer = document.querySelector("#places");
    placesContainer.innerHTML = plan.places.map((place) => {
        const mapsUrl = `https://www.google.com/maps/dir/?api=1&destination=${place.latitude},${place.longitude}`;
        return `
            <article class="place-card reveal-item">
                ${placeImage(place)}
                <div class="place-card-body">
                    <h3>${place.name}</h3>
                    <p>${place.description}</p>
                    <div class="place-meta">
                        <span class="category-chip ${categoryClass(place.category)}">${place.category}</span>
                        ${place.rating ? `<span>Rating ${place.rating}</span>` : ""}
                        <span>${place.distance}</span>
                    </div>
                    ${weatherBadge(weatherByDate.get(dateForDay(tripDate.value, placeDay.get(place.name) || 1)))}
                    ${place.difficulty || place.trekDuration || place.safetyNote ? `
                        <div class="trek-details">
                            ${place.difficulty ? `<span>Difficulty: ${place.difficulty}</span>` : ""}
                            ${place.trekDuration ? `<span>Trek: approx. ${place.trekDuration} hr</span>` : ""}
                            ${place.bestSeason ? `<span>Best season: ${place.bestSeason}</span>` : ""}
                            ${place.distanceFromCity ? `<span>About ${place.distanceFromCity} km from city</span>` : ""}
                            ${place.safetyNote ? `<p>${place.safetyNote}</p>` : ""}
                        </div>
                    ` : ""}
                    ${place.bestTime ? `<p class="best-time">Suggested time: ${place.bestTime}</p>` : ""}
                    ${place.dataNote ? `<p class="data-note">${place.dataNote}</p>` : ""}
                    <a class="directions-link" href="${mapsUrl}" target="_blank" rel="noreferrer">Open directions</a>
                </div>
            </article>
        `;
    }).join("");

    renderMarkers(plan.places);
    initScrollReveal(placesContainer);
    initGooglePlacePhotos(placesContainer);
    heading.classList.remove("section-slide-in");
    void heading.offsetWidth;
    heading.classList.add("section-slide-in");
}

function renderPlacePreview(plan, weatherByDate) {
    const dayByPlace = new Map();
    plan.timeline.forEach(stop => {
        if (stop.title !== "Meal / rest break" && !dayByPlace.has(stop.place)) {
            dayByPlace.set(stop.place, stop.dayNumber);
        }
    });
    document.querySelector("#places-preview").innerHTML = plan.places.slice(0, 4).map((place) => `
        <article class="reveal-item">
            ${placeImage(place)}
            <div>
                <span class="category-chip ${categoryClass(place.category)}">${place.category}</span>
                <strong>${place.name}</strong>
                ${weatherBadge(weatherByDate.get(dateForDay(tripDate.value, dayByPlace.get(place.name) || 1)))}
            </div>
        </article>
    `).join("");
    initScrollReveal(document.querySelector("#places-preview"));
    initGooglePlacePhotos(document.querySelector("#places-preview"));
}

function placeImage(place) {
    const name = escapeHtml(place.name);
    const category = escapeHtml(place.category);
    const image = place.image ? escapeHtml(place.image) : "";
    return `
        <div class="place-image-wrap">
            <img class="place-image" src="${image}" alt="${name}" loading="lazy" decoding="async"
                data-local-image="${image ? "true" : "false"}" ${image ? "" : "hidden"}
                data-place-name="${name}" data-place-category="${category}">
            <div class="place-image-placeholder" ${image ? "hidden" : ""} aria-label="${name}">
                <span>${categoryIcon(place.category)}</span><strong>${category}</strong>
            </div>
            <small class="photo-credit" hidden></small>
        </div>
    `;
}

function categoryClass(category) {
    const value = (category || "").toLowerCase();
    if (value.includes("trek") || value.includes("fort")) return "chip-trekking";
    if (value.includes("picnic") || value.includes("nature") || value.includes("garden") || value.includes("dam")) return "chip-picnic";
    if (value.includes("heritage") || value.includes("museum") || value.includes("temple")) return "chip-heritage";
    if (value.includes("cafe") || value.includes("food")) return "chip-cafe";
    if (value.includes("shopping") || value.includes("mall")) return "chip-shopping";
    return "chip-default";
}

function categoryIcon(category) {
    const value = (category || "").toLowerCase();
    if (value.includes("trek") || value.includes("fort") || value.includes("hill")) return "🥾";
    if (value.includes("nature") || value.includes("picnic") || value.includes("dam") || value.includes("garden")) return "🌿";
    if (value.includes("heritage") || value.includes("temple") || value.includes("museum")) return "🏛";
    if (value.includes("cafe") || value.includes("food")) return "☕";
    if (value.includes("shopping") || value.includes("mall")) return "🛍";
    return "📍";
}

function escapeHtml(value) {
    return String(value || "").replace(/[&<>"']/g, character => ({
        "&": "&amp;", "<": "&lt;", ">": "&gt;", "\"": "&quot;", "'": "&#39;"
    })[character]);
}

function handlePlaceImageError(image) {
    image.hidden = true;
    const placeholder = image.parentElement.querySelector(".place-image-placeholder");
    const credit = image.parentElement.querySelector(".photo-credit");
    if (!placeholder || !image.dataset.placeName) return;
    placeholder.hidden = false;
    if (state.googleMapsEnabled && window.google?.maps?.places && state.map) {
        fetchGooglePlacePhoto(image, placeholder, credit);
    } else {
        image.dataset.awaitGooglePhoto = "true";
    }
}

function initGooglePlacePhotos(root = document) {
    if (!state.googleMapsEnabled || !window.google?.maps?.places || !state.map) return;
    root.querySelectorAll(".place-image[data-await-google-photo='true'], .place-image[data-local-image='false']:not([data-photo-lookup])").forEach(image => {
        image.dataset.awaitGooglePhoto = "true";
        const placeholder = image.parentElement.querySelector(".place-image-placeholder");
        const credit = image.parentElement.querySelector(".photo-credit");
        fetchGooglePlacePhoto(image, placeholder, credit);
    });
}

function fetchGooglePlacePhoto(image, placeholder, credit) {
    const key = `${state.city}|${image.dataset.placeName}`;
    if (state.photoCache.has(key)) {
        applyGooglePhoto(state.photoCache.get(key), image, placeholder, credit);
        return;
    }
    if (image.dataset.photoLookup === "pending") return;
    image.dataset.photoLookup = "pending";

    const service = new google.maps.places.PlacesService(state.map);
    service.findPlaceFromQuery({
        query: `${image.dataset.placeName} ${state.city}`,
        fields: ["place_id"]
    }, (results, status) => {
        const placeId = status === google.maps.places.PlacesServiceStatus.OK ? results?.[0]?.place_id : null;
        if (!placeId) {
            state.photoCache.set(key, null);
            image.dataset.photoLookup = "done";
            return;
        }
        service.getDetails({ placeId, fields: ["photos"] }, (place, detailsStatus) => {
            if (detailsStatus !== google.maps.places.PlacesServiceStatus.OK || !place?.photos?.length) {
                state.photoCache.set(key, null);
                image.dataset.photoLookup = "done";
                return;
            }
            const photo = place.photos[0];
            const result = {
                url: photo.getUrl({ maxWidth: 900, maxHeight: 650 }),
                attribution: attributionText(photo.html_attributions?.[0] || "")
            };
            state.photoCache.set(key, result);
            image.dataset.photoLookup = "done";
            applyGooglePhoto(result, image, placeholder, credit);
        });
    });
}

function applyGooglePhoto(photo, image, placeholder, credit) {
    if (!photo) return;
    image.src = photo.url;
    image.hidden = false;
    placeholder.hidden = true;
    if (photo.attribution) {
        credit.textContent = photo.attribution;
        credit.hidden = false;
    }
}

function attributionText(attribution) {
    const documentFragment = new DOMParser().parseFromString(attribution, "text/html");
    return documentFragment.body.textContent.trim();
}

function setDefaultTripDate() {
    const today = new Date();
    const localDate = new Date(today.getTime() - today.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
    tripDate.value = localDate;
    tripDate.min = localDate;
}

async function loadWeatherForPlan(payload, plan, startDate) {
    const dayNumbers = new Set(plan.timeline.map(stop => stop.dayNumber));
    const dayCount = payload.durationUnit === "days" ? Math.max(payload.durationValue, ...dayNumbers, 1) : 1;
    const weatherByDate = new Map();
    await Promise.all(Array.from({ length: Math.min(dayCount, 5) }, async (_, index) => {
        const date = dateForDay(startDate, index + 1);
        try {
            const params = new URLSearchParams({
                lat: String(payload.latitude),
                lng: String(payload.longitude),
                date
            });
            const response = await fetch(`/api/weather?${params}`);
            if (!response.ok) throw new Error(`Weather service returned ${response.status}`);
            weatherByDate.set(date, await response.json());
        } catch (error) {
            console.warn("Weather forecast unavailable; continuing with itinerary.", error);
            weatherByDate.set(date, {
                available: false,
                date,
                icon: "?",
                summary: "Forecast not available"
            });
        }
    }));
    return weatherByDate;
}

function dateForDay(startDate, dayNumber) {
    const date = new Date(`${startDate}T12:00:00`);
    date.setDate(date.getDate() + Math.max(0, dayNumber - 1));
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
}

function weatherBadge(weather) {
    if (!weather?.available) {
        return `<span class="weather-badge weather-unavailable" title="Forecast not available">? Forecast not available</span>`;
    }
    const max = Number.isFinite(weather.temperatureMax) ? `${Math.round(weather.temperatureMax)}°` : "";
    const rain = Number.isFinite(weather.rainChance) ? `${weather.rainChance}% rain` : "";
    return `<span class="weather-badge" title="${escapeHtml(weather.summary)}">${weather.icon} ${max}${rain ? ` · ${rain}` : ""}</span>`;
}

function updateWeatherWarning(plan, weatherByDate) {
    const outdoorPlaces = new Set(plan.places
        .filter(place => /trek|fort|hill|viewpoint|ghat/i.test(
            `${place.category} ${place.name} ${place.bestFor || ""} ${Array.isArray(place.mood) ? place.mood.join(" ") : ""}`
        ))
        .map(place => place.name));
    const outdoorDates = new Set(plan.timeline
        .filter(stop => outdoorPlaces.has(stop.place))
        .map(stop => dateForDay(tripDate.value, stop.dayNumber)));
    const badDates = [...weatherByDate.values()].filter(weather => {
        if (!weather.available) return false;
        return weather.badWeather || (outdoorDates.has(weather.date) && weather.rainChance >= 40);
    });
    if (!badDates.length) {
        weatherWarning.hidden = true;
        return;
    }
    const details = badDates.map(weather =>
        `${weather.date}: ${weather.icon} ${weather.summary}, ${weather.rainChance}% rain, wind ${Math.round(weather.windSpeed)} km/h`
    ).join(" · ");
    weatherWarningDetails.textContent = details;
    weatherWarning.hidden = false;
}

function initThemeToggle() {
    const setTheme = theme => {
        document.documentElement.dataset.theme = theme;
        const dark = theme === "dark";
        themeToggle.setAttribute("aria-label", `Switch to ${dark ? "light" : "dark"} theme`);
        themeToggle.querySelector("span").textContent = dark ? "☀" : "☾";
        themeToggle.querySelector(".theme-toggle-label").textContent = dark ? "Light mode" : "Dark mode";
    };
    setTheme(document.documentElement.dataset.theme || "light");
    themeToggle.addEventListener("click", () => {
        const nextTheme = document.documentElement.dataset.theme === "dark" ? "light" : "dark";
        setTheme(nextTheme);
        try {
            localStorage.setItem("trip-planner-theme", nextTheme);
        } catch (error) {
            console.warn("Theme changed, but the preference could not be saved.", error);
        }
        slideTransition(document.querySelector("body"));
    });
}

function initScrollReveal(root = document) {
    if (!("IntersectionObserver" in window)) {
        root.querySelectorAll(".reveal, .reveal-item").forEach(element => element.classList.add("is-visible"));
        return;
    }
    if (!state.revealObserver) {
        state.revealObserver = new IntersectionObserver(entries => {
            entries.forEach(entry => {
                if (!entry.isIntersecting) return;
                entry.target.classList.add("is-visible");
                state.revealObserver.unobserve(entry.target);
            });
        }, { threshold: 0.12, rootMargin: "0px 0px -30px 0px" });
    }
    const candidates = root.matches?.(".reveal, .reveal-item")
        ? [root, ...root.querySelectorAll(".reveal, .reveal-item")]
        : [...root.querySelectorAll(".reveal, .reveal-item")];
    candidates.forEach((element, index) => {
        if (element.dataset.revealInitialized) return;
        element.dataset.revealInitialized = "true";
        element.classList.add("reveal-ready");
        element.dataset.revealDirection = index % 2 === 0 ? "left" : "right";
        element.style.setProperty("--reveal-delay", `${Math.min(index % 5, 4) * 70}ms`);
        state.revealObserver.observe(element);
    });
}

function slideTransition(element) {
    if (!element || window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    element.classList.remove("section-slide-in");
    void element.offsetWidth;
    element.classList.add("section-slide-in");
}

function discoverLivePlaces(mood) {
    const liveStatus = document.querySelector("#liveStatus");
    const livePlaces = document.querySelector("#livePlaces");

    if (!state.map || !window.google?.maps?.places) {
        liveStatus.textContent = "Add a Google Maps API key to show live cafes, malls, and nearby spots.";
        livePlaces.innerHTML = "";
        return;
    }

    const query = queryForMood(mood);
    liveStatus.textContent = `Searching Google Places for ${query} near ${state.city}...`;

    const request = {
        query: `${query} in ${state.city} India`,
        location: new google.maps.LatLng(state.latitude, state.longitude),
        radius: 12000
    };
    const cacheKey = `${state.city}|${mood}|${state.latitude.toFixed(4)}|${state.longitude.toFixed(4)}`;
    if (state.placesCache.has(cacheKey)) {
        renderLivePlaces(state.placesCache.get(cacheKey), query);
        return;
    }

    const service = new google.maps.places.PlacesService(state.map);
    service.textSearch(request, (results, status) => {
        if (status !== google.maps.places.PlacesServiceStatus.OK && status !== google.maps.places.PlacesServiceStatus.ZERO_RESULTS) {
            liveStatus.textContent = "No live Google results found yet. Check the API key and Places API settings.";
            livePlaces.innerHTML = "";
            return;
        }

        const visible = (results || []).slice(0, 6);
        state.placesCache.set(cacheKey, visible);
        renderLivePlaces(visible, query);
    });
}

function renderLivePlaces(places, query) {
    const liveStatus = document.querySelector("#liveStatus");
    const livePlaces = document.querySelector("#livePlaces");
    if (!places.length) {
        liveStatus.textContent = `No live results found for ${query} near ${state.city}.`;
        livePlaces.innerHTML = "";
        return;
    }
    liveStatus.textContent = `Live Google Places results near ${state.city}.`;
    livePlaces.innerHTML = places.map((place) => {
            const rating = place.rating ? `Rating ${place.rating}` : "Google place";
            const address = place.formatted_address || place.vicinity || state.city;
            const mapsUrl = `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(place.name + " " + address)}`;
            const photoUrl = place.photos?.[0]?.getUrl({ maxWidth: 640, maxHeight: 420 });
            const photoCredit = place.photos?.[0]?.html_attributions?.[0] || "";
            return `
                <article class="place-card reveal-item">
                    <div class="place-image-wrap">
                        ${photoUrl
                            ? `<img class="place-image" src="${photoUrl}" alt="${escapeHtml(place.name)}" loading="lazy">`
                            : `<div class="place-image-placeholder"><span>${categoryIcon(place.name)}</span><strong>${escapeHtml(place.name)}</strong></div>`}
                        ${photoCredit ? `<small class="photo-credit">${escapeHtml(attributionText(photoCredit))}</small>` : ""}
                    </div>
                    <div class="place-card-body">
                        <h3>${place.name}</h3>
                        <p>${address}</p>
                        <div class="place-meta">
                            <span>Google Places</span>
                            <span>${rating}</span>
                        </div>
                        <a class="directions-link" href="${mapsUrl}" target="_blank" rel="noreferrer">Open in Google Maps</a>
                    </div>
                </article>
            `;
        }).join("");
    initScrollReveal(livePlaces);
}

function queryForMood(mood) {
    switch (mood) {
        case "date":
            return "romantic cafes";
        case "trekking":
        case "adventure":
            return "nature places and parks";
        case "sunset":
            return "sunset points and viewpoints";
        case "shopping":
            return "shopping malls";
        case "dessert":
            return "dessert cafes";
        default:
            return "popular places";
    }
}

function renderSaved() {
    const saved = JSON.parse(localStorage.getItem("savedTrips") || "[]");
    const savedList = document.querySelector("#savedList");
    if (!saved.length) {
        savedList.innerHTML = `<article class="saved-item"><h3>No saved plans yet</h3><p>Generate and save your first trip plan.</p></article>`;
        return;
    }
    savedList.innerHTML = saved.map((trip) => `
        <article class="saved-item">
            <h3>${trip.title}</h3>
            <p>${trip.vibe}</p>
            <p><strong>${trip.estimatedBudget}</strong> - ${trip.savedAt}</p>
        </article>
    `).join("");
}

async function loadGoogleMapsIfConfigured() {
    const response = await fetch("/api/config");
    const config = await response.json();
    if (!config.googleMapsEnabled) return;
    state.googleMapsEnabled = true;

    const script = document.createElement("script");
    script.src = `https://maps.googleapis.com/maps/api/js?key=${config.googleMapsApiKey}&libraries=places&callback=initMap`;
    script.async = true;
    script.defer = true;
    document.head.appendChild(script);
}

window.initMap = function initMap() {
    const center = { lat: state.latitude, lng: state.longitude };
    state.map = new google.maps.Map(document.querySelector("#map"), {
        center,
        zoom: 13,
        mapId: "AI_TRIP_PLANNER"
    });
    state.directionsService = new google.maps.DirectionsService();
    state.directionsRenderer = new google.maps.DirectionsRenderer({ map: state.map, suppressMarkers: true });
    renderMarkers(state.latestPlan?.places || []);
    if (state.pendingDirections) loadDirections(state.pendingDirections.plan, state.pendingDirections.mode);
};

function loadDirections(plan, mode) {
    if (!plan.places.length) return;
    if (!state.directionsService || !state.directionsRenderer) {
        state.pendingDirections = { plan, mode };
        return;
    }
    state.pendingDirections = null;
    const travelModeName = mode === "walking" ? "WALKING"
        : mode === "bike" ? "BICYCLING"
            : mode === "public transport" ? "TRANSIT" : "DRIVING";
    const stops = plan.places;
    const cacheKey = `${state.city}|${travelModeName}|${state.latitude.toFixed(4)},${state.longitude.toFixed(4)}|${stops.map(place => `${place.latitude},${place.longitude}`).join(";")}`;
    if (state.directionsCache.has(cacheKey)) {
        state.directionsRenderer.setDirections(state.directionsCache.get(cacheKey));
        return;
    }

    state.directionsService.route({
        origin: { lat: state.latitude, lng: state.longitude },
        destination: { lat: stops[stops.length - 1].latitude, lng: stops[stops.length - 1].longitude },
        waypoints: stops.slice(0, -1).map(place => ({ location: { lat: place.latitude, lng: place.longitude }, stopover: true })),
        optimizeWaypoints: false,
        travelMode: google.maps.TravelMode[travelModeName]
    }, (result, status) => {
        if (status === "OK" && result) {
            state.directionsCache.set(cacheKey, result);
            state.directionsRenderer.setDirections(result);
        } else {
            document.querySelector("#liveStatus").textContent =
                `Google Directions is unavailable (${status}); the itinerary still shows estimated travel.`;
        }
    });
}

async function loadSupportedCities() {
    const response = await fetch("/api/cities");
    if (!response.ok) throw new Error("Could not load supported cities.");
    const cities = await response.json();
    const selectedCity = citySelect.value || "Amravati";
    state.cityCenters = new Map(cities.map(city => [
        city.name, { city: city.name, latitude: city.latitude, longitude: city.longitude }
    ]));
    citySelect.replaceChildren(...cities.map(city => new Option(city.name, city.name)));
    if (cities.some(city => city.name === selectedCity)) {
        citySelect.value = selectedCity;
    } else {
        citySelect.value = "Amravati";
    }
    const activeCity = cities.find(city => city.name === citySelect.value);
    if (activeCity) {
        state.city = activeCity.name;
        state.latitude = activeCity.latitude;
        state.longitude = activeCity.longitude;
    }
}

function updateMapCenter() {
    if (!state.map) return;
    state.map.setCenter({ lat: state.latitude, lng: state.longitude });
}

function renderMarkers(places) {
    if (!state.map || !window.google) return;
    state.markers.forEach((marker) => marker.setMap(null));
    state.markers = places.map((place) => new google.maps.Marker({
        position: { lat: place.latitude, lng: place.longitude },
        map: state.map,
        title: place.name
    }));

    if (places.length) {
        const bounds = new google.maps.LatLngBounds();
        places.forEach((place) => bounds.extend({ lat: place.latitude, lng: place.longitude }));
        state.map.fitBounds(bounds);
    }
}

renderSaved();
loadSupportedCities()
    .then(() => generatePlan(false))
    .catch((error) => {
        locationStatus.textContent = error.message;
    });
loadGoogleMapsIfConfigured();
