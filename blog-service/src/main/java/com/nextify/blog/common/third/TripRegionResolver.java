package com.nextify.blog.common.third;

import jakarta.annotation.Resource;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves whether a trip destination routes to Mainland China (AMap + CNY)
 * or HK/Macau/Taiwan & Overseas (Google/Open-Meteo + USD), and picks output language.
 */
@Component
@Slf4j
public class TripRegionResolver {

    private static final List<String> NON_MAINLAND_TOKENS = List.of(
            // Hong Kong, Macau, Taiwan (Google / Global)
            "香港", "澳门", "澳門", "台湾", "台灣", "台北", "臺北", "高雄", "台中", "臺中",
            "台南", "花莲", "花蓮", "垦丁", "墾丁", "新北", "九份", "宜兰",
            "hong kong", "macau", "macao", "taiwan", "taipei", "kaohsiung", "taichung",
            "tainan", "hualien", "kenting",
            // Major overseas destinations (EN & CN)
            "tokyo", "kyoto", "osaka", "sapporo", "hokkaido", "okinawa", "fukuoka", "nara", "nagoya",
            "seoul", "busan", "jeju", "bangkok", "chiang mai", "phuket", "singapore", "bali",
            "kuala lumpur", "penang", "hanoi", "ho chi minh", "paris", "london", "rome", "roma",
            "milan", "venice", "florence", "barcelona", "madrid", "lisbon", "lisboa", "amsterdam",
            "zurich", "geneva", "berlin", "munich", "prague", "vienna", "istanbul", "athens", "santorini",
            "new york", "nyc", "los angeles", "san francisco", "seattle", "chicago", "boston", "miami",
            "las vegas", "vancouver", "toronto", "sydney", "melbourne", "auckland", "dubai", "cairo",
            "mexico city",
            "东京", "京都", "大阪", "札幌", "北海道", "冲绳", "福冈", "奈良", "名古屋",
            "首尔", "釜山", "济州", "曼谷", "清迈", "普吉", "新加坡", "巴厘岛", "吉隆坡", "槟城",
            "河内", "胡志明", "巴黎", "伦敦", "罗马", "米兰", "威尼斯", "佛罗伦萨", "巴塞罗那",
            "马德里", "里斯本", "阿姆斯特丹", "苏黎世", "日内瓦", "瑞士", "柏林", "慕尼黑", "布拉格",
            "维也纳", "伊斯坦布尔", "土耳其", "冰岛", "雅典", "圣托里尼", "纽约", "洛杉矶",
            "旧金山", "西雅图", "温哥华", "多伦多", "悉尼", "墨尔本", "新西兰", "奥克兰",
            "迪拜", "马尔代夫", "芽庄", "沙巴", "仙本那"
    );

    private static final Map<String, String> MAINLAND_CITY_ALIASES = new LinkedHashMap<>();

