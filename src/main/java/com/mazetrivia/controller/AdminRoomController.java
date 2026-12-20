package com.mazetrivia.controller;

import com.mazetrivia.dto.CreateRoomRequest;
import com.mazetrivia.engine.GameRoom;
import com.mazetrivia.engine.RoomManager;
import com.mazetrivia.service.MatchResultService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * REST API Admin & Xuất Điểm danh CSV theo CONTRACT.md
 */
@RestController
@RequestMapping
@CrossOrigin(origins = "*")
public class AdminRoomController {

    @Value("${admin.pin:123456}")
    private String configuredPin;

    private final RoomManager roomManager;
    private final MatchResultService matchResultService;

    public AdminRoomController(RoomManager roomManager, MatchResultService matchResultService) {
        this.roomManager = roomManager;
        this.matchResultService = matchResultService;
    }

    @PostMapping("/api/admin/verify")
    public ResponseEntity<?> verifyPin(
            @RequestHeader(value = "X-Admin-Pin", required = false) String pin) {
        if (!isValidPin(pin)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sai mã PIN Admin"));
        }
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @PostMapping("/api/admin/rooms")
    public ResponseEntity<?> createRoom(
            @RequestHeader(value = "X-Admin-Pin", required = false) String pin,
            @RequestBody(required = false) CreateRoomRequest request) {

        if (!isValidPin(pin)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sai mã PIN Admin"));
        }

        int durationSec = request != null && request.getDurationSec() > 0 ? request.getDurationSec() : 420;
        int minGuards = request != null && request.getMinGuards() > 0 ? request.getMinGuards() : 9;
        int totalGuards = request != null && request.getTotalGuards() > 0 ? request.getTotalGuards() : 18;
        int mapSize = request != null && request.getMapSize() > 0 ? request.getMapSize() : 35;
        int maxLives = request != null && request.getMaxLives() > 0 ? Math.min(request.getMaxLives(), 50) : 5;

        if (totalGuards < minGuards) {
            totalGuards = minGuards;
        }

        GameRoom room = roomManager.createRandomRoom(durationSec, minGuards, totalGuards, mapSize, maxLives);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("roomCode", room.getRoomCode());
        response.put("durationSec", durationSec);
        response.put("minGuards", minGuards);
        response.put("totalGuards", totalGuards);
        response.put("mapSize", mapSize);
        response.put("maxLives", room.getMaxLives());
        response.put("status", room.getStatus().name());

        return ResponseEntity.ok(response);
    }

    @PostMapping("/api/admin/rooms/{roomCode}/start")
    public ResponseEntity<?> startRoom(
            @PathVariable("roomCode") String roomCode,
            @RequestHeader(value = "X-Admin-Pin", required = false) String pin) {

        if (!isValidPin(pin)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sai mã PIN Admin"));
        }

        GameRoom room = roomManager.getRoom(roomCode);
        if (room == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Không tìm thấy phòng"));
        }

        room.startGame();

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("roomCode", room.getRoomCode());
        response.put("status", room.getStatus().name());
        response.put("endTimeMs", room.getEndTimeMs());

        return ResponseEntity.ok(response);
    }

    @PostMapping("/api/admin/rooms/{roomCode}/end")
    public ResponseEntity<?> endRoom(
            @PathVariable("roomCode") String roomCode,
            @RequestHeader(value = "X-Admin-Pin", required = false) String pin) {

        if (!isValidPin(pin)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sai mã PIN Admin"));
        }

        GameRoom room = roomManager.getRoom(roomCode);
        if (room == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Không tìm thấy phòng"));
        }

        room.endGame("Admin kết thúc trận đấu sớm");

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("roomCode", room.getRoomCode());
        response.put("status", room.getStatus().name());

        return ResponseEntity.ok(response);
    }

    @GetMapping("/api/attendance/export")
    public ResponseEntity<byte[]> exportAttendance(
            @RequestParam("roomCode") String roomCode,
            @RequestParam(value = "pin", required = false) String pin,
            @RequestParam(value = "simple", required = false, defaultValue = "false") boolean simple) {

        if (!isValidPin(pin)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String normalizedCode = roomCode.trim().toUpperCase();
        byte[] csvData = matchResultService.exportAttendanceCsv(normalizedCode, simple);

        String fileName = (simple ? "attendance_simple_" : "attendance_") + normalizedCode + ".csv";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8));
        headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"");

        return new ResponseEntity<>(csvData, headers, HttpStatus.OK);
    }

    private boolean isValidPin(String pin) {
        return pin != null && pin.trim().equals(configuredPin);
    }
}
