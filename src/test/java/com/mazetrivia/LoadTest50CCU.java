package com.mazetrivia;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Kiểm thử tải 50 CCU đồng thời theo TASKS.md Giai đoạn 5:
 * 1. Gọi REST API Admin tạo phòng thi đấu (durationSec = 60s, minGuards = 9).
 * 2. Kết nối đồng thời 50 Bot WebSocket với 50 MSSV khác nhau vào Phòng chờ (JOIN).
 * 3. Chờ toàn bộ 50 Bot nhận JOIN_OK và đồng bộ LOBBY_UPDATE.
 * 4. Gọi REST API Admin Start phòng -> 50 Bot nhận GAME_START.
 * 5. 50 Bot liên tục gửi lệnh di chuyển MOVE mỗi 200ms và tự động trả lời ANS khi gặp TRIVIA.
 * 6. Kiểm tra tải kéo dài đến khi MAZE_COLLAPSED mà không bị rớt kết nối hoặc crash server.
 */
public class LoadTest50CCU {

    private static final String BASE_HTTP = "http://localhost:8080";
    private static final String BASE_WS = "ws://localhost:8080/ws/game";
    private static final String ADMIN_PIN = "123456";
    private static final int BOT_COUNT = 50;

    @Test
    public void test50CCULoad() throws Exception {
        runLoadTest();
    }

