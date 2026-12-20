package com.mazetrivia.engine;

import com.mazetrivia.dto.PodiumEntryDto;
import com.mazetrivia.dto.TriviaPromptDto;
import com.mazetrivia.entity.Question;
import com.mazetrivia.service.MatchResultService;
import com.mazetrivia.service.QuestionCacheService;
import com.mazetrivia.ws.PacketCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Quản lý vòng đời phòng game: WAITING -> PLAYING -> FINISHED theo CONTRACT.md.
 * 100% RAM cho Engine, tương tác MySQL qua MatchResultService bất đồng bộ (@Async).
 */
public class GameRoom {

    private static final Logger log = LoggerFactory.getLogger(GameRoom.class);

    public static final long MOVE_COOLDOWN_MS = 120L;
    public static final long CHEST_RESPAWN_MS = 60_000L;
    public static final int MAX_LIVES = 5;

    private final String roomCode;
    private volatile RoomStatus status = RoomStatus.WAITING;
    private final MazeMap mazeMap;
    private final PacketCodec packetCodec;
    private final QuestionCacheService questionCacheService;
    private final MatchResultService matchResultService;

    private final int minGuards;
    private final int durationSec;
    private final int maxLives;
    private long startTimeMs = 0L;
    private long endTimeMs = 0L;

    private final Map<String, PlayerState> players = new ConcurrentHashMap<>();
    private final Map<String, PlayerState> disconnectedPlayers = new ConcurrentHashMap<>();
    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();
    private final Set<WebSocketSession> adminSessions = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, Long> chestRespawnAt = new ConcurrentHashMap<>();
    private int joinCounter = 0;

    public GameRoom(String roomCode, int durationSec, int minGuards, MazeMap mazeMap,
                    PacketCodec packetCodec, QuestionCacheService questionCacheService,
                    MatchResultService matchResultService, RoomStatus initialStatus) {
        this(roomCode, durationSec, minGuards, MAX_LIVES, mazeMap, packetCodec,
                questionCacheService, matchResultService, initialStatus);
    }

    public GameRoom(String roomCode, int durationSec, int minGuards, int maxLives, MazeMap mazeMap,
                    PacketCodec packetCodec, QuestionCacheService questionCacheService,
                    MatchResultService matchResultService, RoomStatus initialStatus) {
        this.roomCode = roomCode;
        this.durationSec = durationSec;
        this.minGuards = minGuards;
        this.maxLives = Math.max(1, Math.min(maxLives, 50));
        this.mazeMap = mazeMap;
        this.packetCodec = packetCodec;
        this.questionCacheService = questionCacheService;
        this.matchResultService = matchResultService;
        this.status = initialStatus;

        if (initialStatus == RoomStatus.PLAYING) {
            this.startTimeMs = System.currentTimeMillis();
            this.endTimeMs = this.startTimeMs + (durationSec * 1000L);
        }
    }

    public synchronized void subscribeAdmin(WebSocketSession session) {
        adminSessions.add(session);
        log.info("[GameRoom {}] Admin đã subscribe theo dõi phòng.", roomCode);

        // Gửi ngay trạng thái hiện tại cho Admin
        if (status == RoomStatus.WAITING) {
            sendToSession(session, createLobbyUpdateJson());
        } else {
            sendToSession(session, createGameStartJson());
            sendToSession(session, createPodiumUpdateJson(status == RoomStatus.FINISHED));
            broadcastSnap();
        }
    }

