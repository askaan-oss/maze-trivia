# TASKS — Checklist Triển khai 6 Giai đoạn (Multiplayer Maze Trivia)

> **Quy tắc làm việc cho AI Agent:**
> - Đọc `PROJECT_CONTEXT.md` và `CONTRACT.md` trước khi làm bất kỳ task nào.
> - Chỉ làm đúng **1 Giai đoạn** được yêu cầu. Không chạy `mvn`/`java` hay xóa `target/`.
> - Chỉ đánh dấu `[x]` sau khi người dùng đã Build/Run trên **NetBeans 32** và xác nhận đạt DoD.

---

## Giai đoạn 0: Khởi tạo & Thông mạch Hạ tầng
- [x] Cấu hình `pom.xml` với Spring Boot `3.4.x` (`web`, `websocket`, `data-jpa`, `mysql-connector-j`), `<java.version>21</java.version>` và `UTF-8`.
- [x] Cấu hình `src/main/resources/application.properties` (port `8080`, kết nối XAMPP `maze_trivia_db`, `spring.jpa.hibernate.ddl-auto=none`, `admin.pin=123456`).
- [x] Tạo `MazeTriviaApplication.java`, `config/WebSocketConfig.java`, `ws/PacketCodec.java`, `ws/GameWebSocketHandler.java` tại `/ws/game` (gửi `WELCOME`, phản hồi `PING` → `PONG`, gói khác trả `ACK`).
- [x] Tạo `src/main/resources/static/index.html` tối giản test kết nối WebSocket động (`ws`/`wss`), Heartbeat `PING` mỗi `25 giây` và nút gửi gói test.
- [x] **DoD GĐ 0 (NetBeans + Cloudflare):** Điện thoại 4G mở link `trycloudflare.com` nhận `WELCOME`, bấm test nhận `ACK`, để yên 25s tự động nhận `PONG` và giữ kết nối quá 2 phút không rớt.

---

## Giai đoạn 1: Core Engine & Bản đồ 35×35 (1 Người chơi)
- [x] Tạo `engine/MazeMap.java`: sinh bản đồ cố định tất định `35×35` (`seed = 20261123L`, phòng xuất phát `3×3`, phòng đích `3×3` tại `(33,33)`, ~18% vòng lặp, `18` Personal Guards, tự kiểm chứng BFS lúc khởi động).
- [x] Tạo `engine/PlayerStatus.java`, `engine/RoomStatus.java`, `engine/PlayerState.java`.
- [x] Tạo `engine/GameRoom.java` (tạm tạo sẵn 1 phòng dev mặc định ở trạng thái `PLAYING` cho GĐ 1–3 trước khi gắn Admin ở GĐ 4): gửi `GAME_START` khi kết nối, xử lý `MOVE` với kiểm tra `Math.abs(dx) + Math.abs(dy) == 1`, biên, tường, lưu `(prevX, prevY)`.
- [x] Tách Frontend: `css/style.css`, `js/network.js`, `js/renderer.js` (Canvas 35×35, Camera Follow, **Minimap Radar 150×150px**), `js/main.js` (bắt phím `WASD`/mũi tên + **Virtual D-Pad** `pointerdown` cho Mobile).
- [x] **DoD GĐ 1 (NetBeans + Laptop & Mobile):** 1 người đi lại mượt trên bản đồ `35×35` cả bằng phím và D-Pad, Camera Follow & Minimap khớp vị trí, không xuyên tường, không nhảy cóc quá 1 ô.

---

## Giai đoạn 2: Multi-Room Foundation & Đồng bộ 15Hz
- [x] Tạo `engine/RoomManager.java` quản lý `ConcurrentHashMap<String, GameRoom>` theo `roomCode`.
- [x] Nâng cấp `GameRoom.java` dùng `ConcurrentHashMap<String, PlayerState>` + `synchronized` cho mọi thao tác thay đổi trạng thái; xóa người chơi sạch sẽ trong `afterConnectionClosed`.
- [x] Tạo `engine/GameLoopScheduler.java` dùng `ScheduledExecutorService` chạy cố định **15Hz (`66ms/tick`)** broadcast gói `SNAP` (`remMs` + `[id, name, x, y, lives, status, clearedCount]`).
- [x] Tách vòng lặp `requestAnimationFrame()` (60 FPS) độc lập khỏi `ws.onmessage` trong `renderer.js`; vẽ tên rút gọn và trạng thái người chơi khác (kể cả trên Minimap).
- [x] **DoD GĐ 2 (NetBeans):** Mở 5 tab trình duyệt cùng lúc, di chuyển đồng bộ mượt mà; đóng 1 tab thì nhân vật đó biến mất ngay trên 4 tab còn lại.

---

