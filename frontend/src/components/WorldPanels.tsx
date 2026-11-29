"use client";

import { type PointerEvent, type RefObject, useEffect, useRef, useState } from "react";

import { ObligationText, RoommateName, roommateArt, usePlayer } from "@/lib/character";
import { artUrl, formatMoney } from "@/lib/format";
import type { ActionView, ConversationView, ObjectView, PersonView, PlaceView } from "@/lib/types";

import { Avatar } from "./Avatar";
import { Button } from "./Button";
import { EvidenceCard } from "./EvidenceCard";
import { Icon } from "./Icon";
import { MessageInput } from "./MessageInput";
import type { Stick } from "./scene/WorldScene";
import styles from "./WorldPanels.module.css";

function CloseButton({ onClose }: { onClose: () => void }) {
  return (
    <button type="button" className={styles.close} onClick={onClose} aria-label="Đóng">
      <Icon name="dong" size={20} />
    </button>
  );
}

interface LaptopScreenProps {
  conversations: ConversationView[];
  minutes: number;
  busy: boolean;
  /** Lời nhắn của lượt vừa rồi, ví dụ chưa có số tài khoản nào để tra. */
  notice: string | null;
  onLookup: (conversation: string, lookup: string) => void;
  /** Cuộc trò chuyện người chơi đang xem trong máy: xếp lên đầu. */
  focus?: string | null;
  onClose: () => void;
}

/** Đưa cuộc đang xem lên đầu danh sách. */
function focusFirst(conversations: ConversationView[], focus: string | null | undefined) {
  return [...conversations].sort((a, b) => Number(b.code === focus) - Number(a.code === focus));
}

/**
 * Màn hình laptop trên bàn: tra cứu những thứ người gửi đã đưa ra (số tài khoản, đường link…).
 * Mục đã tra thì mở lại thẻ cũ, không tốn thêm thời gian.
 */
export function LaptopScreen({ conversations, minutes, busy, notice, onLookup, focus, onClose }: LaptopScreenProps) {
  const [chosen, setChosen] = useState<{ conversation: string; lookup: string } | null>(null);
  const searchable = focusFirst(conversations, focus).filter((conversation) => conversation.lookups.length > 0);
  const found = (conversation: ConversationView, lookup: string) =>
    conversation.evidence.find((item) => item.kind === "LOOKUP" && item.key === lookup);
  const chosenConversation = conversations.find((conversation) => conversation.code === chosen?.conversation);
  const result = chosen && chosenConversation ? found(chosenConversation, chosen.lookup) : undefined;

  return (
    <section className={styles.laptop} role="dialog" aria-label="Laptop">
      <header className={styles.bar}>
        <Icon name="laptop" size={24} />
        <h2>Tra cứu</h2>
        <span className={styles.cost}>Mỗi mục mới {minutes} phút</span>
        <CloseButton onClose={onClose} />
      </header>
      <div className={styles.page}>
        {result ? (
          <EvidenceCard evidence={result} onClose={() => setChosen(null)} />
        ) : (
          chosen && !busy && notice && <p className={styles.notice}>{notice}</p>
        )}
        {busy && chosen && !result && <p className={styles.caption}>Đang tra…</p>}
        {searchable.length === 0 && (
          <p className={styles.caption}>
            Chưa có gì để tra. Khi ai đó đưa số tài khoản, đường link hay tên công ty, bạn quay lại đây.
          </p>
        )}
        {searchable.map((conversation) => (
          <div key={conversation.code} className={styles.group}>
            <span className={styles.caption}>
              Về {conversation.sender}
              {conversation.code === focus && " · đang xem trong máy"}
            </span>
            {conversation.lookups.map((lookup) => {
              const done = found(conversation, lookup.code) !== undefined;
              return (
                <button
                  key={lookup.code}
                  type="button"
                  className={styles.choice}
                  disabled={busy}
                  onClick={() => {
                    setChosen({ conversation: conversation.code, lookup: lookup.code });
                    if (!done) {
                      onLookup(conversation.code, lookup.code);
                    }
                  }}
                >
                  <Icon name={done ? "da-xac-minh" : "da-xem"} size={20} />
                  <span className={styles.choiceLabel}>{lookup.label}</span>
                  {done && <span className={styles.done}>Đã tra</span>}
                </button>
              );
            })}
          </div>
        ))}
      </div>
    </section>
  );
}

interface RoommateBubbleProps {
  name: string;
  conversations: ConversationView[];
  minutes: number;
  busy: boolean;
  /** Cuộc vừa hỏi; câu trả lời hiện thành bong bóng thoại trên đầu Phúc trong cảnh. */
  asked: string | null;
  onAsk: (conversation: string) => void;
  /** Cuộc trò chuyện người chơi đang xem trong máy: xếp lên đầu. */
  focus?: string | null;
  onClose: () => void;
}