    public synchronized void joinPlayer(WebSocketSession session, String rawMssv, String rawName) {
        String sessionId = session.getId();

        // 0. Chống bấm đúp (gửi lặp JOIN từ cùng 1 kết nối đã ở trong phòng)
        if (players.containsKey(sessionId)) {
            return;
        }

        // 1. Chuẩn hóa & cắt an toàn độ dài MSSV / Họ tên
        String mssv = (rawMssv != null ? rawMssv.trim().toUpperCase() : "").replaceAll("[^A-Z0-9]", "");
        if (mssv.length() > 50) {
            mssv = mssv.substring(0, 50);
        }

        String name = rawName != null ? rawName.trim() : "Sinh Viên";
        if (name.isEmpty()) {
            name = "Sinh Viên";
        } else if (name.length() > 120) {
            name = name.substring(0, 120);
        }

        if (mssv.isEmpty()) {
            Map<String, Object> err = Map.of("t", "JOIN_ERR", "msg", "MSSV không hợp lệ!");
            sendToSession(session, packetCodec.toJson(err));
            return;
        }

        // 2. Chặn trùng MSSV đang online trong phòng
        for (PlayerState p : players.values()) {
            if (mssv.equalsIgnoreCase(p.getStudentId())) {
                Map<String, Object> err = Map.of("t", "JOIN_ERR", "msg", "MSSV " + mssv + " hiện đang đăng nhập trong phòng này!");
                sendToSession(session, packetCodec.toJson(err));
                return;
            }
        }

        // 3. Cho phép kết nối lại giữa trận (Mid-Game Reconnect) nếu MSSV đã từng vào phòng chờ trước đó
        if (status == RoomStatus.PLAYING) {
            PlayerState saved = disconnectedPlayers.remove(mssv);
            if (saved == null) {
                Map<String, Object> err = Map.of("t", "JOIN_ERR", "msg", "Phòng đã bắt đầu hoặc đã kết thúc, không thể vào thêm!");
                sendToSession(session, packetCodec.toJson(err));
                return;
            }

            saved.setSessionId(sessionId);
            boolean resumeTrivia = false;
            if (saved.getStatus() == PlayerStatus.DISCONNECTED) {
                if (saved.getActiveQuestionId() != null && saved.getActiveGuardId() != null) {
                    saved.setStatus(PlayerStatus.IN_TRIVIA);
                    resumeTrivia = true;
                } else {
                    saved.setStatus(PlayerStatus.MOVING);
                }
                matchResultService.recordStatusUpdate(saved.getMatchResultId(), PlayerStatus.MOVING, saved.getClearedCount(), saved.getLives(), null);
            }

            sessions.put(sessionId, session);
            players.put(sessionId, saved);

            log.info("[GameRoom {}] Sinh viên {} - {} đã KẾT NỐI LẠI tại ({}, {}) | Chìa: {} | Mạng: {} | Trạng thái: {}",
                    roomCode, mssv, saved.getPlayerName(), saved.getX(), saved.getY(),
                    saved.getClearedCount(), saved.getLives(), saved.getStatus());

            Map<String, Object> reconnectStart = new LinkedHashMap<>();
            reconnectStart.put("t", "GAME_START");
            reconnectStart.put("reconnected", true);
            reconnectStart.put("w", mazeMap.getWidth());
            reconnectStart.put("h", mazeMap.getHeight());
            reconnectStart.put("grid", mazeMap.getGrid());
            reconnectStart.put("exitX", mazeMap.getExitX());
            reconnectStart.put("exitY", mazeMap.getExitY());
            reconnectStart.put("spawnX", saved.getX());
            reconnectStart.put("spawnY", saved.getY());
            reconnectStart.put("endTimeMs", endTimeMs);
            reconnectStart.put("serverNowMs", System.currentTimeMillis());
            reconnectStart.put("minGuards", minGuards);
            reconnectStart.put("totalGuards", mazeMap.getGuardPositions().size());
            reconnectStart.put("clearedGuards", new ArrayList<>(saved.getClearedGuards()));
            reconnectStart.put("hiddenChests", new ArrayList<>(chestRespawnAt.keySet()));
            reconnectStart.put("lives", saved.getLives());
            reconnectStart.put("maxLives", maxLives);
            reconnectStart.put("hasShield", saved.isHasShield());
            reconnectStart.put("status", saved.getStatus().name());
            sendToSession(session, packetCodec.toJson(reconnectStart));

            // Chống F5 né câu hỏi: bật lại ngay đúng câu hỏi đang trả lời dở
            if (resumeTrivia) {
                Question q = questionCacheService.getById(saved.getActiveQuestionId());
                if (q != null) {
                    TriviaPromptDto triviaDto = new TriviaPromptDto(
                            saved.getActiveGuardId(),
                            q.getContent(),
                            List.of("A. " + q.getOptA(), "B. " + q.getOptB(), "C. " + q.getOptC(), "D. " + q.getOptD())
                    );
                    sendToSession(session, packetCodec.toJson(triviaDto));
                } else {
                    saved.setStatus(PlayerStatus.MOVING);
                    saved.setActiveGuardId(null);
                    saved.setActiveQuestionId(null);
                }
            } else if (saved.getStatus() == PlayerStatus.ESCAPED || saved.getStatus() == PlayerStatus.ELIMINATED) {
                sendToSession(session, createPodiumUpdateJson(false));
            }

            broadcastSnap();
            return;
        }

        // 4. Kiểm tra trạng thái phòng: chỉ nhận người mới khi WAITING
        if (status != RoomStatus.WAITING) {
            Map<String, Object> err = Map.of("t", "JOIN_ERR", "msg", "Phòng đã bắt đầu hoặc đã kết thúc, không thể vào thêm!");
            sendToSession(session, packetCodec.toJson(err));
            return;
        }

        int[][] spawns = mazeMap.getSpawnPoints();
        int spawnIdx = (joinCounter++) % spawns.length;
        int spawnX = spawns[spawnIdx][0];
        int spawnY = spawns[spawnIdx][1];

        PlayerState player = new PlayerState(sessionId, roomCode, mssv, name, spawnX, spawnY);
        player.setLives(maxLives);
        player.setStatus(PlayerStatus.WAITING);
        sessions.put(sessionId, session);
        players.put(sessionId, player);

        // Ghi DB bất đồng bộ lúc JOIN
        matchResultService.recordJoin(roomCode, mssv, name, maxLives).thenAccept(player::setMatchResultId);

        log.info("[GameRoom {}] Sinh viên {} - {} đã JOIN phòng chờ tại Spawn ({}, {}). Sĩ số: {}",
                roomCode, mssv, name, spawnX, spawnY, players.size());

        // 3. Phản hồi JOIN_OK cho client
        Map<String, Object> joinOk = new LinkedHashMap<>();
        joinOk.put("t", "JOIN_OK");
        joinOk.put("roomCode", roomCode);
        joinOk.put("minGuards", minGuards);
        joinOk.put("maxLives", maxLives);
        joinOk.put("totalGuards", mazeMap.getGuardPositions().size());
        joinOk.put("w", mazeMap.getWidth());
        joinOk.put("h", mazeMap.getHeight());
        joinOk.put("spawnX", spawnX);
        joinOk.put("spawnY", spawnY);
        joinOk.put("durationSec", durationSec);
        sendToSession(session, packetCodec.toJson(joinOk));

        // 4. Broadcast LOBBY_UPDATE cho cả phòng chờ và Admin
        broadcastLobbyUpdate();
    }

