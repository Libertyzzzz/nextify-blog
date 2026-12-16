package com.nextify.blog.service.impl;

import cn.hutool.crypto.digest.DigestUtil;
import com.aventrix.jnanoid.jnanoid.NanoIdUtils;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nextify.blog.common.context.UserContextHolder;
import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.common.third.GlobalGeoWeatherComponent;
import com.nextify.blog.dto.LlmMessage;
import com.nextify.blog.dto.LlmRequest;
import com.nextify.blog.dto.TripInsertStopRequest;
import com.nextify.blog.dto.TripPlanRequest;
import com.nextify.blog.dto.TripReplaceStopRequest;
import com.nextify.blog.dto.UserPermissionInfo;
import com.nextify.blog.entity.AgentQuota;
import com.nextify.blog.enums.AgentRoleEnum;
import com.nextify.blog.service.LlmGatewayService;
import com.nextify.blog.service.PromptService;
import com.nextify.blog.service.QuotaService;
import com.nextify.blog.service.TripPlannerService;
import com.nextify.blog.vo.LlmResponse;
import com.nextify.blog.vo.TripHotelVO;
import com.nextify.blog.vo.TripInsertResultVO;
import com.nextify.blog.vo.TripPlanVO;
import com.nextify.blog.vo.TripReplaceStopVO;
import com.nextify.blog.vo.TripShareVO;
import com.nextify.blog.vo.UsageVo;
import jakarta.annotation.Resource;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
@Slf4j
public class TripPlannerServiceImpl implements TripPlannerService {

    private static final int DAILY_LIMIT = 5;
    private static final int REFINE_DAILY_LIMIT = 15;
    private static final int SHARE_EXPIRE_DAYS = 30;
    private static final long PLAN_CACHE_TTL_HOURS = 6L;
    private static final String PLAN_CACHE_PREFIX = "trip:plan:v4:en:";
    private static final String DAILY_QUOTA_PREFIX = "trip:daily:";
    private static final String REFINE_QUOTA_PREFIX = "trip:refine:";
    private static final String SHARE_CACHE_PREFIX = "trip:share:v1:";
    private static final String SHARE_NANOID_ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz";
    private static final String PROMPT_CONTEXT_KEY = "trip_planner_en";
    private static final String GENERIC_PROMPT_FALLBACK = "You are a helpful AI assistant.";
    private static final DateTimeFormatter GENERATED_AT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter ISO_DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;

    private static final Map<String, String> COMPANION_LABELS = new LinkedHashMap<>();
    private static final Map<String, String> BUDGET_LABELS = new LinkedHashMap<>();
    private static final Map<String, String> PACE_LABELS = new LinkedHashMap<>();
    private static final Map<String, String> INTEREST_LABELS = new LinkedHashMap<>();

    static {
        COMPANION_LABELS.put("solo", "Solo Traveler");
        COMPANION_LABELS.put("couple", "Couple");
        COMPANION_LABELS.put("friends", "Friends");
        COMPANION_LABELS.put("parents", "With Parents / Seniors");
        COMPANION_LABELS.put("family", "Family with Kids");

        BUDGET_LABELS.put("budget", "Smart Value (efficient stays & street food)");
        BUDGET_LABELS.put("comfort", "Boutique & Comfort (walkable stays & local dining)");
        BUDGET_LABELS.put("luxury", "Luxury Stay (5-star properties & curated experiences)");
        BUDGET_LABELS.put("unlimited", "Flexible Budget (prioritize comfort & convenience)");

        PACE_LABELS.put("relaxed", "Relaxed (late start, 2-3 highlights per day)");
        PACE_LABELS.put("balanced", "Balanced (3 well-paced stops along one corridor)");
        PACE_LABELS.put("packed", "Fast-Paced (compact landmark coverage without backtracking)");

        INTEREST_LABELS.put("food", "Local Food");
        INTEREST_LABELS.put("nature", "Nature & Parks");
        INTEREST_LABELS.put("citywalk", "City Walk & Photography");
        INTEREST_LABELS.put("history", "History & Art");
        INTEREST_LABELS.put("hidden", "Hidden Gems");
        INTEREST_LABELS.put("shopping", "Shopping & Boutiques");
    }

    private static final String DEFAULT_TRIP_SYSTEM_PROMPT = """
            You are a senior travel curator at NEXTIFY Trip specializing in hotel-anchored, zero-backtracking city itineraries with ultra-crisp editorial copy.

            [STRICT RULES]
            1. Anchor Every Route Around the Hotel: Each day's stops must radiate cleanly from the user's selected hotel neighborhood, stay clustered within one walkable/transit district during the day, and loop easily back to the hotel at night. Start Day 1 Morning near the hotel for breakfast/luggage drop and nearby exploring.
            2. Low Word-Density Editorial Copy (NO filler fluff):
               - "tagline": 6–12 words, vivid and specific.
               - Daily "summary": concise 1-sentence corridor summary (<= 14 words).
               - Each stop's "highlight": strictly <= 14 words focusing on the 1 signature experience.
               - "foodTip": strictly <= 10 words naming a real local dish or neighborhood cafe/eatery style.
               - "pitfalls": exactly 3 sharp, practical local tips (<= 18 words each).
               - "packingList": 6 compact essentials.
               - Daily stop count rule: Days 1 through Day N-1 must have 3 stops ("Morning", "Afternoon", "Evening"); the final Day N must have at least 2 stops ("Morning", "Afternoon").
            3. Lock Hotel Budget Baseline: If the request supplies an anchored hotel cost in USD ($), use that exact USD total for item 1 ("Hotel Stay") in budgetBreakdown and compute total budgetSummary realistically in USD ($).
            4. Output ONLY a valid raw JSON object in English. Do NOT include ```json fences or extra prose.

            [JSON SCHEMA]
            {
              "destination": "City Name",
              "tagline": "One vivid editorial line (6-12 words)",
              "days": 3,
              "budgetSummary": "~$640 / person (incl. 2 nights hotel, excl. flights)",
              "walkingIntensity": "Light · ~7,500 steps/day",
              "stayArea": "Anchor Hotel (District)",
              "bestTips": "One concise transit or booking tip (<= 18 words)",
              "itinerary": [
                {
                  "day": 1,
                  "title": "Compact Day Theme (3-6 words)",
                  "area": "District / Transit Corridor",
                  "summary": "One-sentence route logic (<= 14 words)",
                  "stops": [
                    {
                      "period": "Morning",
                      "name": "Real Google Maps-searchable landmark or street",
                      "highlight": "Signature highlight or what to do (<= 14 words)",
                      "transport": "e.g., 12 min walk or Metro Line 2 from hotel",
                      "foodTip": "Nearby local specialty (<= 10 words)",
                      "estimatedCost": "Free or ~$18",
                      "distanceFromHotel": "1.4 km from hotel"
                    }
                  ]
                }
              ],
              "budgetBreakdown": [
                { "category": "Hotel Stay", "amount": "~$340", "percent": 53, "note": "Anchor hotel × 2 nights estimate" },
                { "category": "Local Dining", "amount": "~$160", "percent": 25, "note": "Neighborhood cafes & dinners" },
                { "category": "City Transit", "amount": "~$45", "percent": 7, "note": "Metro, buses & short rideshares" },
                { "category": "Tickets & Sights", "amount": "~$95", "percent": 15, "note": "Museum passes & entry tickets" }
              ],
              "pitfalls": ["Tip 1 (<= 18 words)", "Tip 2 (<= 18 words)", "Tip 3 (<= 18 words)"],
              "packingList": ["Item 1", "Item 2", "Item 3", "Item 4", "Item 5", "Item 6"]
            }
            """;

