#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
for db in product purchase; do
  docker compose exec -T "mysql-$db" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot' < "database/$db/01-schema.sql"
done