/** Lời Phúc cho cuộc đã hỏi (bằng chứng ROOMMATE), nếu đã có. */
export function roommateAnswer(conversation: ConversationView | undefined) {
  return conversation?.evidence.find((item) => item.kind === "ROOMMATE");
}

/**
 * Hỏi bạn cùng phòng (Phúc, Linh, chị My). Bảng này chỉ để chọn hỏi về ai; người đó trả lời bằng bong bóng thoại
 * trên đầu trong cảnh 3D, đoán theo kinh nghiệm nên không phải lúc nào cũng đúng.
 */
export function RoommateBubble({ name, conversations, minutes, busy, asked, onAsk, focus, onClose }: RoommateBubbleProps) {
  return (
    <section className={`${styles.laptop} ${styles.compact}`} role="dialog" aria-label={`Hỏi ${name}`}>
      <header className={styles.bar}>
        <Avatar name={name} image={`nguoi-nhan-tin/128/${roommateArt(usePlayer().code)}.png`} size={40} />
        <h2>Hỏi {name}</h2>
        <span className={styles.cost}>Lần đầu {minutes} phút</span>
        <CloseButton onClose={onClose} />
      </header>
      <div className={styles.page}>
        {conversations.length === 0 && <p className={styles.caption}>Chưa có cuộc trò chuyện nào để hỏi.</p>}
        <div className={styles.group}>
          {focusFirst(conversations, focus).map((conversation) => {
            const done = roommateAnswer(conversation) !== undefined;
            return (
              <button
                key={conversation.code}
                type="button"
                className={`${styles.choice} ${asked === conversation.code ? styles.choiceActive : ""}`}
                disabled={busy}
                onClick={() => onAsk(conversation.code)}
              >
                <span className={styles.choiceLabel}>Hỏi về {conversation.sender}</span>
                {done && <span className={styles.done}>Đã hỏi</span>}
              </button>
            );
          })}
        </div>
        <span className={styles.caption}>Hỏi lại người đã hỏi thì {name} nhắc lại, không mất thêm thời gian.</span>
      </div>
    </section>
  );
}

interface TalkPanelProps {
  person: PersonView;
  busy: boolean;
  /** Câu người chơi vừa hỏi, đang chờ trả lời. */
  pendingText: string | null;
  onSay: (text: string) => void;
  /** Nhận hàng tận tay (chỉ khi person.receive là READY). */
  onReceive?: () => void;
  /** Từ chối nhận hàng (chỉ khi person.receive là READY). */
  onRefuse?: () => void;
  /** Rời đi: kết thúc cảnh gặp mặt. */
  onLeave?: () => void;
  onClose: () => void;
}

/**
 * Nói chuyện trực tiếp với một người ngoài đời: người chơi tự gõ câu hỏi. Hành động chốt (Nhận hàng, Từ chối nhận,
 * Rời đi) kết thúc cảnh ngay: người kia nói một câu kết rồi rời cảnh, bảng này đóng lại.
 */
