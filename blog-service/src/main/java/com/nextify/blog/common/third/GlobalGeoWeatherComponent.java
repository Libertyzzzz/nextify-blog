package com.nextify.blog.common.third;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nextify.blog.vo.TripPlanVO;
import jakarta.annotation.Resource;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Component
@Slf4j
public class GlobalGeoWeatherComponent {

    private static final String OPEN_METEO_GEOCODE_URL =
            "https://geocoding-api.open-meteo.com/v1/search?name=%s&count=1&language=en&format=json";
    private static final String OPEN_METEO_FORECAST_URL =
            "https://api.open-meteo.com/v1/forecast?latitude=%s&longitude=%s&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=4";
    private static final String NOMINATIM_SEARCH_URL =
            "https://nominatim.openstreetmap.org/search?q=%s&format=json&limit=1";
    private static final String GOOGLE_PLACES_TEXT_SEARCH_URL =
            "https://places.googleapis.com/v1/places:searchText";

    private static final String CITY_GEO_CACHE_PREFIX = "trip:geo:city:v1:";
    private static final String WEATHER_CACHE_PREFIX = "trip:weather:global:v1:";
    private static final String LOC_CACHE_PREFIX = "trip:geo:loc:v1:";
    private static final String HOTEL_CACHE_PREFIX = "trip:global:hotels:v1:";

    private final RestTemplate httpClient;

    @Resource
    private ObjectMapper objectMapper;
    @Resource(name = "stringRedisTemplate")
    private StringRedisTemplate stringRedisTemplate;

    @Value("${nextify.google.places-api-key:}")
    private String googlePlacesApiKey;

