-- Luật chấm mới (điểm trên điểm tối đa, bảy nhãn): điểm cũ không so được với điểm mới, nên xóa trắng bảng xếp
-- hạng và danh hiệu thời hạn đã chốt. Ván bỏ dở (game_abandon) giữ nguyên.
DELETE FROM leaderboard_award;
DELETE FROM game_result;