export function TalkPanel({ person, busy, pendingText, onSay, onReceive, onRefuse, onLeave, onClose }: TalkPanelProps) {
  const bottom = useRef<HTMLDivElement>(null);
  useEffect(() => {
    bottom.current?.scrollIntoView({ block: "end" });
  }, [person.messages.length, pendingText]);

  if (!person.present) {
    return (
      <section className={styles.laptop} role="dialog" aria-label={person.name}>
        <header className={styles.bar}>
          <Icon name="chia-se" size={24} />
          <h2>{person.name}</h2>
          <CloseButton onClose={onClose} />
        </header>
        <div className={styles.page}>
          <p className={styles.say}>{person.note ?? "Không có ai ở đây."}</p>
          <p className={styles.caption}>Không gặp được thì bạn vẫn còn cách khác: gọi điện, tra cứu, hỏi <RoommateName />.</p>
        </div>
      </section>
    );
  }

  const questions = person.messages.filter((message) => message.author === "PLAYER");
  const lastQuestion = questions[questions.length - 1];
  /** Lời đáp cho câu hỏi gần nhất (nếu đã có): hiện cả ở đây, không chỉ ở bong bóng trong cảnh 3D. */
  const lastAnswer = pendingText
    ? undefined
    : person.messages.filter((message) => message.author !== "PLAYER" && (!lastQuestion || message.id > lastQuestion.id));
  const lockedReason = busy ? "Đang chờ trả lời…" : person.turnsLeft === 0 ? `${person.name} bận rồi.` : null;
  return (
    <section className={`${styles.laptop} ${styles.compact}`} role="dialog" aria-label={`Nói chuyện với ${person.name}`}>
      <header className={styles.bar}>
        {person.image && <img className={styles.portrait} src={artUrl(person.image)} alt="" />}
        <h2>{person.name}</h2>
        <span className={styles.cost}>Còn hỏi được {person.turnsLeft} câu</span>
        <CloseButton onClose={onClose} />
      </header>
      {/* Lời đáp hiện cả ở bong bóng thoại trong cảnh lẫn ở đây (máy không có WebGL vẫn đọc được). */}
      <div className={styles.page}>
        {person.messages.length === 0 && !pendingText ? null : (
          <>
            <p className={styles.mine}>{pendingText ?? lastQuestion?.text}</p>
            {lastAnswer?.map((message) => (
              <p key={message.id} className={styles.theirs}>
                {message.text}
              </p>
            ))}
          </>
        )}
        {person.messages.length > 0 && (
          <details className={styles.log}>
            <summary>Xem lại cuộc nói chuyện (đã hỏi {questions.length} câu)</summary>
            <div className={styles.lines}>
              {person.messages.map((message) => (
                <p key={message.id} className={message.author === "PLAYER" ? styles.mine : styles.theirs}>
                  {message.text}
                </p>
              ))}
              <div ref={bottom} />
            </div>
          </details>
        )}
      </div>
      <div className={styles.receive}>
        <div className={styles.closers}>
          {person.receive === "READY" && onReceive && (
            <Button disabled={busy} onClick={onReceive}>
              Nhận hàng
            </Button>
          )}
          {person.receive === "READY" && onRefuse && (
            <Button variant="secondary" disabled={busy} onClick={onRefuse}>
              Từ chối nhận
            </Button>
          )}
          {onLeave && (
            <Button variant="secondary" disabled={busy} onClick={onLeave}>
              Rời đi
            </Button>
          )}
        </div>
        {person.receive === "READY" && (
          <span className={styles.caption}>Nhận là coi như bạn làm theo tin nhắn của {person.name}; từ chối là từ chối đơn đó.</span>
        )}
      </div>
      <MessageInput lockedReason={lockedReason} placeholder={`Hỏi ${person.name}…`} onSend={onSay} />
    </section>
  );
}

/** Thẻ đọc một vật thể ngoài đời (bảng thông báo, áp phích). */
export function ObjectCard({ object, onClose }: { object: ObjectView; onClose: () => void }) {
  return (
    <section className={styles.read} role="dialog" aria-label={object.name}>
      <EvidenceCard evidence={{ kind: "OBJECT", title: object.name, text: object.text ?? "Đang đọc…" }} onClose={onClose} />
    </section>
  );
}

interface CounterTransfer {
  conversation: ConversationView;
  action: ActionView;
}

interface CounterPanelProps {
  place: string;
  transfers: CounterTransfer[];
  minutes: number;
  busy: boolean;
  onTransfer: (item: CounterTransfer) => void;
  onClose: () => void;
}

/**
 * Quầy giao dịch: chuyển khoản bằng phiếu thay vì bằng ứng dụng. Tiền đi y như chuyển trên máy, chỉ tốn thêm thời
 * gian xếp hàng; nhân viên hỏi lại một câu như nhau với mọi người nhận.
 */
export function CounterPanel({ place, transfers, minutes, busy, onTransfer, onClose }: CounterPanelProps) {
  const [confirming, setConfirming] = useState<string | null>(null);
  return (
    <section className={styles.map} role="dialog" aria-label="Quầy giao dịch">
      <header className={styles.bar}>
        <Icon name="tien" size={24} />
        <h2>Quầy giao dịch</h2>
        <CloseButton onClose={onClose} />
      </header>
      <div className={styles.mapBody}>
        <p className={styles.counterIntro}>
          {place}. Điền phiếu chuyển khoản, xếp hàng rồi đưa nhân viên: mỗi lần {minutes} phút. Chỉ chuyển được những
          lệnh người ta đã gửi trong tin nhắn.
        </p>
        {transfers.length === 0 ? (
          <p className={styles.counterIntro}>Chưa có lệnh chuyển khoản nào trong tin nhắn.</p>
        ) : (
          <ul className={styles.counterList}>
            {transfers.map((item) => {
              const key = `${item.conversation.code}:${item.action.code}`;
              const short = item.action.rentShortfall !== null;
              return (
                <li key={key} className={styles.counterItem}>
                  <span className={styles.counterText}>
                    <strong>{item.action.holder ?? item.action.label}</strong>
                    <span className={styles.counterAccount}>
                      {item.action.bank ?? "Ngân hàng"} · {item.action.accountNumber ?? ""}
                    </span>
                    <span>
                      {item.action.amount !== null ? formatMoney(item.action.amount) : ""} · theo tin của{" "}
                      {item.conversation.sender}
                    </span>
                    {short && (
                      <span className={styles.counterWarn}>
                        Chuyển xong sẽ thiếu {formatMoney(item.action.rentShortfall ?? 0)} <ObligationText />.
                      </span>
                    )}
                  </span>
                  {confirming === key ? (
                    <span className={styles.counterConfirm}>
                      <Button variant="secondary" disabled={busy} onClick={() => setConfirming(null)}>
                        Thôi
                      </Button>
                      <Button
                        disabled={busy}
                        onClick={() => {
                          setConfirming(null);
                          onTransfer(item);
                        }}
                      >
                        {short ? "Vẫn chuyển" : "Đưa phiếu"}
                      </Button>
                    </span>
                  ) : (
                    <Button variant="secondary" disabled={busy} onClick={() => setConfirming(key)}>
                      Điền phiếu · {minutes} phút
                    </Button>
                  )}
                </li>
              );
            })}
          </ul>
        )}
      </div>
    </section>
  );
}

