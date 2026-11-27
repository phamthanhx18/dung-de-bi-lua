import contest from "@/data/thi-dua.json";
import { formatMoney } from "@/lib/format";

import { Button } from "./Button";
import styles from "./ContestScreen.module.css";
import { RankBadge } from "./RankBadge";

interface Prize {
  hang: number;
  phan_thuong: string;
  /** Tiền thưởng dự kiến (đồng); bỏ trống nếu giải chỉ có hiện vật. */
  tien_mat?: number;
  ghi_chu?: string;
}

interface Board {
  ten: string;
  mo_ta: string;
  giai: Prize[];
}

const BOARDS = contest.bang as Board[];

/**
 * Trang "Chương trình thi đua": bản minh họa cho hướng phát triển, đọc từ src/data/thi-dua.json. Dải nhãn đầu trang
 * luôn hiện, không tắt được. Không có nút đăng ký, không thu thông tin, không đếm ngược.
 */
export function ContestScreen({ from = "home", onBack }: { from?: "home" | "leaderboard"; onBack: () => void }) {
  return (
    <section className={styles.card} aria-label="Chương trình thi đua">
      <p className={styles.banner} role="note">
        <strong>CHƯƠNG TRÌNH DỰ KIẾN · CHƯA ÁP DỤNG</strong> · Đây là bản minh họa cho hướng phát triển của game. Hiện
        chưa có phần thưởng ngoài đời nào được trao.
      </p>
      <h1>Chương trình thi đua</h1>
      <p>{contest.gioi_thieu}</p>
      {contest.nguon_tai_tro && <p className={styles.caption}>{contest.nguon_tai_tro}</p>}

      {BOARDS.map((board) => (
        <section key={board.ten} className={styles.board} aria-label={board.ten}>
          <h2>{board.ten}</h2>
          <p className={styles.caption}>{board.mo_ta}</p>
          <ol className={styles.prizes}>
            {board.giai.map((prize) => (
              <li key={prize.hang} className={styles.prize}>
                {prize.hang >= 1 && prize.hang <= 3 ? (
                  <RankBadge rank={prize.hang as 1 | 2 | 3} size={44} />
                ) : (
                  <span>{prize.hang}</span>
                )}
                <span className={styles.prizeText}>
                  {prize.tien_mat ? <strong className={styles.cash}>{formatMoney(prize.tien_mat)}</strong> : null}
                  <strong>{prize.phan_thuong}</strong>
                  {prize.ghi_chu && <span className={styles.caption}>{prize.ghi_chu}</span>}
                </span>
              </li>
            ))}
          </ol>
        </section>
      ))}

      <section className={styles.board} aria-label="Cách tham gia khi chương trình mở">
        <h2>Cách tham gia khi chương trình mở</h2>
        <ul className={styles.rules}>
          {contest.cach_tham_gia.map((line) => (
            <li key={line}>{line}</li>
          ))}
        </ul>
      </section>

      <Button variant="secondary" onClick={onBack}>
        {from === "home" ? "Về trang chủ" : "Quay lại bảng xếp hạng"}
      </Button>
    </section>
  );
}
