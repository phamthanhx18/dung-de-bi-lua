-- Ván bị bỏ dở qua /api/game/abandon (Chơi lại từ đầu, Về trang chủ). Chỉ để xem người chơi có bỏ ván khó để chọn
-- ván dễ không; chưa dùng để chặn hay trừ điểm. Không lưu gì ngoài biệt danh người chơi tự đặt.
CREATE TABLE game_abandon (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    session_id       VARCHAR(64)  NOT NULL,
    nickname         VARCHAR(64)  NOT NULL,
    mode             VARCHAR(16)  NOT NULL,
    player_character VARCHAR(16)  NOT NULL,
    day_number       INT          NOT NULL,
    -- Giờ trong ván lúc bỏ (phút tính từ 00:00) và số tình huống đã tới.
    game_minute      INT          NOT NULL,
    situations_seen  INT          NOT NULL,
    abandoned_at     DATETIME(6)  NOT NULL,
    -- Ngày bỏ theo múi giờ game.rank.zone.
    abandoned_date   DATE         NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_game_abandon_session UNIQUE (session_id)
);

CREATE INDEX ix_game_abandon_nickname ON game_abandon (nickname, abandoned_date);
