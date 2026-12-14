package com.nextify.blog.service.impl;

import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.common.third.AMapComponent;
import com.nextify.blog.dto.TripHotelSearchRequest;
import com.nextify.blog.service.HotelPricingService;
import com.nextify.blog.vo.TripHotelSearchVO;
import com.nextify.blog.vo.TripHotelVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@Slf4j
public class HotelPricingServiceImpl implements HotelPricingService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;

    private static final Map<String, String> CITY_CORE_DISTRICTS = new LinkedHashMap<>();

    static {
        CITY_CORE_DISTRICTS.put("成都", "春熙路 太古里 宽窄巷子");
        CITY_CORE_DISTRICTS.put("杭州", "西湖 湖滨 凤起路");
        CITY_CORE_DISTRICTS.put("重庆", "解放碑 洪崖洞 观音桥");
        CITY_CORE_DISTRICTS.put("西安", "钟楼 南门 大雁塔");
        CITY_CORE_DISTRICTS.put("大理", "大理古城 洱海");
        CITY_CORE_DISTRICTS.put("丽江", "丽江古城");
        CITY_CORE_DISTRICTS.put("北京", "王府井 前门 三里屯");
        CITY_CORE_DISTRICTS.put("上海", "人民广场 南京东路 静安寺");
        CITY_CORE_DISTRICTS.put("南京", "新街口 夫子庙");
        CITY_CORE_DISTRICTS.put("苏州", "观前街 平江路");
        CITY_CORE_DISTRICTS.put("厦门", "中山路 思明区");
        CITY_CORE_DISTRICTS.put("广州", "北京路 珠江新城");
        CITY_CORE_DISTRICTS.put("深圳", "福田 南山");
        CITY_CORE_DISTRICTS.put("长沙", "五一广场");
        CITY_CORE_DISTRICTS.put("武汉", "江汉路 楚河汉街");
        CITY_CORE_DISTRICTS.put("青岛", "五四广场 栈桥");
        CITY_CORE_DISTRICTS.put("三亚", "大东海 亚龙湾");
        CITY_CORE_DISTRICTS.put("昆明", "翠湖 南屏街");
        CITY_CORE_DISTRICTS.put("桂林", "东西巷 两江四湖");
        CITY_CORE_DISTRICTS.put("哈尔滨", "中央大街");
        CITY_CORE_DISTRICTS.put("香港", "尖沙咀 铜锣湾");
        CITY_CORE_DISTRICTS.put("澳门", "氹仔 新马路");
    }

    private static final List<String> EXCLUDED_PLACE_KEYWORDS = List.of(
            "钟点房", "洗浴", "电竞", "网咖", "公寓日租", "招待所", "青旅", "足浴", "月子中心"
    );

    private static final List<String> ECONOMY_BRANDS = List.of(
            "如家", "派柏", "汉庭", "7天", "七天", "速8", "格林豪泰", "锦江之星", "海友", "尚客优", "布丁"
    );

    private static final List<String> MIDSCALE_BRANDS = List.of(
            "全季", "亚朵", "桔子", "橘子", "维也纳", "希尔顿欢朋", "欢朋", "美居", "漫心", "丽枫", "智选假日", "宜必思", "和颐"
    );

    private static final List<String> LUXURY_BRANDS = List.of(
            "尼依格罗", "博舍", "君悦", "柏悦", "香格里拉", "希尔顿", "万豪", "洲际", "瑞吉",
            "丽思", "华尔道夫", "安缦", "瑰丽", "康莱德", "威斯汀", "JW万豪", "四季", "悦榕庄", "索菲特"
    );

    @Resource
    private AMapComponent aMapComponent;

    @Override
    public TripHotelSearchVO searchAndPredictHotels(TripHotelSearchRequest request) {
        if (request == null || !StringUtils.hasText(request.getDestination())) {
            throw new BusinessException(400, "请输入目的地城市");
        }

        String destination = request.getDestination().trim();
        if (destination.length() > 40) {
            destination = destination.substring(0, 40).trim();
        }
        int days = normalizeDays(request.getDays());
        int nights = Math.max(1, days - 1);
        LocalDate startDate = parseStartDate(request.getStartDate());
        String hotelTier = normalizeTier(request.getHotelTier());
        String hotelKeyword = StringUtils.hasText(request.getHotelKeyword())
                ? request.getHotelKeyword().trim()
                : "";

        SeasonProfile season = evaluateSeasonProfile(startDate, nights);
        double cityFactor = resolveCityCostFactor(destination);
        int tierBase = resolveTierBasePrice(hotelTier);

        List<TripHotelVO> hotels = new ArrayList<>();

        if (StringUtils.hasText(hotelKeyword)) {
            List<AMapComponent.AmapPoiRecord> matched = aMapComponent.searchHotels(destination, hotelKeyword);
            if (!matched.isEmpty()) {
                for (int i = 0; i < Math.min(3, matched.size()); i++) {
                    AMapComponent.AmapPoiRecord poi = matched.get(i);
                    int base = resolvePoiBasePrice(poi, hotelTier, tierBase, cityFactor, i);
                    hotels.add(buildHotelVo(poi, destination, nights, base, season, "已指定偏好 · 位置直达商圈", "amap"));
                }
            } else {
                int base = roundToTen((int) Math.round(tierBase * cityFactor));
                hotels.add(buildCustomHotelVo(destination, hotelKeyword, nights, base, season));
            }
        } else {
            List<AMapComponent.AmapPoiRecord> candidates = fetchCandidatesForTier(destination, hotelTier);
            if (!candidates.isEmpty()) {
                List<AMapComponent.AmapPoiRecord> picked = selectDiverseHotels(candidates, destination, hotelTier, cityFactor);
                for (int i = 0; i < picked.size(); i++) {
                    AMapComponent.AmapPoiRecord poi = picked.get(i);
                    int base = resolvePoiBasePrice(poi, hotelTier, tierBase, cityFactor, i);
                    String reason = buildHotelReason(poi, hotelTier, i);
                    hotels.add(buildHotelVo(poi, destination, nights, base, season, reason, "amap"));
                }
            } else {
                hotels.addAll(buildFallbackDistrictHotels(destination, hotelTier, tierBase, cityFactor, nights, season));
            }
        }

        return new TripHotelSearchVO(
                destination,
                startDate.format(DATE_FMT),
                days,
                nights,
                season.badge,
                season.tone,
                season.note,
                hotels
        );
    }

    private List<AMapComponent.AmapPoiRecord> fetchCandidatesForTier(String destination, String hotelTier) {
        String coreDistrict = resolvePrimaryCoreDistrict(destination);
        String tierKw = switch (hotelTier) {
            case "economy" -> "快捷酒店 如家 汉庭";
            case "luxury" -> "五星 豪华酒店";
            default -> "全季 亚朵";
        };

        LinkedHashMap<String, AMapComponent.AmapPoiRecord> merged = new LinkedHashMap<>();

        if (StringUtils.hasText(coreDistrict)) {
            appendFiltered(merged, aMapComponent.searchHotels(destination, coreDistrict + " " + tierKw), hotelTier);
            if (merged.size() < 4) {
                appendFiltered(merged, aMapComponent.searchHotels(destination, coreDistrict + " 酒店"), hotelTier);
            }
        }
        if (merged.size() < 4) {
            appendFiltered(merged, aMapComponent.searchHotels(destination, tierKw), hotelTier);
        }
        if (merged.size() < 3) {
            appendFiltered(merged, aMapComponent.searchHotels(destination, "酒店"), hotelTier);
        }

        return new ArrayList<>(merged.values());
    }

    private void appendFiltered(
            LinkedHashMap<String, AMapComponent.AmapPoiRecord> target,
            List<AMapComponent.AmapPoiRecord> source,
            String hotelTier
    ) {
        if (source == null || source.isEmpty()) {
            return;
        }
        for (AMapComponent.AmapPoiRecord item : source) {
            if (!StringUtils.hasText(item.getName())) {
                continue;
            }
            if (isExcludedPlace(item.getName(), hotelTier)) {
                continue;
            }
            target.putIfAbsent(item.getName(), item);
        }
    }

    private boolean isExcludedPlace(String name, String hotelTier) {
        if ("economy".equals(hotelTier)) {
            return name.contains("钟点房") || name.contains("洗浴") || name.contains("电竞") || name.contains("网咖") || name.contains("足浴");
        }
        for (String kw : EXCLUDED_PLACE_KEYWORDS) {
            if (name.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private String resolvePrimaryCoreDistrict(String destination) {
        for (Map.Entry<String, String> entry : CITY_CORE_DISTRICTS.entrySet()) {
            if (destination.contains(entry.getKey())) {
                String[] tokens = entry.getValue().split("\\s+");
                return tokens.length > 0 ? tokens[0] : "";
            }
        }
        return "";
    }

    private List<String> resolveCoreDistrictTokens(String destination) {
        for (Map.Entry<String, String> entry : CITY_CORE_DISTRICTS.entrySet()) {
            if (destination.contains(entry.getKey())) {
                return Arrays.asList(entry.getValue().split("\\s+"));
            }
        }
        return Collections.emptyList();
    }

    private List<AMapComponent.AmapPoiRecord> selectDiverseHotels(
            List<AMapComponent.AmapPoiRecord> candidates,
            String destination,
            String hotelTier,
            double cityFactor
    ) {
        List<String> coreTokens = resolveCoreDistrictTokens(destination);
        double minTarget = switch (hotelTier) {
            case "economy" -> 140 * cityFactor;
            case "luxury" -> 680 * cityFactor;
            default -> 320 * cityFactor;
        };
        double maxTarget = switch (hotelTier) {
            case "economy" -> 420 * cityFactor;
            case "luxury" -> 3500 * cityFactor;
            default -> 860 * cityFactor;
        };

        List<AMapComponent.AmapPoiRecord> sorted = new ArrayList<>(candidates);
        sorted.sort((a, b) -> {
            int scoreA = scoreCandidateFit(a, coreTokens, hotelTier, minTarget, maxTarget);
            int scoreB = scoreCandidateFit(b, coreTokens, hotelTier, minTarget, maxTarget);
            if (scoreA != scoreB) {
                return Integer.compare(scoreB, scoreA);
            }
            return Double.compare(parseRatingValue(b.getRating()), parseRatingValue(a.getRating()));
        });

        List<AMapComponent.AmapPoiRecord> picked = new ArrayList<>();
        Set<String> seenAreas = new HashSet<>();
        for (AMapComponent.AmapPoiRecord item : sorted) {
            if (picked.size() >= 3) {
                break;
            }
            String areaKey = StringUtils.hasText(item.getArea()) ? item.getArea() : item.getName();
            if (seenAreas.add(areaKey) || sorted.size() <= 3) {
                picked.add(item);
            }
        }
        for (AMapComponent.AmapPoiRecord item : sorted) {
            if (picked.size() >= 3) {
                break;
            }
            if (!picked.contains(item)) {
                picked.add(item);
            }
        }
        return picked;
    }

    private int scoreCandidateFit(
            AMapComponent.AmapPoiRecord poi,
            List<String> coreTokens,
            String hotelTier,
            double minTarget,
            double maxTarget
    ) {
        int score = 0;
        String text = ((poi.getName() != null ? poi.getName() : "") + " " + (poi.getArea() != null ? poi.getArea() : "") + " " + (poi.getAddress() != null ? poi.getAddress() : ""));

        for (String token : coreTokens) {
            if (text.contains(token)) {
                score += 40;
                break;
            }
        }

        String name = poi.getName() != null ? poi.getName() : "";
        boolean isEconomy = containsAny(name, ECONOMY_BRANDS);
        boolean isMidscale = containsAny(name, MIDSCALE_BRANDS);
        boolean isLuxury = containsAny(name, LUXURY_BRANDS);

        if ("economy".equals(hotelTier)) {
            if (isEconomy) score += 35;
            if (isLuxury) score -= 25;
        } else if ("comfort".equals(hotelTier)) {
            if (isMidscale) score += 45;
            if (isEconomy) score -= 50; // 舒适档位严防如家/派柏混入
            if (isLuxury) score -= 15;
        } else if ("luxury".equals(hotelTier)) {
            if (isLuxury) score += 50;
            if (isEconomy) score -= 80;
            if (isMidscale) score -= 15;
        }

        if (poi.getCost() != null && poi.getCost() >= minTarget && poi.getCost() <= maxTarget) {
            score += 20;
        }
        if (parseRatingValue(poi.getRating()) >= 4.6) {
            score += 10;
        }
        return score;
    }

    private boolean containsAny(String target, List<String> keywords) {
        for (String kw : keywords) {
            if (target.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private TripHotelVO buildHotelVo(
            AMapComponent.AmapPoiRecord poi,
            String destination,
            int nights,
            int basePrice,
            SeasonProfile season,
            String reason,
            String source
    ) {
        int predicted = Math.max(120, roundToTen((int) Math.round(basePrice * season.multiplier)));
        int totalCost = predicted * nights;
        String area = StringUtils.hasText(poi.getArea()) ? poi.getArea() : destination + "核心商圈";
        String rating = StringUtils.hasText(poi.getRating()) ? poi.getRating() : "4.6";

        return new TripHotelVO(
                StringUtils.hasText(poi.getId()) ? poi.getId() : "hotel-" + Math.abs(poi.getName().hashCode()),
                poi.getName(),
                area,
                StringUtils.hasText(poi.getAddress()) ? poi.getAddress() : area,
                poi.getLocation(),
                rating,
                basePrice,
                predicted,
                nights,
                totalCost,
                season.badge,
                season.tone,
                season.multiplier,
                reason,
                source,
                buildAmapUrl(destination, poi.getName()),
                buildCtripUrl(destination, poi.getName())
        );
    }

    private TripHotelVO buildCustomHotelVo(
            String destination,
            String hotelName,
            int nights,
            int basePrice,
            SeasonProfile season
    ) {
        int predicted = Math.max(120, roundToTen((int) Math.round(basePrice * season.multiplier)));
        return new TripHotelVO(
                "custom-" + Math.abs(hotelName.hashCode()),
                hotelName,
                destination + "自选落脚点",
                hotelName,
                null,
                "自选",
                basePrice,
                predicted,
                nights,
                predicted * nights,
                season.badge,
                season.tone,
                season.multiplier,
                "已锁定你的酒店，全程就近顺路排",
                "estimate",
                buildAmapUrl(destination, hotelName),
                buildCtripUrl(destination, hotelName)
        );
    }

    private List<TripHotelVO> buildFallbackDistrictHotels(
            String destination,
            String hotelTier,
            int tierBase,
            double cityFactor,
            int nights,
            SeasonProfile season
    ) {
        String tierLabel = switch (hotelTier) {
            case "economy" -> "高性价比优选";
            case "luxury" -> "地标轻奢酒店";
            default -> "口碑舒适酒店";
        };
        String[][] presets = {
                {destination + "市中心 · 地铁枢纽" + tierLabel, "市中心核心地铁沿线", "交通最顺，早晚少走回头路"},
                {destination + "老城风貌区 · 人文精选住宿", "老街/文化地标片区", "下楼即逛吃，夜游步行回房"},
                {destination + "江景/滨水商圈 · 度假精选酒店", "滨水景观商圈", "视野安静松弛，适合慢节奏"}
        };
        List<TripHotelVO> list = new ArrayList<>();
        for (int i = 0; i < presets.length; i++) {
            int offset = (i == 0 ? 0 : (i == 1 ? -30 : 60));
            int base = Math.max(150, roundToTen((int) Math.round(tierBase * cityFactor) + offset));
            int predicted = Math.max(150, roundToTen((int) Math.round(base * season.multiplier)));
            list.add(new TripHotelVO(
                    "est-" + i,
                    presets[i][0],
                    presets[i][1],
                    presets[i][1],
                    null,
                    "4.7",
                    base,
                    predicted,
                    nights,
                    predicted * nights,
                    season.badge,
                    season.tone,
                    season.multiplier,
                    presets[i][2],
                    "estimate",
                    buildAmapUrl(destination, presets[i][1]),
                    buildCtripUrl(destination, destination)
            ));
        }
        return list;
    }

    private int resolvePoiBasePrice(
            AMapComponent.AmapPoiRecord poi,
            String hotelTier,
            int tierBase,
            double cityFactor,
            int index
    ) {
        String name = poi.getName() != null ? poi.getName() : "";
        boolean isEconomy = containsAny(name, ECONOMY_BRANDS);
        boolean isMidscale = containsAny(name, MIDSCALE_BRANDS);
        boolean isLuxury = containsAny(name, LUXURY_BRANDS);

        // 1. 品牌真实区间保护，防止如家/派柏按舒适高价或奢华店按低价误算
        if (isEconomy) {
            int raw = (poi.getCost() != null && poi.getCost() >= 120 && poi.getCost() <= 340)
                    ? (int) Math.round(poi.getCost())
                    : (int) Math.round(250 * cityFactor + (index - 1) * 20);
            return Math.min(340, Math.max(150, roundToTen(raw)));
        }
        if (isLuxury) {
            int raw = (poi.getCost() != null && poi.getCost() >= 650 && poi.getCost() <= 4500)
                    ? (int) Math.round(poi.getCost())
                    : (int) Math.round(1120 * cityFactor + (index - 1) * 90);
            return Math.max(700, roundToTen(raw));
        }
        if (isMidscale) {
            int raw = (poi.getCost() != null && poi.getCost() >= 280 && poi.getCost() <= 780)
                    ? (int) Math.round(poi.getCost())
                    : (int) Math.round(460 * cityFactor + (index - 1) * 35);
            return Math.min(780, Math.max(290, roundToTen(raw)));
        }

        // 2. 非连锁酒店优先参考高德 biz_ext.cost，再按档位平滑
        if (poi.getCost() != null && poi.getCost() >= 90 && poi.getCost() <= 5000) {
            int raw = (int) Math.round(poi.getCost());
            if ("economy".equals(hotelTier) && raw <= 420) return roundToTen(raw);
            if ("comfort".equals(hotelTier) && raw >= 280 && raw <= 880) return roundToTen(raw);
            if ("luxury".equals(hotelTier) && raw >= 650) return roundToTen(raw);
            return roundToTen((int) Math.round((raw + tierBase * cityFactor) / 2.0));
        }

        int jitter = (index - 1) * 40;
        return Math.max(150, roundToTen((int) Math.round(tierBase * cityFactor) + jitter));
    }

    private String buildHotelReason(AMapComponent.AmapPoiRecord poi, String hotelTier, int idx) {
        if (StringUtils.hasText(poi.getArea())) {
            if (idx == 0) {
                return "位于" + poi.getArea() + "，出行极顺";
            }
            if (idx == 1) {
                return poi.getArea() + "周边吃喝密集";
            }
            return "近" + poi.getArea() + "，口碑稳妥";
        }
        return switch (hotelTier) {
            case "economy" -> "地铁近、性价比高的稳妥落脚点";
            case "luxury" -> "服务配套完善，体验省心松弛";
            default -> "商圈核心位置，通勤省时省力";
        };
    }

    private SeasonProfile evaluateSeasonProfile(LocalDate startDate, int nights) {
        double sumMultiplier = 0.0;
        boolean hasHoliday = false;
        boolean hasSummer = false;
        boolean hasWeekend = false;

        for (int i = 0; i < nights; i++) {
            LocalDate d = startDate.plusDays(i);
            int m = d.getMonthValue();
            int day = d.getDayOfMonth();
            DayOfWeek dow = d.getDayOfWeek();

            double mult = 1.0;
            if ((m == 9 && day >= 30) || (m == 10 && day <= 6) || (m == 1 && day >= 25) || (m == 2 && day <= 16)) {
                mult = 2.15;
                hasHoliday = true;
            } else if ((m == 4 && day >= 30) || (m == 5 && day <= 4)
                    || (m == 12 && day == 31) || (m == 1 && day <= 2)
                    || (m == 4 && day >= 3 && day <= 5)
                    || (m == 6 && day >= 18 && day <= 21)) {
                mult = 1.85;
                hasHoliday = true;
            } else if ((m == 7 && day >= 10) || (m == 8 && day <= 25)) {
                mult = 1.35;
                hasSummer = true;
            } else if (dow == DayOfWeek.FRIDAY || dow == DayOfWeek.SATURDAY) {
                mult = 1.22;
                hasWeekend = true;
            }
            sumMultiplier += mult;
        }

        double avg = Math.round((sumMultiplier / nights) * 100.0) / 100.0;
        if (hasHoliday) {
            return new SeasonProfile(
                    avg,
                    "节假日高溢价",
                    "high",
                    "所选日期跨法定节假日，酒店房价通常上浮 80%–120%，建议尽早锁房"
            );
        }
        if (hasSummer) {
            return new SeasonProfile(
                    avg,
                    "暑期旺季波动",
                    "warm",
                    "暑期出游高峰期，酒店房价较平季上浮约 30%–40%"
            );
        }
        if (hasWeekend) {
            return new SeasonProfile(
                    avg,
                    "周末小幅上浮",
                    "warm",
                    "包含周五/周六晚房源，房价较平日高约 20%"
            );
        }
        return new SeasonProfile(
                avg,
                "平季好价",
                "calm",
                "工作日平季出行，酒店供应充足且价格处于低位"
        );
    }

    private double resolveCityCostFactor(String destination) {
        String d = destination.toLowerCase();
        if (d.contains("上海") || d.contains("北京") || d.contains("香港") || d.contains("澳门")
                || d.contains("三亚") || d.contains("东京") || d.contains("大阪")
                || d.contains("新加坡") || d.contains("巴黎") || d.contains("伦敦") || d.contains("纽约")) {
            return 1.32;
        }
        if (d.contains("杭州") || d.contains("深圳") || d.contains("广州") || d.contains("苏州")
                || d.contains("南京") || d.contains("厦门") || d.contains("成都")) {
            return 1.05;
        }
        if (d.contains("大理") || d.contains("丽江") || d.contains("清迈") || d.contains("长沙")
                || d.contains("重庆") || d.contains("西安") || d.contains("青岛")) {
            return 0.90;
        }
        return 1.0;
    }

    private int resolveTierBasePrice(String tier) {
        return switch (tier) {
            case "economy" -> 250;
            case "luxury" -> 1080;
            default -> 480;
        };
    }

    private String normalizeTier(String tier) {
        if (!StringUtils.hasText(tier)) {
            return "comfort";
        }
        String t = tier.trim().toLowerCase();
        if ("economy".equals(t) || "luxury".equals(t)) {
            return t;
        }
        return "comfort";
    }

    private int normalizeDays(Integer rawDays) {
        if (rawDays == null) {
            return 3;
        }
        return Math.max(1, Math.min(7, rawDays));
    }

    private LocalDate parseStartDate(String raw) {
        if (StringUtils.hasText(raw)) {
            try {
                return LocalDate.parse(raw.trim(), DATE_FMT);
            } catch (Exception ignored) {
                // ignore invalid date string
            }
        }
        return LocalDate.now().plusDays(3);
    }

    private double parseRatingValue(String rating) {
        if (!StringUtils.hasText(rating)) {
            return 4.2;
        }
        try {
            return Double.parseDouble(rating.trim());
        } catch (NumberFormatException e) {
            return 4.2;
        }
    }

    private int roundToTen(int val) {
        return Math.max(100, ((val + 5) / 10) * 10);
    }

    private String buildAmapUrl(String city, String name) {
        String q = URLEncoder.encode((city + " " + name).trim(), StandardCharsets.UTF_8);
        return "https://uri.amap.com/search?keyword=" + q;
    }

    private String buildCtripUrl(String city, String name) {
        String q = URLEncoder.encode((city + " " + name).trim(), StandardCharsets.UTF_8);
        return "https://hotels.ctrip.com/hotels/list?keyword=" + q;
    }

    private static class SeasonProfile {
        final double multiplier;
        final String badge;
        final String tone;
        final String note;

        SeasonProfile(double multiplier, String badge, String tone, String note) {
            this.multiplier = multiplier;
            this.badge = badge;
            this.tone = tone;
            this.note = note;
        }
    }
}
