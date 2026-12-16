package com.nextify.blog.service;

import com.nextify.blog.vo.KitchenOrderVO;

public interface BarkNotifyService {

    String sanitizeClientBarkUrl(String raw);

    void notifyNewOrderAsync(KitchenOrderVO order, String barkUrl, Long orderId);

    void notifyOrderStatusToGuestAsync(KitchenOrderVO order, String guestBarkUrl, boolean replyOnly);

    void notifyFeedbackToChefAsync(KitchenOrderVO order, String chefBarkUrl);

    boolean sendTestNotification(String barkUrl, String target);
}
