-- Mã người chơi ngẫu nhiên (UUID do trình duyệt tự sinh, lưu localStorage). Chỉ để gộp các ván của cùng một người
-- trên bảng xếp hạng; không hiển thị ở đâu, không gắn với danh tính ngoài đời. Ván cũ không có mã: mỗi ván tính là
-- một người.
ALTER TABLE game_result ADD COLUMN ma_nguoi_choi VARCHAR(64) NULL;
CREATE INDEX ix_game_result_player ON game_result (ma_nguoi_choi);
CREATE INDEX ix_game_result_period ON game_result (mode, player_character, day_number, finished_date);

-- Danh hiệu thời hạn: ba người đứng đầu bảng Ngày đầy đủ (mọi nhân vật, mọi ngày chơi) của một tuần hoặc một tháng.
-- Chốt lúc 00:00 thứ Hai và 00:00 ngày đầu tháng (game.rank.zone); hiện trong suốt kỳ kế tiếp.
CREATE TABLE leaderboard_award (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    period_kind    VARCHAR(8)   NOT NULL,
    period_start   DATE         NOT NULL,
    period_end     DATE         NOT NULL,
    rank_position  INT          NOT NULL,
    ma_nguoi_choi  VARCHAR(64)  NOT NULL,
    nickname       VARCHAR(64)  NOT NULL,
    ranking_score  BIGINT       NOT NULL,
    awarded_at     DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_leaderboard_award UNIQUE (period_kind, period_start, rank_position)
);
