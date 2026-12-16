package com.nextify.blog.service;

import com.nextify.blog.dto.KitchenDishRequest;
import com.nextify.blog.dto.KitchenOrderFeedbackRequest;
import com.nextify.blog.dto.KitchenOrderRequest;
import com.nextify.blog.dto.KitchenSettingsRequest;
import com.nextify.blog.entity.KitchenDish;
import com.nextify.blog.vo.KitchenMenuVO;
import com.nextify.blog.vo.KitchenOrderVO;
import com.nextify.blog.vo.KitchenSettingsVO;

import java.util.List;

public interface KitchenService {

    KitchenMenuVO getMenu(String accessKey);

    KitchenOrderVO createOrder(KitchenOrderRequest request, String accessKey);

    List<KitchenOrderVO> getRecentOrders(String accessKey);

    KitchenOrderVO submitOrderFeedback(Long orderId, KitchenOrderFeedbackRequest request, String accessKey);

    KitchenOrderVO respondToOrder(Long orderId, Integer status, String chefReply, String accessKey);

    boolean testGuestBark(String barkUrl, String target, String accessKey);

    List<KitchenOrderVO> getChefOrders();

    KitchenOrderVO updateOrderStatus(Long orderId, Integer status, String chefReply);

    KitchenDish createDish(KitchenDishRequest request);

    KitchenDish updateDish(Long dishId, KitchenDishRequest request);

    KitchenDish toggleSoldOut(Long dishId, Integer soldOut);

    void deleteDish(Long dishId);

    KitchenSettingsVO getSettings();

    KitchenSettingsVO updateSettings(KitchenSettingsRequest request);

    boolean testBark(String overrideBarkUrl, String target);
}