    @Resource
    private LlmGatewayService llmGatewayService;
    @Resource
    private PromptService promptService;
    @Resource
    private QuotaService quotaService;
    @Resource
    private GlobalGeoWeatherComponent globalGeoWeatherComponent;
    @Resource
    private ObjectMapper objectMapper;
    @Resource(name = "stringRedisTemplate")
    private StringRedisTemplate stringRedisTemplate;

    @Value("${nextify.site-url:https://nextifyos.com}")
    private String siteUrl;

    @Override
    public TripPlanVO generatePlan(TripPlanRequest request, String clientIp) {
        if (request == null || !StringUtils.hasText(request.getDestination())) {
            throw new BusinessException(400, "Please enter a destination city or region");
        }

        String destination = request.getDestination().trim();
        if (destination.length() > 40) {
            destination = destination.substring(0, 40).trim();
        }
        int days = normalizeDays(request.getDays());
        int nights = Math.max(1, days - 1);
        LocalDate startLocalDate = parseStartDate(request.getStartDate());
        String startDate = startLocalDate.format(ISO_DATE_FMT);
        String companions = normalizeOption(request.getCompanions(), COMPANION_LABELS, "couple");
        String budgetLevel = normalizeOption(request.getBudgetLevel(), BUDGET_LABELS, "comfort");
        String pace = normalizeOption(request.getPace(), PACE_LABELS, "balanced");
        List<String> interests = normalizeInterests(request.getInterests());
        String notes = sanitizeNotes(request.getNotes());
        String safeIp = StringUtils.hasText(clientIp) ? clientIp : "unknown";

        String hotelName = StringUtils.hasText(request.getHotelName()) ? request.getHotelName().trim() : "";
        String hotelArea = StringUtils.hasText(request.getHotelArea()) ? request.getHotelArea().trim() : "";
        String hotelLocation = StringUtils.hasText(request.getHotelLocation()) ? request.getHotelLocation().trim() : "";
        Integer hotelNightlyPrice = (request.getHotelNightlyPrice() != null && request.getHotelNightlyPrice() > 0)
                ? request.getHotelNightlyPrice()
                : estimateFallbackNightly(request.getHotelTier());

        if (StringUtils.hasText(hotelName) && !StringUtils.hasText(hotelLocation)) {
            String resolved = globalGeoWeatherComponent.resolveSpotLocation(destination, hotelName);
            if (StringUtils.hasText(resolved)) {
                hotelLocation = resolved;
            }
        }

        TripHotelVO anchorHotel = buildAnchorHotelVo(
                destination,
                hotelName,
                hotelArea,
                hotelLocation,
                hotelNightlyPrice,
                nights,
                startLocalDate
        );

        // 1. Check 6-hour Redis cache when no custom notes are provided
        boolean cacheable = !StringUtils.hasText(notes);
        String cacheKey = cacheable
                ? PLAN_CACHE_PREFIX + buildCacheHash(
                        destination, startDate, days, companions, budgetLevel, pace,
                        interests, hotelName, hotelNightlyPrice
                )
                : null;

        if (cacheKey != null) {
            TripPlanVO cachedPlan = readCachedPlan(cacheKey);
            if (cachedPlan != null) {
                TripPlanVO.TripQuotaVO quota = getQuota(safeIp);
                cachedPlan.setCached(true);
                cachedPlan.setQuota(quota);
                cachedPlan.setRemainingQuota(quota.getRemaining());
                return cachedPlan;
            }
        }

        // 2. Check tier quota: unlimited admin / token user / guest daily limit
        CallerTier callerTier = resolveCallerTier();
        assertCanCallLlm(callerTier, safeIp, false);

        // 3. Global 4-day Open-Meteo forecast (gracefully degrades to empty list on error)
        List<TripPlanVO.WeatherDayVO> forecasts = globalGeoWeatherComponent.getCityWeatherForecast(destination);

        // 4. Assemble System Prompt + Dynamic Skills + Hotel Anchor Constraints
        String systemPrompt = resolveBasePrompt() + "\n\n" + buildSkillAddons(companions, pace, anchorHotel, forecasts);
        String userPrompt = buildUserPrompt(
                destination, startDate, days, nights, companions, budgetLevel, pace,
                interests, notes, anchorHotel, forecasts
        );

        LlmRequest llmRequest = new LlmRequest();
        llmRequest.setAction("trip_plan");
        llmRequest.setTemperature(0.5);
        llmRequest.setMaxTokens(4096);
        llmRequest.setMessages(List.of(
                new LlmMessage(AgentRoleEnum.SYSTEM.getValue(), systemPrompt),
                new LlmMessage(AgentRoleEnum.USER.getValue(), userPrompt)
        ));

        LlmResponse llmResponse = llmGatewayService.chat(llmRequest);
        if (llmResponse == null || !StringUtils.hasText(llmResponse.getContent())) {
            throw new BusinessException(500, "Could not generate itinerary right now. Please try again.");
        }

        TripPlanVO plan = parsePlanJson(llmResponse.getContent(), destination, days);

        // 5. Enrich each stop's distance from anchor hotel via Nominatim coordinates
        enrichStopDistances(plan, destination, anchorHotel);

        // Deduct quota after successful generation
        consumeLlmQuota(callerTier, safeIp, false, llmResponse.getUsage(), 1500);
        TripPlanVO.TripQuotaVO latestQuota = getQuota(safeIp);

        plan.setDestination(StringUtils.hasText(plan.getDestination()) ? plan.getDestination() : destination);
        plan.setStartDate(startDate);
        plan.setDays(days);
        plan.setNights(nights);
        plan.setAnchorHotel(anchorHotel);
        if (anchorHotel != null && StringUtils.hasText(anchorHotel.getName())) {
            plan.setStayArea(anchorHotel.getName() + (StringUtils.hasText(anchorHotel.getArea()) ? " (" + anchorHotel.getArea() + ")" : ""));
        }
        plan.setWeatherForecasts(forecasts);
        plan.setWeatherSource(!forecasts.isEmpty() ? "open-meteo" : "ai");
        plan.setCached(false);
        plan.setGeneratedAt(LocalDateTime.now().format(GENERATED_AT_FMT));
        plan.setQuota(latestQuota);
        plan.setRemainingQuota(latestQuota.getRemaining());

        if (cacheKey != null) {
            writeCachedPlan(cacheKey, plan);
        }

        return plan;
    }

