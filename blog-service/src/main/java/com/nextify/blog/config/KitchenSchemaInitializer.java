package com.nextify.blog.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class KitchenSchemaInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Value("${nextify.kitchen.bark-url:}")
    private String defaultBarkUrl;

    @Value("${nextify.kitchen.access-code:}")
    private String defaultAccessCode;

    public KitchenSchemaInitializer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            createTables();
            seedSettings();
            seedStarterDishes();
        } catch (Exception e) {
            log.warn("Kitchen schema initializer skipped or failed: {}", e.getMessage());
        }
    }

    private void createTables() {
        jdbcTemplate.execute("""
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
                    sort_order INT NOT NULL DEFAULT 100 COMMENT '排序权重',
                    order_count INT NOT NULL DEFAULT 0 COMMENT '累计点单次数',
                    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                    INDEX idx_kitchen_dish_cat_sort (category, sort_order)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);

        ensureColumn("kitchen_order", "chef_reply", "VARCHAR(240) NULL COMMENT '大厨回话' AFTER bark_notified");
        ensureColumn("kitchen_order", "guest_rating", "TINYINT NULL COMMENT '食客评分 1-5' AFTER chef_reply");
        ensureColumn("kitchen_order", "guest_feedback", "VARCHAR(240) NULL COMMENT '食客夸夸评价' AFTER guest_rating");
        ensureColumn("kitchen_order", "guest_bark_url", "VARCHAR(512) NULL COMMENT '点餐人专属Bark推送地址' AFTER guest_feedback");
        ensureColumn("kitchen_order", "target_bark_url", "VARCHAR(512) NULL COMMENT '下单指定的做菜人Bark地址' AFTER guest_bark_url");

        jdbcTemplate.execute("""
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
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);

        ensureColumn("kitchen_order", "chef_reply", "VARCHAR(240) NULL COMMENT '大厨回话' AFTER bark_notified");
        ensureColumn("kitchen_order", "guest_rating", "TINYINT NULL COMMENT '食客评分 1-5' AFTER chef_reply");
        ensureColumn("kitchen_order", "guest_feedback", "VARCHAR(240) NULL COMMENT '食客夸夸评价' AFTER guest_rating");
        ensureColumn("kitchen_order", "guest_bark_url", "VARCHAR(512) NULL COMMENT '点餐人专属Bark推送地址' AFTER guest_feedback");
        ensureColumn("kitchen_order", "target_bark_url", "VARCHAR(512) NULL COMMENT '下单指定的做菜人Bark地址' AFTER guest_bark_url");

        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS kitchen_setting (
                    setting_key VARCHAR(64) PRIMARY KEY,
                    setting_value VARCHAR(1024) NULL,
                    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);
    }

    private void seedSettings() {
        upsertSettingIfMissing("shop_name", "Cassian 的私房小馆");
        upsertSettingIfMissing("shop_notice", "今日正常营业，想吃什么随便点，大厨收到推送马上安排～");
        upsertSettingIfMissing("is_open", "1");
        upsertSettingIfMissing("bark_url", defaultBarkUrl == null ? "" : defaultBarkUrl.trim());
        upsertSettingIfMissing("partner_bark_url", "");
        upsertSettingIfMissing("access_code", defaultAccessCode == null ? "" : defaultAccessCode.trim());
    }

    private void ensureColumn(String table, String column, String definition) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?",
                Integer.class,
                table,
                column
        );
        if (count == null || count == 0) {
            jdbcTemplate.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
            log.info("Added column {}.{}", table, column);
        }
    }

    private void upsertSettingIfMissing(String key, String value) {
        Integer exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM kitchen_setting WHERE setting_key = ?",
                Integer.class,
                key
        );
        if (exists == null || exists == 0) {
            jdbcTemplate.update(
                    "INSERT INTO kitchen_setting (setting_key, setting_value) VALUES (?, ?)",
                    key,
                    value
            );
        }
    }

    private void seedStarterDishes() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM kitchen_dish", Integer.class);
        if (count != null && count > 0) {
            return;
        }
        String sql = """
                INSERT INTO kitchen_dish
                (name, category, description, image_url, tags, spice_level, prep_minutes, is_sold_out, is_featured, sort_order, order_count)
                VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, ?, 0)
                """;
        jdbcTemplate.update(sql, "可乐鸡翅", "拿手硬菜", "外皮焦香带奶甜，小火收汁裹满芝麻，下饭必点。", "emoji:🍗", "招牌,零差评", 0, 25, 1, 10);
        jdbcTemplate.update(sql, "外婆红烧肉", "拿手硬菜", "五花三层肥而不腻，冰糖炒色配鹌鹑蛋慢炖入味。", "emoji:🥩", "慢炖,下饭", 0, 45, 1, 20);
        jdbcTemplate.update(sql, "糖醋里脊", "拿手硬菜", "外酥里嫩酸甜开胃，刚出锅一口咬下去超满足。", "emoji:🍖", "酸甜,酥脆", 0, 20, 0, 30);
        jdbcTemplate.update(sql, "蒜蓉油焖大虾", "拿手硬菜", "虾背开好去虾线，蒜香浓汁包裹大虾超鲜甜。", "emoji:🦐", "鲜香,高蛋白", 0, 20, 1, 40);

        jdbcTemplate.update(sql, "番茄滑蛋炒牛肉", "快手小炒", "沙瓤番茄汁配嫩滑牛肉片，拌米饭一绝。", "emoji:🍅", "快手,营养", 0, 15, 1, 50);
        jdbcTemplate.update(sql, "青椒土豆丝", "快手小炒", "醋溜爽脆派代表，清清爽爽解腻又下饭。", "emoji:🥔", "清脆,家常", 1, 10, 0, 60);
        jdbcTemplate.update(sql, "蒜香手撕包菜", "快手小炒", "猛火快炒保留脆甜汁水，一点点干辣椒提香。", "emoji:🥬", "爽口,素菜", 1, 10, 0, 70);

        jdbcTemplate.update(sql, "冬瓜排骨玉米汤", "汤品主食", "清甜暖胃老火汤，玉米冬瓜炖得软糯鲜甜。", "emoji:🍲", "暖胃,清淡", 0, 40, 1, 80);
        jdbcTemplate.update(sql, "扬州蛋炒饭", "汤品主食", "粒粒分明的黄金蛋炒饭，加火腿玉米豌豆。", "emoji:🍚", "主食,管饱", 0, 12, 0, 90);

        jdbcTemplate.update(sql, "手打柠檬红茶", "甜品饮品", "现锤香水柠檬冰爽解腻，少冰微糖刚刚好。", "emoji:🧋", "解腻,现调", 0, 5, 1, 100);
        log.info("Seeded starter dishes for kitchen module");
    }
}
