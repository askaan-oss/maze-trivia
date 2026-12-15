package com.mazetrivia.engine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Bản đồ Mê cung Đấu Trường:
 * - Đục trống 4 phòng xuất phát 3x3 tại 4 góc:
 *   + Top-Left: (1..3, 1..3), điểm spawn (1, 1)
 *   + Top-Right: (31..33, 1..3), điểm spawn (33, 1 cho 35x35)
 *   + Bottom-Left: (1..3, 31..33), điểm spawn (1, 33 cho 35x35)
 *   + Bottom-Right: (31..33, 31..33), điểm spawn (33, 33 cho 35x35)
 * - Đục trống phòng trung tâm 3x3 tại (16..18, 16..18) và đặt ô Đích EXIT (mã 3) tại chính giữa (17, 17)
 * - Rải ngẫu nhiên 18 Người giữ chìa khóa (mã 2), loại trừ toàn bộ 4 vùng góc xuất phát và vùng trung tâm (15..19, 15..19)
 * - Chạy BFS từ cả 4 điểm xuất phát để đảm bảo 100% thông đường tới cả 18 chìa khóa và Đích (17, 17).
 */
@Component
public class MazeMap {

    private static final Logger log = LoggerFactory.getLogger(MazeMap.class);

    public static final int DEFAULT_WIDTH = 35;
    public static final int DEFAULT_HEIGHT = 35;
    public static final int TILE_SIZE = 32;
    public static final long MAP_SEED = 20261123L;

    public static final int START_X = 1;
    public static final int START_Y = 1;

    // Hằng số tương thích ngược cho bản đồ 35×35
    public static final int WIDTH = DEFAULT_WIDTH;
    public static final int HEIGHT = DEFAULT_HEIGHT;
    public static final int EXIT_X = 17;
    public static final int EXIT_Y = 17;

    // 4 Tọa độ Spawn cố định cho bản đồ 35×35
    public static final int SPAWN_TL_X = 1;
    public static final int SPAWN_TL_Y = 1;
    public static final int SPAWN_TR_X = 33;
    public static final int SPAWN_TR_Y = 1;
    public static final int SPAWN_BL_X = 1;
    public static final int SPAWN_BL_Y = 33;
    public static final int SPAWN_BR_X = 33;
    public static final int SPAWN_BR_Y = 33;

    public static final int TILE_PATH = 0;
    public static final int TILE_WALL = 1;
    public static final int TILE_GUARD = 2;
    public static final int TILE_EXIT = 3;
    public static final int TILE_CHEST = 4;
    public static final int TARGET_CHESTS = 8;

    private final int width;
    private final int height;
    private final int exitX;
    private final int exitY;
    private final int targetGuards;
    private final long seed;

    private final int[][] grid;
    private final List<int[]> guardPositions = new ArrayList<>();
    private final List<int[]> chestPositions = new ArrayList<>();

    /**
     * Constructor mặc định: Bản đồ chuẩn 35×35, Đích tại trung tâm (17, 17) và 18 lính canh
     */
    public MazeMap() {
        this(DEFAULT_WIDTH, DEFAULT_HEIGHT, 18, MAP_SEED);
    }

    /**
     * Constructor tùy biến theo kích thước và số lượng câu hỏi Admin cấu hình
     */
    public MazeMap(int width, int height, int targetGuards, long seed) {
        // Đảm bảo kích thước là số lẻ và tối thiểu 25
        int w = Math.max(25, width);
        if (w % 2 == 0) w += 1;
        int h = Math.max(25, height);
        if (h % 2 == 0) h += 1;

        this.width = w;
        this.height = h;

        // Vị trí Đích luôn nằm tại chính giữa tâm bản đồ
        this.exitX = w / 2;
        this.exitY = h / 2;

        this.targetGuards = Math.max(1, Math.min(targetGuards, 40));
        this.seed = seed;

        this.grid = new int[this.height][this.width];

        generateMap();
        verifyWithBfs();
    }