    @Override
    public TripReplaceStopVO replaceStop(TripReplaceStopRequest request, String clientIp) {
        if (request == null || !StringUtils.hasText(request.getDestination()) || !StringUtils.hasText(request.getCurrentStopName())) {
            throw new BusinessException(400, "Missing required fields for stop replacement");
        }
        String safeIp = StringUtils.hasText(clientIp) ? clientIp : "unknown";
        CallerTier callerTier = resolveCallerTier();
        assertCanCallLlm(callerTier, safeIp, true);

        String destination = request.getDestination().trim();
        String currentName = request.getCurrentStopName().trim();
        String period = StringUtils.hasText(request.getPeriod()) ? request.getPeriod().trim() : "Afternoon";
        String dayArea = StringUtils.hasText(request.getDayArea()) ? request.getDayArea().trim() : destination + " Central District";
        String hotelInfo = StringUtils.hasText(request.getHotelName())
                ? request.getHotelName() + (StringUtils.hasText(request.getHotelArea()) ? " (" + request.getHotelArea() + ")" : "")
                : destination + " City Center";

        List<String> excludes = request.getExcludeNames() != null ? request.getExcludeNames() : Collections.emptyList();
        String excludeText = excludes.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .collect(Collectors.joining(", "));
        if (!StringUtils.hasText(excludeText)) {
            excludeText = currentName;
        } else if (!excludeText.contains(currentName)) {
            excludeText = currentName + ", " + excludeText;
        }

        String systemPrompt = """
                You are the local route refiner for NEXTIFY Trip. Replace 1 unwanted stop with 1 real, Google Maps-searchable alternative in the same neighborhood or along the same transit corridor from the anchor hotel.
                [STRICT RULES]
                1. Must be geographically convenient from the day's area or anchor hotel. Never invent fake spots.
                2. Must NOT repeat any location in the exclusion list.
                3. Crisp editorial English: "highlight" <= 14 words, "foodTip" <= 10 words.
                4. Return ONLY a raw JSON object (no markdown code fences):
                {
                  "period": "Morning/Afternoon/Evening",
                  "name": "Real landmark or neighborhood name",
                  "highlight": "Concise signature highlight (<= 14 words)",
                  "transport": "Transit/walk time from hotel or previous stop",
                  "foodTip": "Nearby dining recommendation (<= 10 words)",
                  "estimatedCost": "Free or ~$XX",
                  "distanceFromHotel": "X.X km from hotel"
                }
                """;

        String userPrompt = String.format(
                "Destination: %s\nDay %d Area: %s\nTime Slot: %s\nAnchor Hotel: %s\nStop to Replace: %s\nExcluded Locations: %s\nTravelers: %s, Pace: %s%s",
                destination,
                request.getDay() != null ? request.getDay() : 1,
                dayArea,
                period,
                hotelInfo,
                currentName,
                excludeText,
                COMPANION_LABELS.getOrDefault(request.getCompanions(), "General"),
                PACE_LABELS.getOrDefault(request.getPace(), "Balanced"),
                StringUtils.hasText(request.getWeatherHint()) ? "\nWeather Hint: " + request.getWeatherHint() : ""
        );

        LlmRequest llmRequest = new LlmRequest();
        llmRequest.setAction("trip_plan");
        llmRequest.setTemperature(0.68);
        llmRequest.setMaxTokens(650);
        llmRequest.setMessages(List.of(
                new LlmMessage(AgentRoleEnum.SYSTEM.getValue(), systemPrompt),
                new LlmMessage(AgentRoleEnum.USER.getValue(), userPrompt)
        ));

        LlmResponse llmResponse = llmGatewayService.chat(llmRequest);
        if (llmResponse == null || !StringUtils.hasText(llmResponse.getContent())) {
            throw new BusinessException(500, "Could not find an alternative stop. Please try again.");
        }

        TripPlanVO.TripStopVO newStop;
        try {
            newStop = objectMapper.readValue(cleanJsonPayload(llmResponse.getContent()), TripPlanVO.TripStopVO.class);
        } catch (Exception e) {
            log.warn("Failed parsing replace-stop JSON: {}", e.getMessage());
            throw new BusinessException(500, "Failed parsing replacement stop. Please retry.");
        }

        if (newStop == null || !StringUtils.hasText(newStop.getName())) {
            throw new BusinessException(500, "Empty replacement stop returned. Please retry.");
        }
        if (!StringUtils.hasText(newStop.getPeriod())) {
            newStop.setPeriod(period);
        }

        if (StringUtils.hasText(request.getHotelLocation())) {
            String spotLoc = globalGeoWeatherComponent.resolveSpotLocation(destination, newStop.getName());
            if (StringUtils.hasText(spotLoc)) {
                String dist = globalGeoWeatherComponent.estimateDistanceFromHotel(request.getHotelLocation(), spotLoc);
                if (StringUtils.hasText(dist)) {
                    newStop.setDistanceFromHotel(dist);
                }
            }
        }

        consumeLlmQuota(callerTier, safeIp, true, llmResponse.getUsage(), 450);
        TripPlanVO.TripQuotaVO latestQuota = getQuota(safeIp);
        return new TripReplaceStopVO(newStop, latestQuota.getRefineRemaining(), latestQuota);
    }

