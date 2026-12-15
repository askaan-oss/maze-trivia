-- ===================================================================
-- Database Schema for Multiplayer Maze Trivia
-- ===================================================================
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
    student_id VARCHAR(50) NOT NULL,
    player_name VARCHAR(120) NOT NULL,
    guards_cleared INT NOT NULL DEFAULT 0,
    lives_left INT NOT NULL DEFAULT 5,
    finish_time_ms BIGINT DEFAULT NULL,
    status ENUM('WAITING', 'PLAYING', 'ESCAPED', 'ELIMINATED', 'TIMED_OUT', 'DISCONNECTED') NOT NULL DEFAULT 'WAITING',
    joined_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at TIMESTAMP NULL DEFAULT NULL,
    INDEX idx_room_student (room_code, student_id),
    INDEX idx_room_status_time (room_code, status, finish_time_ms)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
