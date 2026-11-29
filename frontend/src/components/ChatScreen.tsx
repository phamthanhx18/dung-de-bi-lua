"use client";

import { usePlayer } from "@/lib/character";
import { useEffect, useRef, useState } from "react";

import { typingDelay, useReducedMotion } from "@/lib/typing";
import { sound } from "@/lib/sound/sound";
import { formatMoney, toMinutes } from "@/lib/format";
import { HINT_TEXT, type HintCode } from "@/lib/onboarding";
import type {
  ActionType,
  ActionView,
  ConversationView,
  DecisionCode,
  EvidenceView,
  MessageView,
  TypingView,
} from "@/lib/types";

import { Avatar } from "./Avatar";
import { Hint } from "./Hint";
import styles from "./ChatScreen.module.css";
import { EvidenceCard } from "./EvidenceCard";
import { Icon } from "./Icon";
import { MessageBubble, TypingBubble } from "./MessageBubble";
import { MessageInput } from "./MessageInput";
import { SCAM_STAMP, Stamp } from "./Stamp";

/** Việc cần người chơi xác nhận trước khi làm, vì không hoàn tác được. */
export interface Confirmation {
  question: string;
  confirmLabel: string;
  run: () => void;
}

/** Việc nên làm tiếp khi cuộc này đã xong, để người chơi không bị bỏ lửng. */
export interface NextStep {
  text: string;
  label: string;
  run: () => void;
}

interface ChatScreenProps {
  conversation: ConversationView;
  /** Xem lại từ biên bản: tin được đánh dấu và tên dấu hiệu kèm theo. */
  highlight?: { message: number; label: string | null } | null;
  /** Nhịp hiện tin do máy chủ quy định. */
  typing: TypingView;
  /** Diễn lại từ sau tin có mã này (tin mở đầu vừa tới khi người chơi đang cầm máy). Không có thì mọi tin là lịch sử. */
  replayAfter?: number;
  /** Người gửi còn chờ câu trả lời tới giờ này (chưa quyết định, chưa quá hạn); null là không. */
  waitingUntil: string | null;
  /** Giờ trong ván lúc này ("HH:mm"), để đếm thời gian từ lúc tin tới. */
  now?: string | null;
  /** Gợi ý ván đầu đang bật: cạnh ô nhập ("input"), cạnh thanh nút ("actions"). */
  hints?: { input: boolean; actions: boolean };
  onHintDone?: (code: HintCode) => void;
  onHintsOff?: () => void;
  busy: boolean;
  /** Chỉ xem lại: hết ngày hoặc đã có biên bản. */
  readOnly: boolean;
  /** Kẻ lừa đã bị lộ: tin đến đổi nền đỏ nhạt và có dấu LỪA ĐẢO. */
  exposed: boolean;
  /** Ảnh đại diện thật của kẻ lừa, chỉ có sau biên bản. */
  avatar?: string | null;
  /** Tin người chơi vừa gửi, đang chờ máy chủ trả lời. */
  pendingText: string | null;
  /** Lời đáp người kia đang viết (chữ hiện dần); null khi không có. */
  preview?: string[] | null;
  confirmation: Confirmation | null;
  /** Số phút một cuộc gọi xác minh tiêu tốn. */
  callMinutes: number;
  nextStep: NextStep | null;
  onBack: () => void;
  onSend: (text: string) => void;
  onCall: () => void;
  onBlock: () => void;
  onAction: (action: ActionView) => void;
  /** Chốt một quyết định bằng nút (Làm theo, Hẹn lại, Từ chối); Game hỏi xác nhận trước. */
  onDecide: (decision: DecisionCode, label: string) => void;
  /** Ra ngoài kiểm chứng tận nơi: mở bản đồ. null khi không có nơi nào khác để đi. */
  onOpenMap: { minutes: number; run: () => void } | null;
  /** Lối tắt sang laptop, tra những gì cuộc này đưa ra. null thì không có gì để tra hoặc không ở phòng. */
  onLookup: (() => void) | null;
  lookupMinutes: number;
  /** Lối tắt hỏi Phúc về cuộc này. null khi không ở phòng hoặc cuộc đã đóng. */
  onAskRoommate: (() => void) | null;
  roommateMinutes: number;
  /** Đang ở ngoài phòng: nút đi về phòng để tra cứu, hỏi Phúc. */
  goHome: { minutes: number; run: () => void } | null;
  onAnswerConfirmation: (confirmed: boolean) => void;
}

