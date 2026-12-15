# PROJECT_CONTEXT — Multiplayer Maze Trivia (Điểm danh Lớp học)

## 1. Tổng quan & Thông số Đã chốt
- **Mục tiêu:** Web Game đấu trường mê cung trực tuyến kết hợp **điểm danh lớp học** cho **49–50+ sinh viên cùng lúc (CCU)**.
- **Luồng 4 Giao diện:**
  1. **Admin (`/admin.html`):** Xác thực PIN (`admin.pin`), tạo phòng lấy mã 6 ký tự + nút sao chép mã, xem trực tiếp sĩ số phòng chờ, bấm **Bắt đầu** đưa cả lớp vào game cùng lúc, theo dõi đồng hồ & Live Podium, nút Kết thúc sớm, và xuất CSV điểm danh theo `roomCode`.
  2. **Vào phòng (`/index.html` — `#view-join`):** Sinh viên nhập **Mã phòng**, **MSSV**, **Họ và Tên**. **KHÓA PHÒNG tuyệt đối** khi phòng không còn ở trạng thái `WAITING` (không cho vào muộn).
  3. **Phòng chờ (`#view-waiting`):** Hiển thị Mã phòng, sĩ số thực, danh sách người chờ và luật chơi 30 giây. Khi Admin bấm Bắt đầu, toàn bộ đồng loạt chuyển sang mê cung.
  4. **Game 35×35 (`#view-game`) & Bục nhận giải (`#view-podium`):**
     - Bản đồ cố định tất định **35×35** (`seed = 20261123L`, `1120×1120px`), phòng xuất phát `3×3` tại `(1,1)`, khu đích `3×3` tại `(33,33)`, phá ~18% tường tạo vòng lặp, **18 Lính canh cá nhân (Personal Guard)** rải đều 4 góc phần tư, tự kiểm chứng BFS lúc khởi động.
     - **Luật chơi:** `MAX_LIVES = 5`, `MIN_GUARDS_TO_ESCAPE = 9` (mặc định, Admin chỉnh được), `DEFAULT_DURATION_SEC = 420` (7 phút), `MOVE_COOLDOWN_MS = 120`, không va chạm giữa người chơi (No PvP Collision).
     - **Personal Guard:** Ai giải đúng cửa chỉ mở cho riêng người đó (`PlayerState.clearedGuards`). Trả lời sai trừ 1 mạng, đá văng về `(prevX, prevY)`, lần sau đụng lại cùng lính canh phải bốc câu hỏi ngẫu nhiên khác câu vừa sai.
     - **Live Podium:** Cả người về đích (`ESCAPED`) **VÀ** người hết 5 mạng (`ELIMINATED`) lập tức chuyển sang màn hình **Bục nhận giải trực tiếp** chờ hết giờ.
     - **Hết giờ (`MAZE_COLLAPSED`):** Toàn bộ người còn lại chuyển sang Bục giải (DB ghi `TIMED_OUT`).
     - **Quy tắc Bục nhận giải:** **CHỈ hiển thị người đã qua mê cung (`ESCAPED`)**, xếp hạng theo `finish_time_ms ASC`, `lives_left DESC`, `joined_at ASC`. Nếu không ai thoát kịp, hiển thị đúng câu: `"Mê cung đã sụp đổ — Chưa có ai thoát thành công!"`.

---

## 2. Môi trường & Tech Stack
- **Workflow bắt buộc:** AI Agent trên **VS Code** chỉ viết/sửa mã nguồn; người dùng tự **Build / Run / Debug** trên **Apache NetBeans 32**.
- **Runtime & Build:** JDK `27.0.1.1` (64-bit), Maven cấu hình `<java.version>21</java.version>` và `UTF-8` (`project.build.sourceEncoding=UTF-8`, `project.reporting.outputEncoding=UTF-8`).
- **Backend:** Spring Boot `3.4.x` (`spring-boot-starter-web`, `spring-boot-starter-websocket`, `spring-boot-starter-data-jpa`, `mysql-connector-j`).
- **Real-time:** Raw WebSocket (`TextWebSocketHandler`) tại `/ws/game` + Jackson JSON.
- **Database:** XAMPP MySQL/MariaDB, cổng `3306`, user `root`, password rỗng `""`, database `maze_trivia_db` (`utf8mb4_unicode_ci`).
- **Frontend:** HTML5 Canvas 2D + Vanilla JavaScript (ES6) + CSS3 tại `src/main/resources/static/` (chung cổng `8080`, hỗ trợ cả Laptop `WASD`/mũi tên và Mobile **Virtual D-Pad** + **Minimap Radar 150×150px**).
- **Public Network:** Cloudflare Quick Tunnel (`cloudflared tunnel --url http://localhost:8080`).

---

