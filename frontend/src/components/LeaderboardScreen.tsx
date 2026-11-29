import { useEffect, useState } from "react";

import contest from "@/data/thi-dua.json";
import { api } from "@/lib/api";
import { artUrl, formatMoney } from "@/lib/format";
import type { Leaderboard, LeaderboardEntry, LeaderboardScope, ModeView } from "@/lib/types";

import { Button } from "./Button";
import styles from "./LeaderboardScreen.module.css";
import { FramedAvatar, RankBadge } from "./RankBadge";
import { CHARACTERS } from "./Screens";
import { Stamp } from "./Stamp";

/** Ngày đầy đủ có ba ngày tăng dần độ khó, mỗi ngày một bảng; Ngày rút gọn chỉ có một ngày. */
const DAYS = [1, 2, 3];

/** Tab nhân vật: "Tất cả" (mặc định, mỗi người một ván tốt nhất với bất kỳ nhân vật nào) rồi từng nhân vật. */
const CHARACTER_TABS = [{ code: "all", name: "Tất cả" }, ...CHARACTERS.map(({ code, name }) => ({ code, name }))];

const SCOPES: { code: LeaderboardScope; label: string }[] = [
  { code: "today", label: "Hôm nay" },
  { code: "week", label: "Tuần này" },
  { code: "month", label: "Tháng này" },
  { code: "all", label: "Mọi thời điểm" },
];

/** "Bạn chưa có điểm …" theo tab đang xem. */
const EMPTY_MINE: Record<LeaderboardScope, string> = {
  today: "Bạn chưa có điểm hôm nay.",
  week: "Bạn chưa có điểm trong tuần này.",
  month: "Bạn chưa có điểm trong tháng này.",
  all: "Bạn chưa có điểm nào ở bảng này.",
};

const EMPTY_BOARD: Record<LeaderboardScope, string> = {
  today: "Hôm nay chưa ai chơi xong bảng này. Bạn mở hàng nhé.",
  week: "Tuần này chưa ai chơi xong bảng này.",
  month: "Tháng này chưa ai chơi xong bảng này.",
  all: "Chưa có ai trên bảng.",
};

/** Tiền thưởng dự kiến theo hạng ở tab Tuần này / Tháng này (từ data/thi-dua.json, chỉ chế độ Ngày đầy đủ). */
function prizesFor(scope: LeaderboardScope, mode: string): Record<number, number> {
  const name = scope === "week" ? "Thi đua tuần" : scope === "month" ? "Thi đua tháng" : null;
  const board = name && mode === "full" ? contest.bang.find((item) => item.ten === name) : undefined;
  const prizes: Record<number, number> = {};
  board?.giai.forEach((prize) => {
    if (prize.tien_mat) {
      prizes[prize.hang] = prize.tien_mat;
    }
  });
  return prizes;
}

function portrait(character: string): string {
  return artUrl(`nhan-vat/128/${character}_binhthuong.png`);
}

/** Một dòng của bảng: ba dòng đầu có huy hiệu thay số thứ tự; dòng của người đang xem tô nổi, gắn nhãn "Bạn". */
function Row({ entry, prize }: { entry: LeaderboardEntry; prize?: number }) {
  const top = entry.rank <= 3;
  return (
    <li
      className={`${styles.row} ${top ? styles.top : ""} ${entry.mine ? styles.mine : ""}`}
      aria-current={entry.mine ? "true" : undefined}
    >
      <span className={styles.rank}>
        {top ? <RankBadge rank={entry.rank as 1 | 2 | 3} size={44} /> : entry.rank}
      </span>
      {entry.frame ? (
        <FramedAvatar image={portrait(entry.character)} name={entry.nickname} frame={entry.frame} size={top ? 48 : 40} />
      ) : (
        <Stamp image={entry.stamp} label={entry.titleLabel} ink={entry.title === "SCAMMED" ? "danger" : "primary"} size={top ? 52 : 44} />
      )}
      <span className={styles.who}>
        <span className={styles.nameLine}>
          <strong>{entry.nickname}</strong>
          {entry.mine && <span className={styles.you}>Bạn</span>}
          {entry.honor && <span className={styles.honor}>{entry.honor}</span>}
        </span>
        <span className={styles.caption}>
          {entry.titleLabel} · còn {formatMoney(entry.finalBalance)}
        </span>
      </span>
      <span className={styles.scoreBox}>
        <span className={styles.score}>{entry.rankingScore.toLocaleString("vi-VN")}</span>
        {prize ? <span className={styles.prize}>{formatMoney(prize)}</span> : null}
      </span>
    </li>
  );
}