    @Override
    public TripInsertResultVO insertStop(TripInsertStopRequest request, String clientIp) {
        if (request == null || request.getCurrentPlan() == null || !StringUtils.hasText(request.getDesiredPlace())) {
            throw new BusinessException(400, "Please enter a landmark, restaurant, or neighborhood to add");
        }
        TripPlanVO currentPlan = request.getCurrentPlan();
        if (currentPlan.getItinerary() == null || currentPlan.getItinerary().isEmpty()) {
            throw new BusinessException(400, "Current itinerary is empty and cannot be modified");
        }

        String safeIp = StringUtils.hasText(clientIp) ? clientIp : "unknown";
        CallerTier callerTier = resolveCallerTier();
        assertCanCallLlm(callerTier, safeIp, true);

        String destination = StringUtils.hasText(currentPlan.getDestination()) ? currentPlan.getDestination().trim() : "";
        String desiredPlace = request.getDesiredPlace().trim();
        if (desiredPlace.length() > 60) {
            desiredPlace = desiredPlace.substring(0, 60).trim();
        }
        int targetDay = request.getTargetDay() != null ? request.getTargetDay() : 0;

        TripHotelVO anchorHotel = currentPlan.getAnchorHotel();
        String desiredDistHint = "";
        if (anchorHotel != null && StringUtils.hasText(anchorHotel.getLocation())) {
            String spotLoc = globalGeoWeatherComponent.resolveSpotLocation(destination, desiredPlace);
            if (StringUtils.hasText(spotLoc)) {
                String dist = globalGeoWeatherComponent.estimateDistanceFromHotel(anchorHotel.getLocation(), spotLoc);
                if (StringUtils.hasText(dist)) {
                    desiredDistHint = " (measured distance: " + dist + ")";
                }
            }
        }

        String currentItineraryJson;
        String currentBudgetJson;
        try {
            currentItineraryJson = objectMapper.writeValueAsString(currentPlan.getItinerary());
            currentBudgetJson = objectMapper.writeValueAsString(currentPlan.getBudgetBreakdown());
        } catch (Exception e) {
            throw new BusinessException(500, "Failed serializing current itinerary");
        }

        String systemPrompt = """
                You are an intelligent route optimizer for NEXTIFY Trip. The user wants to INSERT 1 must-visit stop into an existing itinerary with minimal disruption and smooth geographic clustering.
                [STRICT RULES]
                1. The requested stop MUST appear in the final itinerary in an appropriate time slot (museums/parks in Morning or Afternoon; night views/bars/markets in Evening).
                2. Minimal disruption: keep unaffected days untouched. If the best-fitting day already has 3 stops, swap or shift an adjacent stop cleanly so Days 1..N-1 keep 3 stops and Day N has >= 2 stops.
                3. Keep the anchor hotel and hotel total cost unchanged! Adjust budgetSummary/budgetBreakdown only if notable ticket or transit costs change.
                4. Keep concise English copy: "highlight" <= 14 words, "foodTip" <= 10 words, "summary" <= 14 words, "adjustmentNote" <= 24 words explaining cleanly which day it joined and what shifted.
                5. Return ONLY a raw JSON object:
                {
                  "insertedDay": 2,
                  "insertedStopName": "Exact name of the inserted stop in itinerary",
                  "adjustmentNote": "One plain-English sentence explaining the adjustment (<= 24 words)",
                  "budgetSummary": "Updated budget summary in USD",
                  "itinerary": [ ...exact same field schema as input itinerary... ],
                  "budgetBreakdown": [ ...exact same field schema as input budgetBreakdown... ]
                }
                """;

        StringBuilder userSb = new StringBuilder();
        userSb.append("Destination: ").append(destination)
                .append(" (").append(currentPlan.getDays()).append(" days)\n");
        if (anchorHotel != null && StringUtils.hasText(anchorHotel.getName())) {
            userSb.append("Anchor Hotel: ").append(anchorHotel.getName()).append(" (").append(anchorHotel.getArea())
                    .append(", locked stay cost $").append(anchorHotel.getTotalHotelCost()).append(")\n");
        }
        userSb.append("Must-visit stop to add: ").append(desiredPlace).append(desiredDistHint).append("\n");
        userSb.append("Target day preference: ").append(targetDay > 0 ? "Prefer Day " + targetDay : "Auto-pick the smoothest day along the route").append("\n");
        userSb.append("Current budgetSummary: ").append(currentPlan.getBudgetSummary()).append("\n");
        userSb.append("Current budgetBreakdown JSON: ").append(currentBudgetJson).append("\n");
        userSb.append("Current itinerary JSON: ").append(currentItineraryJson).append("\n");

        LlmRequest llmRequest = new LlmRequest();
        llmRequest.setAction("trip_plan");
        llmRequest.setTemperature(0.45);
        llmRequest.setMaxTokens(4096);
        llmRequest.setMessages(List.of(
                new LlmMessage(AgentRoleEnum.SYSTEM.getValue(), systemPrompt),
                new LlmMessage(AgentRoleEnum.USER.getValue(), userSb.toString())
        ));

        LlmResponse llmResponse = llmGatewayService.chat(llmRequest);
        if (llmResponse == null || !StringUtils.hasText(llmResponse.getContent())) {
            throw new BusinessException(500, "Could not rebalance route right now. Please try again.");
        }

        InsertLlmPayload payload;
        try {
            payload = objectMapper.readValue(cleanJsonPayload(llmResponse.getContent()), InsertLlmPayload.class);
        } catch (Exception e) {
            log.warn("Failed parsing insert-stop JSON: {}", e.getMessage());
            throw new BusinessException(500, "Failed parsing rebalanced itinerary. Please retry.");
        }

        if (payload == null || payload.getItinerary() == null || payload.getItinerary().isEmpty()) {
            throw new BusinessException(500, "Rebalanced itinerary was empty. Please retry.");
        }

        TripPlanVO updatedPlan;
        try {
            updatedPlan = objectMapper.readValue(objectMapper.writeValueAsString(currentPlan), TripPlanVO.class);
        } catch (Exception e) {
            throw new BusinessException(500, "Failed copying itinerary state");
        }

        updatedPlan.setItinerary(payload.getItinerary());
        if (StringUtils.hasText(payload.getBudgetSummary())) {
            updatedPlan.setBudgetSummary(payload.getBudgetSummary());
        }
        if (payload.getBudgetBreakdown() != null && !payload.getBudgetBreakdown().isEmpty()) {
            updatedPlan.setBudgetBreakdown(payload.getBudgetBreakdown());
        }
        updatedPlan.setCached(false);
        updatedPlan.setGeneratedAt(LocalDateTime.now().format(GENERATED_AT_FMT));

        enrichStopDistances(updatedPlan, destination, updatedPlan.getAnchorHotel());

        consumeLlmQuota(callerTier, safeIp, true, llmResponse.getUsage(), 1200);
        TripPlanVO.TripQuotaVO latestQuota = getQuota(safeIp);
        updatedPlan.setQuota(latestQuota);
        updatedPlan.setRemainingQuota(latestQuota.getRemaining());
        int insertedDay = (payload.getInsertedDay() != null && payload.getInsertedDay() > 0)
                ? payload.getInsertedDay()
                : (targetDay > 0 ? targetDay : 1);
        String insertedStopName = StringUtils.hasText(payload.getInsertedStopName())
                ? payload.getInsertedStopName().trim()
                : desiredPlace;
        String adjustmentNote = StringUtils.hasText(payload.getAdjustmentNote())
                ? payload.getAdjustmentNote().trim()
                : "Added \"" + insertedStopName + "\" cleanly into Day " + insertedDay;

        return new TripInsertResultVO(
                updatedPlan,
                insertedDay,
                insertedStopName,
                adjustmentNote,
                latestQuota.getRefineRemaining(),
                latestQuota
        );
    }

