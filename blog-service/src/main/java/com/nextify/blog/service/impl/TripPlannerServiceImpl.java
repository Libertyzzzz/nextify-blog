package com.nextify.blog.service.impl;

import cn.hutool.crypto.digest.DigestUtil;
import com.aventrix.jnanoid.jnanoid.NanoIdUtils;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nextify.blog.common.context.UserContextHolder;
import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.common.third.AMapComponent;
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
    private static final String PLAN_CACHE_PREFIX = "trip:plan:v3:";
    private static final String DAILY_QUOTA_PREFIX = "trip:daily:";
    private static final String REFINE_QUOTA_PREFIX = "trip:refine:";
    private static final String SHARE_CACHE_PREFIX = "trip:share:v1:";
    private static final String SHARE_NANOID_ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz";
    private static final String PROMPT_CONTEXT_KEY = "trip_planner";
    private static final String GENERIC_PROMPT_FALLBACK = "You are a helpful AI assistant.";
    private static final DateTimeFormatter GENERATED_AT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static final Map<String, String> COMPANION_LABELS = new LinkedHashMap<>();
    private static final Map<String, String> BUDGET_LABELS = new LinkedHashMap<>();
    private static final Map<String, String> PACE_LABELS = new LinkedHashMap<>();
    private static final Map<String, String> INTEREST_LABELS = new LinkedHashMap<>();

    static {
        COMPANION_LABELS.put("solo", "独行探索");
        COMPANION_LABELS.put("couple", "情侣双人");
        COMPANION_LABELS.put("friends", "朋友搭子");
        COMPANION_LABELS.put("parents", "带爸妈长辈");
        COMPANION_LABELS.put("family", "亲子遛娃");

        BUDGET_LABELS.put("budget", "高性价比（酒店+吃喝从简）");
        BUDGET_LABELS.put("comfort", "舒适休闲（住得舒服+地道吃喝）");
        BUDGET_LABELS.put("luxury", "品质省心（高星酒店+特色体验）");
        BUDGET_LABELS.put("unlimited", "预算充裕（优先体验与省心）");

        PACE_LABELS.put("relaxed", "松弛不早起（每日 2-3 个重点点位）");
        PACE_LABELS.put("balanced", "经典适中（每日 3 个顺路时段）");
        PACE_LABELS.put("packed", "高效特种兵（紧凑打卡经典地标）");

        INTEREST_LABELS.put("food", "地道吃喝");
        INTEREST_LABELS.put("nature", "自然风光");
        INTEREST_LABELS.put("citywalk", "Citywalk 拍照");
        INTEREST_LABELS.put("history", "历史人文");
        INTEREST_LABELS.put("hidden", "小众避人");
        INTEREST_LABELS.put("shopping", "逛街买手");
    }

    private static final String DEFAULT_TRIP_SYSTEM_PROMPT = """
            你是 NEXTIFY Trip 的资深旅行策划师，专精「以酒店为地理圆心、极简低文字密度」的高审美行程设计。

            【绝对铁律】
            1. 围绕锚定酒店排线：每天路线必须从用户选定的酒店片区顺路向外辐射，白天同一片区聚类，晚上顺路回酒店，严禁跨城折返！Day 1 上午先放酒店附近顺路吃逛/寄存行李。
            2. 严禁满屏废话（低文字密度）：
               - tagline 限 10-18 字，有画面感。
               - 每天 summary ≤ 16 个中文字。
               - 每个 stop 的 highlight 严格 ≤ 16 个中文字（只写最核心 1 个看点！）。
               - foodTip 严格 ≤ 14 个中文字（只写真实商圈菜系/老字号，严禁杜撰假网红店）。
               - pitfalls 恰好 3 条硬核避坑，每条 ≤ 24 字。
               - packingList 给 6 项精简必需品。
               - 每日点位数量硬规则：Day 1 到倒数第二天（Day N-1）每天必须安排满 3 个时段（上午 / 下午 / 晚上）；最后一天（Day N）至少安排 2 个时段（上午 / 下午，如顺路早逛 + 伴手礼/茶歇返程），严禁只排 1 个点位。
            3. 酒店预算大头锁定：如果请求给出了锚定酒店预估总房费，budgetBreakdown 第 1 项「酒店住宿」必须直接使用该金额，并据此如实核算 total budgetSummary。
            4. 严格只返回合法纯 JSON 对象，不要包含 ```json 代码块或任何额外解释文字。

            【返回 JSON Schema】
            {
              "destination": "城市名",
              "tagline": "一句话旅行基调（10-18字）",
              "days": 3,
              "budgetSummary": "约 ¥X,XXX / 人（含X晚住宿，不含大交通）",
              "walkingIntensity": "如 轻量 · 约 7,500 步/天",
              "stayArea": "锚定酒店及所在商圈",
              "bestTips": "一句行前或交通核心提醒（≤26字）",
              "itinerary": [
                {
                  "day": 1,
                  "title": "当日小标题（6-12字）",
                  "area": "当日聚焦片区/地铁沿线",
                  "summary": "一句话总结当日路线（≤16字）",
                  "stops": [
                    {
                      "period": "上午",
                      "name": "真实地点或街区名（方便高德检索）",
                      "highlight": "核心看点或怎么玩（≤16字）",
                      "transport": "如 从酒店地铁2号线直达",
                      "foodTip": "就近吃什么（≤14字）",
                      "estimatedCost": "免费 或 约¥50",
                      "distanceFromHotel": "距酒店约 Xkm"
                    }
                  ]
                }
              ],
              "budgetBreakdown": [
                { "category": "酒店住宿", "amount": "约¥980", "percent": 48, "note": "锚定酒店×2晚参考预估" },
                { "category": "地道餐饮", "amount": "约¥560", "percent": 27, "note": "正餐与街头小吃" },
                { "category": "市内交通", "amount": "约¥140", "percent": 7, "note": "地铁+短途打车" },
                { "category": "门票体验", "amount": "约¥360", "percent": 18, "note": "核心景点与体验" }
              ],
              "pitfalls": ["避坑1（≤24字）", "避坑2（≤24字）", "避坑3（≤24字）"],
              "packingList": ["物品1", "物品2", "物品3", "物品4", "物品5", "物品6"]
            }
            """;

    @Resource
    private LlmGatewayService llmGatewayService;
    @Resource
    private PromptService promptService;
    @Resource
    private QuotaService quotaService;
    @Resource
    private AMapComponent aMapComponent;
    @Resource
    private ObjectMapper objectMapper;
    @Resource(name = "stringRedisTemplate")
    private StringRedisTemplate stringRedisTemplate;

    @Value("${nextify.site-url:https://nextifyos.com}")
    private String siteUrl;

    @Override
    public TripPlanVO generatePlan(TripPlanRequest request, String clientIp) {
        if (request == null || !StringUtils.hasText(request.getDestination())) {
            throw new BusinessException(400, "请输入想去的目的地城市或地区");
        }

        String destination = request.getDestination().trim();
        if (destination.length() > 40) {
            destination = destination.substring(0, 40).trim();
        }
        int days = normalizeDays(request.getDays());
        int nights = Math.max(1, days - 1);
        String startDate = StringUtils.hasText(request.getStartDate())
                ? request.getStartDate().trim()
                : LocalDate.now().plusDays(3).toString();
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
            String resolved = aMapComponent.resolveSpotLocation(destination, hotelName);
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
                nights
        );

        // 1. 无自定义备注时优先走 6 小时缓存（不扣额度）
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

        // 2. 分层校验额度：站长无限 / 已分配账号按 Token 配额 / 游客按 IP 日限 5 次
        CallerTier callerTier = resolveCallerTier();
        assertCanCallLlm(callerTier, safeIp, false);

        // 3. 挂载高德实时天气 Skill
        List<TripPlanVO.WeatherDayVO> forecasts = aMapComponent.getCityWeatherForecast(destination);

        // 4. 组装 System Prompt + 动态 Skills + 酒店原点约束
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
            throw new BusinessException(500, "AI 暂未返回有效行程，请稍后重试");
        }

        TripPlanVO plan = parsePlanJson(llmResponse.getContent(), destination, days);

        // 5. 高德坐标后处理：用真实经纬度计算每个点位距锚定酒店的实际距离
        enrichStopDistances(plan, destination, anchorHotel);

        // 成功后按身份扣减额度（站长不限、账号扣 Token、游客扣 IP 次数）
        consumeLlmQuota(callerTier, safeIp, false, llmResponse.getUsage(), 1500);
        TripPlanVO.TripQuotaVO latestQuota = getQuota(safeIp);

        plan.setDestination(StringUtils.hasText(plan.getDestination()) ? plan.getDestination() : destination);
        plan.setStartDate(startDate);
        plan.setDays(days);
        plan.setNights(nights);
        plan.setAnchorHotel(anchorHotel);
        if (anchorHotel != null && StringUtils.hasText(anchorHotel.getName())) {
            plan.setStayArea(anchorHotel.getName() + (StringUtils.hasText(anchorHotel.getArea()) ? "（" + anchorHotel.getArea() + "）" : ""));
        }
        plan.setWeatherForecasts(forecasts);
        plan.setWeatherSource(!forecasts.isEmpty() ? "amap" : "ai");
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
            throw new BusinessException(400, "缺少景点替换参数");
        }
        String safeIp = StringUtils.hasText(clientIp) ? clientIp : "unknown";
        CallerTier callerTier = resolveCallerTier();
        assertCanCallLlm(callerTier, safeIp, true);

        String destination = request.getDestination().trim();
        String currentName = request.getCurrentStopName().trim();
        String period = StringUtils.hasText(request.getPeriod()) ? request.getPeriod().trim() : "下午";
        String dayArea = StringUtils.hasText(request.getDayArea()) ? request.getDayArea().trim() : destination + "核心商圈";
        String hotelInfo = StringUtils.hasText(request.getHotelName())
                ? request.getHotelName() + (StringUtils.hasText(request.getHotelArea()) ? "（" + request.getHotelArea() + "）" : "")
                : destination + "市中心";

        List<String> excludes = request.getExcludeNames() != null ? request.getExcludeNames() : Collections.emptyList();
        String excludeText = excludes.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .collect(Collectors.joining("、"));
        if (!StringUtils.hasText(excludeText)) {
            excludeText = currentName;
        } else if (!excludeText.contains(currentName)) {
            excludeText = currentName + "、" + excludeText;
        }

        String systemPrompt = """
                你是 NEXTIFY Trip 的本地路线微调师。用户对行程中的某 1 个点位不满意，请你替换成同片区/同顺路动线的 1 个真实替代景点或街区。
                【严格规则】
                1. 必须位于同一片区或从锚定酒店顺路可达，严禁推荐高德搜不到的虚假网红店。
                2. 严禁出现排除列表里的任何地点。
                3. 文案保持极简：highlight ≤ 16 个中文字，foodTip ≤ 14 个中文字。
                4. 只返回合法纯 JSON 对象，不要 ```json 标记或多余文字：
                {
                  "period": "上午/下午/晚上",
                  "name": "新地点或街区真实名称",
                  "highlight": "一句话核心看点（≤16字）",
                  "transport": "从酒店或上一点的交通方式",
                  "foodTip": "就近吃什么（≤14字）",
                  "estimatedCost": "免费 或 约¥XX",
                  "distanceFromHotel": "距酒店约 Xkm"
                }
                """;

        String userPrompt = String.format(
                "目的地：%s\n第 %d 天片区：%s\n时段：%s\n锚定酒店：%s\n需要换掉的点：%s\n禁止重复出现的点位：%s\n同行人群：%s，节奏：%s%s",
                destination,
                request.getDay() != null ? request.getDay() : 1,
                dayArea,
                period,
                hotelInfo,
                currentName,
                excludeText,
                COMPANION_LABELS.getOrDefault(request.getCompanions(), "通用"),
                PACE_LABELS.getOrDefault(request.getPace(), "适中"),
                StringUtils.hasText(request.getWeatherHint()) ? "\n天气提示：" + request.getWeatherHint() : ""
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
            throw new BusinessException(500, "暂未获取到替代点位，请重试");
        }

        TripPlanVO.TripStopVO newStop;
        try {
            newStop = objectMapper.readValue(cleanJsonPayload(llmResponse.getContent()), TripPlanVO.TripStopVO.class);
        } catch (Exception e) {
            log.warn("解析换点 JSON 失败: {}", e.getMessage());
            throw new BusinessException(500, "替代景点解析失败，请再点一次试试");
        }

        if (newStop == null || !StringUtils.hasText(newStop.getName())) {
            throw new BusinessException(500, "替代景点生成为空，请重试");
        }
        if (!StringUtils.hasText(newStop.getPeriod())) {
            newStop.setPeriod(period);
        }

        if (StringUtils.hasText(request.getHotelLocation())) {
            String spotLoc = aMapComponent.resolveSpotLocation(destination, newStop.getName());
            if (StringUtils.hasText(spotLoc)) {
                String dist = aMapComponent.estimateDistanceFromHotel(request.getHotelLocation(), spotLoc);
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
            throw new BusinessException(400, "请先输入想加入的景点、餐厅或街区");
        }
        TripPlanVO currentPlan = request.getCurrentPlan();
        if (currentPlan.getItinerary() == null || currentPlan.getItinerary().isEmpty()) {
            throw new BusinessException(400, "当前行程明细为空，无法加入点位");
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
            String spotLoc = aMapComponent.resolveSpotLocation(destination, desiredPlace);
            if (StringUtils.hasText(spotLoc)) {
                String dist = aMapComponent.estimateDistanceFromHotel(anchorHotel.getLocation(), spotLoc);
                if (StringUtils.hasText(dist)) {
                    desiredDistHint = "（高德实测距离：" + dist + "）";
                }
            }
        }

        String currentItineraryJson;
        String currentBudgetJson;
        try {
            currentItineraryJson = objectMapper.writeValueAsString(currentPlan.getItinerary());
            currentBudgetJson = objectMapper.writeValueAsString(currentPlan.getBudgetBreakdown());
        } catch (Exception e) {
            throw new BusinessException(500, "当前行程序列化异常");
        }

        String systemPrompt = """
                你是 NEXTIFY Trip 的智能行程调优师。用户希望在已有旅行方案中**加入 1 个必去点位**，你需要基于地理顺路与最小扰动原则重新优化安排。
                【绝对铁律】
                1. 必去点位「必须」出现在最终 itinerary 中，并匹配最合理时段（博物馆/景区排上午或下午，夜市/酒吧/夜景排晚上；如是大体量耗时点位请合并/顺移冲突点）。
                2. 最小扰动原则：没有必要不要大改其他无关天数；如果原某天已满 3 个点，可择优替换或把原较顺路的 1 个点顺延到最后一天/较空的一天，保证 Day 1~N-1 每天 3 个点、Day N 至少 2 个点，且同天继续保持顺路。
                3. 锚定酒店与酒店房费大头保持不变！仅在新增门票或长途接驳明显增加时微调 budgetSummary 与 budgetBreakdown 门票/交通项。
                4. 保持低文字密度：highlight ≤ 16 字，foodTip ≤ 14 字，summary ≤ 16 字，adjustmentNote ≤ 36 字（用一句大白话告诉用户你把新点位插到了哪天、替掉或顺移了什么）。
                5. 严格只返回纯 JSON 对象：
                {
                  "insertedDay": 2,
                  "insertedStopName": "新加入点位在行程中的准确 name",
                  "adjustmentNote": "一句话说明调整内容（≤36字）",
                  "budgetSummary": "更新后的预算参考",
                  "itinerary": [ ...与原 itinerary 完全一致的字段结构... ],
                  "budgetBreakdown": [ ...与原 budgetBreakdown 完全一致的字段结构... ]
                }
                """;

        StringBuilder userSb = new StringBuilder();
        userSb.append("目的地：").append(destination)
                .append("（共 ").append(currentPlan.getDays()).append(" 天）\n");
        if (anchorHotel != null && StringUtils.hasText(anchorHotel.getName())) {
            userSb.append("锚定酒店：").append(anchorHotel.getName()).append("（").append(anchorHotel.getArea())
                    .append("，锁定住宿费 ¥").append(anchorHotel.getTotalHotelCost()).append("）\n");
        }
        userSb.append("用户想加入的必去点位：").append(desiredPlace).append(desiredDistHint).append("\n");
        userSb.append("插入天数指定：").append(targetDay > 0 ? "优先安排在第 " + targetDay + " 天" : "由你自动挑选最顺路的一天").append("\n");
        userSb.append("当前预算参考：").append(currentPlan.getBudgetSummary()).append("\n");
        userSb.append("当前 budgetBreakdown JSON：").append(currentBudgetJson).append("\n");
        userSb.append("当前 itinerary JSON：").append(currentItineraryJson).append("\n");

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
            throw new BusinessException(500, "AI 重排未返回有效内容，请重试");
        }

        InsertLlmPayload payload;
        try {
            payload = objectMapper.readValue(cleanJsonPayload(llmResponse.getContent()), InsertLlmPayload.class);
        } catch (Exception e) {
            log.warn("解析加入行程重排 JSON 失败: {}", e.getMessage());
            throw new BusinessException(500, "行程重排解析异常，请再试一次");
        }

        if (payload == null || payload.getItinerary() == null || payload.getItinerary().isEmpty()) {
            throw new BusinessException(500, "重排后的行程明细为空，请重试");
        }

        TripPlanVO updatedPlan;
        try {
            updatedPlan = objectMapper.readValue(objectMapper.writeValueAsString(currentPlan), TripPlanVO.class);
        } catch (Exception e) {
            throw new BusinessException(500, "行程状态复制失败");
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
                : "已将「" + insertedStopName + "」顺路融入 Day " + insertedDay;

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
            throw new BusinessException(400, "当前没有可分享的行程内容");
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
            log.error("保存分享行程失败: {}", e.getMessage());
            throw new BusinessException(500, "生成分享链接失败，请稍后重试");
        }
        return shareVo;
    }

    @Override
    public TripShareVO getShare(String shareId) {
        if (!StringUtils.hasText(shareId) || !shareId.matches("[a-zA-Z0-9_-]{6,16}")) {
            throw new BusinessException(404, "无效的行程分享链接");
        }
        try {
            String raw = stringRedisTemplate.opsForValue().get(SHARE_CACHE_PREFIX + shareId.trim());
            if (!StringUtils.hasText(raw)) {
                throw new BusinessException(404, "该分享行程已过期或不存在");
            }
            return objectMapper.readValue(raw, TripShareVO.class);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("读取分享行程失败, shareId={}: {}", shareId, e.getMessage());
            throw new BusinessException(500, "读取分享行程失败，请稍后重试");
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
        // 只读预览账号 (-999L) 仍走游客公开每日限额，真实分配账号 (userId > 0) 走自身 Token 配额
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
                throw new BusinessException(429, "你的账号本月配额已用完，请联系站长补充额度");
            }
            return;
        }
        if (isRefine) {
            if (getUsedRefineQuotaCount(ip) >= REFINE_DAILY_LIMIT) {
                throw new BusinessException(429, "今日微调优化次数（15次）已用完，明天再来试试吧");
            }
        } else {
            if (getUsedQuotaCount(ip) >= DAILY_LIMIT) {
                throw new BusinessException(429, "今日免费生成额度（5次）已用完，登录后可按账户额度继续使用");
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
            int nights
    ) {
        if (!StringUtils.hasText(hotelName)) {
            return null;
        }
        String cleanArea = StringUtils.hasText(hotelArea) ? hotelArea : destination + "核心商圈";
        String qAmap = URLEncoder.encode((destination + " " + hotelName).trim(), StandardCharsets.UTF_8);
        String qCtrip = URLEncoder.encode((destination + " " + hotelName).trim(), StandardCharsets.UTF_8);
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
                "已锁定为本次行程地理圆心",
                StringUtils.hasText(hotelLocation) ? "amap" : "estimate",
                "https://uri.amap.com/search?keyword=" + qAmap,
                "https://hotels.ctrip.com/hotels/list?keyword=" + qCtrip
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
                String spotLoc = aMapComponent.resolveSpotLocation(destination, stop.getName());
                if (StringUtils.hasText(spotLoc)) {
                    String formatted = aMapComponent.estimateDistanceFromHotel(hotelLoc, spotLoc);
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
            log.debug("读取数据库 trip_planner 提示词失败，回退内置模板: {}", e.getMessage());
        }
        return DEFAULT_TRIP_SYSTEM_PROMPT;
    }

    private String buildSkillAddons(
            String companions,
            String pace,
            TripHotelVO anchorHotel,
            List<TripPlanVO.WeatherDayVO> forecasts
    ) {
        StringBuilder sb = new StringBuilder("【本次动态挂载 Skills 规则】\n");
        if (anchorHotel != null && StringUtils.hasText(anchorHotel.getName())) {
            sb.append("- [锚定酒店原点 Skill]：用户已选定住在「").append(anchorHotel.getName()).append("」（片区：")
                    .append(anchorHotel.getArea()).append("），")
                    .append(anchorHotel.getNights()).append(" 晚预计房费总计 ¥").append(anchorHotel.getTotalHotelCost())
                    .append("（约 ¥").append(anchorHotel.getPredictedPricePerNight()).append("/晚）。")
                    .append("所有每日动线必须考虑从该酒店出发与夜晚顺路回酒店的通勤便利性，budgetBreakdown 第 1 项酒店金额必须锁定为「约¥")
                    .append(anchorHotel.getTotalHotelCost()).append("」并据此计算合理占比！\n");
        }
        if ("parents".equals(companions)) {
            sb.append("- [长辈同行 Skill]：控制步行强度，少爬坡少台阶，优先打车或观光车接驳。\n");
        } else if ("family".equals(companions)) {
            sb.append("- [亲子遛娃 Skill]：优先科技馆、自然公园与互动展区，保留午间回酒店休息缓冲。\n");
        } else if ("couple".equals(companions)) {
            sb.append("- [情侣出行 Skill]：注重黄昏与夜游氛围，顺路安排咖啡或散步街区。\n");
        }

        if ("relaxed".equals(pace)) {
            sb.append("- [反特种兵 Skill]：每日仅安排 2-3 个轻松点位，上午 10 点后出发。\n");
        } else if ("packed".equals(pace)) {
            sb.append("- [高效特种兵 Skill]：在顺路前提下紧凑衔接地铁动线，减少空窗等待。\n");
        }

        if (forecasts != null && !forecasts.isEmpty()) {
            sb.append("- [高德实时天气 Skill]：结合未来真实天气排程；雨天优先安排博物馆/茶馆/商圈室内点，晴天安排户外风光。\n");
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
                ? "地道吃喝、城市漫步"
                : interests.stream().map(k -> INTEREST_LABELS.getOrDefault(k, k)).collect(Collectors.joining("、"));

        StringBuilder sb = new StringBuilder();
        sb.append("请生成极简顺路旅行攻略 JSON，参数如下：\n");
        sb.append("- 目的地：").append(destination).append("\n");
        sb.append("- 出发日期与时长：").append(startDate).append(" 出发，共 ").append(days).append(" 天 ").append(nights).append(" 晚（itinerary 必须恰好包含 ").append(days).append(" 天）\n");
        if (anchorHotel != null && StringUtils.hasText(anchorHotel.getName())) {
            sb.append("- 锚定酒店：").append(anchorHotel.getName()).append("（").append(anchorHotel.getArea()).append("）\n");
            sb.append("- 锁定住宿预算：").append(nights).append(" 晚总计约 ¥").append(anchorHotel.getTotalHotelCost())
                    .append("（单晚预测 ¥").append(anchorHotel.getPredictedPricePerNight()).append("）\n");
        }
        sb.append("- 同行人群：").append(COMPANION_LABELS.getOrDefault(companions, companions)).append("\n");
        sb.append("- 消费档位：").append(BUDGET_LABELS.getOrDefault(budgetLevel, budgetLevel)).append("\n");
        sb.append("- 游玩节奏：").append(PACE_LABELS.getOrDefault(pace, pace)).append("\n");
        sb.append("- 兴趣偏好：").append(interestText).append("\n");

        if (StringUtils.hasText(notes)) {
            sb.append("- 额外要求：").append(notes).append("\n");
        }
        if (forecasts != null && !forecasts.isEmpty()) {
            sb.append("- 高德实时天气：\n");
            for (TripPlanVO.WeatherDayVO w : forecasts) {
                sb.append("  * ").append(w.getDate()).append("：").append(w.getDayWeather())
                        .append("，").append(w.getTempRange()).append("（").append(w.getAdvice()).append("）\n");
            }
        }
        return sb.toString();
    }

    private TripPlanVO parsePlanJson(String rawContent, String destination, int days) {
        String cleaned = cleanJsonPayload(rawContent);
        try {
            TripPlanVO vo = objectMapper.readValue(cleaned, TripPlanVO.class);
            if (vo.getItinerary() == null || vo.getItinerary().isEmpty()) {
                throw new BusinessException(500, "行程明细生成不完整，请重试一次");
            }
            if (vo.getPitfalls() == null) vo.setPitfalls(Collections.emptyList());
            if (vo.getPackingList() == null) vo.setPackingList(Collections.emptyList());
            if (vo.getBudgetBreakdown() == null) vo.setBudgetBreakdown(Collections.emptyList());
            return vo;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("解析旅行攻略 JSON 失败, destination={}, days={}, err={}", destination, days, e.getMessage());
            throw new BusinessException(500, "行程排版解析异常，请点击重新生成试一次");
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
        if ("economy".equalsIgnoreCase(hotelTier)) return 290;
        if ("luxury".equalsIgnoreCase(hotelTier)) return 1080;
        return 500;
    }

    private int normalizeDays(Integer rawDays) {
        if (rawDays == null) return 3;
        return Math.max(1, Math.min(7, rawDays));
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
            log.debug("读取攻略缓存失败: {}", e.getMessage());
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
            log.debug("写入攻略缓存失败: {}", e.getMessage());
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