    public synchronized void startGame() {
        if (status != RoomStatus.WAITING) {
            log.warn("[GameRoom {}] Không thể bắt đầu vì trạng thái hiện tại là {}", roomCode, status);
            return;
        }

        status = RoomStatus.PLAYING;
        startTimeMs = System.currentTimeMillis();
        endTimeMs = startTimeMs + (durationSec * 1000L);

        log.info("[GameRoom {}] 🚀 ADMIN BẮT ĐẦU TRẬN ĐẤU! Sĩ số: {}", roomCode, players.size());

        chestRespawnAt.clear();

        // Cập nhật tất cả người chơi sang MOVING và đưa về đúng vị trí spawn ban đầu
        for (PlayerState p : players.values()) {
            p.setStatus(PlayerStatus.MOVING);
            p.setLives(maxLives);
            p.setHasShield(false);
            p.setX(p.getSpawnX());
            p.setY(p.getSpawnY());
            p.setPrevX(p.getSpawnX());
            p.setPrevY(p.getSpawnY());
            matchResultService.recordStatusUpdate(p.getMatchResultId(), PlayerStatus.MOVING, 0, maxLives, null);
        }

        // Broadcast GAME_START đồng loạt
        String gameStartJson = createGameStartJson();

        for (WebSocketSession s : sessions.values()) {
            sendToSession(s, gameStartJson);
        }
        for (WebSocketSession s : adminSessions) {
            sendToSession(s, gameStartJson);
        }

        broadcastSnap();
    }