/** Bảng xếp hạng mở từ trang chủ: mỗi người chơi một dòng, bốn khoảng thời gian, lọc theo nhân vật, chế độ, ngày. */
export function LeaderboardScreen({
  modes,
  mode: initialMode,
  onBack,
  onStart,
  onContest,
}: {
  modes: ModeView[] | null;
  mode: string;
  onBack: () => void;
  onStart: () => void;
  onContest: () => void;
}) {
  const [scope, setScope] = useState<LeaderboardScope>("month");
  const [mode, setMode] = useState(initialMode);
  const [day, setDay] = useState(1);
  const [character, setCharacter] = useState("all");
  const shownDay = mode === "full" ? day : 1;
  const [board, setBoard] = useState<Leaderboard | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let current = true;
    setBoard(null);
    setError(null);
    api
      .leaderboard(scope, mode, shownDay, character)
      .then((result) => current && setBoard(result))
      .catch((cause: unknown) => current && setError(cause instanceof Error ? cause.message : "Có lỗi xảy ra."));
    return () => {
      current = false;
    };
  }, [scope, mode, shownDay, character]);

  const me = board?.me ?? null;
  const prizes = prizesFor(scope, mode);
  const hasPrizes = Object.keys(prizes).length > 0;

  return (
    <section className={styles.card} aria-label="Bảng xếp hạng">
      <h1>Bảng xếp hạng</h1>

      <div className={`${styles.tabs} ${styles.wrap}`} role="tablist" aria-label="Khoảng thời gian">
        {SCOPES.map((item) => (
          <button
            key={item.code}
            type="button"
            role="tab"
            aria-selected={item.code === scope}
            className={`${styles.tab} ${item.code === scope ? styles.tabActive : ""}`}
            onClick={() => setScope(item.code)}
          >
            {item.label}
          </button>
        ))}
      </div>

      <div className={styles.tabs} role="tablist" aria-label="Nhân vật">
        {CHARACTER_TABS.map((item) => (
          <button
            key={item.code}
            type="button"
            role="tab"
            aria-selected={item.code === character}
            className={`${styles.tab} ${styles.small} ${item.code === character ? styles.tabActive : ""}`}
            onClick={() => setCharacter(item.code)}
          >
            {item.name}
          </button>
        ))}
      </div>

      {modes && modes.length > 1 && (
        <div className={styles.tabs} role="tablist" aria-label="Chế độ chơi">
          {modes.map((item) => (
            <button
              key={item.code}
              type="button"
              role="tab"
              aria-selected={item.code === mode}
              className={`${styles.tab} ${styles.small} ${item.code === mode ? styles.tabActive : ""}`}
              onClick={() => setMode(item.code)}
            >
              {item.name}
            </button>
          ))}
        </div>
      )}

      {mode === "full" && (
        <div className={styles.tabs} role="tablist" aria-label="Ngày chơi">
          {DAYS.map((item) => (
            <button
              key={item}
              type="button"
              role="tab"
              aria-selected={item === day}
              className={`${styles.tab} ${styles.small} ${item === day ? styles.tabActive : ""}`}
              onClick={() => setDay(item)}
            >
              Ngày {item}
            </button>
          ))}
        </div>
      )}

      {hasPrizes && (
        <button type="button" className={styles.prizeNote} onClick={onContest}>
          Tiền thưởng {scope === "week" ? "tuần" : "tháng"} cho hạng 1–3:{" "}
          {[1, 2, 3].filter((rank) => prizes[rank]).map((rank) => formatMoney(prizes[rank])).join(" · ")}
          <span className={styles.caption}> Dự kiến, chưa áp dụng · xem chương trình thi đua</span>
        </button>
      )}

      {error && (
        <p className={styles.error} role="alert">
          {error}
        </p>
      )}
      {!error && !board && <p className={styles.muted}>Đang tải…</p>}
      {board && board.entries.length === 0 && <p className={styles.muted}>{EMPTY_BOARD[scope]}</p>}
      {board && board.entries.length > 0 && (
        <ol className={styles.list}>
          {board.entries.map((entry) => (
            <Row key={entry.rank} entry={entry} prize={prizes[entry.rank]} />
          ))}
        </ol>
      )}

      {/* Hạng của bạn: có điểm thì luôn ghim ở đáy khung (kể cả khi đã nằm trong danh sách); chưa có thì mời chơi. */}
      {board && me && (
        <div className={`${styles.row} ${styles.mine} ${styles.pinned}`} role="status">
          <span className={styles.you}>Bạn</span>
          <span className={styles.who}>
            <strong>{me.nickname}</strong>
            <span className={styles.caption}>
              Hạng {me.rank}/{me.players}
              {me.pointsToNext !== null && me.nextRank !== null
                ? ` · còn ${me.pointsToNext.toLocaleString("vi-VN")} điểm nữa để lên hạng ${me.nextRank}`
                : " · bạn đang dẫn đầu"}
            </span>
          </span>
          <span className={styles.score}>{me.rankingScore.toLocaleString("vi-VN")}</span>
        </div>
      )}
      {board && !me && (
        <div className={styles.noScore} role="status">
          <p>{EMPTY_MINE[scope]}</p>
          <Button onClick={onStart}>Bắt đầu</Button>
        </div>
      )}

      <Button variant="secondary" onClick={onContest}>
        Chương trình thi đua
      </Button>
      <Button variant="secondary" onClick={onBack}>
        Về trang chủ
      </Button>
    </section>
  );
}
