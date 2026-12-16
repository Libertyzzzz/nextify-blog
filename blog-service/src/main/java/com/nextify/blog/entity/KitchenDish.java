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
@TableName("kitchen_dish")
public class KitchenDish implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String name;

    private String category;

    private String description;

    @TableField("image_url")
    private String imageUrl;

    private String tags;

    @TableField("spice_level")
    private Integer spiceLevel;

    @TableField("prep_minutes")
    private Integer prepMinutes;

    @TableField("is_sold_out")
    private Integer isSoldOut;

    @TableField("is_featured")
    private Integer isFeatured;

    @TableField("sort_order")
    private Integer sortOrder;

    @TableField("order_count")
    private Integer orderCount;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