    private String createGameStartJson() {
        Map<String, Object> gameStart = new LinkedHashMap<>();
        gameStart.put("t", "GAME_START");
        gameStart.put("w", mazeMap.getWidth());
        gameStart.put("h", mazeMap.getHeight());
        gameStart.put("grid", mazeMap.getGrid());
        gameStart.put("exitX", mazeMap.getExitX());
        gameStart.put("exitY", mazeMap.getExitY());
        gameStart.put("endTimeMs", endTimeMs);
        gameStart.put("serverNowMs", System.currentTimeMillis());
        gameStart.put("minGuards", minGuards);
        gameStart.put("maxLives", maxLives);
        gameStart.put("totalGuards", mazeMap.getGuardPositions().size());
        return packetCodec.toJson(gameStart);
    }

    public synchronized void endGame(String reason) {
        if (status == RoomStatus.FINISHED) return;

        status = RoomStatus.FINISHED;
        chestRespawnAt.clear();
        disconnectedPlayers.clear();
        log.info("[GameRoom {}] 🏁 KẾT THÚC TRẬN ĐẤU. Lý do: {}", roomCode, reason);

        // Những người còn lại chưa thoát chuyển sang TIMED_OUT
        for (PlayerState p : players.values()) {
            if (p.getStatus() == PlayerStatus.MOVING || p.getStatus() == PlayerStatus.IN_TRIVIA || p.getStatus() == PlayerStatus.WAITING) {
                p.setStatus(PlayerStatus.TIMED_OUT);
                matchResultService.recordStatusUpdate(p.getMatchResultId(), PlayerStatus.TIMED_OUT, p.getClearedCount(), p.getLives(), null);
            }
        }

        // Broadcast MAZE_COLLAPSED
        String collapsedJson = createPodiumUpdateJson(true);
        // Đổi header type thành MAZE_COLLAPSED
        String mazeCollapsedPacket = collapsedJson.replaceFirst("\"t\":\"PODIUM_UPDATE\"", "\"t\":\"MAZE_COLLAPSED\"");

        for (WebSocketSession s : sessions.values()) {
            sendToSession(s, mazeCollapsedPacket);
        }
        for (WebSocketSession s : adminSessions) {
            sendToSession(s, mazeCollapsedPacket);
        }
    }

    public synchronized void removePlayer(String sessionId) {
        PlayerState removed = players.remove(sessionId);
        sessions.remove(sessionId);

        if (removed != null) {
            log.info("[GameRoom {}] Rời phòng: {} (Session {}). Sĩ số: {}", roomCode, removed.getPlayerName(), sessionId, players.size());

            if (status == RoomStatus.WAITING) {
                broadcastLobbyUpdate();
            } else if (status == RoomStatus.PLAYING) {
                if (removed.getStatus() == PlayerStatus.MOVING || removed.getStatus() == PlayerStatus.IN_TRIVIA) {
                    // Giữ nguyên activeGuardId & activeQuestionId để chống F5 né câu hỏi
                    removed.setStatus(PlayerStatus.DISCONNECTED);
                    disconnectedPlayers.put(removed.getStudentId(), removed);
                    matchResultService.recordStatusUpdate(removed.getMatchResultId(), PlayerStatus.DISCONNECTED, removed.getClearedCount(), removed.getLives(), null);
                } else if (removed.getStatus() == PlayerStatus.ESCAPED || removed.getStatus() == PlayerStatus.ELIMINATED) {
                    disconnectedPlayers.put(removed.getStudentId(), removed);
                }
                broadcastSnap();
                broadcastPodiumUpdate();
            }
        }
    }

