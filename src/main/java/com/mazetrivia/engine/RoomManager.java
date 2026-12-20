package com.mazetrivia.engine;

import com.mazetrivia.service.MatchResultService;
import com.mazetrivia.service.QuestionCacheService;
import com.mazetrivia.ws.PacketCodec;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Quản lý đa phòng chơi (Multi-Room) 100% trên RAM theo PROJECT_CONTEXT.md
 */
@Component
public class RoomManager {

    private static final Logger log = LoggerFactory.getLogger(RoomManager.class);

    private final Map<String, GameRoom> rooms = new ConcurrentHashMap<>();
    private final MazeMap mazeMap;
    private final PacketCodec packetCodec;
    private final QuestionCacheService questionCacheService;
    private final MatchResultService matchResultService;

    private static final String ROOM_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final SecureRandom secureRandom = new SecureRandom();

    public RoomManager(MazeMap mazeMap, PacketCodec packetCodec,
                       QuestionCacheService questionCacheService, MatchResultService matchResultService) {
        this.mazeMap = mazeMap;
        this.packetCodec = packetCodec;
        this.questionCacheService = questionCacheService;
        this.matchResultService = matchResultService;
    }

    @PostConstruct
    public void init() {
        // Phòng dev mặc định khởi tạo bản đồ chuẩn 35×35 với 18 Vệ binh (WAITING)
        createRoom("DEV001", 420, 9, 18, 35, RoomStatus.WAITING);
        log.info("[RoomManager] Đã khởi tạo phòng dev mặc định 'DEV001' (35x35, 18 Vệ binh, WAITING).");
    }

    public GameRoom createRoom(String roomCode, int durationSec, int minGuards, RoomStatus initialStatus) {
        return createRoom(roomCode, durationSec, minGuards, 18, 35, initialStatus);
    }

    public GameRoom createRoom(String roomCode, int durationSec, int minGuards, int totalGuards, int mapSize, RoomStatus initialStatus) {
        return createRoom(roomCode, durationSec, minGuards, totalGuards, mapSize, GameRoom.MAX_LIVES, initialStatus);
    }

    public GameRoom createRoom(String roomCode, int durationSec, int minGuards, int totalGuards, int mapSize, int maxLives, RoomStatus initialStatus) {
        MazeMap customMap = new MazeMap(mapSize, mapSize, totalGuards, System.currentTimeMillis());
        GameRoom room = new GameRoom(roomCode, durationSec, minGuards, maxLives, customMap, packetCodec,
                questionCacheService, matchResultService, initialStatus);
        rooms.put(roomCode, room);
        log.info("[RoomManager] Đã tạo phòng mới: {} (Size: {}x{}, Guards: {}/{}, Mạng: {}, Trạng thái: {})",
                roomCode, customMap.getWidth(), customMap.getHeight(), minGuards, customMap.getGuardPositions().size(), room.getMaxLives(), initialStatus);
        return room;
    }

    public GameRoom createRandomRoom(int durationSec, int minGuards) {
        return createRandomRoom(durationSec, minGuards, 18, 35, GameRoom.MAX_LIVES);
    }

    public GameRoom createRandomRoom(int durationSec, int minGuards, int totalGuards, int mapSize) {
        return createRandomRoom(durationSec, minGuards, totalGuards, mapSize, GameRoom.MAX_LIVES);
    }

    public GameRoom createRandomRoom(int durationSec, int minGuards, int totalGuards, int mapSize, int maxLives) {
        String code;
        do {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 6; i++) {
                sb.append(ROOM_CHARS.charAt(secureRandom.nextInt(ROOM_CHARS.length())));
            }
            code = sb.toString();
        } while (rooms.containsKey(code));

        return createRoom(code, durationSec, minGuards, totalGuards, mapSize, maxLives, RoomStatus.WAITING);
    }

    public GameRoom getRoom(String roomCode) {
        if (roomCode == null) return null;
        return rooms.get(roomCode.trim().toUpperCase());
    }

    public GameRoom getOrCreateDevRoom() {
        return rooms.computeIfAbsent("DEV001", code -> new GameRoom(code, 420, 9, mazeMap, packetCodec,
                questionCacheService, matchResultService, RoomStatus.WAITING));
    }

    public GameRoom findRoomBySessionId(String sessionId) {
        if (sessionId == null) return null;
        for (GameRoom room : rooms.values()) {
            if (room.hasPlayer(sessionId)) {
                return room;
            }
        }
        return null;
    }

    public Collection<GameRoom> getAllRooms() {
        return rooms.values();
    }

    public void removeRoom(String roomCode) {
        rooms.remove(roomCode);
        log.info("[RoomManager] Đã xóa phòng: {}", roomCode);
    }
}
