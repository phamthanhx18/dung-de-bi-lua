import styles from "./DayClock.module.css";

interface DayClockProps {
  time: string | null;
  /** Thứ trong tuần của ngày đang chơi. */
  weekday?: string;
  /** Đồng hồ đang đứng (tạm dừng hoặc đang chờ máy chủ). */
  paused?: boolean;
}

/** Đồng hồ trong ngày của ván chơi. Chạy theo thời gian thật; backend là nguồn giờ duy nhất. */
export function DayClock({ time, paused, weekday = "" }: DayClockProps) {
  return (
    <time className={styles.clock} aria-label={time ? `Bây giờ là ${time}, ${weekday.toLowerCase()}` : undefined}>
      {time ?? "--:--"}
      {time && <span className={styles.weekday}>{paused ? "Đang dừng" : weekday}</span>}
    </time>
  );
}