    public synchronized void handleMove(String sessionId, int dx, int dy) {
        PlayerState player = players.get(sessionId);
        WebSocketSession session = sessions.get(sessionId);
        if (player == null || session == null) return;

        if (status != RoomStatus.PLAYING || player.getStatus() != PlayerStatus.MOVING) {
            return;
        }

        if (Math.abs(dx) + Math.abs(dy) != 1) return;

        long now = System.currentTimeMillis();
        if (now - player.getLastMoveTimeMs() < MOVE_COOLDOWN_MS) return;

        int targetX = player.getX() + dx;
        int targetY = player.getY() + dy;

        if (targetX < 0 || targetX >= mazeMap.getWidth() || targetY < 0 || targetY >= mazeMap.getHeight()) return;

        int tile = mazeMap.getTile(targetX, targetY);
        if (tile == MazeMap.TILE_WALL) return;

        // Va chạm lính canh
        if (tile == MazeMap.TILE_GUARD) {
            String guardId = targetX + "_" + targetY;
            if (!player.getClearedGuards().contains(guardId)) {
                player.setStatus(PlayerStatus.IN_TRIVIA);
                player.setActiveGuardId(guardId);

                Question q = questionCacheService.getRandomQuestion(player.getLastWrongQuestionId());
                if (q != null) {
                    player.setActiveQuestionId(q.getId());
                    TriviaPromptDto triviaDto = new TriviaPromptDto(
                            guardId,
                            q.getContent(),
                            List.of("A. " + q.getOptA(), "B. " + q.getOptB(), "C. " + q.getOptC(), "D. " + q.getOptD())
                    );
                    sendToSession(session, packetCodec.toJson(triviaDto));
                }
                return;
            }
        }

        // Chạm đích đúng tại tâm (17, 17)
        if (targetX == mazeMap.getExitX() && targetY == mazeMap.getExitY()) {
            if (player.getClearedCount() < minGuards) {
                Map<String, Object> notice = Map.of(
                        "t", "NOTICE",
                        "msg", "Cần thu thập đủ " + minGuards + " chìa khóa (hiện có " + player.getClearedCount() + "/" + minGuards + ") mới mở được Cánh cửa Phong ấn!"
                );
                sendToSession(session, packetCodec.toJson(notice));
                return;
            }

            player.setPrevX(player.getX());
            player.setPrevY(player.getY());
            player.setX(targetX);
            player.setY(targetY);
            player.setStatus(PlayerStatus.ESCAPED);
            long finishMs = now - startTimeMs;
            player.setFinishTimeMs(finishMs);

            matchResultService.recordStatusUpdate(player.getMatchResultId(), PlayerStatus.ESCAPED, player.getClearedCount(), player.getLives(), finishMs);

            broadcastSnap();
            broadcastPodiumUpdate();
            return;
        }

        // Va chạm Rương Cổ Vật (mã 4)
        if (tile == MazeMap.TILE_CHEST) {
            String chestId = targetX + "_" + targetY;
            Long respawnAt = chestRespawnAt.get(chestId);
            if (respawnAt == null || now >= respawnAt) {
                chestRespawnAt.put(chestId, now + CHEST_RESPAWN_MS);
                broadcastChestTaken(chestId);
                awardChestItem(player, session, chestId);
            }
        }

        // Di chuyển bình thường
        player.setPrevX(player.getX());
        player.setPrevY(player.getY());
        player.setX(targetX);
        player.setY(targetY);
        player.setLastMoveTimeMs(now);
    }

