package com.nextify.blog.common.third;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nextify.blog.utils.CoordinateUtils;
import com.nextify.blog.vo.AddressInfoVO;
import com.nextify.blog.vo.TripPlanVO;
import jakarta.annotation.Resource;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.ObjectUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@Slf4j
public class AMapComponent {
    private static final String KEY = "3a3539b556c835297d7881ac67c08c09";
    private static final String PREFIX = "https://restapi.amap.com/v3/geocode/regeo?key=%s&location=%s";
    private static final String DISTRICT_URL = "https://restapi.amap.com/v3/config/district?keywords={city}&subdistrict=0&key={key}";
    private static final String WEATHER_URL = "https://restapi.amap.com/v3/weather/weatherInfo?city={adcode}&extensions=all&key={key}";
    private static final String HOTEL_TEXT_URL = "https://restapi.amap.com/v3/place/text?keywords={keywords}&types=100100&city={city}&citylimit=true&offset=15&page=1&extensions=all&key={key}";
    private static final String SPOT_TEXT_URL = "https://restapi.amap.com/v3/place/text?keywords={keywords}&city={city}&citylimit=true&offset=1&page=1&key={key}";
    private static final String WEATHER_CACHE_PREFIX = "trip:weather:v1:";
    private static final String HOTEL_CACHE_PREFIX = "trip:amap:hotels:v2:";
    private static final String LOC_CACHE_PREFIX = "trip:amap:loc:v1:";
    private static final String REGION_CACHE_PREFIX = "trip:region:cn:v1:";

    @Resource
    private RestTemplate restTemplate;
    @Resource
    private ObjectMapper objectMapper;
    @Resource(name = "stringRedisTemplate")
    private StringRedisTemplate stringRedisTemplate;

    public String  getDetailAddress(String longitude, String latitude) {
        if (!StringUtils.hasText(longitude) || !StringUtils.hasText(latitude))
            return "unknown address";
        double[] coordinate =
                CoordinateUtils.wgs84ToGcj02(Double.parseDouble(longitude), Double.parseDouble(latitude));
        String location = coordinate[0] + "," + coordinate[1];
        String url = String.format(PREFIX, KEY, location);
        log.info("url: {}", url);
        ResponseEntity<AddressInfoVO> response = restTemplate.getForEntity(url, AddressInfoVO.class);
        log.info(response.toString());
        if (ObjectUtils.isEmpty(response) || response.getStatusCode().value() != 200 || ObjectUtils.isEmpty(response.getBody())) {
            log.info("获取地址信息失败");
            return "unknown address";
        }
        return extractPureAddress(response.getBody());
    }
    public String extractPureAddress(AddressInfoVO vo) {
        if(ObjectUtils.isEmpty(vo.getRegeocode())){
            return "unknown address";
        }

        AddressInfoVO.Regeocode regeocode = vo.getRegeocode();
        String baseAddress = regeocode.getFormattedAddress();

        // ==== 1. 绝杀：优先地毯式扫描 20 米内的精准 POI (如星巴克、大楼)
        if (regeocode.getPois() != null && !regeocode.getPois().isEmpty()) {
            for (AddressInfoVO.PoiInfo poi : regeocode.getPois()) {
                if (Double.parseDouble(poi.getDistance()) <= 20.0) {
                    return baseAddress + " (" + poi.getName() + ")";
                }
            }
        }

        // 2. 次选：扫描 50 米内的 AOI 围栏 (如大学园区、封闭小区) ====
        if (regeocode.getAois() != null && !regeocode.getAois().isEmpty()) {
            AddressInfoVO.AoiInfo closestAoi = regeocode.getAois().get(0);
            if (Double.parseDouble(closestAoi.getDistance()) <= 50.0) {
                return baseAddress + " (" + closestAoi.getName() + ")";
            }
        }

        // ==== 3. 保底 ====
        return baseAddress;
    }

