package com.nextify.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nextify.blog.common.context.UserContextHolder;
import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.dto.KitchenDishRequest;
import com.nextify.blog.dto.KitchenOrderFeedbackRequest;
import com.nextify.blog.dto.KitchenOrderRequest;
import com.nextify.blog.dto.KitchenSettingsRequest;
import com.nextify.blog.dto.UserPermissionInfo;
import com.nextify.blog.entity.KitchenDish;
import com.nextify.blog.entity.KitchenOrder;
import com.nextify.blog.entity.KitchenSetting;
import com.nextify.blog.mapper.KitchenDishMapper;
import com.nextify.blog.mapper.KitchenOrderMapper;
import com.nextify.blog.mapper.KitchenSettingMapper;
import com.nextify.blog.service.BarkNotifyService;
import com.nextify.blog.service.KitchenService;
import com.nextify.blog.vo.KitchenMenuVO;
import com.nextify.blog.vo.KitchenOrderVO;
import com.nextify.blog.vo.KitchenSettingsVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

@Service
@Slf4j
public class KitchenServiceImpl implements KitchenService {

    private static final DateTimeFormatter ORDER_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter ORDER_NO_FMT = DateTimeFormatter.ofPattern("MMddHHmmss");
    private static final List<String> DEFAULT_CATEGORY_ORDER = List.of("拿手硬菜", "快手小炒", "汤品主食", "甜品饮品");

    @Resource
    private KitchenDishMapper dishMapper;

    @Resource
    private KitchenOrderMapper orderMapper;

    @Resource
    private KitchenSettingMapper settingMapper;

    @Resource
    private BarkNotifyService barkNotifyService;

    @Resource
    private ObjectMapper objectMapper;

    @Value("${nextify.kitchen.bark-url:}")
    private String envBarkUrl;

    @Value("${nextify.kitchen.access-code:}")
    private String envAccessCode;