    public synchronized void handleAnswer(String sessionId, String opt) {
        PlayerState player = players.get(sessionId);
        WebSocketSession session = sessions.get(sessionId);
        if (player == null || session == null) return;

        if (player.getStatus() != PlayerStatus.IN_TRIVIA || player.getActiveQuestionId() == null) {
            return;
        }

        Question q = questionCacheService.getById(player.getActiveQuestionId());
        if (q == null) {
            player.setStatus(PlayerStatus.MOVING);
            return;
        }

        String chosen = opt != null ? opt.trim().toUpperCase() : "";
        boolean isCorrect = chosen.equals(q.getCorrectOpt().trim().toUpperCase());
        String guardId = player.getActiveGuardId();

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("t", "RES");
        res.put("ok", isCorrect);
        res.put("guardId", guardId);

        if (isCorrect) {
            player.getClearedGuards().add(guardId);
            player.setStatus(PlayerStatus.MOVING);
            player.setActiveGuardId(null);
            player.setActiveQuestionId(null);

            res.put("lives", player.getLives());
            res.put("x", player.getX());
            res.put("y", player.getY());
            res.put("status", "MOVING");
            res.put("cleared", player.getClearedCount());
            res.put("shieldUsed", false);
            res.put("hasShield", player.isHasShield());

            sendToSession(session, packetCodec.toJson(res));
        } else {
            // Thẩm định đáp án SAI (ANS): nếu có Ấn Hộ Mệnh (hasShield == true)
            if (player.isHasShield()) {
                // Tiêu thụ khiên, KHÔNG trừ mạng và KHÔNG đá văng (giữ nguyên x, y, trả status = MOVING)
                player.setHasShield(false);
                player.setStatus(PlayerStatus.MOVING);
                player.setLastWrongQuestionId(q.getId());
                player.setActiveGuardId(null);
                player.setActiveQuestionId(null);

                res.put("lives", player.getLives());
                res.put("x", player.getX());
                res.put("y", player.getY());
                res.put("status", "MOVING");
                res.put("cleared", player.getClearedCount());
                res.put("shieldUsed", true);
                res.put("hasShield", false);

                sendToSession(session, packetCodec.toJson(res));
            } else {
                int remainingLives = player.getLives() - 1;
                player.setLives(remainingLives);
                player.setLastWrongQuestionId(q.getId());
                player.setX(player.getPrevX());
                player.setY(player.getPrevY());
                player.setActiveGuardId(null);
                player.setActiveQuestionId(null);

                if (remainingLives <= 0) {
                    player.setStatus(PlayerStatus.ELIMINATED);
                    matchResultService.recordStatusUpdate(player.getMatchResultId(), PlayerStatus.ELIMINATED, player.getClearedCount(), 0, null);

                    res.put("lives", 0);
                    res.put("x", player.getX());
                    res.put("y", player.getY());
                    res.put("status", "ELIMINATED");
                    res.put("cleared", player.getClearedCount());
                    res.put("shieldUsed", false);
                    res.put("hasShield", false);

                    sendToSession(session, packetCodec.toJson(res));
                    broadcastPodiumUpdate();
                } else {
                    player.setStatus(PlayerStatus.MOVING);
                    res.put("lives", remainingLives);
                    res.put("x", player.getX());
                    res.put("y", player.getY());
                    res.put("status", "MOVING");
                    res.put("cleared", player.getClearedCount());
                    res.put("shieldUsed", false);
                    res.put("hasShield", false);

                    sendToSession(session, packetCodec.toJson(res));
                }
            }
        }

        broadcastSnap();
    }

    public void tick() {
        if (status == RoomStatus.PLAYING) {
            checkChestRespawns(System.currentTimeMillis());
            if (System.currentTimeMillis() >= endTimeMs) {
                endGame("Hết thời gian trận đấu");
            } else if (!sessions.isEmpty() || !adminSessions.isEmpty()) {
                broadcastSnap();
            }
        }
    }

    public synchronized void broadcastSnap() {
        if (sessions.isEmpty() && adminSessions.isEmpty()) return;

        long now = System.currentTimeMillis();
        long remMs = Math.max(0, endTimeMs - now);

        List<Object[]> playerList = new ArrayList<>();
        for (PlayerState p : players.values()) {
            playerList.add(new Object[]{
                    p.getSessionId(),
                    p.getPlayerName(),
                    p.getX(),
                    p.getY(),
                    p.getLives(),
                    p.getStatus().name(),
                    p.getClearedCount(),
                    p.isHasShield() ? 1 : 0
            });
        }

        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("t", "SNAP");
        snap.put("remMs", remMs);
        snap.put("p", playerList);

        String json = packetCodec.toJson(snap);

        for (Iterator<Map.Entry<String, WebSocketSession>> it = sessions.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, WebSocketSession> entry = it.next();
            WebSocketSession s = entry.getValue();
            if (s != null && s.isOpen()) {
                sendToSession(s, json);
            } else {
                it.remove();
                players.remove(entry.getKey());
            }
        }

        // Gửi gói SNAP 15Hz cho màn hình theo dõi trực tiếp (God-View) của Admin
        for (Iterator<WebSocketSession> it = adminSessions.iterator(); it.hasNext(); ) {
            WebSocketSession s = it.next();
            if (s != null && s.isOpen()) {
                sendToSession(s, json);
            } else {
                it.remove();
            }
        }
    }

