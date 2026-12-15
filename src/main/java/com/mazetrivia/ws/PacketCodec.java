package com.mazetrivia.ws;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class PacketCodec {

    private static final Logger log = LoggerFactory.getLogger(PacketCodec.class);
    private final ObjectMapper objectMapper;

    public PacketCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public JsonNode parse(String payload) {
        try {
            return objectMapper.readTree(payload);
        } catch (JsonProcessingException e) {
            log.warn("Lỗi phân tích cú pháp gói tin JSON: {}", payload, e);
            return null;
        }
    }

    public String toJson(Object object) {
        try {
            return objectMapper.writeValueAsString(object);
        } catch (JsonProcessingException e) {
            log.error("Lỗi chuyển đổi đối tượng sang JSON: {}", object, e);
            return "{\"t\":\"ERROR\",\"msg\":\"Serialization failed\"}";
        }
    }

    public String createWelcomePacket(String id) {
        Map<String, Object> packet = new LinkedHashMap<>();
        packet.put("t", "WELCOME");
        packet.put("id", id);
        return toJson(packet);
    }

    public String createPongPacket() {
        return "{\"t\":\"PONG\"}";
    }

    public String createAckPacket(JsonNode echo) {
        Map<String, Object> packet = new LinkedHashMap<>();
        packet.put("t", "ACK");
        packet.put("echo", echo);
        return toJson(packet);
    }

    public String createChestTakenPacket(String chestId) {
        return toJson(Map.of("t", "CHEST_TAKEN", "chestId", chestId));
    }

    public String createChestRespawnPacket(String chestId) {
        return toJson(Map.of("t", "CHEST_RESPAWN", "chestId", chestId));
    }

    public String createItemPickedPacket(String chestId, String item, int lives, int cleared, boolean hasShield, int durationSec, String msg) {
        Map<String, Object> packet = new LinkedHashMap<>();
        packet.put("t", "ITEM_PICKED");
        packet.put("chestId", chestId);
        packet.put("item", item);
        packet.put("lives", lives);
        packet.put("cleared", cleared);
        packet.put("hasShield", hasShield);
        packet.put("durationSec", durationSec);
        packet.put("msg", msg);
        return toJson(packet);
    }
}