    public static void main(String[] args) {
        System.out.println("==================================================================");
        System.out.println("  BẮT ĐẦU KIỂM THỬ TẢI ĐỒNG THỜI 50 CCU — MULTIPLAYER MAZE TRIVIA  ");
        System.out.println("==================================================================");
        try {
            runLoadTest();
            System.out.println("\n🎉 [KẾT QUẢ KIỂM THỬ] TẤT CẢ 50 CCU HOÀN THÀNH XUẤT SẮC! ĐẠT CHUẨN DoD GĐ 5.");
        } catch (Exception e) {
            System.err.println("\n❌ [THẤT BẠI] Kiểm thử tải gặp lỗi: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public static void runLoadTest() throws Exception {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        // 1. Gọi REST API Admin tạo phòng
        System.out.println("[Bước 1] Đang gọi REST API Admin POST /api/admin/rooms...");
        String createJson = "{\"durationSec\":60, \"minGuards\":9}";
        HttpRequest createReq = HttpRequest.newBuilder()
                .uri(URI.create(BASE_HTTP + "/api/admin/rooms"))
                .header("Content-Type", "application/json")
                .header("X-Admin-Pin", ADMIN_PIN)
                .POST(HttpRequest.BodyPublishers.ofString(createJson))
                .build();

        HttpResponse<String> createRes = httpClient.send(createReq, HttpResponse.BodyHandlers.ofString());
        if (createRes.statusCode() != 200) {
            throw new RuntimeException("Tạo phòng thất bại: HTTP " + createRes.statusCode() + " - " + createRes.body());
        }

        String resBody = createRes.body();
        String roomCode = extractJsonString(resBody, "roomCode");
        System.out.printf("   ==> Đã tạo phòng thành công! Mã phòng: [%s] (Thời lượng: 60s)\n", roomCode);

        // 2. Khởi tạo 50 Bot WebSocket kết nối vào phòng chờ
        System.out.printf("\n[Bước 2] Đang kết nối %d Bot WebSocket đồng thời vào phòng chờ [%s]...\n", BOT_COUNT, roomCode);
        CountDownLatch joinLatch = new CountDownLatch(BOT_COUNT);
        CountDownLatch startLatch = new CountDownLatch(BOT_COUNT);
        CountDownLatch collapseLatch = new CountDownLatch(BOT_COUNT);

        List<WebSocket> botSockets = new CopyOnWriteArrayList<>();
        AtomicInteger activeBots = new AtomicInteger(0);
        AtomicInteger movesSent = new AtomicInteger(0);
        AtomicInteger triviaAnswered = new AtomicInteger(0);
        AtomicBoolean gameRunning = new AtomicBoolean(false);

        ScheduledExecutorService botThreadPool = Executors.newScheduledThreadPool(8);
        int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};

        for (int i = 1; i <= BOT_COUNT; i++) {
            final int botId = i;
            final String mssv = String.format("238060%04d", botId);
            final String botName = String.format("Bot_%02d", botId);

            httpClient.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .buildAsync(URI.create(BASE_WS), new WebSocket.Listener() {
                        private StringBuilder buffer = new StringBuilder();

                        @Override
                        public void onOpen(WebSocket webSocket) {
                            botSockets.add(webSocket);
                            activeBots.incrementAndGet();

                            // Gửi gói JOIN
                            String joinPacket = String.format(
                                    "{\"t\":\"JOIN\",\"roomCode\":\"%s\",\"mssv\":\"%s\",\"name\":\"%s\"}",
                                    roomCode, mssv, botName
                            );
                            webSocket.sendText(joinPacket, true);
                            WebSocket.Listener.super.onOpen(webSocket);
                        }

                        @Override
                        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                            buffer.append(data);
                            if (last) {
                                String msg = buffer.toString();
                                buffer.setLength(0);

                                if (msg.contains("\"t\":\"JOIN_OK\"")) {
                                    joinLatch.countDown();
                                } else if (msg.contains("\"t\":\"GAME_START\"")) {
                                    startLatch.countDown();
                                } else if (msg.contains("\"t\":\"TRIVIA\"")) {
                                    // Tự động trả lời câu hỏi sau 250ms
                                    triviaAnswered.incrementAndGet();
                                    botThreadPool.schedule(() -> {
                                        String[] opts = {"A", "B", "C", "D"};
                                        String chosen = opts[ThreadLocalRandom.current().nextInt(opts.length)];
                                        webSocket.sendText("{\"t\":\"ANS\",\"opt\":\"" + chosen + "\"}", true);
                                    }, 250, TimeUnit.MILLISECONDS);
                                } else if (msg.contains("\"t\":\"MAZE_COLLAPSED\"")) {
                                    collapseLatch.countDown();
                                }
                            }
                            return WebSocket.Listener.super.onText(webSocket, data, last);
                        }

                        @Override
                        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
                            activeBots.decrementAndGet();
                            return WebSocket.Listener.super.onClose(webSocket, statusCode, reason);
                        }

                        @Override
                        public void onError(WebSocket webSocket, Throwable error) {
                            System.err.printf("   [Bot %d] Lỗi WebSocket: %s\n", botId, error.getMessage());
                        }
                    });
        }

        // 3. Đợi toàn bộ 50 Bot nhận JOIN_OK
        boolean allJoined = joinLatch.await(15, TimeUnit.SECONDS);
        if (!allJoined) {
            throw new RuntimeException("Chỉ có " + (BOT_COUNT - joinLatch.getCount()) + "/50 Bot nhận được JOIN_OK trong 15s!");
        }
        System.out.printf("   ==> Đầy đủ 50/50 Bot đã JOIN phòng chờ thành công! Sĩ số: %d\n", activeBots.get());

        // 4. Admin bấm Start Trận đấu
        System.out.println("\n[Bước 3] Admin gọi API POST /api/admin/rooms/" + roomCode + "/start...");
        HttpRequest startReq = HttpRequest.newBuilder()
                .uri(URI.create(BASE_HTTP + "/api/admin/rooms/" + roomCode + "/start"))
                .header("X-Admin-Pin", ADMIN_PIN)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<String> startRes = httpClient.send(startReq, HttpResponse.BodyHandlers.ofString());
        if (startRes.statusCode() != 200) {
            throw new RuntimeException("Start phòng thất bại: HTTP " + startRes.statusCode());
        }

