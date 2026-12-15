package com.mazetrivia.service;

import com.mazetrivia.entity.Question;
import com.mazetrivia.repository.QuestionRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Cache toàn bộ câu hỏi lên RAM 1 lần lúc khởi động theo PROJECT_CONTEXT.md.
 * Engine chỉ tương tác với Service này, tuyệt đối không query MySQL trong trận.
 */
@Service
public class QuestionCacheService {

    private static final Logger log = LoggerFactory.getLogger(QuestionCacheService.class);

    private final QuestionRepository questionRepository;
    private final List<Question> cachedQuestions = new CopyOnWriteArrayList<>();

    public QuestionCacheService(QuestionRepository questionRepository) {
        this.questionRepository = questionRepository;
    }

    @PostConstruct
    public void loadCache() {
        try {
            List<Question> fromDb = questionRepository.findAll();
            if (fromDb.isEmpty()) {
                log.warn("[QuestionCache] Chưa có câu hỏi trong MySQL. Đang nạp danh sách dự phòng...");
                populateFallbackQuestions();
            } else {
                cachedQuestions.clear();
                cachedQuestions.addAll(fromDb);
                log.info("[QuestionCache] Đã nạp thành công {} câu hỏi từ MySQL lên RAM.", cachedQuestions.size());
            }
        } catch (Exception e) {
            log.error("[QuestionCache] Không thể kết nối hoặc nạp câu hỏi từ MySQL ({}). Sử dụng danh sách dự phòng.", e.getMessage());
            populateFallbackQuestions();
        }
    }

    private void populateFallbackQuestions() {
        cachedQuestions.clear();
        cachedQuestions.add(new Question(1, "Mô hình truyền thông Multicast là gì?", "Gửi dữ liệu từ 1 máy đến 1 máy duy nhất (1-1)", "Gửi dữ liệu từ 1 máy đến tất cả các máy trong mạng LAN", "Gửi dữ liệu từ 1 máy đến một nhóm máy đã đăng ký nhận (1-Nhiều)", "Truyền dữ liệu qua sóng radio không dây", "C", "EASY"));
        cachedQuestions.add(new Question(2, "Địa chỉ IPv4 dành riêng cho mạng Multicast thuộc lớp mạng nào?", "Lớp A", "Lớp B", "Lớp C", "Lớp D", "D", "EASY"));
        cachedQuestions.add(new Question(3, "Dải địa chỉ IP Multicast của IPv4 nằm trong khoảng nào sau đây?", "10.0.0.0 – 10.255.255.255", "192.168.1.0 – 192.168.1.255", "224.0.0.0 – 239.255.255.255", "240.0.0.0 – 255.255.255.255", "C", "EASY"));
        cachedQuestions.add(new Question(4, "Trong Java, lớp nào có sẵn trong gói java.net được dùng chuyên biệt cho lập trình Multicast?", "java.net.Socket", "java.net.ServerSocket", "java.net.MulticastSocket", "java.net.DatagramChannelPool", "C", "EASY"));
        cachedQuestions.add(new Question(5, "Phương thức nào của lớp MulticastSocket dùng để đăng ký máy nhận gia nhập vào một nhóm?", "socket.connectGroup(address)", "socket.joinGroup(address)", "socket.subscribe(address)", "socket.openGroup(address)", "B", "EASY"));
        cachedQuestions.add(new Question(6, "Trong định tuyến Multicast, thuật toán RPF (Reverse Path Forwarding) nhằm mục đích chính gì?", "Chống hình thành vòng lặp gói tin (loop prevention)", "Tăng tốc độ mã hóa dữ liệu", "Đo khoảng cách cáp mạng giữa các router", "Chia đều băng thông mạng cho tất cả máy con", "A", "MEDIUM"));
        cachedQuestions.add(new Question(7, "Trong mô hình PIM Sparse Mode (PIM-SM), vai trò cốt lõi của Rendezvous Point (RP) là gì?", "Lưu trữ cơ sở dữ liệu MySQL của toàn mạng", "Đóng vai trò điểm hẹn chung để nguồn phát và bên nhận tìm thấy nhau ban đầu", "Là switch tổng quản lý toàn bộ địa chỉ MAC", "Tự động ngắt kết nối các máy tải quá nhiều dữ liệu", "B", "MEDIUM"));
        cachedQuestions.add(new Question(8, "Ký hiệu (*, G) và (S, G) trong bảng định tuyến Multicast biểu diễn hai loại cây phân phối nào?", "(*, G) là Shared Tree (gốc tại RP); (S, G) là Source Tree (gốc tại nguồn)", "(*, G) là Source Tree; (S, G) là Shared Tree", "(*, G) là mạng LAN; (S, G) là mạng Internet", "(*, G) là giao thức IGMP; (S, G) là giao thức PIM", "A", "MEDIUM"));
        cachedQuestions.add(new Question(9, "Do cơ chế ánh xạ 23 bit vào địa chỉ MAC Layer 2, có bao nhiêu địa chỉ IP Multicast bị trùng chung 1 địa chỉ MAC?", "8 địa chỉ", "16 địa chỉ", "32 địa chỉ", "64 địa chỉ", "C", "HARD"));
        cachedQuestions.add(new Question(10, "Router xác định kiểm tra RPF thành công (RPF Pass) đối với một gói tin Multicast khi nào?", "Khi gói tin đến từ interface mà bảng Unicast sẽ dùng để đi ngược về nguồn phát", "Khi gói tin có giá trị TTL bằng đúng 255", "Khi địa chỉ MAC của gói tin trùng khớp với Default Gateway", "Khi láng giềng PIM gửi gói tin có địa chỉ IP thấp nhất", "A", "HARD"));
        log.info("[QuestionCache] Đã nạp {} câu hỏi Multicast dự phòng lên RAM.", cachedQuestions.size());
    }

    /**
     * Lấy 1 câu hỏi ngẫu nhiên khác câu vừa sai (excludeId)
     */
    public Question getRandomQuestion(Integer excludeId) {
        if (cachedQuestions.isEmpty()) {
            return null;
        }

        if (cachedQuestions.size() == 1 || excludeId == null) {
            return cachedQuestions.get(ThreadLocalRandom.current().nextInt(cachedQuestions.size()));
        }

        List<Question> candidates = new ArrayList<>();
        for (Question q : cachedQuestions) {
            if (!Objects.equals(q.getId(), excludeId)) {
                candidates.add(q);
            }
        }

        if (candidates.isEmpty()) {
            return cachedQuestions.get(ThreadLocalRandom.current().nextInt(cachedQuestions.size()));
        }

        return candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
    }

    public Question getById(Integer id) {
        if (id == null) return null;
        for (Question q : cachedQuestions) {
            if (id.equals(q.getId())) return q;
        }
        return null;
    }

    public int getQuestionCount() {
        return cachedQuestions.size();
    }
}