    @Override
    public TripShareVO createShare(TripPlanVO plan) {
        if (plan == null || plan.getItinerary() == null || plan.getItinerary().isEmpty()) {
            throw new BusinessException(400, "No itinerary available to share");
        }
        String shareId = NanoIdUtils.randomNanoId(
                NanoIdUtils.DEFAULT_NUMBER_GENERATOR,
                SHARE_NANOID_ALPHABET.toCharArray(),
                8
        );
        String baseUrl = (siteUrl != null && siteUrl.endsWith("/"))
                ? siteUrl.substring(0, siteUrl.length() - 1)
                : (StringUtils.hasText(siteUrl) ? siteUrl : "https://nextifyos.com");

        TripShareVO shareVo = new TripShareVO(
                shareId,
                baseUrl + "/trip/s/" + shareId,
                LocalDateTime.now().format(GENERATED_AT_FMT),
                SHARE_EXPIRE_DAYS,
                plan
        );

        try {
            stringRedisTemplate.opsForValue().set(
                    SHARE_CACHE_PREFIX + shareId,
                    objectMapper.writeValueAsString(shareVo),
                    SHARE_EXPIRE_DAYS,
                    TimeUnit.DAYS
            );
        } catch (Exception e) {
            log.error("Failed saving shared trip: {}", e.getMessage());
            throw new BusinessException(500, "Could not create share link. Please try again.");
        }
        return shareVo;
    }

    @Override
    public TripShareVO getShare(String shareId) {
        if (!StringUtils.hasText(shareId) || !shareId.matches("[a-zA-Z0-9_-]{6,16}")) {
            throw new BusinessException(404, "Invalid share link");
        }
        try {
            String raw = stringRedisTemplate.opsForValue().get(SHARE_CACHE_PREFIX + shareId.trim());
            if (!StringUtils.hasText(raw)) {
                throw new BusinessException(404, "This shared itinerary has expired or does not exist");
            }
            return objectMapper.readValue(raw, TripShareVO.class);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Failed reading shared trip, shareId={}: {}", shareId, e.getMessage());
            throw new BusinessException(500, "Could not load shared itinerary. Please try again.");
        }
    }

