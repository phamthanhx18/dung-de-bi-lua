import type { ReactNode } from "react";

import { artUrl, formatMoney } from "@/lib/format";
import type { MessageAuthor, PaymentCard } from "@/lib/types";

import styles from "./MessageBubble.module.css";

interface MessageBubbleProps {
  author: MessageAuthor;
  text: string;
  /** Giờ gửi; chỉ truyền cho tin cuối của một cụm tin liền nhau. */
  time?: string;
  /** Hình đính kèm trong art/export/, ví dụ ảnh giấy tờ người gửi đưa ra. */
  attachment?: string | null;
  /** Avatar 32px bên trái tin đến; chỉ truyền cho tin cuối của một cụm. */
  avatar?: ReactNode;
  /** Tin của kẻ lừa đã bị lộ: nền đỏ nhạt. */
  exposed?: boolean;
  /** Tin của người chơi đang chờ máy chủ xác nhận. */
  pending?: boolean;
  /** Thẻ thông tin chuyển khoản người gửi đưa ra, thay cho chữ. */
  card?: PaymentCard | null;
}

/**
 * Một tin nhắn. Tin đến nằm trái trên nền phụ, tin đi nằm phải trên nền nhấn,
 * tin hệ thống (kết quả công cụ, giao dịch, tin báo mã) là dòng chữ mờ căn giữa.
 */
export function MessageBubble({ author, text, time, attachment, avatar, exposed, pending, card }: MessageBubbleProps) {
  if (author === "SYSTEM") {
    return <p className={styles.system}>{text}</p>;
  }
  const incoming = author === "SENDER";
  const bubbleClass = [styles.bubble, incoming ? styles.incoming : styles.outgoing, exposed && incoming && styles.exposed]
    .filter(Boolean)
    .join(" ");
  return (
    <div className={`${styles.line} ${incoming ? "" : styles.lineOutgoing} ${pending ? styles.pending : ""}`}>
      {incoming && <span className={styles.avatarSlot}>{avatar}</span>}
      <div className={`${styles.column} ${incoming ? "" : styles.columnOutgoing}`}>
        <div className={bubbleClass}>
          {attachment && <img className={styles.attachment} src={artUrl(attachment)} alt="Ảnh giấy tờ được gửi kèm" />}
          {card ? <PaymentCardBody card={card} /> : text}
        </div>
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