## 3. Nguyên tắc Vàng cho AI Agent (BẮT BUỘC TUÂN THỦ)
1. **CẤM CHẠY LỆNH BUILD/RUN TRÊN TERMINAL:** Tuyệt đối KHÔNG chạy `mvn`, `java`, `javac`, hay xóa thư mục `target/` trên terminal VS Code (gây xung đột khóa file Windows với NetBeans 32).
2. **BẢO TOÀN CẤU HÌNH IDE:** Không xóa hoặc sửa `nbactions.xml`. Không tự ý thêm dependency vào `pom.xml` khi chưa thông báo rõ.
3. **RANH GIỚI KIẾN TRÚC (ARCHITECTURAL BOUNDARIES):**
   - Package `engine/` (`RoomManager`, `GameRoom`, `GameLoopScheduler`, `MazeMap`, `PlayerState`) chạy **100% trên RAM**, tuyệt đối KHÔNG import hay gọi trực tiếp `repository/` (MySQL).
   - Truy vấn câu hỏi trong trận chỉ lấy từ `QuestionCacheService` (load 1 lần lên RAM lúc khởi động).
   - Ghi điểm danh MySQL bắt buộc qua `MatchResultService` dùng `@Async` (`INSERT` ngay lúc `JOIN`, `UPDATE` khi bắt đầu / kết thúc / `DISCONNECTED`).
   - Gói `TRIVIA` (`TriviaPromptDto`) gửi xuống Client tuyệt đối **KHÔNG** chứa trường `correctOption`.
   - **KHÔNG chặn kết nối theo IP** (cả lớp dùng chung Wi-Fi NAT); chỉ chặn trùng `student_id` đang ONLINE trong cùng 1 phòng.
   - Hiển thị tên/MSSV trên DOM HTML phải dùng `textContent` (chống XSS).
4. **CÔ LẬP PHẠM VI & CHỐNG ẢO GIÁC:**
   - Chỉ triển khai đúng **1 Giai đoạn** được giao trong `TASKS.md`. Không tự ý code trước giai đoạn sau.
   - Luôn đọc lại toàn bộ nội dung file trước khi chỉnh sửa.
   - Khi hoàn thành lượt làm việc, liệt kê danh sách file đã tạo/sửa và báo rõ có thay đổi `pom.xml` hay không.

---

## 4. Cấu trúc Thư mục Chuẩn
```text
maze-trivia/
├── pom.xml
├── PROJECT_CONTEXT.md
├── CONTRACT.md
├── TASKS.md
└── src/
    ├── main/
    │   ├── java/com/mazetrivia/
    │   │   ├── MazeTriviaApplication.java
    │   │   ├── config/
    │   │   │   ├── WebSocketConfig.java
    │   │   │   └── AsyncConfig.java
    │   │   ├── ws/
    │   │   │   ├── GameWebSocketHandler.java
    │   │   │   └── PacketCodec.java
    │   │   ├── engine/                          # 100% RAM, không gọi repository/
    │   │   │   ├── RoomManager.java             # ConcurrentHashMap<String, GameRoom>
    │   │   │   ├── GameRoom.java                # WAITING -> PLAYING -> FINISHED
    │   │   │   ├── RoomStatus.java              # WAITING, PLAYING, FINISHED
    │   │   │   ├── GameLoopScheduler.java       # 15Hz SNAP + tự động MAZE_COLLAPSED
    │   │   │   ├── MazeMap.java                 # Fixed Deterministic 35x35 (18 Guards, BFS)
    │   │   │   ├── PlayerState.java             # sessionId, roomCode, studentId, matchResultId, clearedGuards
    │   │   │   └── PlayerStatus.java            # WAITING, MOVING, IN_TRIVIA, ESCAPED, ELIMINATED, TIMED_OUT
    │   │   ├── dto/
    │   │   │   ├── InboundPacket.java
    │   │   │   ├── TriviaPromptDto.java         # Ẩn tuyệt đối correctOption
    │   │   │   ├── PodiumEntryDto.java          # Chỉ chứa người ESCAPED
    │   │   │   └── CreateRoomRequest.java
    │   │   ├── entity/
    │   │   │   ├── Question.java
    │   │   │   └── MatchResult.java
    │   │   ├── repository/
    │   │   │   ├── QuestionRepository.java
    │   │   │   └── MatchResultRepository.java
    │   │   ├── service/
    │   │   │   ├── QuestionCacheService.java    # Load câu hỏi lên RAM lúc khởi động
    │   │   │   └── MatchResultService.java      # @Async INSERT/UPDATE điểm danh & xuất CSV UTF-8 BOM
    │   │   └── controller/
    │   │       └── AdminRoomController.java     # Create/Start/End room & GET /api/attendance/export
    │   └── resources/
    │       ├── application.properties           # port 8080, XAMPP MySQL, admin.pin=123456
    │       ├── db/
    │       │   ├── schema.sql
    │       │   └── seed_questions.sql
    │       └── static/
    │           ├── admin.html
    │           ├── index.html
    │           ├── css/style.css
    │           └── js/
    │               ├── admin.js
    │               ├── main.js
    │               ├── network.js
    │               ├── renderer.js
    │               └── ui.js
    └── test/
        └── java/com/mazetrivia/
            └── LoadTest50CCU.java
```