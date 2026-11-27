import styles from "./Hint.module.css";

interface HintProps {
  text: string;
  /** Bấm vào gợi ý: coi như đã đọc. */
  onDone: () => void;
  /** Tắt hẳn mọi gợi ý. */
  onSkipAll: () => void;
}

/** Một gợi ý cho người chơi mới; hiện một lần, bấm vào là tắt. */
export function Hint({ text, onDone, onSkipAll }: HintProps) {
  return (
    <div className={styles.hint} role="note" onClick={onDone}>
      <span className={styles.text}>{text}</span>
      <span className={styles.row}>
        <button type="button" className={styles.link} onClick={onDone}>
          Đã hiểu
        </button>
        <button
          type="button"
          className={styles.link}
          onClick={(event) => {
            event.stopPropagation();
            onSkipAll();
          }}
        >
          Bỏ qua hướng dẫn
        </button>
      </span>
    </div>
  );
}
