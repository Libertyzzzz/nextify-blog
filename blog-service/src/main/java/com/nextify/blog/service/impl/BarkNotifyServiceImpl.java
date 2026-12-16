package com.nextify.blog.service.impl;

import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.entity.KitchenOrder;
import com.nextify.blog.mapper.KitchenOrderMapper;
import com.nextify.blog.service.BarkNotifyService;
import com.nextify.blog.vo.KitchenOrderVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@Slf4j
public class BarkNotifyServiceImpl implements BarkNotifyService {

    private static final String DEFAULT_BARK_HOST = "https://api.day.app/";
    private static final String BARK_KEY_PATTERN = "^[A-Za-z0-9_-]{8,64}$";

    private final RestTemplate barkRestTemplate;

    @Resource
    private KitchenOrderMapper kitchenOrderMapper;

    @Value("${nextify.site-url:https://nextifyos.com}")
    private String siteUrl;

    public BarkNotifyServiceImpl() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(6000);
        this.barkRestTemplate = new RestTemplate(factory);
    }

    @Override
    public String sanitizeClientBarkUrl(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String normalized = normalizeBarkEndpoint(raw);
        if (!StringUtils.hasText(normalized)) {
            throw new BusinessException(400, "请输入有效的 Bark 密钥或 https://api.day.app/... 地址");
        }
        try {
            URI uri = URI.create(normalized);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            String path = uri.getRawPath();
            String key = path == null ? "" : path.replaceAll("^/+", "").split("/", 2)[0];
            if (!"https".equalsIgnoreCase(scheme)
                    || !"api.day.app".equalsIgnoreCase(host)
                    || !key.matches(BARK_KEY_PATTERN)) {
                throw new BusinessException(400, "请输入有效的 Bark 密钥或 https://api.day.app/... 地址");
            }
            return "https://api.day.app/" + key;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(400, "请输入有效的 Bark 密钥或 https://api.day.app/... 地址");
        }
    }

    @Override
    @Async("taskExecutor")
    public void notifyNewOrderAsync(KitchenOrderVO order, String barkUrl, Long orderId) {
        String targetUrl = normalizeBarkEndpoint(barkUrl);
        if (!StringUtils.hasText(targetUrl)) {
            log.info("Bark push skipped: target barkUrl not configured for order {}", order != null ? order.getOrderNo() : orderId);
            return;
        }
        try {
            String title = buildTitle(order);
            String body = buildBody(order);
            sendBarkPayload(targetUrl, title, body, "bell", buildKitchenTabUrl("orders"));
            if (orderId != null) {
                KitchenOrder update = new KitchenOrder();
                update.setId(orderId);
                update.setBarkNotified(1);
                kitchenOrderMapper.updateById(update);
            }
            log.info("Bark push sent for kitchen order {}", order != null ? order.getOrderNo() : orderId);
        } catch (Exception e) {
            log.warn("Failed to send Bark push for kitchen order {}: {}", orderId, e.getMessage());
        }
    }

    @Override
    @Async("taskExecutor")
    public void notifyOrderStatusToGuestAsync(KitchenOrderVO order, String guestBarkUrl, boolean replyOnly) {
        String targetUrl = normalizeBarkEndpoint(guestBarkUrl);
        if (!StringUtils.hasText(targetUrl) || order == null) {
            return;
        }
        try {
            int status = order.getStatus() == null ? 0 : order.getStatus();
            String title;
            if (replyOnly) {
                title = "💬 大厨给你回话啦";
            } else {
                title = switch (status) {
                    case 1 -> "👨‍🍳 大厨已接单 · 正在备菜";
                    case 2 -> "🍲 菜出锅啦！快来洗手吃饭～";
                    case 3 -> "📝 订单已取消";
                    default -> "🍳 订单状态更新";
                };
            }

            StringBuilder body = new StringBuilder();
            if (StringUtils.hasText(order.getChefReply())) {
                body.append("大厨说：").append(order.getChefReply().trim());
            }
            String dishSummary = buildDishLine(order);
            if (StringUtils.hasText(dishSummary)) {
                if (body.length() > 0) body.append("\n");
                body.append("菜品：").append(dishSummary);
            }
            if (body.length() == 0) {
                body.append("订单号 #").append(order.getOrderNo());
            }

            sendBarkPayload(targetUrl, title, body.toString(), "minuet", buildKitchenTabUrl("orders"));
            log.info("Bark status push sent to partner for order {}", order.getOrderNo());
        } catch (Exception e) {
            log.warn("Failed to send status Bark push to guest for order {}: {}", order.getId(), e.getMessage());
        }
    }

    @Override
    @Async("taskExecutor")
    public void notifyFeedbackToChefAsync(KitchenOrderVO order, String chefBarkUrl) {
        String targetUrl = normalizeBarkEndpoint(chefBarkUrl);
        if (!StringUtils.hasText(targetUrl) || order == null) {
            return;
        }
        try {
            String guest = StringUtils.hasText(order.getGuestName()) ? order.getGuestName() : "小馋猫";
            int rating = order.getGuestRating() == null ? 5 : Math.max(1, Math.min(5, order.getGuestRating()));
            String stars = "⭐".repeat(rating);
            String title = "💖 " + guest + " 夸了你的手艺！" + stars;

            StringBuilder body = new StringBuilder();
            if (StringUtils.hasText(order.getGuestFeedback())) {
                body.append(order.getGuestFeedback().trim());
            } else {
                body.append("给这顿饭打了 ").append(rating).append(" 星好评！");
            }
            String dishSummary = buildDishLine(order);
            if (StringUtils.hasText(dishSummary)) {
                body.append("\n菜品：").append(dishSummary);
            }

            sendBarkPayload(targetUrl, title, body.toString(), "glass", buildKitchenTabUrl("orders"));
            log.info("Bark feedback push sent for order {}", order.getOrderNo());
        } catch (Exception e) {
            log.warn("Failed to send feedback Bark push for order {}: {}", order.getId(), e.getMessage());
        }
    }

    @Override
    public boolean sendTestNotification(String barkUrl, String target) {
        boolean isPartner = "partner".equalsIgnoreCase(target);
        boolean isPeer = "peer".equalsIgnoreCase(target) || "self".equalsIgnoreCase(target);
        String targetUrl = normalizeBarkEndpoint(barkUrl);
        if (!StringUtils.hasText(targetUrl)) {
            throw new BusinessException(
                    400,
                    isPeer ? "请先填写要测试的 Bark 密钥或推送地址"
                            : (isPartner ? "请先填写对方的 Bark 推送地址" : "请先填写大厨的 Bark 推送地址")
            );
        }
        try {
            if (isPeer) {
                boolean isSelf = "self".equalsIgnoreCase(target);
                sendBarkPayload(
                        targetUrl,
                        isSelf ? "🔔 私房小馆 · 本机回执测试" : "🔔 私房小馆 · 对方推送测试",
                        isSelf
                                ? "本机测试成功！以后对方接单、回话或菜出锅，你的 iPhone 都会立刻响铃～"
                                : "连接成功！以后你在这里点菜或夸夸大厨，对方的 iPhone 都会立刻收到提醒～",
                        "minuet",
                        buildKitchenTabUrl("orders")
                );
            } else if (isPartner) {
                sendBarkPayload(
                        targetUrl,
                        "💛 私房小馆 · 通知测试",
                        "配对成功！大厨接单、回话或者菜出锅了，你的 iPhone 都会立刻收到提醒～",
                        "minuet",
                        buildKitchenTabUrl("orders")
                );
            } else {
                sendBarkPayload(
                        targetUrl,
                        "🍳 私房小馆 · 大厨通知测试",
                        "Bark 推送已打通！对象点完菜或给你发夸夸，你的 iPhone 都会立刻收到提醒。",
                        "bell",
                        buildKitchenTabUrl("chef")
                );
            }
            return true;
        } catch (Exception e) {
            throw new BusinessException(502, "Bark 推送发送失败：" + e.getMessage());
        }
    }

    private void sendBarkPayload(String endpoint, String title, String body, String sound, String tapUrl) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("body", body);
        payload.put("group", "私房小馆");
        payload.put("sound", sound);
        payload.put("level", "timeSensitive");
        payload.put("url", tapUrl);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);
        ResponseEntity<String> response = barkRestTemplate.postForEntity(endpoint, entity, String.class);
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("HTTP " + response.getStatusCode().value());
        }
    }

    private String buildKitchenTabUrl(String tab) {
        String base = StringUtils.hasText(siteUrl) ? siteUrl.replaceAll("/+$", "") : "https://nextifyos.com";
        return base + "/kitchen?tab=" + tab;
    }

    /**
     * 智能清洗 Bark URL：
     * - 纯 Key: "7sPeAx92wk..." -> "https://api.day.app/7sPeAx92wk..."
     * - 带示例路径/参数: "https://api.day.app/7sPeAx92wk.../title/body?group=example" -> "https://api.day.app/7sPeAx92wk..."
     */
    private String normalizeBarkEndpoint(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String trimmed = raw.trim();
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            String keyOnly = trimmed.replaceAll("^/+", "").split("[/?#]", 2)[0];
            return StringUtils.hasText(keyOnly) ? DEFAULT_BARK_HOST + keyOnly : null;
        }
        try {
            URI uri = URI.create(trimmed);
            String scheme = uri.getScheme();
            String authority = uri.getRawAuthority();
            String path = uri.getRawPath();
            if (StringUtils.hasText(scheme) && StringUtils.hasText(authority) && StringUtils.hasText(path)) {
                String[] segments = path.replaceAll("^/+", "").split("/");
                if (segments.length > 0 && StringUtils.hasText(segments[0])) {
                    return scheme + "://" + authority + "/" + segments[0];
                }
            }
        } catch (Exception ignored) {
            // fallback to trimmed base without query
        }
        int qIdx = trimmed.indexOf('?');
        String noQuery = qIdx >= 0 ? trimmed.substring(0, qIdx) : trimmed;
        return noQuery.replaceAll("/+$", "");
    }

    private String buildTitle(KitchenOrderVO order) {
        String guest = StringUtils.hasText(order.getGuestName()) ? order.getGuestName() : "小馋猫";
        String meal = StringUtils.hasText(order.getMealTime()) ? " · " + order.getMealTime() : "";
        return "🍳 " + guest + " 点菜啦" + meal;
    }

    private String buildDishLine(KitchenOrderVO order) {
        StringBuilder sb = new StringBuilder();
        if (order.getItems() != null && !order.getItems().isEmpty()) {
            for (int i = 0; i < order.getItems().size(); i++) {
                KitchenOrderVO.OrderItemVO item = order.getItems().get(i);
                if (i > 0) sb.append("、");
                sb.append(item.getName());
                if (item.getQuantity() != null && item.getQuantity() > 1) {
                    sb.append("×").append(item.getQuantity());
                }
                if (StringUtils.hasText(item.getNote())) {
                    sb.append("(").append(item.getNote()).append(")");
                }
            }
        }
        if (StringUtils.hasText(order.getWishDish())) {
            if (sb.length() > 0) sb.append(" + ");
            sb.append("✨").append(order.getWishDish());
        }
        return sb.toString();
    }

    private String buildBody(KitchenOrderVO order) {
        StringBuilder sb = new StringBuilder();
        if (order.getItems() != null && !order.getItems().isEmpty()) {
            for (int i = 0; i < order.getItems().size(); i++) {
                KitchenOrderVO.OrderItemVO item = order.getItems().get(i);
                if (i > 0) sb.append("、");
                sb.append(item.getName());
                if (item.getQuantity() != null && item.getQuantity() > 1) {
                    sb.append("×").append(item.getQuantity());
                }
                if (StringUtils.hasText(item.getNote())) {
                    sb.append("(").append(item.getNote()).append(")");
                }
            }
        }
        if (StringUtils.hasText(order.getWishDish())) {
            if (sb.length() > 0) sb.append("\n");
            sb.append("✨ 许愿菜：").append(order.getWishDish());
        }
        if (order.getTasteTags() != null && !order.getTasteTags().isEmpty()) {
            if (sb.length() > 0) sb.append("\n");
            sb.append("🧂 忌口/口味：").append(String.join(" / ", order.getTasteTags()));
        }
        if (StringUtils.hasText(order.getRemark())) {
            if (sb.length() > 0) sb.append("\n");
            sb.append("💬 留言：").append(order.getRemark());
        }
        if (sb.length() == 0) {
            sb.append("订单号 ").append(order.getOrderNo());
        }
        return sb.toString();
    }
}