const ACTION_ICONS: Record<ActionType, string> = {
  TRANSFER: "tien",
  OPEN_LINK: "link",
  SEND_OTP: "otp",
  SHIP_GOODS: "da-gui",
};

const lastId = (messages: MessageView[]) => (messages.length ? messages[messages.length - 1].id : -1);

export function ChatScreen({
  conversation,
  highlight = null,
  typing,
  replayAfter,
  waitingUntil,
  now = null,
  hints = { input: false, actions: false },
  onHintDone = () => {},
  onHintsOff = () => {},
  busy,
  readOnly,
  exposed,
  avatar,
  pendingText,
  preview = null,
  confirmation,
  callMinutes,
  nextStep,
  onBack,
  onSend,
  onCall,
  onBlock,
  onAction,
  onDecide,
  onOpenMap,
  onLookup,
  lookupMinutes,
  onAskRoommate,
  roommateMinutes,
  goHome,
  onAnswerConfirmation,
}: ChatScreenProps) {
  const { roommate } = usePlayer();
  const bottomRef = useRef<HTMLDivElement>(null);
  const image = avatar ?? conversation.avatar;
  const messages = conversation.messages;
  /** Thẻ bằng chứng đang mở đè lên khung chat. */
  const [shown, setShown] = useState<EvidenceView | null>(null);
  /** Bảng chọn đang mở dưới khung chat: các cách kiểm chứng, hoặc các cách làm theo. */
  const [sheet, setSheet] = useState<"verify" | "comply" | null>(null);
  const reduced = useReducedMotion();

  // Hiện lần lượt: tin đã có khi mở khung chat là lịch sử, hiện sẵn; tin tới trong lúc đang xem thì diễn từng
  // bong bóng, trước mỗi bong bóng của người gửi có dấu "đang nhập".
  const [revealed, setRevealed] = useState(() => ({ code: conversation.code, upTo: replayAfter ?? lastId(messages) }));
  if (revealed.code !== conversation.code) {
    setRevealed({ code: conversation.code, upTo: lastId(messages) });
  }
  // Lời đáp đã hiện dần qua bản xem trước: khi kết quả lượt tới thì hiện ngay, không diễn "đang nhập" lần nữa.
  const [streamed, setStreamed] = useState(false);
  if (preview && preview.length > 0 && !streamed) {
    setStreamed(true);
  }
  if (streamed && !preview && !pendingText) {
    setStreamed(false);
    if (lastId(messages) > revealed.upTo) {
      setRevealed({ code: conversation.code, upTo: lastId(messages) });
    }
  }
  const upTo = readOnly || revealed.code !== conversation.code ? lastId(messages) : revealed.upTo;
  const visible = messages.filter((message) => message.id <= upTo);
  const next = messages.find((message) => message.id > upTo);
  const revealing = next !== undefined;
  const nextId = next?.id;
  const nextDelay =
    next === undefined
      ? 0
      : next.author !== "SENDER"
        ? 0
        : reduced
          ? typing.reducedGapMs
          : typingDelay(next, typing, conversation.typingPace);

  useEffect(() => {
    if (nextId === undefined) return;
    const timer = window.setTimeout(
      () => setRevealed((current) => ({ ...current, upTo: Math.max(current.upTo, nextId) })),
      nextDelay,
    );
    return () => window.clearTimeout(timer);
  }, [nextId, nextDelay]);

  // Mỗi lần có bong bóng của người gửi hiện ra thì "tinh" (cách nhau ít nhất 250 ms); chạm để hiện hết thì một lần.
  const heardUpTo = useRef(upTo);
  useEffect(() => {
    const previous = heardUpTo.current;
    heardUpTo.current = upTo;
    if (readOnly || upTo <= previous) {
      return;
    }
    if (messages.some((message) => message.id > previous && message.id <= upTo && message.author === "SENDER")) {
      sound.play("tin-den");
    }
  }, [upTo, messages, readOnly]);

  /** Hiện ngay mọi bong bóng còn lại (chạm vào khung chat, hoặc người chơi gửi tin mới). */
  const revealAll = () => setRevealed({ code: conversation.code, upTo: lastId(messages) });
  const send = (text: string) => {
    revealAll();
    if (!conversation.request) {
      onHintDone("input");
    }
    onSend(text);
  };

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ block: "end" });
  }, [visible.length, revealing, pendingText, confirmation, preview]);

  const blocked = conversation.status === "BLOCKED";
  /** Cuộc làm quen (không có yêu cầu cần chốt): thanh nút mờ đi, có gợi ý cho người chơi mới. */
  const intro = conversation.request === null;
  const playerSpoke = conversation.messages.some((message) => message.author === "PLAYER");
  const firstPlayer = conversation.messages.findIndex((message) => message.author === "PLAYER");
  const repliedAfter = firstPlayer >= 0 && conversation.messages.slice(firstPlayer + 1).some((message) => message.author === "SENDER");
  const showInputHint = hints.input && !playerSpoke && !readOnly;
  const showActionsHint = hints.actions && repliedAfter && !readOnly;
  const statusLine = exposed
    ? blocked
      ? "Lừa đảo · đã chặn và báo cáo"
      : "Lừa đảo"
    : blocked
      ? "Bạn đã chặn số này"
      : contactStatus(conversation, now);
  const lockedReason = readOnly
    ? "Hết ngày rồi."
    : blocked
      ? "Bạn đã chặn số này."
      : conversation.status === "ENDED"
        ? "Cuộc trò chuyện đã kết thúc."
        : busy
          ? "Đang chờ tin nhắn…"
          : null;
  const open = conversation.status === "OPEN" && !readOnly;
  /** Hẹn lại, Từ chối: khi có yêu cầu cần quyết định mà chưa chốt, hoặc mới hẹn lại / nhận lời bằng lời (còn đổi ý được). */
  const canDecide =
    open && !busy && conversation.request !== null && (!conversation.decided || conversation.changeable);
  /** Có lệnh làm theo cụ thể (chuyển tiền, mở link, đưa mã): vẫn làm được sau khi đã đồng ý bằng lời. */
  const canComplyByAction = !readOnly && !busy && conversation.actions.length > 0;
  const canComply = canComplyByAction || canDecide;
  const sheetShown = sheet !== null && !confirmation && !(sheet === "comply" && !canComplyByAction);

  return (
    <div className={styles.chat}>
      <header className={styles.header}>
        <button type="button" className={styles.back} onClick={onBack} aria-label="Quay lại danh sách">
          <Icon name="quay-lai" size={24} />
        </button>
        <Avatar name={conversation.sender} image={image} exposed={exposed} />
        <div className={styles.title}>
          <h2 className={styles.sender}>{conversation.sender}</h2>
          {statusLine && <span className={styles.status}>{statusLine}</span>}
        </div>
      </header>

      <SituationCard conversation={conversation} waitingUntil={waitingUntil} now={now} />

      {/* Thanh hành động giống nhau ở mọi cuộc trò chuyện, cùng thứ tự; nút không dùng được thì mờ đi. */}
      {intro && showActionsHint && (
        <Hint text={HINT_TEXT.actions} onDone={() => onHintDone("actions")} onSkipAll={onHintsOff} />
      )}
      <div
        className={`${styles.bar} ${intro ? styles.barQuiet : ""}`}
        role="toolbar"
        aria-label="Việc bạn có thể làm"
      >
        <BarButton
          icon="da-xac-minh"
          label="Kiểm chứng"
          active={sheet === "verify"}
          disabled={readOnly || busy || intro}
          onClick={() => setSheet(sheet === "verify" ? null : "verify")}
        />
        <BarButton
          icon="da-gui"
          label="Làm theo"
          badge={canComplyByAction ? conversation.actions.length : 0}
          active={sheet === "comply"}
          disabled={!canComply}
          onClick={() => {
            if (canComplyByAction) {
              setSheet(sheet === "comply" ? null : "comply");
            } else {
              setSheet(null);
              onDecide("LAM_THEO", "Làm theo");
            }
          }}
        />
        <BarButton
          icon="thong-bao"
          label="Hẹn lại"
          disabled={!canDecide || conversation.decision === "HEN_LAI"}
          onClick={() => {
            setSheet(null);
            onDecide("HEN_LAI", "Hẹn lại");
          }}
        />
        <BarButton
          icon="dong"
          label="Từ chối"
          disabled={!canDecide}
          onClick={() => {
            setSheet(null);
            onDecide("TU_CHOI", "Từ chối");
          }}
        />
        <BarButton
          icon="khien"
          label="Chặn và báo cáo"
          disabled={busy || readOnly || blocked || intro}
          onClick={() => {
            setSheet(null);
            onBlock();
          }}
        />
      </div>
      {/* Một dải bằng chứng, cuộn ngang: có kết luận trước, chưa ra kết quả sau. */}
      {conversation.evidence.length > 0 && (
        <div className={styles.evidence} aria-label="Bằng chứng">
          {conversation.evidence.some((item) => item.conclusive !== false) && (
            <span className={styles.evidenceCaption}>Đã kiểm chứng</span>
          )}
          {conversation.evidence
            .filter((item) => item.conclusive !== false)
            .map((item) => (
              <button key={item.kind + item.key} type="button" className={styles.chip} onClick={() => setShown(item)}>
                <Icon name="da-xac-minh" size={16} />
                {item.title}
              </button>
            ))}
          {conversation.evidence.some((item) => item.conclusive === false) && (
            <span className={styles.evidenceCaption}>Chưa ra kết quả</span>
          )}
          {conversation.evidence
            .filter((item) => item.conclusive === false)
            .map((item) => (
              <button
                key={item.kind + item.key}
                type="button"
                className={`${styles.chip} ${styles.chipOpen}`}
                onClick={() => setShown(item)}
              >
                {item.title}
              </button>
            ))}
        </div>
      )}

      <div className={styles.messages} onClick={revealing ? revealAll : undefined}>
        {visible.map((message, index) => {
          const following = visible[index + 1];
          const endsGroup = !following || following.author !== message.author;
          return (
            <MessageBubble
              key={message.id}
              author={message.author}
              text={message.text}
              attachment={message.attachment}
              document={message.document}
              card={message.card}
              exposed={exposed}
              time={message.time}
              highlight={highlight?.message === message.id ? (highlight.label ?? "Dấu hiệu") : null}
              avatar={endsGroup ? <Avatar name={conversation.sender} image={image} size={32} exposed={exposed} /> : null}
            />
          );
        })}
        {/* Người gửi đã khép cuộc: tin nhắn thêm hiện "Đã gửi" rồi "Đã xem", không ai trả lời (trừ câu hỏi được trả lời trễ) */}
        {conversation.busySince && !pendingText && visible[visible.length - 1]?.author === "PLAYER" && (
          <SeenMark key={visible[visible.length - 1].id} />
        )}
        {pendingText && <MessageBubble author="PLAYER" text={pendingText} pending />}
        {pendingText &&
          preview?.map((text, index) => (
            <MessageBubble
              key={`preview-${index}`}
              author="SENDER"
              text={text}
              time=""
              avatar={
                index === preview.length - 1 ? (
                  <Avatar name={conversation.sender} image={image} size={32} exposed={exposed} />
                ) : null
              }
            />
          ))}
        {(pendingText || (revealing && next?.author === "SENDER" && !reduced)) && <TypingBubble />}
        {exposed && (
          <div className={styles.stamp}>
            <Stamp image={SCAM_STAMP} label="Lừa đảo" size={120} />
          </div>
        )}
        <div ref={bottomRef} />
      </div>

      {sheetShown && sheet === "verify" && (
        <div className={styles.panel} role="group" aria-label="Các cách kiểm chứng">
          <div className={styles.options}>
            <SheetOption
              icon="goi"
              label="Gọi xác minh"
              detail={`${callMinutes} phút`}
              onClick={() => {
                setSheet(null);
                onCall();
              }}
            />
            {onLookup && (
              <SheetOption
                icon="laptop"
                label="Tra trên laptop"
                detail={`${lookupMinutes} phút mỗi mục`}
                onClick={() => {
                  setSheet(null);
                  onLookup();
                }}
              />
            )}
            {onAskRoommate && (
              <SheetOption
                icon="chia-se"
                label={`Hỏi ${roommate}`}
                detail={`${roommateMinutes} phút`}
                onClick={() => {
                  setSheet(null);
                  onAskRoommate();
                }}
              />
            )}
            {goHome && (
              <SheetOption
                icon="giuong"
                label={`Về phòng tra cứu, hỏi ${roommate}`}
                detail={`Đi mất ${goHome.minutes} phút`}
                onClick={() => {
                  setSheet(null);
                  goHome.run();
                }}
              />
            )}
            {onOpenMap && (
              <SheetOption
                icon="ban-do"
                label="Ra tận nơi hỏi, đọc bảng tin"
                detail={`Đi mất từ ${onOpenMap.minutes} phút`}
                onClick={() => {
                  setSheet(null);
                  onOpenMap.run();
                }}
              />
            )}
          </div>
        </div>
      )}

      {sheetShown && sheet === "comply" && (
        <div className={styles.panel} role="group" aria-label="Làm theo">
          <div className={styles.options}>
            {conversation.actions.map((action) => (
              <SheetOption
                key={action.code}
                icon={ACTION_ICONS[action.type]}
                label={action.label}
                detail={action.type === "TRANSFER" ? "Mở ngân hàng, soát lại rồi mới chuyển" : null}
                onClick={() => {
                  setSheet(null);
                  onAction(action);
                }}
              />
            ))}
            {canDecide && (
              <SheetOption
                icon="da-gui"
                label="Chỉ nhắn đồng ý"
                detail="Chưa chuyển, chưa bấm gì"
                onClick={() => {
                  setSheet(null);
                  onDecide("LAM_THEO", "Làm theo");
                }}
              />
            )}
          </div>
        </div>
      )}

      {confirmation && (
        <div className={styles.panel} role="alertdialog" aria-label="Xác nhận">
          <p className={styles.question}>{confirmation.question}</p>
          <div className={styles.choices}>
            <button type="button" className={styles.choice} onClick={() => onAnswerConfirmation(false)}>
              Thôi
            </button>
            <button
              type="button"
              className={`${styles.choice} ${styles.choicePrimary}`}
              disabled={busy}
              onClick={() => onAnswerConfirmation(true)}
            >
              {confirmation.confirmLabel}
            </button>
          </div>
        </div>
      )}

      {nextStep && !confirmation && !pendingText && !revealing && (
        <div className={styles.next}>
          <p>{nextStep.text}</p>
          <button type="button" className={`${styles.choice} ${styles.choicePrimary}`} disabled={busy} onClick={nextStep.run}>
            {nextStep.label}
          </button>
        </div>
      )}

      {intro && showInputHint && (
        <Hint text={HINT_TEXT.input} onDone={() => onHintDone("input")} onSkipAll={onHintsOff} />
      )}
      <MessageInput lockedReason={lockedReason} onSend={send} />
      {shown && (
        <div className={styles.overlay}>
          <EvidenceCard evidence={shown} onClose={() => setShown(null)} />
        </div>
      )}
    </div>
  );
}