    /**
     * 判断目的地是否属于中国大陆行政区（排除港澳台 81/82/71 与国家级 100000）
     */
    public boolean isMainlandChinaDistrict(String destination) {
        if (!StringUtils.hasText(destination)) {
            return false;
        }
        String normalizedCity = destination.trim().replaceAll("\\s+", "");
        if (!StringUtils.hasText(normalizedCity)) {
            return false;
        }
        String cacheKey = REGION_CACHE_PREFIX + DigestUtil.md5Hex(normalizedCity.toLowerCase());
        try {
            String cached = stringRedisTemplate.opsForValue().get(cacheKey);
            if ("1".equals(cached)) {
                return true;
            }
            if ("0".equals(cached)) {
                return false;
            }
        } catch (Exception e) {
            log.debug("读取高德行政区缓存失败, city={}: {}", normalizedCity, e.getMessage());
        }

        boolean isMainland = false;
        try {
            String districtJson = restTemplate.getForObject(DISTRICT_URL, String.class, normalizedCity, KEY);
            if (StringUtils.hasText(districtJson)) {
                JsonNode root = objectMapper.readTree(districtJson);
                if ("1".equals(root.path("status").asText())) {
                    JsonNode districts = root.path("districts");
                    if (districts.isArray() && !districts.isEmpty()) {
                        String adcode = districts.get(0).path("adcode").asText("").trim();
                        isMainland = adcode.matches("\\d{6}")
                                && !"100000".equals(adcode)
                                && !adcode.startsWith("71")
                                && !adcode.startsWith("81")
                                && !adcode.startsWith("82");
                    }
                }
            }
        } catch (Exception e) {
            log.debug("高德行政区判断失败, city={}: {}", normalizedCity, e.getMessage());
            return false;
        }

        try {
            stringRedisTemplate.opsForValue().set(cacheKey, isMainland ? "1" : "0", 7L, TimeUnit.DAYS);
        } catch (Exception ignored) {
            // ignore
        }
        return isMainland;
    }

