package com.mazetrivia.ws;

import com.fasterxml.jackson.databind.JsonNode;
import com.mazetrivia.engine.GameRoom;
import com.mazetrivia.engine.RoomManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Map;

@Component
public class GameWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(GameWebSocketHandler.class);
    private final PacketCodec packetCodec;
    private final RoomManager roomManager;

    @Value("${admin.pin:123456}")
    private String adminPin;

    public GameWebSocketHandler(PacketCodec packetCodec, RoomManager roomManager) {
        this.packetCodec = packetCodec;
        this.roomManager = roomManager;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        log.info("[WS Connected] Session ID: {}, Remote: {}", session.getId(), session.getRemoteAddress());
        // Gửi WELCOME unicast ngay khi kết nối
        sendSafely(session, packetCodec.createWelcomePacket(session.getId()));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        String payload = message.getPayload().trim();

        JsonNode root = packetCodec.parse(payload);
        if (root == null || !root.hasNonNull("t")) {
            log.warn("[WS Malformed] Nhận gói tin không hợp lệ từ session: {}", session.getId());
            return;
        }

        String type = root.get("t").asText();

        if ("PING".equalsIgnoreCase(type)) {
            sendSafely(session, packetCodec.createPongPacket());
        } else if ("JOIN".equalsIgnoreCase(type)) {
            // Sinh viên vào phòng chờ
            String roomCode = root.path("roomCode").asText("").trim().toUpperCase();
            String mssv = root.path("mssv").asText("").trim();
            String name = root.path("name").asText("").trim();

            GameRoom room = roomManager.getRoom(roomCode);
            if (room == null) {
                Map<String, Object> err = Map.of("t", "JOIN_ERR", "msg", "Mã phòng '" + roomCode + "' không tồn tại!");
                sendSafely(session, packetCodec.toJson(err));
                return;
            }

            room.joinPlayer(session, mssv, name);
        } else if ("ADMIN_SUB".equalsIgnoreCase(type)) {
            // Trang Admin đăng ký theo dõi phòng
            String roomCode = root.path("roomCode").asText("").trim().toUpperCase();
            String pin = root.path("pin").asText("").trim();

            if (!adminPin.equals(pin)) {
                sendSafely(session, packetCodec.toJson(Map.of("t", "ERROR", "msg", "Mã PIN Admin không chính xác!")));
                return;
            }

            GameRoom room = roomManager.getRoom(roomCode);
            if (room != null) {
                room.subscribeAdmin(session);
            }
        } else if ("MOVE".equalsIgnoreCase(type)) {
            int dx = root.path("dx").asInt(0);
            int dy = root.path("dy").asInt(0);
            GameRoom room = roomManager.findRoomBySessionId(session.getId());
            if (room != null) {
                room.handleMove(session.getId(), dx, dy);
            }
        } else if ("ANS".equalsIgnoreCase(type)) {
            String opt = root.path("opt").asText("");
            GameRoom room = roomManager.findRoomBySessionId(session.getId());
            if (room != null) {
                room.handleAnswer(session.getId(), opt);
            }
        } else {
            sendSafely(session, packetCodec.createAckPacket(root));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        log.info("[WS Closed] Session ID: {}, Status: {}", session.getId(), status);
        GameRoom room = roomManager.findRoomBySessionId(session.getId());
        if (room != null) {
            room.removePlayer(session.getId());
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.error("[WS Transport Error] Session ID: {}, Error: {}", session.getId(), exception.getMessage());
    }

    public void sendSafely(WebSocketSession session, String text) {
        if (session != null && session.isOpen()) {
            synchronized (session) {
                try {
                    session.sendMessage(new TextMessage(text));
                } catch (IOException e) {
                    log.error("[WS Send Error] Session ID: {}, Error: {}", session.getId(), e.getMessage());
                }
            }
        }
    }
}
