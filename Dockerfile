# ===================================================================
# Stage 1: Build Spring Boot JAR with Maven + JDK 21
# ===================================================================
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /app

# Copy pom.xml trước để tận dụng Docker layer cache cho dependencies
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

# Copy mã nguồn và đóng gói file JAR (bỏ qua test vì cần DB local)
COPY src ./src
RUN mvn -B -DskipTests package

# ===================================================================
# Stage 2: Lightweight JRE 21 Runtime for Railway
# ===================================================================
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

COPY --from=build /app/target/maze-trivia-1.0.0.jar app.jar

# Tự động tạo bảng nếu DB mới trên Railway chưa có bảng
ENV JPA_DDL_AUTO=update

EXPOSE 8080

ENTRYPOINT ["java", "-Xms128m", "-Xmx512m", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]