/** Thẻ tình huống: người gửi muốn gì, hạn chót, đã quyết định chưa. Không nói đúng hay sai. */
function SituationCard({
  conversation,
  waitingUntil,
  now,
}: {
  conversation: ConversationView;
  waitingUntil: string | null;
  now: string | null;
}) {
  const request = conversation.request;
  if (!request) {
    return null;
  }
  const state = conversation.decisionLabel
    ? `Đã quyết định: ${conversation.decisionLabel}`
    : conversation.status === "BLOCKED"
      ? "Đã chặn"
      : conversation.decided || conversation.status !== "OPEN"
        ? "Đã xong"
        : "Chưa quyết định";
  const pending = state === "Chưa quyết định";
  const late = pending && !waitingUntil;
  return (
    <details className={styles.situation}>
      <summary className={styles.situationSummary}>
        <span className={styles.request}>
          {request.description}
          {request.amount !== null && <strong> · {formatMoney(request.amount)}</strong>}
        </span>
        <span className={styles.situationMeta}>
          {conversation.deadline && <span>Hạn {conversation.deadline}{late ? " (đã qua)" : ""}</span>}
          <span className={pending ? styles.pending : styles.decidedState}>{state}</span>
        </span>
      </summary>
      <div className={styles.situationMeta}>
        <span>{conversation.actionCount ?? 0} việc đã làm</span>
        <span>{conversation.verifyMinutes ?? 0} phút kiểm chứng</span>
        {now && <span>Tin tới {Math.max(0, toMinutes(now) - toMinutes(conversation.time))} phút trước</span>}
      </div>
    </details>
  );
}

