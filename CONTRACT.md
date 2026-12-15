# CONTRACT — Giao thức REST API, WebSocket JSON, Bản đồ 35×35 & Database Schema

Mọi thay đổi về API, key JSON hoặc cột DB bắt buộc cập nhật vào file này trước khi sửa code Backend/Frontend.

---

## 1. REST API (Admin & Xuất Điểm danh)
Cấu hình mã PIN trong `application.properties`: `admin.pin=123456`. Sai PIN trả HTTP `401 Unauthorized`.

| Method & Endpoint | Xác thực | Request Body | Response JSON / File |
| :--- | :--- | :--- | :--- |
| `POST /api/admin/rooms` | Header `X-Admin-Pin` | `{"durationSec":420, "minGuards":9}` | `{"roomCode":"K7M9P2", "durationSec":420, "minGuards":9, "status":"WAITING"}` |
| `POST /api/admin/rooms/{roomCode}/start` | Header `X-Admin-Pin` | *(trống)* | `{"roomCode":"K7M9P2", "status":"PLAYING", "endTimeMs":1795400000000}` |
| `POST /api/admin/rooms/{roomCode}/end` | Header `X-Admin-Pin` | *(trống)* | `{"roomCode":"K7M9P2", "status":"FINISHED"}` |
| `GET /api/attendance/export?roomCode={code}&pin={pin}` | Query `pin` | *(trống)* | File `text/csv; charset=UTF-8`, mở đầu bằng **UTF-8 BOM (`\uFEFF`)**, tên file `attendance_{roomCode}.csv`. Gom nhóm `1 dòng / 1 student_id`. |

---

## 2. Giao thức WebSocket (`/ws/game`)
Client tự động chọn giao thức động:
```javascript
const protocol = window.location.protocol === 'https:' ? 'wss://' : 'ws://';
const ws = new WebSocket(protocol + window.location.host + '/ws/game');
```

### A. Client → Server
| Loại (`t`) | Giai đoạn | Định dạng JSON chính xác | Ghi chú |
| :--- | :--- | :--- | :--- |
| `PING` | GĐ 0+ | `{"t":"PING"}` | Gửi định kỳ mỗi **25 giây** chống Idle Timeout Cloudflare (~100s). |
| `ADMIN_SUB` | GĐ 4+ | `{"t":"ADMIN_SUB", "roomCode":"K7M9P2", "pin":"123456"}` | Trang Admin đăng ký nhận `LOBBY_UPDATE`, `PODIUM_UPDATE`, `MAZE_COLLAPSED`. |
| `JOIN` | GĐ 4+ | `{"t":"JOIN", "roomCode":"K7M9P2", "mssv":"2380600123", "name":"Nguyen Van A"}` | Server trim, `roomCode`/`mssv` viết hoa; kiểm tra phòng phải là `WAITING`, không trùng `mssv` online. |
| `MOVE` | GĐ 1+ | `{"t":"MOVE", "dx":0, "dy":-1}` | Chỉ hợp lệ khi `room == PLAYING`, `player == MOVING`, `Math.abs(dx)+Math.abs(dy) == 1`, cooldown `>= 120ms`. |
| `ANS` | GĐ 3+ | `{"t":"ANS", "opt":"A"}` | Giá trị `opt` thuộc `"A"`, `"B"`, `"C"`, `"D"`. Chỉ nhận khi `player == IN_TRIVIA`. |

### B. Server → Client
| Loại (`t`) | Phạm vi | Định dạng JSON chính xác | Ghi chú |
| :--- | :--- | :--- | :--- |
| `WELCOME` | Unicast | `{"t":"WELCOME", "id":"s1"}` | Gửi ngay khi `afterConnectionEstablished`. Client lưu `myId`. |
| `PONG` | Unicast | `{"t":"PONG"}` | Phản hồi cho `PING`. |
| `ACK` | Unicast | `{"t":"ACK", "echo":{...}}` | Dùng kiểm tra thông mạch GĐ 0. |
| `JOIN_OK` | Unicast | `{"t":"JOIN_OK", "roomCode":"K7M9P2", "minGuards":9, "durationSec":420}` | Client chuyển từ `#view-join` sang `#view-waiting`. |
| `JOIN_ERR` | Unicast | `{"t":"JOIN_ERR", "msg":"Phòng đã bắt đầu, không thể vào thêm!"}` | Hiển thị lỗi tại `#join-error`. |
| `LOBBY_UPDATE` | Phòng `WAITING` + Admin | `{"t":"LOBBY_UPDATE", "count":49, "players":[{"mssv":"2380600123","name":"Nguyen Van A"}]}` | Bắn mỗi khi có người vào hoặc rời Phòng chờ. |
| `GAME_START` | Toàn phòng + Admin | `{"t":"GAME_START", "w":35, "h":35, "grid":[[1,1,...]], "endTimeMs":1795400000000, "serverNowMs":1795399580000, "minGuards":9}` | Client chuyển đồng loạt từ `#view-waiting` sang `#view-game`. |
| `SNAP` | Phòng `PLAYING` (15Hz) | `{"t":"SNAP", "remMs":385000, "p":[["s1","Nguyen Van A",5,6,5,"MOVING",3]]}` | Mảng `p` mỗi phần tử: `[id, name, x, y, lives, status, clearedCount]`. |
| `TRIVIA` | Unicast | `{"t":"TRIVIA", "guardId":"10_3", "q":"Nội dung câu hỏi...", "opts":["Đáp án A","Đáp án B","Đáp án C","Đáp án D"]}` | **Tuyệt đối không chứa `correctOption`.** Client mở `#trivia-modal` và khóa phím/D-Pad. |
| `RES` | Unicast | `{"t":"RES", "ok":false, "guardId":"10_3", "lives":4, "x":5, "y":7, "status":"MOVING", "cleared":3}` | Nếu `ok=true` client thêm `guardId` vào `myClearedGuards`; nếu `status` là `ELIMINATED` client sang `#view-podium`. |
| `NOTICE` | Unicast | `{"t":"NOTICE", "msg":"Cần vượt qua ít nhất 9 lính canh (hiện có 4/9) mới mở được cổng thoát!"}` | Hiện toast cảnh báo trên màn hình game (VD: chạm Đích khi chưa đủ 9 câu). |
| `PODIUM_UPDATE` | Người `ESCAPED`, `ELIMINATED` + Admin | `{"t":"PODIUM_UPDATE", "remMs":210000, "collapsed":false, "winners":[{"rank":1,"mssv":"2380600123","name":"Nguyen Van A","timeMs":95420,"lives":5}]}` | Danh sách `winners` **CHỈ chứa `ESCAPED`**, sắp xếp `timeMs ASC, lives DESC, joinedAt ASC`. |
| `MAZE_COLLAPSED` | Toàn phòng + Admin | `{"t":"MAZE_COLLAPSED", "winners":[...]}` | Hết giờ hoặc Admin kết thúc sớm. Toàn bộ người chơi chuyển sang `#view-podium`. |

