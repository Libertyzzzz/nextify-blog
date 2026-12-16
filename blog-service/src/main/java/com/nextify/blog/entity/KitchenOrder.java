package com.nextify.blog.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@TableName("kitchen_order")
public class KitchenOrder implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("order_no")
    private String orderNo;

    @TableField("guest_name")
    private String guestName;

    @TableField("meal_time")
    private String mealTime;

    @TableField("taste_tags")
    private String tasteTags;

    @TableField("wish_dish")
    private String wishDish;

    private String remark;

    @TableField("items_json")
    private String itemsJson;

    @TableField("total_count")
    private Integer totalCount;

    private Integer status;

    @TableField("bark_notified")
    private Integer barkNotified;

    @TableField("chef_reply")
    private String chefReply;

    @TableField("guest_rating")
    private Integer guestRating;

    @TableField("guest_feedback")
    private String guestFeedback;

    @TableField("guest_bark_url")
    private String guestBarkUrl;

    @TableField("target_bark_url")
    private String targetBarkUrl;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
