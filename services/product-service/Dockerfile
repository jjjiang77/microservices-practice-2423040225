# 商小淘 ShangXiaoTao — 商品服务镜像
# 多阶段构建：构建阶段用带 Maven + JDK 的镜像编译打包，运行阶段只保留 JRE 与 JAR。
# 这样本机无需安装 Maven / Java，也能产出可运行的镜像。

# ===== 阶段一：构建（build）=====
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /workspace
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,id=sxt-maven,target=/root/.m2/repository,sharing=locked \
    mvn -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:25-jre
WORKDIR /app

# 仅拷贝构建阶段产出的可运行 JAR
COPY --from=build /workspace/target/*.jar app.jar

EXPOSE 8082

# 按容器内存上限计算堆大小，避免容器内 JVM 误判宿主机内存
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
