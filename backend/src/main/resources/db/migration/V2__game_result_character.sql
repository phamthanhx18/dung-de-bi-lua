-- Nhân vật của ván (khang, vy, han). Mỗi nhân vật một bảng xếp hạng riêng; ván cũ là của Khang.
ALTER TABLE game_result ADD COLUMN player_character VARCHAR(16) NOT NULL DEFAULT 'khang';