    static {
        MAINLAND_CITY_ALIASES.put("beijing", "北京");
        MAINLAND_CITY_ALIASES.put("shanghai", "上海");
        MAINLAND_CITY_ALIASES.put("guangzhou", "广州");
        MAINLAND_CITY_ALIASES.put("shenzhen", "深圳");
        MAINLAND_CITY_ALIASES.put("chengdu", "成都");
        MAINLAND_CITY_ALIASES.put("chongqing", "重庆");
        MAINLAND_CITY_ALIASES.put("hangzhou", "杭州");
        MAINLAND_CITY_ALIASES.put("nanjing", "南京");
        MAINLAND_CITY_ALIASES.put("suzhou", "苏州");
        MAINLAND_CITY_ALIASES.put("xi'an", "西安");
        MAINLAND_CITY_ALIASES.put("xian", "西安");
        MAINLAND_CITY_ALIASES.put("wuhan", "武汉");
        MAINLAND_CITY_ALIASES.put("changsha", "长沙");
        MAINLAND_CITY_ALIASES.put("xiamen", "厦门");
        MAINLAND_CITY_ALIASES.put("qingdao", "青岛");
        MAINLAND_CITY_ALIASES.put("sanya", "三亚");
        MAINLAND_CITY_ALIASES.put("dali", "大理");
        MAINLAND_CITY_ALIASES.put("lijiang", "丽江");
        MAINLAND_CITY_ALIASES.put("kunming", "昆明");
        MAINLAND_CITY_ALIASES.put("guilin", "桂林");
        MAINLAND_CITY_ALIASES.put("yangshuo", "阳朔");
        MAINLAND_CITY_ALIASES.put("harbin", "哈尔滨");
        MAINLAND_CITY_ALIASES.put("lhasa", "拉萨");
        MAINLAND_CITY_ALIASES.put("dunhuang", "敦煌");
        MAINLAND_CITY_ALIASES.put("zhuhai", "珠海");
        MAINLAND_CITY_ALIASES.put("tianjin", "天津");
        MAINLAND_CITY_ALIASES.put("dalian", "大连");
        MAINLAND_CITY_ALIASES.put("shenyang", "沈阳");
        MAINLAND_CITY_ALIASES.put("fuzhou", "福州");
        MAINLAND_CITY_ALIASES.put("quanzhou", "泉州");
        MAINLAND_CITY_ALIASES.put("ningbo", "宁波");
        MAINLAND_CITY_ALIASES.put("wuxi", "无锡");
        MAINLAND_CITY_ALIASES.put("yangzhou", "扬州");
        MAINLAND_CITY_ALIASES.put("luoyang", "洛阳");
        MAINLAND_CITY_ALIASES.put("jinan", "济南");
        MAINLAND_CITY_ALIASES.put("weihai", "威海");
        MAINLAND_CITY_ALIASES.put("yantai", "烟台");
        MAINLAND_CITY_ALIASES.put("zhengzhou", "郑州");
        MAINLAND_CITY_ALIASES.put("hefei", "合肥");
        MAINLAND_CITY_ALIASES.put("guiyang", "贵阳");
        MAINLAND_CITY_ALIASES.put("nanning", "南宁");
        MAINLAND_CITY_ALIASES.put("haikou", "海口");
        MAINLAND_CITY_ALIASES.put("urumqi", "乌鲁木齐");
        MAINLAND_CITY_ALIASES.put("kashgar", "喀什");
        MAINLAND_CITY_ALIASES.put("altay", "阿勒泰");
        MAINLAND_CITY_ALIASES.put("xining", "西宁");
        MAINLAND_CITY_ALIASES.put("lanzhou", "兰州");
        MAINLAND_CITY_ALIASES.put("yinchuan", "银川");
        MAINLAND_CITY_ALIASES.put("hohhot", "呼和浩特");
        MAINLAND_CITY_ALIASES.put("taiyuan", "太原");
        MAINLAND_CITY_ALIASES.put("nanchang", "南昌");
        MAINLAND_CITY_ALIASES.put("jingdezhen", "景德镇");
        MAINLAND_CITY_ALIASES.put("zhangjiajie", "张家界");
        MAINLAND_CITY_ALIASES.put("huangshan", "黄山");
        MAINLAND_CITY_ALIASES.put("jiuzhaigou", "九寨沟");
        MAINLAND_CITY_ALIASES.put("shangri-la", "香格里拉");
        MAINLAND_CITY_ALIASES.put("yanji", "延吉");
        MAINLAND_CITY_ALIASES.put("beihai", "北海");
        MAINLAND_CITY_ALIASES.put("chaozhou", "潮州");
        MAINLAND_CITY_ALIASES.put("shantou", "汕头");
        MAINLAND_CITY_ALIASES.put("shunde", "顺德");
        MAINLAND_CITY_ALIASES.put("foshan", "佛山");
        MAINLAND_CITY_ALIASES.put("shaoxing", "绍兴");
        MAINLAND_CITY_ALIASES.put("jiaxing", "嘉兴");
        MAINLAND_CITY_ALIASES.put("zhoushan", "舟山");
        MAINLAND_CITY_ALIASES.put("pingyao", "平遥");
        MAINLAND_CITY_ALIASES.put("wuyuan", "婺源");
        MAINLAND_CITY_ALIASES.put("fenghuang", "凤凰");
        MAINLAND_CITY_ALIASES.put("mohe", "漠河");
    }

    @Resource
    private AMapComponent amapComponent;

    @Data
    @AllArgsConstructor
    public static class ResolvedRegion {
        private boolean mainlandChina;
        private boolean preferChinese;
        private String amapCityQuery;

        public String getRegion() {
            return mainlandChina ? "cn" : "global";
        }

        public String getCurrency() {
            return mainlandChina ? "CNY" : "USD";
        }

        public String getCurrencySymbol() {
            return mainlandChina ? "¥" : "$";
        }
    }

    public static boolean containsCjk(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fff') {
                return true;
            }
        }
        return false;
    }

    public ResolvedRegion resolve(String destination) {
        if (!StringUtils.hasText(destination)) {
            return new ResolvedRegion(false, false, "");
        }
        String trimmed = destination.trim();
        boolean preferChinese = containsCjk(trimmed);
        String lower = trimmed.toLowerCase();

        for (String token : NON_MAINLAND_TOKENS) {
            if (lower.contains(token)) {
                return new ResolvedRegion(false, preferChinese, trimmed);
            }
        }

        for (Map.Entry<String, String> entry : MAINLAND_CITY_ALIASES.entrySet()) {
            if (lower.contains(entry.getKey()) || trimmed.contains(entry.getValue())) {
                return new ResolvedRegion(true, preferChinese, entry.getValue());
            }
        }

        boolean isMainland = amapComponent.isMainlandChinaDistrict(trimmed);
        return new ResolvedRegion(isMainland, preferChinese, trimmed);
    }
}
