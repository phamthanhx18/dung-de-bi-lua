import type { ConversationView } from "@/lib/types";

import { Avatar } from "./Avatar";
import styles from "./ConversationRow.module.css";

interface ConversationRowProps {
  conversation: ConversationView;
  unread: boolean;
  /** Kẻ lừa, chỉ biết sau biên bản (lúc xem lại). */
  exposed?: boolean;
  /** Ảnh đại diện thật của kẻ lừa, chỉ có sau biên bản. */
  avatar?: string | null;
  /** Phần thời gian chờ còn lại (1 là vừa nhắn tới, 0 là hết hạn); null là không đếm. */
  countdown?: number | null;
  /** Còn dưới 15 phút tới hạn chờ. */
  dueSoon?: boolean;
  onOpen: () => void;
}

const RING_SIZE = 60;
const RING_STROKE = 4;
const RING_RADIUS = (RING_SIZE - RING_STROKE) / 2;
const RING_LENGTH = 2 * Math.PI * RING_RADIUS;

/** Một dòng trong danh sách cuộc trò chuyện. */
export function ConversationRow({
  conversation,
  unread,
  exposed,
  avatar,
  countdown = null,
  dueSoon = false,
  onOpen,
}: ConversationRowProps) {
  const last = conversation.messages[conversation.messages.length - 1];
  return (
    <button type="button" className={styles.row} onClick={onOpen}>
      <span className={styles.avatarWrap}>
        <Avatar name={conversation.sender} image={avatar ?? conversation.avatar} exposed={exposed} />
        {countdown !== null && (
          // Vòng đếm ngược quanh avatar: thời gian người gửi còn chờ câu trả lời. Giống nhau cho mọi người gửi.
          <svg
            className={`${styles.ring} ${dueSoon ? styles.ringSoon : ""}`}
            width={RING_SIZE}
            height={RING_SIZE}
            viewBox={`0 0 ${RING_SIZE} ${RING_SIZE}`}
            aria-hidden="true"
          >
            <circle className={styles.ringTrack} cx={RING_SIZE / 2} cy={RING_SIZE / 2} r={RING_RADIUS} strokeWidth={RING_STROKE} />
            <circle
              cx={RING_SIZE / 2}
              cy={RING_SIZE / 2}
              r={RING_RADIUS}
              strokeWidth={RING_STROKE}
              strokeDasharray={RING_LENGTH}
              strokeDashoffset={RING_LENGTH * (1 - countdown)}
              transform={`rotate(-90 ${RING_SIZE / 2} ${RING_SIZE / 2})`}
            />
          </svg>
        )}
      </span>
      <span className={styles.body}>
        <span className={styles.name}>
          <span className={styles.sender}>{conversation.sender}</span>
          {exposed && <span className={styles.scamTag}>Lừa đảo</span>}
        </span>
        <span className={unread ? styles.previewUnread : styles.preview}>
          {conversation.call === "RINGING" ? (
            "Đang gọi đến…"
          ) : (
            <>
              {last?.author === "PLAYER" && "Bạn: "}
              {last?.card ? "Đã gửi thông tin chuyển khoản" : last?.text}
            </>
          )}
        </span>
      </span>
      <span className={styles.side}>
        <time className={styles.time}>{last?.time ?? conversation.time}</time>
        {countdown !== null && conversation.deadline && (
          <span className={`${styles.deadline} ${dueSoon ? styles.deadlineSoon : ""}`}>tới {conversation.deadline}</span>
        )}
        {unread ? <span className={styles.dot} role="img" aria-label="Chưa đọc" /> : <span className={styles.noDot} />}
      </span>
    </button>
  );
}