    @Override
    public KitchenMenuVO getMenu(String accessKey) {
        Map<String, String> settings = loadSettingsMap();
        String shopName = nonEmptyOrDefault(settings.get("shop_name"), "Cassian 的私房小馆");
        String shopNotice = nonEmptyOrDefault(settings.get("shop_notice"), "今日正常营业，想吃什么随便点～");
        boolean isOpen = !"0".equals(settings.getOrDefault("is_open", "1"));
        String accessCode = resolveAccessCode(settings);
        boolean requiresCode = StringUtils.hasText(accessCode);
        boolean chef = isRealChef();
        boolean unlocked = chef || !requiresCode || Objects.equals(accessCode, safeTrim(accessKey));

        KitchenMenuVO vo = new KitchenMenuVO();
        vo.setShopName(shopName);
        vo.setShopNotice(shopNotice);
        vo.setIsOpen(isOpen);
        vo.setRequiresAccessCode(requiresCode);
        vo.setUnlocked(unlocked);
        vo.setIsChef(chef);

        if (!unlocked) {
            vo.setCategories(Collections.emptyList());
            vo.setDishes(Collections.emptyList());
            return vo;
        }

        List<KitchenDish> dishes = dishMapper.selectList(
                new LambdaQueryWrapper<KitchenDish>()
                        .orderByAsc(KitchenDish::getSortOrder)
                        .orderByAsc(KitchenDish::getId)
        );
        vo.setDishes(dishes);
        vo.setCategories(buildOrderedCategories(dishes));
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public KitchenOrderVO createOrder(KitchenOrderRequest request, String accessKey) {
        Map<String, String> settings = loadSettingsMap();
        assertGuestAccess(settings, accessKey);

        boolean isOpen = !"0".equals(settings.getOrDefault("is_open", "1"));
        if (!isOpen && !isRealChef()) {
            throw new BusinessException(400, "小馆今日已打烊休息，改天再来点菜吧～");
        }

        List<KitchenOrderVO.OrderItemVO> normalizedItems = new ArrayList<>();
        int totalCount = 0;
        if (request.getItems() != null) {
            for (KitchenOrderRequest.OrderItemInput input : request.getItems()) {
                if (input == null || !StringUtils.hasText(input.getName())) {
                    continue;
                }
                int qty = input.getQuantity() == null ? 1 : Math.max(1, Math.min(20, input.getQuantity()));
                KitchenOrderVO.OrderItemVO itemVo = new KitchenOrderVO.OrderItemVO();
                itemVo.setDishId(input.getDishId());
                itemVo.setName(safeTrimMax(input.getName(), 80));
                itemVo.setQuantity(qty);
                itemVo.setNote(safeTrimMax(input.getNote(), 80));
                normalizedItems.add(itemVo);
                totalCount += qty;
            }
        }

        String wishDish = safeTrimMax(request.getWishDish(), 240);
        if (normalizedItems.isEmpty() && !StringUtils.hasText(wishDish)) {
            throw new BusinessException(400, "请先选择至少一道菜品，或填写一道许愿菜");
        }
        if (totalCount == 0 && StringUtils.hasText(wishDish)) {
            totalCount = 1;
        }

        List<String> tasteTags = new ArrayList<>();
        if (request.getTasteTags() != null) {
            for (String tag : request.getTasteTags()) {
                String clean = safeTrimMax(tag, 30);
                if (StringUtils.hasText(clean) && tasteTags.size() < 12) {
                    tasteTags.add(clean);
                }
            }
        }

        String guestName = safeTrimMax(request.getGuestName(), 40);
        if (!StringUtils.hasText(guestName)) {
            guestName = "神秘食客";
        }
        String mealTime = safeTrimMax(request.getMealTime(), 50);
        if (!StringUtils.hasText(mealTime)) {
            mealTime = "今晚就吃";
        }

        LocalDateTime now = LocalDateTime.now();
        String orderNo = "K" + now.format(ORDER_NO_FMT) + ThreadLocalRandom.current().nextInt(10, 99);

        String cleanGuestBark = barkNotifyService.sanitizeClientBarkUrl(request.getGuestBarkUrl());
        String cleanTargetBark = barkNotifyService.sanitizeClientBarkUrl(request.getTargetBarkUrl());

        KitchenOrder entity = new KitchenOrder();
        entity.setOrderNo(orderNo);
        entity.setGuestName(guestName);
        entity.setMealTime(mealTime);
        entity.setTasteTags(writeJsonSafe(tasteTags));
        entity.setWishDish(wishDish);
        entity.setRemark(safeTrimMax(request.getRemark(), 280));
        entity.setItemsJson(writeJsonSafe(normalizedItems));
        entity.setTotalCount(totalCount);
        entity.setStatus(0);
        entity.setBarkNotified(0);
        entity.setGuestBarkUrl(cleanGuestBark);
        entity.setTargetBarkUrl(cleanTargetBark);
        entity.setCreateTime(now);
        entity.setUpdateTime(now);
        orderMapper.insert(entity);

        for (KitchenOrderVO.OrderItemVO item : normalizedItems) {
            if (item.getDishId() != null) {
                dishMapper.update(
                        null,
                        new LambdaUpdateWrapper<KitchenDish>()
                                .eq(KitchenDish::getId, item.getDishId())
                                .setSql("order_count = COALESCE(order_count, 0) + " + item.getQuantity())
                );
            }
        }

        KitchenOrderVO resultVo = toOrderVO(entity);
        String barkUrl = StringUtils.hasText(cleanTargetBark) ? cleanTargetBark : resolveBarkUrl(settings);
        barkNotifyService.notifyNewOrderAsync(resultVo, barkUrl, entity.getId());
        return resultVo;
    }

    @Override
    public List<KitchenOrderVO> getRecentOrders(String accessKey) {
        Map<String, String> settings = loadSettingsMap();
        assertGuestAccess(settings, accessKey);
        return queryOrders(20);
    }

    @Override
    public KitchenOrderVO submitOrderFeedback(Long orderId, KitchenOrderFeedbackRequest request, String accessKey) {
        Map<String, String> settings = loadSettingsMap();
        assertGuestAccess(settings, accessKey);
        if (orderId == null) {
            throw new BusinessException(400, "无效的订单");
        }
        KitchenOrder existing = orderMapper.selectById(orderId);
        if (existing == null) {
            throw new BusinessException(404, "订单不存在");
        }
        int rating = (request == null || request.getRating() == null)
                ? 5
                : Math.max(1, Math.min(5, request.getRating()));
        String feedback = request == null ? null : safeTrimMax(request.getFeedback(), 240);
        existing.setGuestRating(rating);
        existing.setGuestFeedback(StringUtils.hasText(feedback) ? feedback : "超好吃，炫光盘！");
        existing.setUpdateTime(LocalDateTime.now());
        orderMapper.updateById(existing);

        KitchenOrderVO vo = toOrderVO(existing);
        String feedbackTarget = StringUtils.hasText(existing.getTargetBarkUrl())
                ? existing.getTargetBarkUrl()
                : resolveBarkUrl(settings);
        barkNotifyService.notifyFeedbackToChefAsync(vo, feedbackTarget);
        return vo;
    }

    @Override
    public KitchenOrderVO respondToOrder(Long orderId, Integer status, String chefReply, String accessKey) {
        Map<String, String> settings = loadSettingsMap();
        assertGuestAccess(settings, accessKey);
        return applyOrderResponse(orderId, status, chefReply, settings);
    }

    @Override
    public boolean testGuestBark(String barkUrl, String target, String accessKey) {
        Map<String, String> settings = loadSettingsMap();
        assertGuestAccess(settings, accessKey);
        String sanitized = barkNotifyService.sanitizeClientBarkUrl(barkUrl);
        if (!StringUtils.hasText(sanitized)) {
            throw new BusinessException(400, "请先填写 Bark 密钥或推送地址");
        }
        String normalizedTarget = "self".equalsIgnoreCase(target) ? "self" : "peer";
        return barkNotifyService.sendTestNotification(sanitized, normalizedTarget);
    }

    @Override
    public List<KitchenOrderVO> getChefOrders() {
        requireChef();
        return queryOrders(60);
    }

    @Override
    public KitchenOrderVO updateOrderStatus(Long orderId, Integer status, String chefReply) {
        requireChef();
        return applyOrderResponse(orderId, status, chefReply, loadSettingsMap());
    }

    private KitchenOrderVO applyOrderResponse(
            Long orderId,
            Integer status,
            String chefReply,
            Map<String, String> settings
    ) {
        if (orderId == null) {
            throw new BusinessException(400, "无效的订单 ID");
        }
        KitchenOrder existing = orderMapper.selectById(orderId);
        if (existing == null) {
            throw new BusinessException(404, "订单不存在");
        }

        String trimmedReply = safeTrimMax(chefReply, 240);
        boolean hasReply = StringUtils.hasText(trimmedReply);
        boolean hasStatusUpdate = status != null;

        if (!hasStatusUpdate && !hasReply) {
            throw new BusinessException(400, "请选择订单状态或填写回话内容");
        }
        if (hasStatusUpdate && (status < 0 || status > 3)) {
            throw new BusinessException(400, "无效的订单状态");
        }

        if (hasStatusUpdate) {
            existing.setStatus(status);
        }
        if (hasReply) {
            existing.setChefReply(trimmedReply);
        }
        existing.setUpdateTime(LocalDateTime.now());
        orderMapper.updateById(existing);

        KitchenOrderVO vo = toOrderVO(existing);
        String targetGuestBark = StringUtils.hasText(existing.getGuestBarkUrl())
                ? existing.getGuestBarkUrl()
                : resolvePartnerBarkUrl(settings);

        boolean shouldPush = hasReply || (hasStatusUpdate && status >= 1 && status <= 3);
        if (shouldPush && StringUtils.hasText(targetGuestBark)) {
            boolean replyOnly = !hasStatusUpdate || Objects.equals(status, 0);
            barkNotifyService.notifyOrderStatusToGuestAsync(vo, targetGuestBark, replyOnly);
        }
        return vo;
    }

    @Override
    public KitchenDish createDish(KitchenDishRequest request) {
        requireChef();
        KitchenDish dish = new KitchenDish();
        applyDishRequest(dish, request, true);
        LocalDateTime now = LocalDateTime.now();
        dish.setOrderCount(0);
        dish.setCreateTime(now);
        dish.setUpdateTime(now);
        dishMapper.insert(dish);
        return dish;
    }

    @Override
    public KitchenDish updateDish(Long dishId, KitchenDishRequest request) {
        requireChef();
        KitchenDish dish = dishMapper.selectById(dishId);
        if (dish == null) {
            throw new BusinessException(404, "菜品不存在");
        }
        applyDishRequest(dish, request, false);
        dish.setUpdateTime(LocalDateTime.now());
        dishMapper.updateById(dish);
        return dish;
    }

    @Override
    public KitchenDish toggleSoldOut(Long dishId, Integer soldOut) {
        requireChef();
        KitchenDish dish = dishMapper.selectById(dishId);
        if (dish == null) {
            throw new BusinessException(404, "菜品不存在");
        }
        dish.setIsSoldOut(soldOut != null && soldOut == 1 ? 1 : 0);
        dish.setUpdateTime(LocalDateTime.now());
        dishMapper.updateById(dish);
        return dish;
    }

    @Override
    public void deleteDish(Long dishId) {
        requireChef();
        dishMapper.deleteById(dishId);
    }

    @Override
    public KitchenSettingsVO getSettings() {
        requireChef();
        Map<String, String> settings = loadSettingsMap();
        KitchenSettingsVO vo = new KitchenSettingsVO();
        vo.setShopName(nonEmptyOrDefault(settings.get("shop_name"), "Cassian 的私房小馆"));
        vo.setShopNotice(nonEmptyOrDefault(settings.get("shop_notice"), "今日正常营业，想吃什么随便点～"));
        vo.setIsOpen(!"0".equals(settings.getOrDefault("is_open", "1")));
        String barkUrl = resolveBarkUrl(settings);
        vo.setBarkUrl(barkUrl);
        vo.setBarkConfigured(StringUtils.hasText(barkUrl));
        String partnerBarkUrl = resolvePartnerBarkUrl(settings);
        vo.setPartnerBarkUrl(partnerBarkUrl);
        vo.setPartnerBarkConfigured(StringUtils.hasText(partnerBarkUrl));
        vo.setAccessCode(resolveAccessCode(settings));
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public KitchenSettingsVO updateSettings(KitchenSettingsRequest request) {
        requireChef();
        if (request == null) {
            throw new BusinessException(400, "设置参数不能为空");
        }
        if (request.getShopName() != null) {
            upsertSetting("shop_name", safeTrimMax(request.getShopName(), 80));
        }
        if (request.getShopNotice() != null) {
            upsertSetting("shop_notice", safeTrimMax(request.getShopNotice(), 240));
        }
        if (request.getIsOpen() != null) {
            upsertSetting("is_open", Boolean.TRUE.equals(request.getIsOpen()) ? "1" : "0");
        }
        if (request.getBarkUrl() != null) {
            upsertSetting("bark_url", safeTrimMax(request.getBarkUrl(), 512));
        }
        if (request.getPartnerBarkUrl() != null) {
            upsertSetting("partner_bark_url", safeTrimMax(request.getPartnerBarkUrl(), 512));
        }
        if (request.getAccessCode() != null) {
            upsertSetting("access_code", safeTrimMax(request.getAccessCode(), 64));
        }
        return getSettings();
    }

    @Override
    public boolean testBark(String overrideBarkUrl, String target) {
        requireChef();
        Map<String, String> settings = loadSettingsMap();
        boolean isPartner = "partner".equalsIgnoreCase(target);
        String targetUrl = StringUtils.hasText(overrideBarkUrl)
                ? overrideBarkUrl.trim()
                : (isPartner ? resolvePartnerBarkUrl(settings) : resolveBarkUrl(settings));
        return barkNotifyService.sendTestNotification(targetUrl, target);
    }

    private void applyDishRequest(KitchenDish dish, KitchenDishRequest req, boolean isCreate) {
        if (req == null || !StringUtils.hasText(req.getName())) {
            throw new BusinessException(400, "请填写菜品名称");
        }
        dish.setName(safeTrimMax(req.getName(), 80));
        dish.setCategory(nonEmptyOrDefault(safeTrimMax(req.getCategory(), 40), "拿手硬菜"));
        dish.setDescription(safeTrimMax(req.getDescription(), 240));
        String img = safeTrimMax(req.getImageUrl(), 512);
        dish.setImageUrl(StringUtils.hasText(img) ? img : (isCreate ? "emoji:🍽️" : dish.getImageUrl()));
        dish.setTags(safeTrimMax(req.getTags(), 200));
        int spice = req.getSpiceLevel() == null ? 0 : Math.max(0, Math.min(3, req.getSpiceLevel()));
        dish.setSpiceLevel(spice);
        int prep = req.getPrepMinutes() == null ? 15 : Math.max(1, Math.min(240, req.getPrepMinutes()));
        dish.setPrepMinutes(prep);
        dish.setIsSoldOut(req.getIsSoldOut() != null && req.getIsSoldOut() == 1 ? 1 : 0);
        dish.setIsFeatured(req.getIsFeatured() != null && req.getIsFeatured() == 1 ? 1 : 0);
        dish.setSortOrder(req.getSortOrder() == null ? 100 : req.getSortOrder());
    }

    private List<KitchenOrderVO> queryOrders(int limit) {
        List<KitchenOrder> orders = orderMapper.selectList(
                new LambdaQueryWrapper<KitchenOrder>()
                        .orderByDesc(KitchenOrder::getCreateTime)
                        .last("LIMIT " + limit)
        );
        List<KitchenOrderVO> list = new ArrayList<>(orders.size());
        for (KitchenOrder order : orders) {
            list.add(toOrderVO(order));
        }
        return list;
    }

    private KitchenOrderVO toOrderVO(KitchenOrder order) {
        KitchenOrderVO vo = new KitchenOrderVO();
        vo.setId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setGuestName(order.getGuestName());
        vo.setMealTime(order.getMealTime());
        vo.setTasteTags(readListSafe(order.getTasteTags(), new TypeReference<List<String>>() {}));
        vo.setWishDish(order.getWishDish());
        vo.setRemark(order.getRemark());
        vo.setItems(readListSafe(order.getItemsJson(), new TypeReference<List<KitchenOrderVO.OrderItemVO>>() {}));
        vo.setTotalCount(order.getTotalCount());
        int status = order.getStatus() == null ? 0 : order.getStatus();
        vo.setStatus(status);
        vo.setStatusLabel(switch (status) {
            case 1 -> "备菜中";
            case 2 -> "已出锅";
            case 3 -> "已取消";
            default -> "待接单";
        });
        vo.setBarkNotified(order.getBarkNotified() == null ? 0 : order.getBarkNotified());
        vo.setChefReply(order.getChefReply());
        vo.setGuestRating(order.getGuestRating());
        vo.setGuestFeedback(order.getGuestFeedback());
        vo.setCreateTime(order.getCreateTime() != null ? order.getCreateTime().format(ORDER_TIME_FMT) : "");
        return vo;
    }

    private List<String> buildOrderedCategories(List<KitchenDish> dishes) {
        Set<String> present = new LinkedHashSet<>();
        for (String preset : DEFAULT_CATEGORY_ORDER) {
            if (dishes.stream().anyMatch(d -> preset.equals(d.getCategory()))) {
                present.add(preset);
            }
        }
        for (KitchenDish dish : dishes) {
            if (StringUtils.hasText(dish.getCategory())) {
                present.add(dish.getCategory());
            }
        }
        return new ArrayList<>(present);
    }

    private Map<String, String> loadSettingsMap() {
        List<KitchenSetting> rows = settingMapper.selectList(null);
        Map<String, String> map = new LinkedHashMap<>();
        if (rows != null) {
            for (KitchenSetting row : rows) {
                map.put(row.getSettingKey(), row.getSettingValue() == null ? "" : row.getSettingValue());
            }
        }
        return map;
    }

    private void upsertSetting(String key, String value) {
        KitchenSetting existing = settingMapper.selectById(key);
        LocalDateTime now = LocalDateTime.now();
        if (existing == null) {
            KitchenSetting s = new KitchenSetting();
            s.setSettingKey(key);
            s.setSettingValue(value);
            s.setUpdateTime(now);
            settingMapper.insert(s);
        } else {
            existing.setSettingValue(value);
            existing.setUpdateTime(now);
            settingMapper.updateById(existing);
        }
    }

    private String resolveBarkUrl(Map<String, String> settings) {
        String dbVal = settings.get("bark_url");
        if (StringUtils.hasText(dbVal)) {
            return dbVal.trim();
        }
        return envBarkUrl == null ? "" : envBarkUrl.trim();
    }

    private String resolvePartnerBarkUrl(Map<String, String> settings) {
        String dbVal = settings.get("partner_bark_url");
        return StringUtils.hasText(dbVal) ? dbVal.trim() : "";
    }

    private String resolveAccessCode(Map<String, String> settings) {
        String dbVal = settings.get("access_code");
        if (StringUtils.hasText(dbVal)) {
            return dbVal.trim();
        }
        return envAccessCode == null ? "" : envAccessCode.trim();
    }

    private void assertGuestAccess(Map<String, String> settings, String accessKey) {
        if (isRealChef()) {
            return;
        }
        String code = resolveAccessCode(settings);
        if (StringUtils.hasText(code) && !Objects.equals(code, safeTrim(accessKey))) {
            throw new BusinessException(403, "请输入正确的私房小馆邀请暗号");
        }
    }

    private boolean isRealChef() {
        Long userId = UserContextHolder.getUserId();
        if (userId == null || userId <= 0) {
            return false;
        }
        UserPermissionInfo permInfo = UserContextHolder.getPermissionInfo();
        if (permInfo == null) {
            return false;
        }
        if (Boolean.TRUE.equals(permInfo.getIsSuperAdmin())) {
            return true;
        }
        Set<String> roles = permInfo.getRoleCodes();
        return roles != null && (roles.contains("ROLE_SUPER_ADMIN") || roles.contains("ROLE_ADMIN"));
    }

    private void requireChef() {
        if (!isRealChef()) {
            throw new BusinessException(403, "仅大厨本人登录后可操作");
        }
    }

    private String writeJsonSafe(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "[]";
        }
    }

    private <T> List<T> readListSafe(String raw, TypeReference<List<T>> ref) {
        if (!StringUtils.hasText(raw)) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(raw, ref);
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private String safeTrim(String val) {
        return val == null ? null : val.trim();
    }

    private String safeTrimMax(String val, int maxLen) {
        if (val == null) return null;
        String t = val.trim();
        return t.length() > maxLen ? t.substring(0, maxLen) : t;
    }

    private String nonEmptyOrDefault(String val, String fallback) {
        return StringUtils.hasText(val) ? val.trim() : fallback;
    }
}