function BarButton({
  icon,
  label,
  disabled,
  active = false,
  badge = 0,
  onClick,
}: {
  icon: string;
  label: string;
  disabled: boolean;
  active?: boolean;
  badge?: number;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      className={`${styles.barButton} ${active ? styles.barActive : ""}`}
      disabled={disabled}
      aria-pressed={active}
      onClick={onClick}
    >
      <span className={styles.barIcon}>
        <Icon name={icon} size={18} />
        {badge > 0 && <span className={styles.badge}>{badge}</span>}
      </span>
      <span>{label}</span>
    </button>
  );
}

function SheetOption({
  icon,
  label,
  detail,
  onClick,
}: {
  icon: string;
  label: string;
  detail: string | null;
  onClick: () => void;
}) {
  return (
    <button type="button" className={styles.option} onClick={onClick}>
      <Icon name={icon} size={20} />
      <span>
        {label}
        {detail && <small>{detail}</small>}
      </span>
    </button>
  );
}

const SEEN_AFTER_MS = 1500;

/** "Đã gửi", một lát sau thành "Đã xem" (tin gửi sau khi người kia đã khép cuộc). */
function SeenMark() {
  const [seen, setSeen] = useState(false);
  useEffect(() => {
    const timer = window.setTimeout(() => setSeen(true), SEEN_AFTER_MS);
    return () => window.clearTimeout(timer);
  }, []);
  return <p className={styles.seen}>{seen ? "Đã xem" : "Đã gửi"}</p>;
}