---

## 3. Đặc tả Bản đồ Cố định 35×35 (`MazeMap.java`)
- **Hằng số:** `WIDTH = 35`, `HEIGHT = 35`, `TILE_SIZE = 32` (`1120×1120px`), `MAP_SEED = 20261123L`.
- **Mã ô (`grid[y][x]`):** `0` = Đường đi, `1` = Tường (viền ngoài `x=0,34`, `y=0,34` toàn bộ là `1`), `2` = Lính canh (`guardId = x + "_" + y`), `3` = Đích `(33, 33)`.
- **Quy tắc sinh cố định (Deterministic):**
  1. Iterative DFS Backtracker trên tọa độ lẻ với `Random(20261123L)`.
  2. Đục phòng xuất phát `3×3` tại `(1..3, 1..3)` (`START_X = 1, START_Y = 1`) và phòng đích `3×3` tại `(31..33, 31..33)` với `grid[33][33] = 3`.
  3. Phá ngẫu nhiên ~18% tường ngăn giữa 2 ô đường đối diện bên trong `(2..32)` để tạo vòng lặp phân tán cho 49–50 người.
  4. Bố trí đúng **18 lính canh** (ngoài vùng xuất phát `x<=4 && y<=4`, không đè Đích, ưu tiên chốt cửa ngõ vùng Đích, rải đều 4 góc phần tư, khoảng cách Manhattan giữa 2 lính canh `>= 4`).
  5. Chạy **BFS kiểm chứng lúc khởi động**: 100% 18 lính canh và Đích `(33, 33)` phải đi tới được từ `(1, 1)`, sai thì ném `IllegalStateException`.

---

## 4. Lược đồ Cơ sở dữ liệu (MySQL / MariaDB — `maze_trivia_db`)
```sql
CREATE DATABASE IF NOT EXISTS maze_trivia_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE maze_trivia_db;

CREATE TABLE IF NOT EXISTS questions (
    id INT AUTO_INCREMENT PRIMARY KEY,
    content TEXT NOT NULL,
    opt_a VARCHAR(255) NOT NULL,
    opt_b VARCHAR(255) NOT NULL,
    opt_c VARCHAR(255) NOT NULL,
    opt_d VARCHAR(255) NOT NULL,
    correct_opt CHAR(1) NOT NULL COMMENT 'A, B, C hoặc D',
    difficulty VARCHAR(20) NOT NULL DEFAULT 'MEDIUM'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS match_results (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    room_code VARCHAR(10) NOT NULL,
    student_id VARCHAR(20) NOT NULL,
    player_name VARCHAR(50) NOT NULL,
    guards_cleared INT NOT NULL DEFAULT 0,
    lives_left INT NOT NULL DEFAULT 5,
    finish_time_ms BIGINT DEFAULT NULL,
    status ENUM('WAITING', 'PLAYING', 'ESCAPED', 'ELIMINATED', 'TIMED_OUT', 'DISCONNECTED') NOT NULL DEFAULT 'WAITING',
    joined_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at TIMESTAMP NULL DEFAULT NULL,
    INDEX idx_room_student (room_code, student_id),
    INDEX idx_room_status_time (room_code, status, finish_time_ms)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```

---

## 5. Ràng buộc Giao diện & Mobile UI (`style.css` / `ui.js`)
- **Chống zoom & bôi đen trên Mobile:** `body, canvas, .dpad-btn { touch-action: manipulation; user-select: none; -webkit-user-select: none; }`.
- **Virtual D-Pad:** Lưới `3×3`, nút `56×56px`, dùng sự kiện `pointerdown`, tự hiện khi `max-width: 900px` hoặc `pointer: coarse`.
- **Minimap Radar:** `150×150px` góc dưới trái, vẽ tường/đường/lính canh đỏ-xanh/đích vàng/mình xanh dương/bạn học tím mờ, có nút bật/tắt trên HUD.
- **Thông báo Bục trống khi hết giờ:** `"Mê cung đã sụp đổ — Chưa có ai thoát thành công!"`.