    private void generateMap() {
        Random random = new Random(seed);

        // 1. Khởi tạo toàn bộ ô là tường (1)
        for (int y = 0; y < height; y++) {
            Arrays.fill(grid[y], TILE_WALL);
        }

        // 2. Iterative DFS Backtracker trên tọa độ lẻ bắt đầu từ góc Top-Left (1, 1)
        List<int[]> stack = new ArrayList<>();
        grid[START_Y][START_X] = TILE_PATH;
        stack.add(new int[]{START_X, START_Y});

        int[][] dirs = {{0, -2}, {0, 2}, {-2, 0}, {2, 0}};

        while (!stack.isEmpty()) {
            int[] current = stack.get(stack.size() - 1);
            int cx = current[0];
            int cy = current[1];

            List<int[]> neighbors = new ArrayList<>();
            for (int[] d : dirs) {
                int nx = cx + d[0];
                int ny = cy + d[1];
                if (nx >= 1 && nx < width - 1 && ny >= 1 && ny < height - 1) {
                    if (grid[ny][nx] == TILE_WALL) {
                        neighbors.add(new int[]{nx, ny, d[0] / 2, d[1] / 2});
                    }
                }
            }

            if (!neighbors.isEmpty()) {
                int[] chosen = neighbors.get(random.nextInt(neighbors.size()));
                int nx = chosen[0];
                int ny = chosen[1];
                int wx = cx + chosen[2];
                int wy = cy + chosen[3];

                grid[wy][wx] = TILE_PATH;
                grid[ny][nx] = TILE_PATH;

                stack.add(new int[]{nx, ny});
            } else {
                stack.remove(stack.size() - 1);
            }
        }

        // 3. Đục trống 4 phòng xuất phát 3x3 tại 4 góc
        // Góc 1: Top-Left (1..3, 1..3)
        carveRoom(1, 3, 1, 3);

        // Góc 2: Top-Right (width-4..width-2, 1..3) -> 35x35 là (31..33, 1..3)
        carveRoom(width - 4, width - 2, 1, 3);

        // Góc 3: Bottom-Left (1..3, height-4..height-2) -> 35x35 là (1..3, 31..33)
        carveRoom(1, 3, height - 4, height - 2);

        // Góc 4: Bottom-Right (width-4..width-2, height-4..height-2) -> 35x35 là (31..33, 31..33)
        carveRoom(width - 4, width - 2, height - 4, height - 2);

        // 4. Đục trống phòng trung tâm 3x3 và đặt ô Đích EXIT (mã 3) tại chính giữa (17, 17 cho 35x35)
        carveRoom(exitX - 1, exitX + 1, exitY - 1, exitY + 1);
        grid[exitY][exitX] = TILE_EXIT;

        // 5. Phá ngẫu nhiên ~18% tường ngăn tạo vòng lặp
        List<int[]> candidateWalls = new ArrayList<>();
        for (int y = 2; y <= height - 3; y++) {
            for (int x = 2; x <= width - 3; x++) {
                if (grid[y][x] == TILE_WALL) {
                    boolean horiz = (grid[y][x - 1] != TILE_WALL && grid[y][x + 1] != TILE_WALL);
                    boolean vert = (grid[y - 1][x] != TILE_WALL && grid[y + 1][x] != TILE_WALL);
                    if (horiz ^ vert) {
                        candidateWalls.add(new int[]{x, y});
                    }
                }
            }
        }

        Collections.shuffle(candidateWalls, random);
        int removeCount = (int) Math.round(candidateWalls.size() * 0.18);
        for (int i = 0; i < removeCount && i < candidateWalls.size(); i++) {
            int[] wall = candidateWalls.get(i);
            grid[wall[1]][wall[0]] = TILE_PATH;
        }

        // Đảm bảo ô Đích tại tâm luôn là TILE_EXIT (3)
        grid[exitY][exitX] = TILE_EXIT;

        // 6. Bố trí 8 Rương Cổ Vật tại các ngõ cụt (mã 4)
        placeChests();

        // 7. Bố trí lính canh loại trừ 4 vùng góc xuất phát và vùng trung tâm
        placeGuards(random);
    }

