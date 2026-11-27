import styles from "./AlertMeter.module.css";

interface AlertMeterProps {
  /** Độ cảnh giác, từ 0 đến 100. */
  score: number;
  /** Số việc đã chốt được tính; 0 thì chưa có gì để chấm. */
  basis: number;
}

interface Level {
  label: string;
  className: string;
}

/** Ba mức theo bản thiết kế: 0–33 thấp, 34–66 vừa, 67–100 cao. */
function levelOf(score: number): Level {
  if (score <= 33) {
    return { label: "Thấp", className: styles.low };
  }
  if (score <= 66) {
    return { label: "Vừa", className: styles.medium };
  }
  return { label: "Cao", className: styles.high };
}

export function AlertMeter({ score, basis }: AlertMeterProps) {
  const level = levelOf(score);
  if (basis === 0) {
    return (
      <div className={styles.meter}>
        <div className={styles.heading}>
          <span>Độ cảnh giác</span>
          <span>Chưa có</span>
        </div>
        <span className={styles.level}>Hiện sau khi bạn chốt việc đầu tiên.</span>
      </div>
    );
  }
  return (
    <div className={styles.meter}>
      <div className={styles.heading}>
        <span>Độ cảnh giác</span>
        <span>{score}/100</span>
      </div>
      <div
        className={styles.track}
        role="meter"
        aria-label="Độ cảnh giác"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={score}
        aria-valuetext={`${score} trên 100, mức ${level.label.toLowerCase()}`}
      >
        {score > 0 && <div className={`${styles.fill} ${level.className}`} style={{ width: `${score}%` }} />}
      </div>
      <span className={styles.level}>
        {level.label} · trung bình {basis} việc đã chốt
      </span>
    </div>
  );
}