    public synchronized void broadcastLobbyUpdate() {
        String json = createLobbyUpdateJson();
        for (WebSocketSession s : sessions.values()) {
            sendToSession(s, json);
        }
        for (WebSocketSession s : adminSessions) {
            sendToSession(s, json);
        }
    }

    private String createLobbyUpdateJson() {
        List<Map<String, String>> playerSummary = new ArrayList<>();
        for (PlayerState p : players.values()) {
            playerSummary.add(Map.of("mssv", p.getStudentId(), "name", p.getPlayerName()));
        }

        Map<String, Object> lobby = new LinkedHashMap<>();
        lobby.put("t", "LOBBY_UPDATE");
        lobby.put("roomCode", roomCode);
        lobby.put("count", players.size());
        lobby.put("players", playerSummary);
        return packetCodec.toJson(lobby);
    }

    public synchronized void broadcastPodiumUpdate() {
        String json = createPodiumUpdateJson(false);

        // Gửi cho người ESCAPED, ELIMINATED
        for (Map.Entry<String, PlayerState> entry : players.entrySet()) {
            PlayerState p = entry.getValue();
            if (p.getStatus() == PlayerStatus.ESCAPED || p.getStatus() == PlayerStatus.ELIMINATED) {
                WebSocketSession s = sessions.get(entry.getKey());
                sendToSession(s, json);
            }
        }
        // Luôn gửi cho Admin
        for (WebSocketSession s : adminSessions) {
            sendToSession(s, json);
        }
    }

    private String createPodiumUpdateJson(boolean collapsed) {
        long now = System.currentTimeMillis();
        long remMs = Math.max(0, endTimeMs - now);

        List<PlayerState> escapedPlayers = new ArrayList<>();
        for (PlayerState p : players.values()) {
            if (p.getStatus() == PlayerStatus.ESCAPED && p.getFinishTimeMs() != null) {
                escapedPlayers.add(p);
            }
        }

        escapedPlayers.sort(Comparator
                .comparingLong(PlayerState::getFinishTimeMs)
                .thenComparing((PlayerState p) -> -p.getLives())
                .thenComparingLong(PlayerState::getJoinedAt));

        List<PodiumEntryDto> winners = new ArrayList<>();
        int rank = 1;
        for (PlayerState p : escapedPlayers) {
            winners.add(new PodiumEntryDto(rank++, p.getStudentId(), p.getPlayerName(), p.getFinishTimeMs(), p.getLives()));
        }

        Map<String, Object> podiumUpdate = new LinkedHashMap<>();
        podiumUpdate.put("t", "PODIUM_UPDATE");
        podiumUpdate.put("remMs", remMs);
        podiumUpdate.put("collapsed", collapsed);
        podiumUpdate.put("winners", winners);

        return packetCodec.toJson(podiumUpdate);
    }

    private void sendToSession(WebSocketSession session, String payload) {
        if (session != null && session.isOpen()) {
            synchronized (session) {
                try {
                    session.sendMessage(new TextMessage(payload));
                } catch (IOException e) {
                    log.error("[GameRoom {}] Lỗi gửi tin cho {}: {}", roomCode, session.getId(), e.getMessage());
                }
            }
        }
    }