    /**
     * 通过高德城市行政区检索 + 天气预报 API 获取未来 4 天真实天气（国内城市可用；海外城市自动返回空列表）
     */
    public List<TripPlanVO.WeatherDayVO> getCityWeatherForecast(String destination) {
        if (!StringUtils.hasText(destination)) {
            return Collections.emptyList();
        }
        String normalizedCity = destination.trim().replaceAll("\\s+", "");
        if (!StringUtils.hasText(normalizedCity)) {
            return Collections.emptyList();
        }
        String cacheKey = WEATHER_CACHE_PREFIX + normalizedCity.toLowerCase();

        try {
            String cachedJson = stringRedisTemplate.opsForValue().get(cacheKey);
            if (StringUtils.hasText(cachedJson)) {
                return objectMapper.readValue(cachedJson, new TypeReference<List<TripPlanVO.WeatherDayVO>>() {});
            }
        } catch (Exception e) {
            log.debug("读取高德天气缓存失败, city={}: {}", normalizedCity, e.getMessage());
        }

        List<TripPlanVO.WeatherDayVO> forecasts = new ArrayList<>();
        try {
            String districtJson = restTemplate.getForObject(DISTRICT_URL, String.class, normalizedCity, KEY);
            if (StringUtils.hasText(districtJson)) {
                JsonNode districtRoot = objectMapper.readTree(districtJson);
                if ("1".equals(districtRoot.path("status").asText())) {
                    JsonNode districts = districtRoot.path("districts");
                    if (districts.isArray() && !districts.isEmpty()) {
                        String adcode = districts.get(0).path("adcode").asText("");
                        if (StringUtils.hasText(adcode)) {
                            String weatherJson = restTemplate.getForObject(WEATHER_URL, String.class, adcode, KEY);
                            if (StringUtils.hasText(weatherJson)) {
                                JsonNode weatherRoot = objectMapper.readTree(weatherJson);
                                JsonNode forecastArr = weatherRoot.path("forecasts");
                                if ("1".equals(weatherRoot.path("status").asText())
                                        && forecastArr.isArray()
                                        && !forecastArr.isEmpty()) {
                                    JsonNode casts = forecastArr.get(0).path("casts");
                                    if (casts.isArray()) {
                                        for (JsonNode cast : casts) {
                                            String date = cast.path("date").asText("");
                                            String dayWeather = cast.path("dayweather").asText("");
                                            String nightWeather = cast.path("nightweather").asText("");
                                            String dayTemp = cast.path("daytemp").asText("");
                                            String nightTemp = cast.path("nighttemp").asText("");
                                            String tempRange = (StringUtils.hasText(nightTemp) && StringUtils.hasText(dayTemp))
                                                    ? nightTemp + "~" + dayTemp + "°C"
                                                    : (StringUtils.hasText(dayTemp) ? dayTemp + "°C" : "");
                                            String advice = buildWeatherAdvice(dayWeather, dayTemp, nightTemp);
                                            if (StringUtils.hasText(date) && StringUtils.hasText(dayWeather)) {
                                                forecasts.add(new TripPlanVO.WeatherDayVO(
                                                        date, dayWeather, nightWeather, tempRange, advice
                                                ));
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("高德天气查询失败（已静默降级）, city={}: {}", normalizedCity, e.getMessage());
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
            log.debug("写入高德天气缓存失败, city={}: {}", normalizedCity, e.getMessage());
        }

        return forecasts;
    }

    private String buildWeatherAdvice(String dayWeather, String dayTempStr, String nightTempStr) {
        if (dayWeather != null && (dayWeather.contains("雨") || dayWeather.contains("雷") || dayWeather.contains("雪"))) {
            return "有降水，优先安排室内场馆与商圈，随身带伞";
        }
        try {
            int dayTemp = Integer.parseInt(dayTempStr);
            int nightTemp = Integer.parseInt(nightTempStr);
            if (dayTemp >= 32) {
                return "午后偏热，上午户外打卡、午间室内避暑";
            }
            if (dayTemp <= 8) {
                return "气温偏低，注意防风保暖";
            }
            if (dayTemp - nightTemp >= 10) {
                return "昼夜温差较大，建议洋葱式穿搭";
            }
        } catch (NumberFormatException ignored) {
            // 忽略解析异常，走默认提示
        }
        return "天气适宜出行，适合 Citywalk 与户外风光";
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AmapPoiRecord {
        private String id;
        private String name;
        private String address;
        private String area;
        private String location;
        private String rating;
        private Double cost;
    }

    /**
     * 通过高德 POI 检索真实酒店（含商圈、评分、参考均价与经纬度）；海外城市或异常时静默返回空列表
     */
    public List<AmapPoiRecord> searchHotels(String city, String keyword) {
        if (!StringUtils.hasText(city)) {
            return Collections.emptyList();
        }
        String normalizedCity = city.trim();
        String effectiveKeyword = StringUtils.hasText(keyword) ? keyword.trim() : "酒店";
        String cacheKey = HOTEL_CACHE_PREFIX + DigestUtil.md5Hex(normalizedCity.toLowerCase() + "|" + effectiveKeyword.toLowerCase());

        try {
            String cachedJson = stringRedisTemplate.opsForValue().get(cacheKey);
            if (StringUtils.hasText(cachedJson)) {
                return objectMapper.readValue(cachedJson, new TypeReference<List<AmapPoiRecord>>() {});
            }
        } catch (Exception e) {
            log.debug("读取高德酒店缓存失败, city={}: {}", normalizedCity, e.getMessage());
        }

        List<AmapPoiRecord> results = new ArrayList<>();
        try {
            String rawJson = restTemplate.getForObject(HOTEL_TEXT_URL, String.class, effectiveKeyword, normalizedCity, KEY);
            if (StringUtils.hasText(rawJson)) {
                JsonNode root = objectMapper.readTree(rawJson);
                if ("1".equals(root.path("status").asText())) {
                    JsonNode pois = root.path("pois");
                    if (pois.isArray()) {
                        for (JsonNode poi : pois) {
                            String name = readAmapString(poi.path("name"));
                            String location = readAmapString(poi.path("location"));
                            if (!StringUtils.hasText(name) || !StringUtils.hasText(location)) {
                                continue;
                            }
                            String id = readAmapString(poi.path("id"));
                            String address = readAmapString(poi.path("address"));
                            String adname = readAmapString(poi.path("adname"));
                            String bizArea = readAmapString(poi.path("business_area"));
                            String area = StringUtils.hasText(bizArea)
                                    ? (StringUtils.hasText(adname) ? adname + " · " + bizArea : bizArea)
                                    : adname;

                            JsonNode bizExt = poi.path("biz_ext");
                            String rating = readAmapString(bizExt.path("rating"));
                            Double cost = parseAmapDouble(bizExt.path("cost"));
                            results.add(new AmapPoiRecord(id, name, address, area, location, rating, cost));
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("高德酒店检索失败（已静默降级）, city={}, keyword={}: {}", normalizedCity, effectiveKeyword, e.getMessage());
            return Collections.emptyList();
        }

        try {
            long ttlHours = results.isEmpty() ? 1L : 6L;
            stringRedisTemplate.opsForValue().set(
                    cacheKey,
                    objectMapper.writeValueAsString(results),
                    ttlHours,
                    TimeUnit.HOURS
            );
        } catch (Exception e) {
            log.debug("写入高德酒店缓存失败, city={}: {}", normalizedCity, e.getMessage());
        }
        return results;
    }

    /**
     * 解析单个景点/地标的高德经纬度 lng,lat（24h 缓存，失败返回 null）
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
            log.debug("读取景点坐标缓存失败: {}", e.getMessage());
        }

        String location = "";
        try {
            String rawJson = restTemplate.getForObject(SPOT_TEXT_URL, String.class, cleanSpot, cleanCity, KEY);
            if (StringUtils.hasText(rawJson)) {
                JsonNode root = objectMapper.readTree(rawJson);
                if ("1".equals(root.path("status").asText())) {
                    JsonNode pois = root.path("pois");
                    if (pois.isArray() && !pois.isEmpty()) {
                        location = readAmapString(pois.get(0).path("location"));
                    }
                }
            }
        } catch (Exception e) {
            log.debug("高德景点坐标检索失败, spot={}: {}", cleanSpot, e.getMessage());
            return null;
        }

        try {
            stringRedisTemplate.opsForValue().set(cacheKey, location != null ? location : "", 24L, TimeUnit.HOURS);
        } catch (Exception ignored) {
            // ignore
        }
        return StringUtils.hasText(location) ? location : null;
    }

    /**
     * 计算景点相对锚定酒店的距离与通勤时长估算文案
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
                return "距酒店 " + kmText + "km · 步行约 " + walkMin + " 分钟";
            }
            if (roadKm <= 6.0) {
                int transitMin = Math.max(8, (int) Math.round(roadKm * 3.5 + 4));
                return "距酒店 " + kmText + "km · 地铁/打车约 " + transitMin + " 分钟";
            }
            int driveMin = Math.max(15, (int) Math.round(roadKm * 2.3 + 5));
            return "距酒店 " + kmText + "km · 车程约 " + driveMin + " 分钟";
        } catch (Exception e) {
            return null;
        }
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

    private String readAmapString(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull() || node.isArray()) {
            return "";
        }
        String text = node.asText("");
        return text != null ? text.trim() : "";
    }

    private Double parseAmapDouble(JsonNode node) {
        String text = readAmapString(node);
        if (!StringUtils.hasText(text)) {
            return null;
        }
        try {
            double val = Double.parseDouble(text);
            return val > 0 ? val : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
