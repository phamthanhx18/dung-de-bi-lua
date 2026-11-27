import { Icon } from "./Icon";
import styles from "./EvidenceCard.module.css";

const KIND_LABELS: Record<string, string> = {
  CALL: "Cuộc gọi xác minh",
  LOOKUP: "Kết quả tra cứu",
  ROOMMATE: "Bạn cùng phòng nói",
  WORLD: "Kiểm chứng ngoài đời",
  OBJECT: "Đọc tận nơi",
};

// Số tài khoản, mã dài và tên chủ tài khoản viết hoa: thứ người chơi cần so sánh để phá án.
const KEY_FACT = /(\d[\d .]{6,}\d|[A-Z]{2,}(?: [A-Z]{2,})+)/g;

/** Đoạn văn có làm nổi các dữ kiện quan trọng (số tài khoản, tên chủ tài khoản). */
export function KeyText({ text }: { text: string }) {
  return (
    <p className={styles.text}>
      {text.split(KEY_FACT).map((part, index) =>
        index % 2 === 1 ? (
          <strong key={index} className={styles.key}>
            {part}
          </strong>
        ) : (
          part
        ),
      )}
    </p>
  );
}

interface EvidenceCardProps {
  evidence: { kind: string; title: string; text: string; time?: string | null };
  onClose?: () => void;
}

/** Thẻ bằng chứng có khung: kết quả một lần kiểm chứng, chữ to và rõ. */
export function EvidenceCard({ evidence, onClose }: EvidenceCardProps) {
  return (
    <article className={styles.card} role="status">
      <header className={styles.header}>
        <Icon name="da-xac-minh" size={20} />
        <div className={styles.heading}>
          <span className={styles.caption}>
            {KIND_LABELS[evidence.kind] ?? "Bằng chứng"}
            {evidence.time ? ` · ${evidence.time}` : ""}
          </span>
          <h3>{evidence.title}</h3>
        </div>
        {onClose && (
          <button type="button" className={styles.close} onClick={onClose} aria-label="Đóng thẻ">
            <Icon name="dong" size={20} />
          </button>
        )}
      </header>
      <KeyText text={evidence.text} />
    </article>
  );
}