    private void carveRoom(int minX, int maxX, int minY, int maxY) {
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                if (y >= 1 && y < height - 1 && x >= 1 && x < width - 1) {
                    grid[y][x] = TILE_PATH;
                }
            }
        }
    }

    /**
     * Bố trí 8 Rương Cổ Vật (mã 4) tại các ô ngõ cụt:
     * - Ô đường (mã 0) có đúng 3 mặt xung quanh là tường (1).
     * - Nằm ngoài 4 vùng góc xuất phát và vùng trung tâm (14..20, 14..20).
     * - Dùng seed cố định chọn 8 ngõ cụt cách nhau tối thiểu khoảng cách Manhattan >= 5.
     */
    private void placeChests() {
        chestPositions.clear();
        Random chestRandom = new Random(seed);

        List<int[]> deadEnds = new ArrayList<>();
        int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};

        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                if (grid[y][x] != TILE_PATH) continue;

                // Loại trừ 4 vùng góc xuất phát
                // Góc 1: Top-Left (1..3, 1..3)
                if (x <= 4 && y <= 4) continue;
                // Góc 2: Top-Right (31..33, 1..3)
                if (x >= width - 5 && y <= 4) continue;
                // Góc 3: Bottom-Left (1..3, 31..33)
                if (x <= 4 && y >= height - 5) continue;
                // Góc 4: Bottom-Right (31..33, 31..33)
                if (x >= width - 5 && y >= height - 5) continue;

                // Loại trừ vùng trung tâm (14..20, 14..20)
                if (x >= 14 && x <= 20 && y >= 14 && y <= 20) continue;
                if (x >= exitX - 3 && x <= exitX + 3 && y >= exitY - 3 && y <= exitY + 3) continue;

                int wallCount = 0;
                for (int[] d : dirs) {
                    int nx = x + d[0];
                    int ny = y + d[1];
                    if (nx >= 0 && nx < width && ny >= 0 && ny < height) {
                        if (grid[ny][nx] == TILE_WALL) {
                            wallCount++;
                        }
                    } else {
                        wallCount++;
                    }
                }

                if (wallCount == 3) {
                    deadEnds.add(new int[]{x, y});
                }
            }
        }

        Collections.shuffle(deadEnds, chestRandom);

        // Chọn tối đa TARGET_CHESTS (8) ô cách nhau tối thiểu Manhattan >= 5
        for (int[] de : deadEnds) {
            if (chestPositions.size() >= TARGET_CHESTS) break;
            boolean tooClose = false;
            for (int[] c : chestPositions) {
                if (Math.abs(de[0] - c[0]) + Math.abs(de[1] - c[1]) < 5) {
                    tooClose = true;
                    break;
                }
            }
            if (!tooClose) {
                chestPositions.add(de);
                grid[de[1]][de[0]] = TILE_CHEST;
            }
        }

        // Bổ sung dự phòng nếu chưa đủ 8 rương (giảm yêu cầu khoảng cách)
        if (chestPositions.size() < TARGET_CHESTS) {
            for (int[] de : deadEnds) {
                if (chestPositions.size() >= TARGET_CHESTS) break;
                boolean alreadyChosen = false;
                for (int[] c : chestPositions) {
                    if (c[0] == de[0] && c[1] == de[1]) {
                        alreadyChosen = true;
                        break;
                    }
                }
                if (!alreadyChosen) {
                    chestPositions.add(de);
                    grid[de[1]][de[0]] = TILE_CHEST;
                }
            }
        }

        log.info("MazeMap {}x{} bố trí thành công {} Rương Cổ Vật tại các ngõ cụt (Mục tiêu: {}).",
                width, height, chestPositions.size(), TARGET_CHESTS);
    }

    private void placeGuards(Random random) {
        guardPositions.clear();

        int midX = width / 2;
        int midY = height / 2;

        List<int[]> q1 = new ArrayList<>(); // Top-Left
        List<int[]> q2 = new ArrayList<>(); // Top-Right
        List<int[]> q3 = new ArrayList<>(); // Bottom-Left
        List<int[]> q4 = new ArrayList<>(); // Bottom-Right

        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                if (grid[y][x] != TILE_PATH) continue;

                // Loại trừ 4 vùng góc xuất phát
                // Góc 1: Top-Left (1..3, 1..3)
                if (x <= 4 && y <= 4) continue;
                // Góc 2: Top-Right (31..33, 1..3)
                if (x >= width - 5 && y <= 4) continue;
                // Góc 3: Bottom-Left (1..3, 31..33)
                if (x <= 4 && y >= height - 5) continue;
                // Góc 4: Bottom-Right (31..33, 31..33)
                if (x >= width - 5 && y >= height - 5) continue;

                // Loại trừ vùng trung tâm (15..19, 15..19 cho 35x35)
                if (x >= exitX - 2 && x <= exitX + 2 && y >= exitY - 2 && y <= exitY + 2) continue;

                if (x < midX && y < midY) q1.add(new int[]{x, y});
                else if (x >= midX && y < midY) q2.add(new int[]{x, y});
                else if (x < midX && y >= midY) q3.add(new int[]{x, y});
                else q4.add(new int[]{x, y});
            }
        }

        Collections.shuffle(q1, random);
        Collections.shuffle(q2, random);
        Collections.shuffle(q3, random);
        Collections.shuffle(q4, random);

        List<List<int[]>> quadrants = List.of(q1, q2, q3, q4);
        int qIdx = 0;
        int maxAttempts = 6000;
        int attempts = 0;

        while (guardPositions.size() < targetGuards && attempts++ < maxAttempts) {
            List<int[]> currentQ = quadrants.get(qIdx % 4);
            qIdx++;

            for (Iterator<int[]> it = currentQ.iterator(); it.hasNext(); ) {
                int[] candidate = it.next();
                int cx = candidate[0];
                int cy = candidate[1];

                boolean tooClose = false;
                for (int[] g : guardPositions) {
                    if (Math.abs(cx - g[0]) + Math.abs(cy - g[1]) < 4) {
                        tooClose = true;
                        break;
                    }
                }

                if (!tooClose) {
                    guardPositions.add(candidate);
                    grid[cy][cx] = TILE_GUARD;
                    it.remove();
                    break;
                }
            }
        }

        // Bổ sung nếu chưa đủ targetGuards (giảm khoảng cách xuống 3)
        if (guardPositions.size() < targetGuards) {
            List<int[]> allPaths = new ArrayList<>();
            for (int y = 1; y < height - 1; y++) {
                for (int x = 1; x < width - 1; x++) {
                    if (grid[y][x] == TILE_PATH) {
                        if (x <= 4 && y <= 4) continue;
                        if (x >= width - 5 && y <= 4) continue;
                        if (x <= 4 && y >= height - 5) continue;
                        if (x >= width - 5 && y >= height - 5) continue;
                        if (x >= exitX - 2 && x <= exitX + 2 && y >= exitY - 2 && y <= exitY + 2) continue;
                        allPaths.add(new int[]{x, y});
                    }
                }
            }
            Collections.shuffle(allPaths, random);
            for (int[] p : allPaths) {
                if (guardPositions.size() >= targetGuards) break;
                boolean tooClose = false;
                for (int[] g : guardPositions) {
                    if (Math.abs(p[0] - g[0]) + Math.abs(p[1] - g[1]) < 3) {
                        tooClose = true;
                        break;
                    }
                }
                if (!tooClose) {
                    guardPositions.add(p);
                    grid[p[1]][p[0]] = TILE_GUARD;
                }
            }
        }

        log.info("MazeMap {}x{} sinh thành công với {} Người giữ chìa khóa (Mục tiêu: {}).",
                width, height, guardPositions.size(), targetGuards);
    }

    private void verifyWithBfs() {
        int[][] spawns = getSpawnPoints();

        // Chạy BFS từ cả 4 điểm xuất phát để đảm bảo 100% thông đường tới cả 18 chìa khóa và Đích
        for (int i = 0; i < spawns.length; i++) {
            int sx = spawns[i][0];
            int sy = spawns[i][1];

            boolean[][] visited = new boolean[height][width];
            Queue<int[]> queue = new ArrayDeque<>();

            visited[sy][sx] = true;
            queue.add(new int[]{sx, sy});

            int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};

            while (!queue.isEmpty()) {
                int[] curr = queue.poll();
                int cx = curr[0];
                int cy = curr[1];

                for (int[] d : dirs) {
                    int nx = cx + d[0];
                    int ny = cy + d[1];
                    if (nx >= 0 && nx < width && ny >= 0 && ny < height) {
                        if (!visited[ny][nx] && grid[ny][nx] != TILE_WALL) {
                            visited[ny][nx] = true;
                            queue.add(new int[]{nx, ny});
                        }
                    }
                }
            }

            // 1. Kiểm tra tới được ô Đích tại trung tâm
            if (!visited[exitY][exitX]) {
                throw new IllegalStateException("LỖI KIỂM CHỨNG BẢN ĐỒ: Không tìm thấy đường từ góc xuất phát " + (i + 1) + " (" + sx + "," + sy + ") đến Đích trung tâm (" + exitX + "," + exitY + ")!");
            }

            // 2. Kiểm tra tới được tất cả lính canh
            for (int[] g : guardPositions) {
                if (!visited[g[1]][g[0]]) {
                    throw new IllegalStateException("LỖI KIỂM CHỨNG BẢN ĐỒ: Lính canh tại (" + g[0] + "," + g[1] + ") không thể tiếp cận từ góc xuất phát " + (i + 1) + " (" + sx + "," + sy + ")!");
                }
            }

            // 3. Kiểm tra tới được tất cả 8 Rương Cổ Vật (mã 4)
            for (int[] c : chestPositions) {
                if (!visited[c[1]][c[0]]) {
                    throw new IllegalStateException("LỖI KIỂM CHỨNG BẢN ĐỒ: Rương Cổ Vật tại (" + c[0] + "," + c[1] + ") không thể tiếp cận từ góc xuất phát " + (i + 1) + " (" + sx + "," + sy + ")!");
                }
            }
        }

        log.info("BFS Kiểm chứng bản đồ {}x{} thành công: Cả 4 điểm xuất phát đều thông đường 100% tới Đích trung tâm ({},{}) và {} lính canh và {} Rương Cổ Vật!",
                width, height, exitX, exitY, guardPositions.size(), chestPositions.size());
    }

    /**
     * Lấy danh sách 4 điểm xuất phát tại 4 góc bản đồ
     */
    public int[][] getSpawnPoints() {
        return new int[][]{
                {1, 1},                         // Top-Left: (1, 1)
                {width - 2, 1},                 // Top-Right: (33, 1 cho 35x35)
                {1, height - 2},                // Bottom-Left: (1, 33 cho 35x35)
                {width - 2, height - 2}         // Bottom-Right: (33, 33 cho 35x35)
        };
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getExitX() {
        return exitX;
    }

    public int getExitY() {
        return exitY;
    }

    public int getTargetGuards() {
        return targetGuards;
    }

    public int[][] getGrid() {
        return grid;
    }

    public List<int[]> getGuardPositions() {
        return Collections.unmodifiableList(guardPositions);
    }

    public List<int[]> getChestPositions() {
        return Collections.unmodifiableList(chestPositions);
    }

    public boolean isWalkable(int x, int y) {
        if (x < 0 || x >= width || y < 0 || y >= height) return false;
        return grid[y][x] != TILE_WALL;
    }

    public int getTile(int x, int y) {
        if (x < 0 || x >= width || y < 0 || y >= height) return TILE_WALL;
        return grid[y][x];
    }
}
