#!/bin/sh
# 只在 mysql-purchase 容器内执行：创建自己的库、业务账号，并只授权自己的库。
set -eu

db="${MYSQL_DATABASE:?MYSQL_DATABASE 未设置}"
account="${DB_NAME:-$db}"
password="${DB_PASSWORD:?DB_PASSWORD 未设置}"

case "$db" in
    ''|*[!a-zA-Z0-9_]*)
        printf 'Invalid database name: %s\n' "$db" >&2
        exit 1 ;;
esac
case "$account" in
    ''|*[!a-zA-Z0-9_]*)
        printf 'Invalid account name: %s\n' "$account" >&2
        exit 1 ;;
esac

export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
# 以十六进制传递密码，避免引号等字符进入 SQL 语法。
password_hex=$(printf '%s' "$password" | od -An -tx1 | tr -d ' \n')

mysql --user=root --default-character-set=utf8mb4 <<SQL
CREATE DATABASE IF NOT EXISTS \`${db}\` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
CREATE USER IF NOT EXISTS '${account}'@'%';
SET @password_sql = CONCAT('ALTER USER ''${account}''@''%'' IDENTIFIED BY ', QUOTE(CONVERT(0x${password_hex} USING utf8mb4)));
PREPARE account_stmt FROM @password_sql;
EXECUTE account_stmt;
DEALLOCATE PREPARE account_stmt;
GRANT SELECT, INSERT, UPDATE, DELETE ON \`${db}\`.* TO '${account}'@'%';
SQL