    @Override
    public TripPlanVO.TripQuotaVO getQuota(String clientIp) {
        String safeIp = StringUtils.hasText(clientIp) ? clientIp : "unknown";
        CallerTier tier = resolveCallerTier();

        if (tier.mode == CallerMode.UNLIMITED) {
            return new TripPlanVO.TripQuotaVO(
                    "unlimited",
                    -1,
                    0,
                    -1,
                    -1,
                    0,
                    -1,
                    null,
                    null,
                    null
            );
        }

        if (tier.mode == CallerMode.TOKEN_USER && tier.userId != null) {
            AgentQuota snapshot = quotaService.getMonthlyQuotaSnapshot(tier.userId);
            long limit = snapshot != null && snapshot.getQuotaTokens() != null ? snapshot.getQuotaTokens() : 100000L;
            long used = snapshot != null && snapshot.getUsedTokens() != null ? snapshot.getUsedTokens() : 0L;
            long remaining = Math.max(0L, limit - used);
            return new TripPlanVO.TripQuotaVO(
                    "token",
                    -1,
                    0,
                    remaining > 0 ? 999 : 0,
                    -1,
                    0,
                    remaining > 0 ? 999 : 0,
                    limit,
                    used,
                    remaining
            );
        }

        int used = Math.min(DAILY_LIMIT, getUsedQuotaCount(safeIp));
        int refineUsed = Math.min(REFINE_DAILY_LIMIT, getUsedRefineQuotaCount(safeIp));
        return new TripPlanVO.TripQuotaVO(
                "guest",
                DAILY_LIMIT,
                used,
                Math.max(0, DAILY_LIMIT - used),
                REFINE_DAILY_LIMIT,
                refineUsed,
                Math.max(0, REFINE_DAILY_LIMIT - refineUsed),
                null,
                null,
                null
        );
    }

    private CallerTier resolveCallerTier() {
        Long userId = UserContextHolder.getUserId();
        UserPermissionInfo permInfo = UserContextHolder.getPermissionInfo();
        boolean superAdmin = permInfo != null && (
                Boolean.TRUE.equals(permInfo.getIsSuperAdmin())
                        || (permInfo.getRoleCodes() != null && permInfo.getRoleCodes().contains("ROLE_SUPER_ADMIN"))
        );
        if (superAdmin) {
            return new CallerTier(CallerMode.UNLIMITED, userId);
        }
        if (userId != null && userId > 0L) {
            return new CallerTier(CallerMode.TOKEN_USER, userId);
        }
        return new CallerTier(CallerMode.GUEST, null);
    }

    private void assertCanCallLlm(CallerTier tier, String ip, boolean isRefine) {
        if (tier.mode == CallerMode.UNLIMITED) {
            return;
        }
        if (tier.mode == CallerMode.TOKEN_USER && tier.userId != null) {
            if (!quotaService.hasAvailableQuota(tier.userId)) {
                throw new BusinessException(429, "Your monthly account quota is exhausted. Please contact support.");
            }
            return;
        }
        if (isRefine) {
            if (getUsedRefineQuotaCount(ip) >= REFINE_DAILY_LIMIT) {
                throw new BusinessException(429, "Daily free route edits (15) reached. Please sign in or try again tomorrow.");
            }
        } else {
            if (getUsedQuotaCount(ip) >= DAILY_LIMIT) {
                throw new BusinessException(429, "Daily free trip generations (5) reached. Sign in or try again tomorrow.");
            }
        }
    }

    private void consumeLlmQuota(
            CallerTier tier,
            String ip,
            boolean isRefine,
            UsageVo usage,
            int fallbackTokens
    ) {
        if (tier.mode == CallerMode.UNLIMITED) {
            return;
        }
        if (tier.mode == CallerMode.TOKEN_USER && tier.userId != null) {
            int tokens = resolveTokenCost(usage, fallbackTokens);
            quotaService.consumeTokens(tier.userId, tokens);
            return;
        }
        if (isRefine) {
            incrementRefineQuota(ip);
        } else {
            incrementDailyQuota(ip);
        }
    }

    private int resolveTokenCost(UsageVo usage, int fallbackTokens) {
        if (usage == null) {
            return fallbackTokens;
        }
        if (usage.getTotalTokens() != null && usage.getTotalTokens() > 0) {
            return usage.getTotalTokens();
        }
        int prompt = usage.getPromptTokens() != null ? Math.max(0, usage.getPromptTokens()) : 0;
        int completion = usage.getCompletionTokens() != null ? Math.max(0, usage.getCompletionTokens()) : 0;
        int sum = prompt + completion;
        return sum > 0 ? sum : fallbackTokens;
    }

    private enum CallerMode {
        UNLIMITED,
        TOKEN_USER,
        GUEST
    }

    private static class CallerTier {
        final CallerMode mode;
        final Long userId;

        CallerTier(CallerMode mode, Long userId) {
            this.mode = mode;
            this.userId = userId;
        }
    }

    private TripHotelVO buildAnchorHotelVo(
            String destination,
            String hotelName,
            String hotelArea,
            String hotelLocation,
            int nightlyPrice,
            int nights,
            LocalDate startDate
    ) {
        if (!StringUtils.hasText(hotelName)) {
            return null;
        }
        String cleanArea = StringUtils.hasText(hotelArea) ? hotelArea : destination + " City Center";
        LocalDate checkoutDate = startDate.plusDays(Math.max(1, nights));
        String qMaps = URLEncoder.encode((hotelName + ", " + destination).trim(), StandardCharsets.UTF_8);
        String qBooking = URLEncoder.encode((hotelName + " " + destination).trim(), StandardCharsets.UTF_8);
        String mapsUrl = "https://www.google.com/maps/search/?api=1&query=" + qMaps;
        String bookingUrl = "https://www.booking.com/searchresults.html?ss=" + qBooking
                + "&checkin=" + startDate.format(ISO_DATE_FMT)
                + "&checkout=" + checkoutDate.format(ISO_DATE_FMT);

        return new TripHotelVO(
                "anchor",
                hotelName,
                cleanArea,
                cleanArea,
                StringUtils.hasText(hotelLocation) ? hotelLocation : null,
                null,
                nightlyPrice,
                nightlyPrice,
                nights,
                nightlyPrice * nights,
                null,
                null,
                null,
                "Locked as your trip anchor",
                StringUtils.hasText(hotelLocation) ? "nominatim" : "estimate",
                mapsUrl,
                bookingUrl
        );
    }

