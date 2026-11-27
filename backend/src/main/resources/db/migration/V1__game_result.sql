-- Kết quả một ván đã kết thúc qua /api/game/end. Mỗi sessionId đúng một dòng; trình duyệt không bao giờ gửi điểm lên.
-- Không lưu địa chỉ IP hay thông tin cá nhân nào ngoài biệt danh người chơi tự đặt.
CREATE TABLE game_result (
    id                    BIGINT       NOT NULL AUTO_INCREMENT,
    session_id            VARCHAR(64)  NOT NULL,
    nickname              VARCHAR(64)  NOT NULL,
    mode                  VARCHAR(16)  NOT NULL,
    day_number            INT          NOT NULL,
    title                 VARCHAR(24)  NOT NULL,
    alertness             INT          NOT NULL,
    ranking_score         BIGINT       NOT NULL,
    situation_score       INT          NOT NULL,
    bonus_time            INT          NOT NULL,
    bonus_money           INT          NOT NULL,
    bonus_question        INT          NOT NULL,
    bonus_relationship    INT          NOT NULL,
    perfect_multiplier    DOUBLE       NOT NULL,
    difficulty_multiplier DOUBLE       NOT NULL,
    final_balance         BIGINT       NOT NULL,
    minutes_used          INT          NOT NULL,
    scam_count            INT          NOT NULL,
    -- Mã các cuộc là bản lừa trong ván, và các cuộc người chơi bị lừa mất tiền; cách nhau bằng dấu phẩy.
    scams_seen            VARCHAR(255) NOT NULL,
    scams_fallen          VARCHAR(255) NOT NULL,
    finished_at           DATETIME(6)  NOT NULL,
    -- Ngày kết thúc theo múi giờ game.rank.zone, dùng cho bảng "Hôm nay".
    finished_date         DATE         NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_game_result_session UNIQUE (session_id)
);

CREATE INDEX ix_game_result_board ON game_result (mode, day_number, ranking_score);
CREATE INDEX ix_game_result_today ON game_result (finished_date, mode, day_number);
