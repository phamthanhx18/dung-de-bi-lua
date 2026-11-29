import styles from "./DayClock.module.css";

interface DayClockProps {
  time: string | null;
  /** Thứ trong tuần của ngày đang chơi. */
  weekday?: string;
  /** Đồng hồ đang đứng (tạm dừng hoặc đang chờ máy chủ). */
  paused?: boolean;
  /** Đang tua giờ (thời gian trôi): mỗi chữ số đổi thì lăn vào. */
  rolling?: boolean;
}

/** Đồng hồ trong ngày của ván chơi. Chạy theo thời gian thật; backend là nguồn giờ duy nhất. */
export function DayClock({ time, paused, weekday = "", rolling = false }: DayClockProps) {
  const text = time ?? "--:--";
  return (
    <time className={styles.clock} aria-label={time ? `Bây giờ là ${time}, ${weekday.toLowerCase()}` : undefined}>
      {rolling ? (
        <span className={styles.digits}>
          {/* key theo chữ số: số đổi thì phần tử dựng lại và chạy hiệu ứng lăn */}
          {text.split("").map((char, index) => (
            <span key={`${index}-${char}`} className={styles.roll}>
              {char}
            </span>
          ))}
        </span>
      ) : (
        text
      )}
      {time && <span className={styles.weekday}>{paused && !rolling ? "Đang dừng" : weekday}</span>}
    </time>
  );
}