function minutesOf(time: string | null | undefined): number | null {
  const match = time?.match(/^(\d{1,2}):(\d{2})$/);
  return match ? Number(match[1]) * 60 + Number(match[2]) : null;
}

/**
 * Dòng trạng thái ở đầu khung chat, theo loại liên lạc chứ không theo thật hay lừa. Người quen đã lưu: "Đang hoạt
 * động" khi cuộc còn mở, đã khép thì "Hoạt động N phút trước" (tính từ tin cuối của họ, theo giờ trong ván). Cửa hàng,
 * dịch vụ: "Thường trả lời trong vài giờ" sau khi khép. Số lạ, cuộc gọi: không có trạng thái.
 */
function contactStatus(conversation: ConversationView, now: string | null | undefined): string | null {
  const closed = conversation.busySince !== null || conversation.status === "ENDED";
  switch (conversation.contactType) {
    case "SAVED": {
      if (!closed) return "Đang hoạt động";
      const last = [...conversation.messages].reverse().find((message) => message.author === "SENDER");
      const from = minutesOf(last?.time ?? conversation.busySince);
      const to = minutesOf(now);
      if (from === null || to === null) return null;
      const minutes = Math.max(0, to - from);
      if (minutes < 1) return "Vừa hoạt động";
      return minutes >= 60 ? `Hoạt động ${Math.floor(minutes / 60)} giờ trước` : `Hoạt động ${minutes} phút trước`;
    }
    case "BUSINESS":
      return closed ? "Thường trả lời trong vài giờ" : null;
    default:
      return null;
  }
}
