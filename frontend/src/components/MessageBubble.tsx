import { useEffect, useRef, type ReactNode } from "react";

import { artUrl, formatMoney } from "@/lib/format";
import type { MessageAuthor, PaymentCard } from "@/lib/types";

import styles from "./MessageBubble.module.css";
import { DocumentImage } from "./DocumentImage";

interface MessageBubbleProps {
  author: MessageAuthor;
  text: string;
  /** Giờ gửi; chỉ truyền cho tin cuối của một cụm tin liền nhau. */
  time?: string;
  /** Hình đính kèm trong art/export/, ví dụ ảnh giấy tờ người gửi đưa ra. */
  attachment?: string | null;
  /** Chữ điền lên ảnh giấy tờ. */
  document?: Record<string, string> | null;
  /** Avatar 32px bên trái tin đến; chỉ truyền cho tin cuối của một cụm. */
  avatar?: ReactNode;
  /** Tin của kẻ lừa đã bị lộ: nền đỏ nhạt. */
  exposed?: boolean;
  /** Tin của người chơi đang chờ máy chủ xác nhận. */
  pending?: boolean;
  /** Thẻ thông tin chuyển khoản người gửi đưa ra, thay cho chữ. */
  card?: PaymentCard | null;
  /** Xem lại từ biên bản: tên dấu hiệu kẻ lừa đã dùng ở tin này; tin được viền và cuộn tới. */
  highlight?: string | null;
}

/**
 * Một tin nhắn. Tin đến nằm trái trên nền phụ, tin đi nằm phải trên nền nhấn,
 * tin hệ thống (kết quả công cụ, giao dịch, tin báo mã) là dòng chữ mờ căn giữa.
 */
export function MessageBubble({
  author,
  text,
  time,
  attachment,
  document = null,
  avatar,
  exposed,
  pending,
  card,
  highlight = null,
}: MessageBubbleProps) {
  const mark = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (highlight) {
      mark.current?.scrollIntoView({ block: "center" });
    }
  }, [highlight]);
  if (author === "SYSTEM") {
    return <p className={styles.system}>{text}</p>;
  }
  const incoming = author === "SENDER";
  const bubbleClass = [styles.bubble, incoming ? styles.incoming : styles.outgoing, exposed && incoming && styles.exposed]
    .filter(Boolean)
    .join(" ");
  return (
    <div
      ref={mark}
      className={`${styles.line} ${incoming ? "" : styles.lineOutgoing} ${pending ? styles.pending : ""} ${highlight ? styles.highlighted : ""}`}
    >
      {incoming && <span className={styles.avatarSlot}>{avatar}</span>}
      <div className={`${styles.column} ${incoming ? "" : styles.columnOutgoing}`}>
        <div className={bubbleClass}>
          {attachment && <DocumentImage path={attachment} text={document} />}
          {card ? <PaymentCardBody card={card} /> : text}
        </div>
        {highlight && <span className={styles.signMark}>Dấu hiệu: {highlight}</span>}
        {time && <time className={styles.time}>{time}</time>}
      </div>
    </div>
  );
}

/** Ba chấm báo người kia đang soạn tin. */
export function TypingBubble() {
  return (
    <div className={styles.line} aria-label="Người kia đang soạn tin">
      <span className={styles.avatarSlot} />
      <div className={`${styles.bubble} ${styles.incoming} ${styles.typing}`}>
        <span />
        <span />
        <span />
      </div>
    </div>
  );
}

/**
 * Thẻ thông tin chuyển khoản: tách khỏi lời thoại để người chơi đọc rõ và soát lại.
 * Không có màu hay nhãn nào gợi ý tài khoản đúng hay sai.
 */
function PaymentCardBody({ card }: { card: PaymentCard }) {
  return (
    <div className={styles.card} aria-label="Thông tin chuyển khoản">
      <span className={styles.cardCaption}>Thông tin chuyển khoản</span>
      <dl className={styles.cardRows}>
        <dt>Số tài khoản</dt>
        <dd className={styles.cardNumber}>{card.accountNumber}</dd>
        <dt>Ngân hàng</dt>
        <dd>{card.bank}</dd>
        <dt>Chủ tài khoản</dt>
        <dd>{card.holder}</dd>
        {card.amount !== null && (
          <>
            <dt>Số tiền</dt>
            <dd>{formatMoney(card.amount)}</dd>
          </>
        )}
      </dl>
    </div>
  );
}
