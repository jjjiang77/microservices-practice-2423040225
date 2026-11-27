-- 商品库测试数据（可重复执行：INSERT IGNORE + 固定主键）
SET NAMES utf8mb4;

USE shangxiaotao_product;

INSERT IGNORE INTO t_product (id, title, description, price, category, condition_level, status, seller_id, seller_nickname, created_at,
                              updated_at)
VALUES (1, '考研数学复习全书（九成新）', '校内面交，西区宿舍楼下', 45.00, 'TEXTBOOK', 'LIKE_NEW', 'ON_SALE', 1, '小商同学', NOW(6),
        NOW(6)),
       (2, '宿舍小冰箱', '毕业清仓，支持自提', 300.00, 'LARGE_ITEM', 'GOOD', 'PENDING', 1, '小商同学', NOW(6), NOW(6));
