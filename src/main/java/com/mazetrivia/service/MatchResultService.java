package com.mazetrivia.service;

import com.mazetrivia.engine.PlayerStatus;
import com.mazetrivia.entity.MatchResult;
import com.mazetrivia.repository.MatchResultRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Ghi nhận điểm danh MySQL bất đồng bộ (@Async) theo PROJECT_CONTEXT.md.
 * Tuyệt đối không gây block vòng lặp thời gian thực của Game Engine.
 */
@Service
public class MatchResultService {

    private static final Logger log = LoggerFactory.getLogger(MatchResultService.class);
    private final MatchResultRepository matchResultRepository;

    public MatchResultService(MatchResultRepository matchResultRepository) {
        this.matchResultRepository = matchResultRepository;
    }

    @Async("matchResultExecutor")
    public CompletableFuture<Long> recordJoin(String roomCode, String studentId, String playerName) {
        return recordJoin(roomCode, studentId, playerName, 5);
    }

    @Async("matchResultExecutor")
    public CompletableFuture<Long> recordJoin(String roomCode, String studentId, String playerName, int initialLives) {
        try {
            MatchResult record = new MatchResult(roomCode, studentId, playerName);
            record.setLivesLeft(Math.max(1, initialLives));
            MatchResult saved = matchResultRepository.save(record);
            return CompletableFuture.completedFuture(saved.getId());
        } catch (Exception e) {
            log.error("[MatchResultService] Lỗi lưu JOIN vào DB cho MSSV {}: {}", studentId, e.getMessage());
            return CompletableFuture.completedFuture(null);
        }
    }

    @Async("matchResultExecutor")
    public void recordStatusUpdate(Long matchResultId, PlayerStatus status, int guardsCleared, int livesLeft, Long finishTimeMs) {
        if (matchResultId == null) return;
        try {
            matchResultRepository.findById(matchResultId).ifPresent(record -> {
                record.setStatus(status);
                record.setGuardsCleared(guardsCleared);
                record.setLivesLeft(livesLeft);
                if (finishTimeMs != null) {
                    record.setFinishTimeMs(finishTimeMs);
                }
                if (status == PlayerStatus.ESCAPED || status == PlayerStatus.ELIMINATED
                        || status == PlayerStatus.TIMED_OUT || status == PlayerStatus.DISCONNECTED) {
                    record.setEndedAt(new Timestamp(System.currentTimeMillis()));
                }
                matchResultRepository.save(record);
            });
        } catch (Exception e) {
            log.error("[MatchResultService] Lỗi cập nhật MatchResult ID {}: {}", matchResultId, e.getMessage());
        }
    }

    /**
     * Xuất file CSV điểm danh theo roomCode kèm UTF-8 BOM (\uFEFF) mở chuẩn trên Microsoft Excel.
     * Gom nhóm 1 dòng / 1 student_id.
     */
    public byte[] exportAttendanceCsv(String roomCode) {
        return exportAttendanceCsv(roomCode, false);
    }

    /**
     * Xuất file CSV điểm danh. Nếu simpleOnly = true thì chỉ xuất 2 cột: MSSV, Họ và Tên.
     */
    public byte[] exportAttendanceCsv(String roomCode, boolean simpleOnly) {
        List<MatchResult> list = matchResultRepository.findByRoomCodeOrderByJoinedAtAsc(roomCode);

        // Gom nhóm 1 dòng / 1 student_id (lấy kết quả sau cùng)
        Map<String, MatchResult> studentMap = new LinkedHashMap<>();
        for (MatchResult mr : list) {
            studentMap.put(mr.getStudentId(), mr);
        }

        StringBuilder sb = new StringBuilder();
        // UTF-8 BOM
        sb.append('\uFEFF');

        if (simpleOnly) {
            sb.append("MSSV,Họ và Tên\n");
            for (MatchResult mr : studentMap.values()) {
                sb.append(escapeCsv(mr.getStudentId())).append(",");
                sb.append(escapeCsv(mr.getPlayerName())).append("\n");
            }
            return sb.toString().getBytes(StandardCharsets.UTF_8);
        }

        // CSV Header đầy đủ
        sb.append("STT,Mã Phòng,MSSV,Họ và Tên,Trạng Thái,Số Chìa Khóa Đã Thu Thập,Mạng Còn Lại,Thời Gian Thoát (Giây),Thời Gian Tham Gia,Thời Gian Kết Thúc\n");

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        int stt = 1;

        for (MatchResult mr : studentMap.values()) {
            sb.append(stt++).append(",");
            sb.append(escapeCsv(mr.getRoomCode())).append(",");
            sb.append(escapeCsv(mr.getStudentId())).append(",");
            sb.append(escapeCsv(mr.getPlayerName())).append(",");
            sb.append(translateStatus(mr.getStatus())).append(",");
            sb.append(mr.getGuardsCleared()).append(",");
            sb.append(mr.getLivesLeft()).append(",");

            if (mr.getFinishTimeMs() != null) {
                sb.append(String.format(Locale.US, "%.1f", mr.getFinishTimeMs() / 1000.0)).append(",");
            } else {
                sb.append("---,");
            }

            sb.append(mr.getJoinedAt() != null ? sdf.format(mr.getJoinedAt()) : "---").append(",");
            sb.append(mr.getEndedAt() != null ? sdf.format(mr.getEndedAt()) : "---").append("\n");
        }

        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String translateStatus(PlayerStatus status) {
        if (status == null) return "CHỜ";
        return switch (status) {
            case WAITING -> "ĐANG CHỜ";
            case MOVING, IN_TRIVIA -> "ĐANG CHƠI";
            case ESCAPED -> "THÀNH CÔNG (THOÁT)";
            case ELIMINATED -> "BỊ LOẠI (HẾT MẠNG)";
            case TIMED_OUT -> "HẾT GIỜ (SỤP ĐỔ)";
            case DISCONNECTED -> "MẤT KẾT NỐI";
        };
    }

    private String escapeCsv(String str) {
        if (str == null) return "";
        if (str.contains(",") || str.contains("\"") || str.contains("\n")) {
            return "\"" + str.replace("\"", "\"\"") + "\"";
        }
        return str;
    }
}