## Giai đoạn 3: Personal Guard, 9 Câu Mở Đích & Live Podium Logic
- [x] Tạo `src/main/resources/db/schema.sql` và `seed_questions.sql` (30+ câu hỏi CNTT chuẩn `utf8mb4`). *(Người dùng tự import vào phpMyAdmin).*
- [x] Tạo `entity/Question.java`, `repository/QuestionRepository.java`, `service/QuestionCacheService.java` (load toàn bộ câu hỏi lên RAM lúc khởi động, hỗ trợ lấy câu ngẫu nhiên khác `lastWrongQuestionId`).
- [x] Tạo `dto/InboundPacket.java`, `dto/TriviaPromptDto.java` (ẩn tuyệt đối `correctOption`), `dto/PodiumEntryDto.java`.
- [x] Hoàn thiện logic va chạm ô `2` (Personal Guard `clearedGuards`), thẩm định `ANS`, đá văng `(prevX, prevY)`, trừ mạng, khóa cổng Đích `(33,33)` khi `cleared < minGuards` (gửi `NOTICE`), và chuyển ngay sang **Live Podium (`PODIUM_UPDATE`)** cho cả `ESCAPED` và `ELIMINATED`.
- [x] Tạo `js/ui.js`: thanh HUD (5 trái tim, `🛡️ X/9`, đồng hồ đếm ngược, sĩ số), Modal câu hỏi (khóa phím/D-Pad, chống double-click), Toast phản hồi, và giao diện Bục nhận giải (`#view-podium`, chỉ hiện `ESCAPED`).
- [x] **DoD GĐ 3 (NetBeans):** Tab A mở Guard thì Tab B vẫn bị chặn; chạm Đích khi dưới 9 câu bị từ chối; đủ 9 câu chạm Đích chuyển ngay sang Live Podium Hạng 1; Tab B sai 5 lần bị đá văng và chuyển ngay sang Live Podium (chế độ khán giả, không có tên trên Bục).

---

## Giai đoạn 4: Giao diện Admin, Phòng chờ, Sụp đổ Mê cung & Điểm danh CSV
- [x] Tạo `entity/MatchResult.java`, `repository/MatchResultRepository.java`, `config/AsyncConfig.java`, `service/MatchResultService.java` (`@Async` `INSERT` lúc `JOIN`, `UPDATE` khi Start / `ESCAPED` / `ELIMINATED` / `TIMED_OUT` / `DISCONNECTED`, xuất CSV kèm **UTF-8 BOM `\uFEFF`** gom 1 dòng / 1 MSSV).
- [x] Tạo `dto/CreateRoomRequest.java` và `controller/AdminRoomController.java` (xác thực `X-Admin-Pin`, tạo mã phòng 6 ký tự, Start phòng, Kết thúc sớm, Export CSV theo `roomCode`).
- [x] Kích hoạt đầy đủ vòng đời `WAITING → PLAYING → FINISHED` trong `GameRoom` & `GameLoopScheduler`:
  - `JOIN` chỉ nhận khi `WAITING` (khóa phòng tuyệt đối khi `PLAYING`/`FINISHED`), chặn trùng `student_id` online, không chặn IP.
  - Broadcast `LOBBY_UPDATE` cho Phòng chờ & Admin (`ADMIN_SUB`).
  - Admin Start → broadcast `GAME_START` cho cả lớp đồng loạt vào mê cung.
  - Hết giờ (`now >= endTimeMs`) hoặc Admin End → broadcast `MAZE_COLLAPSED`, cập nhật `TIMED_OUT`, chuyển tất cả sang Bục giải (nếu không ai thoát, hiện `"Mê cung đã sụp đổ — Chưa có ai thoát thành công!"`).
- [x] Xây dựng giao diện `/admin.html` + `js/admin.js` (đăng nhập PIN, tạo phòng, nút Sao chép mã phòng, xem sĩ số chờ, nút Bắt đầu, đồng hồ & Live Podium, nút Kết thúc sớm & Xuất CSV).
- [x] Hoàn thiện đủ 4 View trong `/index.html` (`#view-join` → `#view-waiting` → `#view-game` → `#view-podium`), hiển thị dữ liệu bằng `textContent`, thêm Banner mất kết nối.
- [x] **DoD GĐ 4 (NetBeans + XAMPP + Excel):** Admin tạo phòng và copy mã; 5 tab vào Phòng chờ hiện đúng sĩ số `5`; Admin bấm Start cả 5 tab vào game cùng lúc; Tab 6 vào muộn bị từ chối; tắt ngang 1 tab DB ghi `DISCONNECTED`; hết giờ mê cung sụp đổ chuyển hết sang Bục giải; file CSV tải về mở bằng Excel chuẩn tiếng Việt.

---

## Giai đoạn 5: Anti-Cheat nâng cao & Kiểm thử tải 50 CCU
- [x] Bổ sung Anti-Cheat trong `GameRoom`: Move Cooldown tối thiểu `120ms`, chặn tuyệt đối `MOVE`/`ANS` sai trạng thái phòng hoặc trạng thái người chơi.
- [x] Viết `src/test/java/com/mazetrivia/LoadTest50CCU.java` (và `src/main/java/com/mazetrivia/LoadTestRunner.java`): gọi REST API Admin tạo phòng → kết nối 50 bot WebSocket (50 MSSV khác nhau) vào Phòng chờ → gọi API Admin Start → 50 bot di chuyển ngẫu nhiên mỗi `200ms` cho đến khi `MAZE_COLLAPSED`.
- [x] **DoD GĐ 5 (NetBeans + Cloudflare + Task Manager):** 50 bot chạy liên tục qua Cloudflare Tunnel đến lúc mê cung sụp đổ không rớt kết nối, 0 lỗi `ConcurrentModificationException`, MySQL ghi đủ 50 bản ghi điểm danh đúng `room_code`, RAM Java dưới 1 GB.