/** Ba nơi trong xóm trọ; các nơi còn lại nằm ngoài đầu ngõ, đi xa hơn. */
const NEIGHBORHOOD = new Set(["PHONG", "SAN", "CONG"]);

interface QuickTravelMapProps {
  places: PlaceView[];
  busy: boolean;
  onGo: (place: string) => void;
  onClose: () => void;
}

/** Bản đồ đi nhanh: đi đâu cũng tốn thời gian trong ngày. */
export function QuickTravelMap({ places, busy, onGo, onClose }: QuickTravelMapProps) {
  const groups = [
    { title: "Xóm trọ", items: places.filter((place) => NEIGHBORHOOD.has(place.code)) },
    { title: "Ngoài đầu ngõ", items: places.filter((place) => !NEIGHBORHOOD.has(place.code)) },
  ].filter((group) => group.items.length > 0);
  return (
    <section className={styles.map} role="dialog" aria-label="Bản đồ">
      <header className={styles.bar}>
        <Icon name="ban-do" size={24} />
        <h2>Bản đồ</h2>
        <CloseButton onClose={onClose} />
      </header>
      <div className={styles.mapBody}>
        {groups.map((group) => (
          <div key={group.title}>
            <h3 className={styles.mapGroup}>{group.title}</h3>
            <ul className={styles.places}>
              {group.items.map((place) => (
                <li key={place.code} className={place.current ? styles.here : undefined}>
                  <Icon name={place.current ? "da-xac-minh" : "ban-do"} size={20} />
                  <div className={styles.placeText}>
                    <strong>{place.name}</strong>
                    <span className={styles.caption}>{place.current ? "Bạn đang ở đây" : place.description}</span>
                  </div>
                  {!place.current && (
                    <button type="button" className={styles.go} disabled={busy} onClick={() => onGo(place.code)}>
                      Đi · {place.minutes} phút
                    </button>
                  )}
                </li>
              ))}
            </ul>
          </div>
        ))}
      </div>
      <div className={styles.mapFooter}>
        <Button variant="secondary" onClick={onClose}>
          Ở lại đây
        </Button>
      </div>
    </section>
  );
}

const STICK_RADIUS = 40;

/** Cần gạt ảo cho màn hình cảm ứng: kéo để Khang đi. Chỉ hiện trên thiết bị chạm. */
export function VirtualJoystick({ stick }: { stick: RefObject<Stick> }) {
  const [knob, setKnob] = useState({ x: 0, y: 0 });

  function push(event: PointerEvent<HTMLDivElement>) {
    const box = event.currentTarget.getBoundingClientRect();
    let x = event.clientX - (box.left + box.width / 2);
    let y = event.clientY - (box.top + box.height / 2);
    const length = Math.hypot(x, y);
    if (length > STICK_RADIUS) {
      x = (x / length) * STICK_RADIUS;
      y = (y / length) * STICK_RADIUS;
    }
    setKnob({ x, y });
    stick.current.x = x / STICK_RADIUS;
    stick.current.y = -y / STICK_RADIUS;
  }

  function release() {
    setKnob({ x: 0, y: 0 });
    stick.current.x = 0;
    stick.current.y = 0;
  }

  return (
    <div
      className={styles.stick}
      aria-hidden
      onPointerDown={(event) => {
        event.currentTarget.setPointerCapture(event.pointerId);
        push(event);
      }}
      onPointerMove={(event) => {
        if (event.currentTarget.hasPointerCapture(event.pointerId)) {
          push(event);
        }
      }}
      onPointerUp={release}
      onPointerCancel={release}
    >
      <span className={styles.knob} style={{ transform: `translate(${knob.x}px, ${knob.y}px)` }} />
    </div>
  );
}