    private void awardChestItem(PlayerState player, WebSocketSession session, String chestId) {
        int roll = java.util.concurrent.ThreadLocalRandom.current().nextInt(100);
        String item;
        String msg;
        int durationSec = 15;

        if (roll < 35) {
            // 35% TORCH_FLARE: thông báo "Nhặt được Đuốc Soi Sáng! Mở rộng tầm nhìn trong 15 giây."
            item = "TORCH_FLARE";
            msg = "Nhặt được Đuốc Soi Sáng! Mở rộng tầm nhìn trong 15 giây.";
        } else if (roll < 65) {
            // 30% INK_SHIELD: nếu !p.hasShield thì đặt p.hasShield = true, thông báo "Nhặt được Ấn Hộ Mệnh! Miễn trừ 1 lần trả lời sai." (nếu đã có sẵn khiên thì tự chuyển thành TORCH_FLARE).
            if (!player.isHasShield()) {
                player.setHasShield(true);
                item = "INK_SHIELD";
                msg = "Nhặt được Ấn Hộ Mệnh! Miễn trừ 1 lần trả lời sai.";
            } else {
                item = "TORCH_FLARE";
                msg = "Nhặt được Đuốc Soi Sáng! Mở rộng tầm nhìn trong 15 giây.";
            }
        } else if (roll < 85) {
            // 20% INK_POTION: nếu p.lives < maxLives thì p.lives++, thông báo hồi +1 trái tim (nếu đã đầy thì chuyển sang TORCH_FLARE).
            if (player.getLives() < maxLives) {
                player.setLives(player.getLives() + 1);
                item = "INK_POTION";
                msg = "Nhặt được Bình Mực Hồi Sinh! Hồi +1 trái tim.";
            } else {
                item = "TORCH_FLARE";
                msg = "Nhặt được Đuốc Soi Sáng! Mở rộng tầm nhìn trong 15 giây.";
            }
        } else {
            // 15% SKELETON_KEY: thêm "KEY_" + System.nanoTime() vào p.clearedGuards, thông báo "Nhặt được Chìa Khóa Vạn Năng! Nhận ngay +1 chìa khóa."
            player.getClearedGuards().add("KEY_" + System.nanoTime());
            item = "SKELETON_KEY";
            msg = "Nhặt được Chìa Khóa Vạn Năng! Nhận ngay +1 chìa khóa.";
        }

        String json = packetCodec.createItemPickedPacket(
                chestId, item, player.getLives(), player.getClearedGuards().size(),
                player.isHasShield(), durationSec, msg
        );
        sendToSession(session, json);
        log.info("[GameRoom {}] Sinh viên {} nhặt Rương {} nhận được vật phẩm: {} - {}",
                roomCode, player.getPlayerName(), chestId, item, msg);
    }

    public void broadcastChestTaken(String chestId) {
        String json = packetCodec.createChestTakenPacket(chestId);
        for (WebSocketSession s : sessions.values()) {
            sendToSession(s, json);
        }
        for (WebSocketSession s : adminSessions) {
            sendToSession(s, json);
        }
    }

    public void broadcastChestRespawn(String chestId) {
        String json = packetCodec.createChestRespawnPacket(chestId);
        for (WebSocketSession s : sessions.values()) {
            sendToSession(s, json);
        }
        for (WebSocketSession s : adminSessions) {
            sendToSession(s, json);
        }
    }

    public synchronized void checkChestRespawns(long now) {
        if (chestRespawnAt.isEmpty()) return;
        for (Iterator<Map.Entry<String, Long>> it = chestRespawnAt.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Long> entry = it.next();
            if (now >= entry.getValue()) {
                String chestId = entry.getKey();
                it.remove();
                broadcastChestRespawn(chestId);
            }
        }
    }

    public ConcurrentHashMap<String, Long> getChestRespawnAt() {
        return chestRespawnAt;
    }

    public boolean hasPlayer(String sessionId) {
        return players.containsKey(sessionId);
    }

    public String getRoomCode() {
        return roomCode;
    }

    public RoomStatus getStatus() {
        return status;
    }

    public long getEndTimeMs() {
        return endTimeMs;
    }

    public int getPlayerCount() {
        return players.size();
    }

    public int getMaxLives() {
        return maxLives;
    }
}