    private void enrichStopDistances(TripPlanVO plan, String destination, TripHotelVO anchorHotel) {
        if (plan == null || plan.getItinerary() == null || anchorHotel == null || !StringUtils.hasText(anchorHotel.getLocation())) {
            return;
        }
        String hotelLoc = anchorHotel.getLocation();
        int checked = 0;
        for (TripPlanVO.TripDayVO day : plan.getItinerary()) {
            if (day.getStops() == null) {
                continue;
            }
            for (TripPlanVO.TripStopVO stop : day.getStops()) {
                if (checked >= 12 || !StringUtils.hasText(stop.getName())) {
                    break;
                }
                checked++;
                String spotLoc = globalGeoWeatherComponent.resolveSpotLocation(destination, stop.getName());
                if (StringUtils.hasText(spotLoc)) {
                    String formatted = globalGeoWeatherComponent.estimateDistanceFromHotel(hotelLoc, spotLoc);
                    if (StringUtils.hasText(formatted)) {
                        stop.setDistanceFromHotel(formatted);
                    }
                }
            }
        }
    }

    private String resolveBasePrompt() {
        try {
            String dbPrompt = promptService.getSystemPrompt(PROMPT_CONTEXT_KEY);
            if (StringUtils.hasText(dbPrompt) && !GENERIC_PROMPT_FALLBACK.equals(dbPrompt.trim())) {
                return dbPrompt.trim();
            }
        } catch (Exception e) {
            log.debug("Failed reading trip_planner_en prompt from DB, using built-in template: {}", e.getMessage());
        }
        return DEFAULT_TRIP_SYSTEM_PROMPT;
    }

    private String buildSkillAddons(
            String companions,
            String pace,
            TripHotelVO anchorHotel,
            List<TripPlanVO.WeatherDayVO> forecasts
    ) {
        StringBuilder sb = new StringBuilder("[ACTIVE PLANNING SKILLS]\n");
        if (anchorHotel != null && StringUtils.hasText(anchorHotel.getName())) {
            sb.append("- [Hotel Anchor Skill]: User chose \"").append(anchorHotel.getName()).append("\" (District: ")
                    .append(anchorHotel.getArea()).append("), ")
                    .append(anchorHotel.getNights()).append(" nights estimated at $").append(anchorHotel.getTotalHotelCost())
                    .append(" (~$").append(anchorHotel.getPredictedPricePerNight()).append("/night). ")
                    .append("Every daily route must start smoothly from this hotel and loop conveniently back in the evening. Lock budgetBreakdown item 1 (Hotel Stay) to \"~$")
                    .append(anchorHotel.getTotalHotelCost()).append("\" and calculate percentages accordingly.\n");
        }
        if ("parents".equals(companions)) {
            sb.append("- [Senior-Friendly Skill]: Keep walking intensity gentle, minimize steep stairs, and favor short taxi or transit hops.\n");
        } else if ("family".equals(companions)) {
            sb.append("- [Family Skill]: Prioritize interactive museums, spacious parks, and midday hotel rest flexibility.\n");
        } else if ("couple".equals(companions)) {
            sb.append("- [Couple Skill]: Curate golden-hour viewpoints, cozy cafes, and romantic evening walks.\n");
        }

        if ("relaxed".equals(pace)) {
            sb.append("- [Relaxed Pace Skill]: Schedule unhurried 10:00+ starts with 2-3 quality stops per day.\n");
        } else if ("packed".equals(pace)) {
            sb.append("- [Fast-Paced Skill]: Connect major sights tightly along fast transit lines without dead-time backtracking.\n");
        }

        if (forecasts != null && !forecasts.isEmpty()) {
            sb.append("- [Open-Meteo Weather Skill]: Align indoor vs. outdoor stops with real weather forecasts (museums/covered markets on rainy days; parks/viewpoints on clear days).\n");
        }
        return sb.toString();
    }

    private String buildUserPrompt(
            String destination,
            String startDate,
            int days,
            int nights,
            String companions,
            String budgetLevel,
            String pace,
            List<String> interests,
            String notes,
            TripHotelVO anchorHotel,
            List<TripPlanVO.WeatherDayVO> forecasts
    ) {
        String interestText = interests.isEmpty()
                ? "Local Food, City Walk"
                : interests.stream().map(k -> INTEREST_LABELS.getOrDefault(k, k)).collect(Collectors.joining(", "));

        StringBuilder sb = new StringBuilder();
        sb.append("Generate a concise, hotel-anchored English itinerary JSON with the following parameters:\n");
        sb.append("- Destination: ").append(destination).append("\n");
        sb.append("- Dates & Duration: Depart ").append(startDate).append(", ").append(days).append(" days / ").append(nights).append(" nights (itinerary array must contain exactly ").append(days).append(" days)\n");
        if (anchorHotel != null && StringUtils.hasText(anchorHotel.getName())) {
            sb.append("- Anchor Hotel: ").append(anchorHotel.getName()).append(" (").append(anchorHotel.getArea()).append(")\n");
            sb.append("- Locked Hotel Budget: ").append(nights).append(" nights totaling ~$").append(anchorHotel.getTotalHotelCost())
                    .append(" (~$").append(anchorHotel.getPredictedPricePerNight()).append("/night)\n");
        }
        sb.append("- Companions: ").append(COMPANION_LABELS.getOrDefault(companions, companions)).append("\n");
        sb.append("- Budget Tier: ").append(BUDGET_LABELS.getOrDefault(budgetLevel, budgetLevel)).append("\n");
        sb.append("- Travel Pace: ").append(PACE_LABELS.getOrDefault(pace, pace)).append("\n");
        sb.append("- Interests: ").append(interestText).append("\n");

        if (StringUtils.hasText(notes)) {
            sb.append("- Extra Notes: ").append(notes).append("\n");
        }
        if (forecasts != null && !forecasts.isEmpty()) {
            sb.append("- Open-Meteo Forecast:\n");
            for (TripPlanVO.WeatherDayVO w : forecasts) {
                sb.append("  * ").append(w.getDate()).append(": ").append(w.getDayWeather())
                        .append(", ").append(w.getTempRange()).append(" (").append(w.getAdvice()).append(")\n");
            }
        }
        return sb.toString();
    }