---

## Giai đoạn 6: Nâng cấp Đồ họa & Giao diện "Cartographer's Ink (Bản đồ Thám hiểm & Mực Nét)"
- [x] Bảng màu & Typography Cartographer's Ink: `--bg-parchment: #F4EFE6`, `--bg-card: #FAF7F0`, `--bg-subtle: #EAE2D3`, `--ink-primary: #2B2623`, `--ink-secondary: #6E655F`, viền `--border-faint: #D6CCB8`, màu nhấn `#B91C1C`, `#2D6A4F`, `#B47B2B`, `#1D4ED8`.
- [x] Nhúng Google Fonts: `Merriweather` (tiêu đề/bục giải), `Be Vietnam Pro` (nội dung/nút bấm), `JetBrains Mono` (mã phòng/MSSV/đồng hồ).
- [x] Khung thẻ & Modal: viền `2px solid #2B2623`, viền lồng mảnh `outline: 1px solid #D6CCB8; outline-offset: -6px`, bóng đổ cứng `box-shadow: 5px 5px 0 rgba(43, 38, 35, 0.16)`.
- [x] Loại bỏ 100% Emoji: thay thế toàn bộ bằng inline SVG nét đơn (`stroke="currentColor"`, `stroke-width="2"`).
- [x] Đồ họa Canvas 35×35 & Minimap 150×150px:
  - Nền đường đi giấy ngà `#F4EFE6` với lưới tọa độ mảnh `#DFD6C5`.
  - Tường giả 2.5D mực sepia: mặt đỉnh `#3D3530` vân gạch chéo `#4E443E`, mặt đứng `#231E1B` và bóng đổ nhẹ.
  - Lính canh chưa mở: con dấu sáp đỏ son `#B91C1C`, viền kép ngà, `?` serif đậm; Lính canh đã mở: triện xanh rêu nhạt nét đứt `#2D6A4F` kèm dấu kiểm vector.
  - Cổng Đích `(17, 17)` tại trung tâm: ổ khóa vector nét đứt khi chưa đủ minGuards; hoa la bàn 4 cánh vàng đồng cổ `#B47B2B` xoay chậm liên tục theo thời gian thực khi đủ điều kiện.
  - Nhân vật: quân cờ xanh cobalt `#1D4ED8` viền ngà + lưu lịch sử 2 bước đi vẽ 2 cặp dấu chân mờ phía sau khi di chuyển.
  - Minimap Radar: nền `#FAF7F0`, viền đôi mực nâu `#2B2623`, đồng bộ các chấm vị trí.
- [x] **DoD GĐ 6 (Trình duyệt):** Reload `Ctrl + F5` hiển thị toàn bộ 4 giao diện và Canvas sắc nét, đồng bộ phong cách Cartographer's Ink, không có emoji nào xuất hiện.

---

## Nâng cấp Mở rộng: Spawn 4 Góc, Cánh cửa Đích Trung tâm & Tùy chỉnh Mê cung
- [x] Đục trống 4 phòng xuất phát 3×3 tại 4 góc: Top-Left `(1..3, 1..3)`, Top-Right `(31..33, 1..3)`, Bottom-Left `(1..3, 31..33)`, Bottom-Right `(31..33, 31..33)`.
- [x] Đục trống phòng trung tâm 3×3 tại `(16..18, 16..18)` và đặt ô Đích `TILE_EXIT` (mã 3) tại chính giữa `(17, 17)`.
- [x] Phân bố ngẫu nhiên 18 Người giữ chìa khóa loại trừ 4 góc xuất phát và vùng trung tâm `(15..19, 15..19)`; BFS từ cả 4 điểm xuất phát đảm bảo 100% thông đường tới 18 chìa khóa và Đích `(17, 17)`.
- [x] Trong `GameRoom`: chia đều người chơi theo vòng tròn `(index % 4)` vào 4 góc: `(1, 1)`, `(33, 1)`, `(1, 33)`, `(33, 33)` và kiểm tra điều kiện mở Đích tại `(17, 17)`.
- [x] Khắc phục cập nhật Live Podium khi người chơi về đích sớm (không bị xóa bảng vinh danh bởi chu kỳ SNAP 15Hz).
- [x] Hỗ trợ Admin tùy biến kích thước bản đồ (35×35, 45×45, 51×51) và số lượng câu hỏi lính canh trên map.
- [x] **DoD Kiểm thử tải 50 CCU:** 50 Bot WebSocket kết nối đồng thời, chia đều 4 góc, di chuyển liên tục (15.000 gói tin MOVE), trả lời câu hỏi lính canh, RAM ổn định dưới 100 MB, mê cung sụp đổ an toàn, ghi nhận đầy đủ 50 sinh viên vào MySQL và xuất file CSV điểm danh chuẩn xác 100%.