    public GlobalGeoWeatherComponent() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3500);
        factory.setReadTimeout(4500);
        this.httpClient = new RestTemplate(factory);
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class GlobalHotelRecord {
        private String id;
        private String name;
        private String address;
        private String area;
        private String location;
        private String rating;
        private Integer priceLevel;
    }

    /**
     * Fetch 4-day forecast worldwide via Open-Meteo (geocoding + forecast). Returns empty list on failure.
     */
    public List<TripPlanVO.WeatherDayVO> getCityWeatherForecast(String destination) {
        if (!StringUtils.hasText(destination)) {
            return Collections.emptyList();
        }
        String normalizedCity = destination.trim().replaceAll("\\s+", " ");
        String cacheKey = WEATHER_CACHE_PREFIX + DigestUtil.md5Hex(normalizedCity.toLowerCase());

        try {
            String cachedJson = stringRedisTemplate.opsForValue().get(cacheKey);
            if (StringUtils.hasText(cachedJson)) {
                return objectMapper.readValue(cachedJson, new TypeReference<List<TripPlanVO.WeatherDayVO>>() {});
            }
        } catch (Exception e) {
            log.debug("Failed reading global weather cache, city={}: {}", normalizedCity, e.getMessage());
        }

        List<TripPlanVO.WeatherDayVO> forecasts = new ArrayList<>();
        try {
            double[] latLng = resolveCityCoordinates(normalizedCity);
            if (latLng != null) {
                String url = String.format(OPEN_METEO_FORECAST_URL, latLng[0], latLng[1]);
                String rawJson = httpClient.getForObject(url, String.class);
                if (StringUtils.hasText(rawJson)) {
                    JsonNode root = objectMapper.readTree(rawJson);
                    JsonNode daily = root.path("daily");
                    JsonNode dates = daily.path("time");
                    JsonNode codes = daily.path("weather_code");
                    JsonNode maxTemps = daily.path("temperature_2m_max");
                    JsonNode minTemps = daily.path("temperature_2m_min");

                    if (dates.isArray()) {
                        for (int i = 0; i < dates.size(); i++) {
                            String date = dates.get(i).asText("");
                            int code = (codes.isArray() && i < codes.size()) ? codes.get(i).asInt(0) : 0;
                            String label = mapWmoWeatherCode(code);
                            Long maxT = (maxTemps.isArray() && i < maxTemps.size() && maxTemps.get(i).isNumber())
                                    ? Math.round(maxTemps.get(i).asDouble())
                                    : null;
                            Long minT = (minTemps.isArray() && i < minTemps.size() && minTemps.get(i).isNumber())
                                    ? Math.round(minTemps.get(i).asDouble())
                                    : null;
                            String tempRange = (minT != null && maxT != null)
                                    ? minT + "–" + maxT + "°C"
                                    : (maxT != null ? maxT + "°C" : "");
                            String advice = buildWeatherAdvice(code, maxT, minT);
                            if (StringUtils.hasText(date)) {
                                forecasts.add(new TripPlanVO.WeatherDayVO(
                                        date, label, label, tempRange, advice
                                ));
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Open-Meteo weather lookup failed cleanly, city={}: {}", normalizedCity, e.getMessage());
            return Collections.emptyList();
        }

        try {
            long ttlHours = forecasts.isEmpty() ? 1L : 3L;
            stringRedisTemplate.opsForValue().set(
                    cacheKey,
                    objectMapper.writeValueAsString(forecasts),
                    ttlHours,
                    TimeUnit.HOURS
            );
        } catch (Exception e) {
            log.debug("Failed caching global weather, city={}: {}", normalizedCity, e.getMessage());
        }

        return forecasts;
    }

    /**
     * Resolve global landmark or hotel coordinates as "lng,lat" using OpenStreetMap Nominatim (24h cached).
     */
    public String resolveSpotLocation(String city, String spotName) {
        if (!StringUtils.hasText(city) || !StringUtils.hasText(spotName)) {
            return null;
        }
        String cleanCity = city.trim();
        String cleanSpot = spotName.trim();
        String cacheKey = LOC_CACHE_PREFIX + DigestUtil.md5Hex(cleanCity.toLowerCase() + "|" + cleanSpot.toLowerCase());

        try {
            String cached = stringRedisTemplate.opsForValue().get(cacheKey);
            if (cached != null) {
                return StringUtils.hasText(cached) ? cached : null;
            }
        } catch (Exception e) {
            log.debug("Failed reading global spot coordinate cache: {}", e.getMessage());
        }

        String location = "";
        try {
            String encodedQuery = URLEncoder.encode(cleanSpot + ", " + cleanCity, StandardCharsets.UTF_8);
            String url = String.format(NOMINATIM_SEARCH_URL, encodedQuery);

            HttpHeaders headers = new HttpHeaders();
            headers.set("User-Agent", "NEXTIFY-Trip/1.0 (https://nextifyos.com)");
            ResponseEntity<String> resp = httpClient.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            if (resp.getStatusCode().is2xxSuccessful() && StringUtils.hasText(resp.getBody())) {
                JsonNode arr = objectMapper.readTree(resp.getBody());
                if (arr.isArray() && !arr.isEmpty()) {
                    String lon = arr.get(0).path("lon").asText("");
                    String lat = arr.get(0).path("lat").asText("");
                    if (StringUtils.hasText(lon) && StringUtils.hasText(lat)) {
                        location = lon + "," + lat;
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Nominatim lookup failed, spot={}: {}", cleanSpot, e.getMessage());
            return null;
        }

        try {
            stringRedisTemplate.opsForValue().set(cacheKey, location, 24L, TimeUnit.HOURS);
        } catch (Exception ignored) {
            // ignore
        }
        return StringUtils.hasText(location) ? location : null;
    }

    /**
     * Optional live Google Places hotel search (active only when nextify.google.places-api-key is configured).
     */
    public List<GlobalHotelRecord> searchHotels(String city, String keyword) {
        if (!StringUtils.hasText(googlePlacesApiKey) || !StringUtils.hasText(city)) {
            return Collections.emptyList();
        }
        String normalizedCity = city.trim();
        String effectiveKw = StringUtils.hasText(keyword) ? keyword.trim() : "hotel";
        String cacheKey = HOTEL_CACHE_PREFIX + DigestUtil.md5Hex(normalizedCity.toLowerCase() + "|" + effectiveKw.toLowerCase());

        try {
            String cachedJson = stringRedisTemplate.opsForValue().get(cacheKey);
            if (StringUtils.hasText(cachedJson)) {
                return objectMapper.readValue(cachedJson, new TypeReference<List<GlobalHotelRecord>>() {});
            }
        } catch (Exception e) {
            log.debug("Failed reading global hotels cache: {}", e.getMessage());
        }

        List<GlobalHotelRecord> results = new ArrayList<>();
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("X-Goog-Api-Key", googlePlacesApiKey.trim());
            headers.set("X-Goog-FieldMask", "places.id,places.displayName,places.formattedAddress,places.shortFormattedAddress,places.location,places.rating,places.priceLevel");

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("textQuery", effectiveKw + " hotel in " + normalizedCity);
            body.put("maxResultCount", 8);
            body.put("languageCode", "en");

            HttpEntity<String> entity = new HttpEntity<>(objectMapper.writeValueAsString(body), headers);
            ResponseEntity<String> resp = httpClient.postForEntity(GOOGLE_PLACES_TEXT_SEARCH_URL, entity, String.class);

            if (resp.getStatusCode().is2xxSuccessful() && StringUtils.hasText(resp.getBody())) {
                JsonNode root = objectMapper.readTree(resp.getBody());
                JsonNode places = root.path("places");
                if (places.isArray()) {
                    for (JsonNode p : places) {
                        String name = p.path("displayName").path("text").asText("");
                        JsonNode locNode = p.path("location");
                        double lat = locNode.path("latitude").asDouble(Double.NaN);
                        double lng = locNode.path("longitude").asDouble(Double.NaN);
                        if (!StringUtils.hasText(name) || Double.isNaN(lat) || Double.isNaN(lng)) {
                            continue;
                        }
                        String id = p.path("id").asText("");
                        String address = p.path("formattedAddress").asText("");
                        String shortAddr = p.path("shortFormattedAddress").asText("");
                        String area = StringUtils.hasText(shortAddr) ? shortAddr : normalizedCity + " Center";
                        String rating = p.path("rating").isNumber() ? String.format("%.1f", p.path("rating").asDouble()) : "4.6";
                        Integer priceLevel = mapGooglePriceLevel(p.path("priceLevel").asText(""));
                        results.add(new GlobalHotelRecord(id, name, address, area, lng + "," + lat, rating, priceLevel));
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Google Places search failed cleanly, city={}: {}", normalizedCity, e.getMessage());
            return Collections.emptyList();
        }

        try {
            long ttlHours = results.isEmpty() ? 1L : 6L;
            stringRedisTemplate.opsForValue().set(cacheKey, objectMapper.writeValueAsString(results), ttlHours, TimeUnit.HOURS);
        } catch (Exception ignored) {
            // ignore
        }
        return results;
    }

    /**
     * Estimate walking / transit / ride duration from hotel ("lng,lat") to spot ("lng,lat").
     */
    public String estimateDistanceFromHotel(String hotelLocation, String spotLocation) {
        if (!StringUtils.hasText(hotelLocation) || !StringUtils.hasText(spotLocation)) {
            return null;
        }
        try {
            String[] hParts = hotelLocation.split(",");
            String[] sParts = spotLocation.split(",");
            if (hParts.length != 2 || sParts.length != 2) {
                return null;
            }
            double lng1 = Double.parseDouble(hParts[0].trim());
            double lat1 = Double.parseDouble(hParts[1].trim());
            double lng2 = Double.parseDouble(sParts[0].trim());
            double lat2 = Double.parseDouble(sParts[1].trim());

            double km = haversineKm(lat1, lng1, lat2, lng2);
            double roadKm = Math.max(0.2, km * 1.25);
            String kmText = roadKm < 10 ? String.format("%.1f", roadKm) : String.format("%.0f", roadKm);

            if (roadKm < 1.2) {
                int walkMin = Math.max(4, (int) Math.round(roadKm * 13));
                return kmText + " km from hotel · ~" + walkMin + " min walk";
            }
            if (roadKm <= 6.0) {
                int transitMin = Math.max(8, (int) Math.round(roadKm * 3.5 + 4));
                return kmText + " km from hotel · ~" + transitMin + " min transit";
            }
            int driveMin = Math.max(15, (int) Math.round(roadKm * 2.3 + 5));
            return kmText + " km from hotel · ~" + driveMin + " min ride";
        } catch (Exception e) {
            return null;
        }
    }

    private double[] resolveCityCoordinates(String city) {
        String cacheKey = CITY_GEO_CACHE_PREFIX + DigestUtil.md5Hex(city.toLowerCase());
        try {
            String cached = stringRedisTemplate.opsForValue().get(cacheKey);
            if (StringUtils.hasText(cached)) {
                String[] parts = cached.split(",");
                if (parts.length == 2) {
                    return new double[]{Double.parseDouble(parts[0]), Double.parseDouble(parts[1])};
                }
            }
        } catch (Exception ignored) {
            // fallback to remote
        }

        try {
            String encoded = URLEncoder.encode(city, StandardCharsets.UTF_8);
            String raw = httpClient.getForObject(String.format(OPEN_METEO_GEOCODE_URL, encoded), String.class);
            if (StringUtils.hasText(raw)) {
                JsonNode results = objectMapper.readTree(raw).path("results");
                if (results.isArray() && !results.isEmpty()) {
                    double lat = results.get(0).path("latitude").asDouble(Double.NaN);
                    double lon = results.get(0).path("longitude").asDouble(Double.NaN);
                    if (!Double.isNaN(lat) && !Double.isNaN(lon)) {
                        try {
                            stringRedisTemplate.opsForValue().set(cacheKey, lat + "," + lon, 24L, TimeUnit.HOURS);
                        } catch (Exception ignored) {
                            // ignore
                        }
                        return new double[]{lat, lon};
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Open-Meteo geocoding failed for {}: {}", city, e.getMessage());
        }
        return null;
    }

    private String mapWmoWeatherCode(int code) {
        if (code == 0) return "Clear";
        if (code == 1) return "Mostly Clear";
        if (code == 2) return "Partly Cloudy";
        if (code == 3) return "Overcast";
        if (code == 45 || code == 48) return "Foggy";
        if (code >= 51 && code <= 57) return "Drizzle";
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return "Rain";
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "Snow";
        if (code >= 95) return "Thunderstorm";
        return "Mild";
    }

    private String buildWeatherAdvice(int code, Long maxT, Long minT) {
        if ((code >= 51 && code <= 86) || code >= 95) {
            return "Wet weather expected — pack an umbrella and favor indoor museums or covered arcades";
        }
        if (maxT != null && maxT >= 32) {
            return "Warm afternoon — schedule outdoor walks early and take indoor midday breaks";
        }
        if (maxT != null && maxT <= 8) {
            return "Chilly day — bring a warm windproof layer for evening strolls";
        }
        if (maxT != null && minT != null && (maxT - minT) >= 10) {
            return "Noticeable day-to-night temperature swing — dress in easy layers";
        }
        return "Pleasant weather for neighborhood walks and outdoor sightseeing";
    }

    private Integer mapGooglePriceLevel(String level) {
        return switch (level) {
            case "PRICE_LEVEL_INEXPENSIVE" -> 1;
            case "PRICE_LEVEL_MODERATE" -> 2;
            case "PRICE_LEVEL_EXPENSIVE" -> 3;
            case "PRICE_LEVEL_VERY_EXPENSIVE" -> 4;
            default -> null;
        };
    }

    private double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        final double R = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * R * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
