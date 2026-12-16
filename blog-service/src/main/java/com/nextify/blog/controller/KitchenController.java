package com.nextify.blog.controller;

import com.nextify.blog.common.Result;
import com.nextify.blog.common.annotaion.PublicApi;
import com.nextify.blog.common.annotaion.RateLimiter;
import com.nextify.blog.dto.KitchenDishRequest;
import com.nextify.blog.dto.KitchenOrderFeedbackRequest;
import com.nextify.blog.dto.KitchenOrderRequest;
import com.nextify.blog.dto.KitchenOrderStatusRequest;
import com.nextify.blog.dto.KitchenSettingsRequest;
import com.nextify.blog.entity.KitchenDish;
import com.nextify.blog.service.KitchenService;
import com.nextify.blog.vo.KitchenMenuVO;
import com.nextify.blog.vo.KitchenOrderVO;
import com.nextify.blog.vo.KitchenSettingsVO;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/kitchen")
public class KitchenController {

    @Resource
    private KitchenService kitchenService;

    @PublicApi
    @GetMapping("/menu")
    public Result<KitchenMenuVO> getMenu(
            @RequestHeader(value = "X-Kitchen-Key", required = false) String headerKey,
            @RequestParam(value = "key", required = false) String queryKey
    ) {
        String resolvedKey = (headerKey != null && !headerKey.isBlank()) ? headerKey : queryKey;
        return Result.success(kitchenService.getMenu(resolvedKey));
    }

    @PublicApi
    @RateLimiter(time = 60, count = 12, message = "点单太快啦，请稍等片刻再试")
    @PostMapping("/orders")
    public Result<KitchenOrderVO> createOrder(
            @RequestBody KitchenOrderRequest request,
            @RequestHeader(value = "X-Kitchen-Key", required = false) String headerKey
    ) {
        return Result.success(kitchenService.createOrder(request, headerKey));
    }

    @PublicApi
    @GetMapping("/orders/recent")
    public Result<List<KitchenOrderVO>> getRecentOrders(
            @RequestHeader(value = "X-Kitchen-Key", required = false) String headerKey
    ) {
        return Result.success(kitchenService.getRecentOrders(headerKey));
    }

    @PublicApi
    @RateLimiter(time = 60, count = 15, message = "评价太快啦，请稍后再试")
    @PostMapping("/orders/{id}/feedback")
    public Result<KitchenOrderVO> submitOrderFeedback(
            @PathVariable Long id,
            @RequestBody KitchenOrderFeedbackRequest request,
            @RequestHeader(value = "X-Kitchen-Key", required = false) String headerKey
    ) {
        return Result.success(kitchenService.submitOrderFeedback(id, request, headerKey));
    }

    @PublicApi
    @RateLimiter(time = 60, count = 20, message = "操作太快啦，请稍后再试")
    @PutMapping("/orders/{id}/respond")
    public Result<KitchenOrderVO> respondToOrder(
            @PathVariable Long id,
            @RequestBody KitchenOrderStatusRequest body,
            @RequestHeader(value = "X-Kitchen-Key", required = false) String headerKey
    ) {
        return Result.success(kitchenService.respondToOrder(id, body.getStatus(), body.getChefReply(), headerKey));
    }

    @PublicApi
    @RateLimiter(time = 60, count = 8, message = "测试推送太频繁，请稍后再试")
    @PostMapping("/test-bark")
    public Result<Boolean> testGuestBark(
            @RequestBody Map<String, String> body,
            @RequestHeader(value = "X-Kitchen-Key", required = false) String headerKey
    ) {
        String barkUrl = body == null ? null : body.get("barkUrl");
        String target = body == null ? null : body.get("target");
        return Result.success(kitchenService.testGuestBark(barkUrl, target, headerKey));
    }

    @GetMapping("/chef/orders")
    public Result<List<KitchenOrderVO>> getChefOrders() {
        return Result.success(kitchenService.getChefOrders());
    }

    @PutMapping("/chef/orders/{id}/status")
    public Result<KitchenOrderVO> updateOrderStatus(
            @PathVariable Long id,
            @RequestParam(required = false) Integer status,
            @RequestBody(required = false) KitchenOrderStatusRequest body
    ) {
        Integer resolvedStatus = (body != null && body.getStatus() != null) ? body.getStatus() : status;
        String chefReply = body == null ? null : body.getChefReply();
        return Result.success(kitchenService.updateOrderStatus(id, resolvedStatus, chefReply));
    }

    @PostMapping("/chef/dishes")
    public Result<KitchenDish> createDish(@RequestBody KitchenDishRequest request) {
        return Result.success(kitchenService.createDish(request));
    }

    @PutMapping("/chef/dishes/{id}")
    public Result<KitchenDish> updateDish(
            @PathVariable Long id,
            @RequestBody KitchenDishRequest request
    ) {
        return Result.success(kitchenService.updateDish(id, request));
    }

    @PutMapping("/chef/dishes/{id}/sold-out")
    public Result<KitchenDish> toggleSoldOut(
            @PathVariable Long id,
            @RequestParam Integer soldOut
    ) {
        return Result.success(kitchenService.toggleSoldOut(id, soldOut));
    }

    @DeleteMapping("/chef/dishes/{id}")
    public Result<Void> deleteDish(@PathVariable Long id) {
        kitchenService.deleteDish(id);
        return Result.success();
    }

    @GetMapping("/chef/settings")
    public Result<KitchenSettingsVO> getSettings() {
        return Result.success(kitchenService.getSettings());
    }

    @PutMapping("/chef/settings")
    public Result<KitchenSettingsVO> updateSettings(@RequestBody KitchenSettingsRequest request) {
        return Result.success(kitchenService.updateSettings(request));
    }

    @PostMapping("/chef/test-bark")
    public Result<Boolean> testBark(@RequestBody(required = false) Map<String, String> body) {
        String barkUrl = body == null ? null : body.get("barkUrl");
        String target = body == null ? null : body.get("target");
        return Result.success(kitchenService.testBark(barkUrl, target));
    }
}