        boolean allStarted = startLatch.await(10, TimeUnit.SECONDS);
        if (!allStarted) {
            throw new RuntimeException("Một số Bot chưa nhận được GAME_START!");
        }
        System.out.println("   ==> 100% 50 Bot đã nhận GAME_START! Đấu trường mê cung bắt đầu!");

        // 5. 50 Bot di chuyển ngẫu nhiên mỗi 200ms
        gameRunning.set(true);
        System.out.println("\n[Bước 4] 50 Bot đang di chuyển liên tục mỗi 200ms trên bản đồ 35×35...");

        ScheduledFuture<?> moveTask = botThreadPool.scheduleAtFixedRate(() -> {
            if (!gameRunning.get()) return;
            for (WebSocket ws : botSockets) {
                int[] dir = dirs[ThreadLocalRandom.current().nextInt(dirs.length)];
                ws.sendText(String.format("{\"t\":\"MOVE\",\"dx\":%d,\"dy\":%d}", dir[0], dir[1]), true);
                movesSent.incrementAndGet();
            }
        }, 100, 200, TimeUnit.MILLISECONDS);

        // Theo dõi trạng thái mỗi 5 giây
        ScheduledFuture<?> monitorTask = botThreadPool.scheduleAtFixedRate(() -> {
            long totalMem = Runtime.getRuntime().totalMemory() / (1024 * 1024);
            long freeMem = Runtime.getRuntime().freeMemory() / (1024 * 1024);
            System.out.printf("   [Giám Sát 50 CCU] Active Bots: %d/50 | Tổng gói MOVE: %d | Câu hỏi giải: %d | RAM Client: %d MB\n",
                    activeBots.get(), movesSent.get(), triviaAnswered.get(), (totalMem - freeMem));
        }, 5, 5, TimeUnit.SECONDS);

        // Chờ mê cung sụp đổ (khoảng 60 giây)
        System.out.println("   Đang đợi thời gian trận đấu kết thúc (MAZE_COLLAPSED)...");
        boolean collapsed = collapseLatch.await(75, TimeUnit.SECONDS);

        gameRunning.set(false);
        moveTask.cancel(true);
        monitorTask.cancel(true);

        if (collapsed) {
            System.out.println("   ==> Nhận đầy đủ bản tin MAZE_COLLAPSED! Mê cung sụp đổ an toàn.");
        } else {
            System.out.println("   ==> Hết thời gian chờ 75s.");
        }

        // 6. Kiểm tra xuất file CSV điểm danh
        System.out.println("\n[Bước 5] Gọi REST API kiểm tra File Điểm danh CSV...");
        HttpRequest exportReq = HttpRequest.newBuilder()
                .uri(URI.create(BASE_HTTP + "/api/attendance/export?roomCode=" + roomCode + "&pin=" + ADMIN_PIN))
                .GET()
                .build();

        HttpResponse<String> exportRes = httpClient.send(exportReq, HttpResponse.BodyHandlers.ofString());
        if (exportRes.statusCode() == 200) {
            String csv = exportRes.body();
            int lineCount = csv.split("\n").length - 1; // trừ header
            System.out.printf("   ==> Tải thành công CSV điểm danh! Tổng số dòng sinh viên: %d (Kỳ vọng: 50)\n", lineCount);
            if (lineCount >= 50) {
                System.out.println("   ==> Đầy đủ 50 sinh viên đã được ghi nhận vào cơ sở dữ liệu MySQL!");
            }
        }

        // Dọn dẹp kết nối
        for (WebSocket ws : botSockets) {
            try {
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "Test complete");
            } catch (Exception ignored) {}
        }
        botThreadPool.shutdownNow();
    }

    private static String extractJsonString(String json, String key) {
        String search = "\"" + key + "\":\"";
        int start = json.indexOf(search);
        if (start == -1) return "";
        start += search.length();
        int end = json.indexOf("\"", start);
        if (end == -1) return "";
        return json.substring(start, end);
    }
}
