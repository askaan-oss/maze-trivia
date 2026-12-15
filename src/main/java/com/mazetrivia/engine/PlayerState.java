package com.mazetrivia.engine;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Quản lý trạng thái người chơi 100% trên RAM theo PROJECT_CONTEXT.md
 * Hỗ trợ lưu trữ tọa độ Spawn ban đầu tại 4 góc bản đồ
 */
public class PlayerState {

    private String sessionId;
    private String roomCode;
    private String studentId;
    private String playerName;

    private int spawnX = 1;
    private int spawnY = 1;
    private int x = 1;
    private int y = 1;
    private int prevX = 1;
    private int prevY = 1;

    private int lives = 5;
    private PlayerStatus status = PlayerStatus.MOVING;
    private boolean hasShield = false;

    // Danh sách lính canh cá nhân đã vượt qua (PlayerState.clearedGuards)
    private final Set<String> clearedGuards = ConcurrentHashMap.newKeySet();

    // Thông tin câu hỏi đang tương tác khi IN_TRIVIA
    private String activeGuardId;
    private Integer activeQuestionId;

    private long lastMoveTimeMs = 0L;
    private final long joinedAt = System.currentTimeMillis();
    private Long finishTimeMs = null;
    private Long matchResultId = null;
    private Integer lastWrongQuestionId = null;

    public PlayerState(String sessionId, String roomCode, String studentId, String playerName) {
        this(sessionId, roomCode, studentId, playerName, 1, 1);
    }

    public PlayerState(String sessionId, String roomCode, String studentId, String playerName, int spawnX, int spawnY) {
        this.sessionId = sessionId;
        this.roomCode = roomCode;
        this.studentId = studentId;
        this.playerName = playerName;
        this.spawnX = spawnX;
        this.spawnY = spawnY;
        this.x = spawnX;
        this.y = spawnY;
        this.prevX = spawnX;
        this.prevY = spawnY;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getRoomCode() {
        return roomCode;
    }

    public void setRoomCode(String roomCode) {
        this.roomCode = roomCode;
    }

    public String getStudentId() {
        return studentId;
    }

    public void setStudentId(String studentId) {
        this.studentId = studentId;
    }

    public String getPlayerName() {
        return playerName;
    }

    public void setPlayerName(String playerName) {
        this.playerName = playerName;
    }

    public int getSpawnX() {
        return spawnX;
    }

    public void setSpawnX(int spawnX) {
        this.spawnX = spawnX;
    }

    public int getSpawnY() {
        return spawnY;
    }

    public void setSpawnY(int spawnY) {
        this.spawnY = spawnY;
    }

    public void setSpawn(int spawnX, int spawnY) {
        this.spawnX = spawnX;
        this.spawnY = spawnY;
        this.x = spawnX;
        this.y = spawnY;
        this.prevX = spawnX;
        this.prevY = spawnY;
    }

    public int getX() {
        return x;
    }

    public void setX(int x) {
        this.x = x;
    }

    public int getY() {
        return y;
    }

    public void setY(int y) {
        this.y = y;
    }

    public int getPrevX() {
        return prevX;
    }

    public void setPrevX(int prevX) {
        this.prevX = prevX;
    }

    public int getPrevY() {
        return prevY;
    }

    public void setPrevY(int prevY) {
        this.prevY = prevY;
    }

    public int getLives() {
        return lives;
    }

    public void setLives(int lives) {
        this.lives = lives;
    }

    public boolean isHasShield() {
        return hasShield;
    }

    public boolean hasShield() {
        return hasShield;
    }

    public void setHasShield(boolean hasShield) {
        this.hasShield = hasShield;
    }

    public PlayerStatus getStatus() {
        return status;
    }

    public void setStatus(PlayerStatus status) {
        this.status = status;
    }

    public Set<String> getClearedGuards() {
        return clearedGuards;
    }

    public int getClearedCount() {
        return clearedGuards.size();
    }

    public String getActiveGuardId() {
        return activeGuardId;
    }

    public void setActiveGuardId(String activeGuardId) {
        this.activeGuardId = activeGuardId;
    }

    public Integer getActiveQuestionId() {
        return activeQuestionId;
    }

    public void setActiveQuestionId(Integer activeQuestionId) {
        this.activeQuestionId = activeQuestionId;
    }

    public long getLastMoveTimeMs() {
        return lastMoveTimeMs;
    }

    public void setLastMoveTimeMs(long lastMoveTimeMs) {
        this.lastMoveTimeMs = lastMoveTimeMs;
    }

    public long getJoinedAt() {
        return joinedAt;
    }

    public Long getFinishTimeMs() {
        return finishTimeMs;
    }

    public void setFinishTimeMs(Long finishTimeMs) {
        this.finishTimeMs = finishTimeMs;
    }

    public Long getMatchResultId() {
        return matchResultId;
    }

    public void setMatchResultId(Long matchResultId) {
        this.matchResultId = matchResultId;
    }

    public Integer getLastWrongQuestionId() {
        return lastWrongQuestionId;
    }

    public void setLastWrongQuestionId(Integer lastWrongQuestionId) {
        this.lastWrongQuestionId = lastWrongQuestionId;
    }
}
