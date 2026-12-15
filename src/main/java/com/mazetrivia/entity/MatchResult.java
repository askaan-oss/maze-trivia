package com.mazetrivia.entity;

import com.mazetrivia.engine.PlayerStatus;
import jakarta.persistence.*;
import java.sql.Timestamp;

@Entity
@Table(name = "match_results", indexes = {
        @Index(name = "idx_room_student", columnList = "room_code, student_id"),
        @Index(name = "idx_room_status_time", columnList = "room_code, status, finish_time_ms")
})
public class MatchResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "room_code", nullable = false, length = 10)
    private String roomCode;

    @Column(name = "student_id", nullable = false, length = 50)
    private String studentId;

    @Column(name = "player_name", nullable = false, length = 120)
    private String playerName;

    @Column(name = "guards_cleared", nullable = false)
    private int guardsCleared = 0;

    @Column(name = "lives_left", nullable = false)
    private int livesLeft = 5;

    @Column(name = "finish_time_ms")
    private Long finishTimeMs;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PlayerStatus status = PlayerStatus.WAITING;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private Timestamp joinedAt = new Timestamp(System.currentTimeMillis());

    @Column(name = "ended_at")
    private Timestamp endedAt;

    public MatchResult() {
    }

    public MatchResult(String roomCode, String studentId, String playerName) {
        this.roomCode = roomCode;
        this.studentId = studentId;
        this.playerName = playerName;
        this.status = PlayerStatus.WAITING;
        this.joinedAt = new Timestamp(System.currentTimeMillis());
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    public int getGuardsCleared() {
        return guardsCleared;
    }

    public void setGuardsCleared(int guardsCleared) {
        this.guardsCleared = guardsCleared;
    }

    public int getLivesLeft() {
        return livesLeft;
    }

    public void setLivesLeft(int livesLeft) {
        this.livesLeft = livesLeft;
    }

    public Long getFinishTimeMs() {
        return finishTimeMs;
    }

    public void setFinishTimeMs(Long finishTimeMs) {
        this.finishTimeMs = finishTimeMs;
    }

    public PlayerStatus getStatus() {
        return status;
    }

    public void setStatus(PlayerStatus status) {
        this.status = status;
    }

    public Timestamp getJoinedAt() {
        return joinedAt;
    }

    public void setJoinedAt(Timestamp joinedAt) {
        this.joinedAt = joinedAt;
    }

    public Timestamp getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(Timestamp endedAt) {
        this.endedAt = endedAt;
    }
}
