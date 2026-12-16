-- 私房点菜小馆表结构（由 KitchenSchemaInitializer 在应用启动时自动幂等初始化）
CREATE TABLE IF NOT EXISTS kitchen_dish (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(80) NOT NULL COMMENT '菜品名称',
    category VARCHAR(40) NOT NULL COMMENT '分类',
    description VARCHAR(240) NULL COMMENT '菜品介绍',
    image_url VARCHAR(512) NULL COMMENT '菜品图片或Emoji标记',
    tags VARCHAR(200) NULL COMMENT '标签，逗号分隔',
    spice_level TINYINT NOT NULL DEFAULT 0 COMMENT '辣度 0不辣 1微辣 2中辣 3特辣',
    prep_minutes INT NOT NULL DEFAULT 15 COMMENT '预计耗时(分钟)',
    is_sold_out TINYINT NOT NULL DEFAULT 0 COMMENT '0在售 1售罄',
    is_featured TINYINT NOT NULL DEFAULT 0 COMMENT '0普通 1招牌推荐',
    sort_order INT NOT NULL DEFAULT 100 COMMENT '排序权重(越小越靠前)',
    order_count INT NOT NULL DEFAULT 0 COMMENT '累计点单次数',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_kitchen_dish_cat_sort (category, sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS kitchen_order (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_no VARCHAR(32) NOT NULL UNIQUE COMMENT '订单编号',
    guest_name VARCHAR(50) NOT NULL COMMENT '点餐人称呼',
    meal_time VARCHAR(60) NULL COMMENT '用餐时间',
    taste_tags VARCHAR(240) NULL COMMENT '口味偏好 JSON 数组',
    wish_dish VARCHAR(240) NULL COMMENT '菜单外许愿菜品',
    remark VARCHAR(300) NULL COMMENT '给大厨留言',
    items_json TEXT NOT NULL COMMENT '菜品明细 JSON 数组',
    total_count INT NOT NULL DEFAULT 1 COMMENT '总份数',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0待接单 1备菜中 2已出锅 3已取消',
    bark_notified TINYINT NOT NULL DEFAULT 0 COMMENT 'Bark推送状态 0未推 1已推',
    chef_reply VARCHAR(240) NULL COMMENT '大厨回话',
    guest_rating TINYINT NULL COMMENT '食客评分 1-5',
    guest_feedback VARCHAR(240) NULL COMMENT '食客夸夸评价',
    guest_bark_url VARCHAR(512) NULL COMMENT '点餐人专属Bark推送地址',
    target_bark_url VARCHAR(512) NULL COMMENT '下单指定的做菜人Bark地址',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_kitchen_order_time (create_time DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS kitchen_setting (
    setting_key VARCHAR(64) PRIMARY KEY,
    setting_value VARCHAR(1024) NULL,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
