SET NAMES utf8mb4;

USE shangxiaotao_product;

CREATE TABLE IF NOT EXISTS t_product
(
    id              BIGINT         NOT NULL AUTO_INCREMENT COMMENT '商品主键',
    title           VARCHAR(60)    NOT NULL COMMENT '标题',
    description     VARCHAR(500)   NULL COMMENT '描述',
    price           DECIMAL(10, 2) NOT NULL COMMENT '价格（元）',
    category        VARCHAR(24)    NOT NULL COMMENT '分类: TEXTBOOK/ELECTRONICS/DAILY/LARGE_ITEM/CLOTHING',
    condition_level VARCHAR(16)    NOT NULL COMMENT '新旧程度: NEW/LIKE_NEW/GOOD/FAIR',
    status          VARCHAR(16)    NOT NULL DEFAULT 'PENDING' COMMENT '状态: PENDING/ON_SALE/SOLD/OFF_SHELF',
    seller_id       BIGINT         NOT NULL COMMENT '卖家用户 id',
    seller_nickname VARCHAR(64)    NULL,
    created_at      DATETIME(6)    NOT NULL COMMENT '创建时间',
    updated_at      DATETIME(6)    NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    CONSTRAINT ck_product_price_positive CHECK (price > 0),
    INDEX idx_product_status (status),
    INDEX idx_product_category (category),
    INDEX idx_product_seller_id (seller_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '商品表';

-- 商品的 seller_id 是用户服务返回的编号，跨库关系通过接口校验。

-- 保留最后处理过的订单号，防止旧请求覆盖新交易。兼容已有数据卷。
SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
  AND table_name='t_product' AND column_name='order_id'), 'SELECT 1',
  'ALTER TABLE t_product ADD COLUMN order_id BIGINT NULL');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