    private TripPlanVO parsePlanJson(String rawContent, String destination, int days) {
        String cleaned = cleanJsonPayload(rawContent);
        try {
            TripPlanVO vo = objectMapper.readValue(cleaned, TripPlanVO.class);
            if (vo.getItinerary() == null || vo.getItinerary().isEmpty()) {
                throw new BusinessException(500, "Generated itinerary was incomplete. Please try again.");
            }
            if (vo.getPitfalls() == null) vo.setPitfalls(Collections.emptyList());
            if (vo.getPackingList() == null) vo.setPackingList(Collections.emptyList());
            if (vo.getBudgetBreakdown() == null) vo.setBudgetBreakdown(Collections.emptyList());
            return vo;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Failed parsing itinerary JSON, destination={}, days={}, err={}", destination, days, e.getMessage());
            throw new BusinessException(500, "Could not parse itinerary formatting. Please regenerate.");
        }
    }

    private String cleanJsonPayload(String raw) {
        String text = raw.trim();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline > 0) text = text.substring(firstNewline + 1);
            int lastFence = text.lastIndexOf("```");
            if (lastFence >= 0) text = text.substring(0, lastFence);
            text = text.trim();
        }
        int startIdx = text.indexOf('{');
        int endIdx = text.lastIndexOf('}');
        if (startIdx >= 0 && endIdx > startIdx) {
            return text.substring(startIdx, endIdx + 1);
        }
        return text;
    }

    private int estimateFallbackNightly(String hotelTier) {
        if ("economy".equalsIgnoreCase(hotelTier)) return 85;
        if ("luxury".equalsIgnoreCase(hotelTier)) return 340;
        return 165;
    }

    private int normalizeDays(Integer rawDays) {
        if (rawDays == null) return 3;
        return Math.max(1, Math.min(7, rawDays));
    }

    private LocalDate parseStartDate(String raw) {
        if (StringUtils.hasText(raw)) {
            try {
                return LocalDate.parse(raw.trim(), ISO_DATE_FMT);
            } catch (Exception ignored) {
                // fallback
            }
        }
        return LocalDate.now().plusDays(3);
    }

    private String normalizeOption(String value, Map<String, String> allowed, String defaultKey) {
        if (!StringUtils.hasText(value)) return defaultKey;
        String lower = value.trim().toLowerCase();
        return allowed.containsKey(lower) ? lower : defaultKey;
    }

    private List<String> normalizeInterests(List<String> raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        return raw.stream()
                .filter(StringUtils::hasText)
                .map(s -> s.trim().toLowerCase())
                .filter(INTEREST_LABELS::containsKey)
                .distinct()
                .limit(4)
                .sorted()
                .collect(Collectors.toList());
    }

    private String sanitizeNotes(String notes) {
        if (!StringUtils.hasText(notes)) return "";
        String trimmed = notes.replaceAll("[\\r\\n]+", " ").trim();
        return trimmed.length() > 160 ? trimmed.substring(0, 160).trim() : trimmed;
    }

    private String buildCacheHash(
            String destination,
            String startDate,
            int days,
            String companions,
            String budgetLevel,
            String pace,
            List<String> interests,
            String hotelName,
            Integer hotelNightlyPrice
    ) {
        String raw = destination.toLowerCase() + "|" + startDate + "|" + days + "|" + companions + "|"
                + budgetLevel + "|" + pace + "|" + String.join(",", interests) + "|"
                + hotelName.toLowerCase() + "|" + hotelNightlyPrice;
        return DigestUtil.md5Hex(raw);
    }

    private TripPlanVO readCachedPlan(String cacheKey) {
        try {
            String json = stringRedisTemplate.opsForValue().get(cacheKey);
            if (StringUtils.hasText(json)) {
                return objectMapper.readValue(json, TripPlanVO.class);
            }
        } catch (Exception e) {
            log.debug("Failed reading trip plan cache: {}", e.getMessage());
        }
        return null;
    }

    private void writeCachedPlan(String cacheKey, TripPlanVO plan) {
        try {
            stringRedisTemplate.opsForValue().set(
                    cacheKey,
                    objectMapper.writeValueAsString(plan),
                    PLAN_CACHE_TTL_HOURS,
                    TimeUnit.HOURS
            );
        } catch (Exception e) {
            log.debug("Failed writing trip plan cache: {}", e.getMessage());
        }
    }

    private String getDailyQuotaKey(String ip) {
        String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        return DAILY_QUOTA_PREFIX + today + ":" + ip;
    }

    private int getUsedQuotaCount(String ip) {
        try {
            String val = stringRedisTemplate.opsForValue().get(getDailyQuotaKey(ip));
            return StringUtils.hasText(val) ? Integer.parseInt(val) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private int incrementDailyQuota(String ip) {
        try {
            String key = getDailyQuotaKey(ip);
            Long count = stringRedisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                stringRedisTemplate.expire(key, 24, TimeUnit.HOURS);
            }
            int used = count != null ? count.intValue() : 1;
            return Math.max(0, DAILY_LIMIT - used);
        } catch (Exception e) {
            return Math.max(0, DAILY_LIMIT - 1);
        }
    }

    private String getRefineQuotaKey(String ip) {
        String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        return REFINE_QUOTA_PREFIX + today + ":" + ip;
    }

    private int getUsedRefineQuotaCount(String ip) {
        try {
            String val = stringRedisTemplate.opsForValue().get(getRefineQuotaKey(ip));
            return StringUtils.hasText(val) ? Integer.parseInt(val) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private int incrementRefineQuota(String ip) {
        try {
            String key = getRefineQuotaKey(ip);
            Long count = stringRedisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                stringRedisTemplate.expire(key, 24, TimeUnit.HOURS);
            }
            int used = count != null ? count.intValue() : 1;
            return Math.max(0, REFINE_DAILY_LIMIT - used);
        } catch (Exception e) {
            return Math.max(0, REFINE_DAILY_LIMIT - 1);
        }
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    private static class InsertLlmPayload {
        private Integer insertedDay;
        private String insertedStopName;
        private String adjustmentNote;
        private String budgetSummary;
        private List<TripPlanVO.TripDayVO> itinerary;
        private List<TripPlanVO.BudgetItemVO> budgetBreakdown;
    }
}
