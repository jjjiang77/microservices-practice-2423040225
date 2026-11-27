#!/bin/sh
# 三个独立 MySQL 实例的初始化/补装脚本。
# 旧 mysql-data 卷保留在磁盘上，不做自动数据迁移；新实例使用独立数据卷。
set -eu
cd "$(dirname "$0")/.."

printf '保留旧 mysql-data 卷，不删除；启动三个独立数据库实例...\n'
docker compose up -d --wait mysql-user mysql-product mysql-purchase

init_one() {
    service=$1
    printf '初始化 %s ...\n' "$service"
    docker compose exec -T "$service" sh /docker-entrypoint-initdb.d/00-bootstrap.sh
    docker compose exec -T "$service" sh -c \
        'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; mysql -uroot --default-character-set=utf8mb4 < /docker-entrypoint-initdb.d/01-schema.sql'
    docker compose exec -T "$service" sh -c \
        'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; mysql -uroot --default-character-set=utf8mb4 < /docker-entrypoint-initdb.d/02-seed.sql'
}

init_one mysql-user
init_one mysql-product
init_one mysql-purchase

printf '数据库初始化完成，启动全部服务...\n'
docker compose up -d
