package com.mazetrivia.engine;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Bộ lập lịch Game Loop chạy cố định 15Hz (66ms/tick) theo TASKS.md.
 * Broadcast gói SNAP định kỳ cho toàn bộ các phòng đang ở trạng thái PLAYING.
 */
@Component
public class GameLoopScheduler {

    private static final Logger log = LoggerFactory.getLogger(GameLoopScheduler.class);

    private final RoomManager roomManager;
    private ScheduledExecutorService executorService;

    public GameLoopScheduler(RoomManager roomManager) {
        this.roomManager = roomManager;
    }

    @PostConstruct
    public void start() {
        executorService = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "game-loop-15hz");
            t.setDaemon(true);
            return t;
        });

        // Chạy cố định 15Hz (66ms mỗi tick)
        executorService.scheduleAtFixedRate(this::tick, 0, 66, TimeUnit.MILLISECONDS);
        log.info("[GameLoopScheduler] Đã kích hoạt vòng lặp Game Loop 15Hz (66ms/tick).");
    }

    private void tick() {
        try {
            long now = System.currentTimeMillis();
            for (GameRoom room : roomManager.getAllRooms()) {
                // Kiểm tra chestRespawnAt của từng phòng; nếu now >= respawnAt thì xóa khỏi map và broadcast CHEST_RESPAWN
                ConcurrentHashMap<String, Long> chestRespawnAt = room.getChestRespawnAt();
                if (chestRespawnAt != null && !chestRespawnAt.isEmpty()) {
                    for (Map.Entry<String, Long> entry : chestRespawnAt.entrySet()) {
                        if (now >= entry.getValue()) {
                            if (chestRespawnAt.remove(entry.getKey(), entry.getValue())) {
                                room.broadcastChestRespawn(entry.getKey());
                            }
                        }
                    }
                }
                room.tick();
            }
        } catch (Throwable t) {
            log.error("[GameLoopScheduler] Lỗi ngoại lệ trong tick: {}", t.getMessage(), t);
        }
    }

    @PreDestroy
    public void stop() {
        if (executorService != null && !executorService.isShutdown()) {
            executorService.shutdown();
            try {
                if (!executorService.awaitTermination(500, TimeUnit.MILLISECONDS)) {
                    executorService.shutdownNow();
                }
            } catch (InterruptedException e) {
                executorService.shutdownNow();
                Thread.currentThread().interrupt();
            }
            log.info("[GameLoopScheduler] Đã dừng vòng lặp Game Loop 15Hz.");
        }
    }
}
