import { formatMoney, formatPoints, artUrl } from "@/lib/format";
import type {
  ConversationReport,
  LedgerLine,
  ReplayLine,
  Report,
  SignReport,
  SituationScore,
  TaskReport,
} from "@/lib/types";

import { Avatar } from "./Avatar";
import { Icon } from "./Icon";
import styles from "./ReportCard.module.css";
import { ShareCard } from "./ShareCard";
import { Stamp } from "./Stamp";

/** Mở lại cuộc trò chuyện ở chế độ chỉ đọc, đánh dấu một tin (vị trí khớp MessageView.id). */
export interface ReviewFocus {
  conversation: string;
  message: number | null;
  /** Tên dấu hiệu hiện cạnh tin được đánh dấu. */
  label: string | null;
}

interface ReportCardProps {
  report: Report;
  onRestart: () => void;
  /** Chơi lại đúng ngày này (cùng nhân vật, cùng chế độ), ván rút ngẫu nhiên mới. */
  onReplay?: () => void;
  /** Có ngày kế tiếp thì nút chính là "Sang ngày mới"; không thì chỉ còn về trang chủ. */
  onNextDay?: () => void;
  busy?: boolean;
  onReview: (focus?: ReviewFocus) => void;
}

/**
 * Biên bản cuối ngày: lúc này mới cho biết ai thật, ai lừa. Thứ tự: nhãn và điểm, việc bắt buộc, dòng thời gian các
 * cuộc trò chuyện, chuyện đã xảy ra, lần sau thử, dấu hiệu phát hiện.
 */
export function ReportCard({ report, onRestart, onReplay, onNextDay, busy, onReview }: ReportCardProps) {
  const reached = report.conversations.filter((conversation) => conversation.status !== "NOT_REACHED");
  const missed = report.conversations.filter((conversation) => conversation.status === "NOT_REACHED");
  const happened = report.consequences.filter((c) => c.happened);
  const scamCount = reached.filter((conversation) => conversation.scam).length;
  // Mục có sai sót (chưa được trọn điểm) lên đầu, điểm thấp nhất trước; còn lại giữ thứ tự giờ.
  const ordered = [...reached].sort((a, b) => {
    const fa = flagged(a) ? (a.grade?.points ?? 0) - 1000 : 0;
    const fb = flagged(b) ? (b.grade?.points ?? 0) - 1000 : 0;
    return fa - fb;
  });
  const flaggedCount = reached.filter(flagged).length;

  return (
    <article className={styles.card}>
      <header className={styles.header}>
        <h1>Biên bản cuối ngày</h1>
        <span className={styles.caption}>
          {report.nickname}
          {report.dayInfo ? ` · ${report.dayInfo.name} · ${report.dayInfo.weekday}` : ""}
        </span>
      </header>

      {report.endReason && (
        <p className={styles.ending} role="alert">
          <strong>Ngày kết thúc sớm.</strong> {report.endReason}
        </p>
      )}

      {/* 1. Nhãn, điểm trên điểm tối đa, lời nhận xét chính */}
      <section className={styles.title} aria-label="Kết quả của bạn">
        <Stamp image={report.stamp} label={report.titleLabel} ink={report.titleDanger ? "danger" : "primary"} />
        <span className={styles.gradeScore}>
          {report.grade.score.toLocaleString("vi-VN")}
          <span className={styles.gradeMax}>/{report.grade.maxScore.toLocaleString("vi-VN")} điểm</span>
        </span>
        {report.tease && <p className={styles.tease}>{report.tease}</p>}
        {report.seriousLine && <p className={styles.serious}>{report.seriousLine}</p>}
        <Standing report={report} />
      </section>

      <div className={styles.stats}>
        <div className={`${styles.stat} ${report.moneyLost > 0 ? styles.statDanger : ""}`}>
          <span>{report.moneyLost > 0 ? "Số tiền đã mất" : "Số tiền giữ được"}</span>
          <span className={styles.number}>{formatMoney(report.moneyLost > 0 ? report.moneyLost : report.balance)}</span>
        </div>
        <div className={styles.stat}>
          <span>Độ cảnh giác</span>
          <span className={styles.number}>{report.score}/100</span>
        </div>
      </div>

      {/* 2. Việc trong ngày: việc bắt buộc, xong / trễ / bỏ lỡ kèm giờ */}
      {report.tasks.length > 0 && (
        <section className={styles.section}>
          <h2>Việc trong ngày</h2>
          <ul className={styles.taskList}>
            {report.tasks.map((task) => (
              <TaskRow key={task.conversation} task={task} />
            ))}
          </ul>
        </section>
      )}

      {/* 3. Chuyện gì đã xảy ra: chỉ hậu quả thật đã kích hoạt; không có thì ẩn cả mục */}
      {(happened.length > 0 || report.happened.length > 0) && (
        <section className={styles.section}>
          <h2>Chuyện gì đã xảy ra</h2>
          {happened.map((c) => (
            <div key={c.code} className={styles.consequence}>
              <p>
                {c.at && <time>{c.at} · </time>}
                <strong>{c.text}</strong>
              </p>
              <p className={styles.caption}>{c.cause}</p>
              {c.hint && <p className={styles.caption}>{c.hint}</p>}
            </div>
          ))}
          {report.happened.length > 0 && (
            <ul className={styles.happened}>
              {report.happened.map((line) => (
                <li key={line}>{line}</li>
              ))}
            </ul>
          )}
        </section>
      )}

      {/* 4. Dấu hiệu phát hiện: chỉ thủ đoạn kẻ lừa đã thật sự dùng */}
      <section className={styles.section}>
        <h2>
          Dấu hiệu phát hiện {report.signsShown > 0 ? `${report.signsCaught}/${report.signsShown}` : ""}
        </h2>
        {report.signsShown > 0 ? (
          <>
            <div
              className={styles.dots}
              role="img"
              aria-label={`${report.signsCaught} trên ${report.signsShown} dấu hiệu`}
            >
              {Array.from({ length: report.signsShown }, (_, index) => (
                <span key={index} className={index < report.signsCaught ? styles.dotOn : styles.dotOff} />
              ))}
            </div>
            <p className={styles.caption}>
              Chỉ đếm thủ đoạn kẻ lừa đã thật sự dùng trong tin nhắn. Bắt được là bạn tự nêu ra, chất vấn, hoặc có bằng
              chứng kết luận vạch ra nó.
            </p>
          </>
        ) : (
          <p className={styles.muted}>Hôm nay kẻ lừa chưa kịp để lộ thủ đoạn nào trong tin nhắn.</p>
        )}
      </section>

      {/* 5. Lần sau thử: 2–3 việc làm được trong game */}
      {report.tips.length > 0 && (
        <section className={styles.section}>
          <h2>Lần sau thử</h2>
          <ol className={styles.tips}>
            {report.tips.map((tip) => (
              <li key={tip}>{tip}</li>
            ))}
          </ol>
        </section>
      )}

      {/* 6. Dòng thời gian hôm nay: cuối biên bản, mặc định thu gọn; mục có sai sót xếp lên đầu */}
      <details className={`${styles.section} ${styles.timeline}`}>
        <summary>
          <h2>Dòng thời gian hôm nay</h2>
          <span className={styles.caption}>
            {reached.length} cuộc trò chuyện · {scamCount} kẻ lừa · {flaggedCount} chỗ nên xem lại
          </span>
        </summary>
        {ordered.map((conversation) => (
          <ConversationItem key={conversation.code} conversation={conversation} onReview={onReview} />
        ))}
        {missed.length > 0 && (
          <p className={styles.muted}>
            Chưa kịp tới: {missed.map((conversation) => conversation.sender).join(", ")}.
          </p>
        )}
      </details>

      <ShareCard
        content={{
          stamp: report.stamp,
          titleLabel: report.titleLabel,
          victim: report.titleDanger,
          nickname: report.nickname,
          points: report.grade.rankingScore,
          tease: report.tease,
          honor: report.standing?.honor ?? null,
          frame: report.standing?.frame ?? null,
          portrait: artUrl(`nhan-vat/128/${report.player?.code ?? "khang"}_binhthuong.png`),
        }}
      />

      <div className={styles.buttons}>
        {onNextDay && report.nextDay ? (
          <button type="button" className={styles.primary} onClick={onNextDay} disabled={busy}>
            Sang ngày mới: {report.nextDay.name} ({report.nextDay.difficulty})
          </button>
        ) : (
          <button type="button" className={styles.primary} onClick={onRestart}>
            {report.mode === "full" && report.day >= 3 ? "Xong ba ngày, về trang chủ" : "Về trang chủ"}
          </button>
        )}
        {onReplay && (
          <button type="button" className={styles.secondary} onClick={onReplay} disabled={busy}>
            Chơi lại ngày này
          </button>
        )}
        {onNextDay && report.nextDay && (
          <button type="button" className={styles.secondary} onClick={onRestart}>
            Về trang chủ
          </button>
        )}
        <button type="button" className={styles.secondary} onClick={() => onReview()}>
          Xem lại hội thoại
        </button>
      </div>
    </article>
  );
}

const TASK_ICON: Record<TaskReport["status"], string> = { DONE: "da-gui", LATE: "dong-ho", MISSED: "canh-bao" };

function TaskRow({ task }: { task: TaskReport }) {
  const status =
    task.status === "DONE"
      ? `Xong${task.at ? ` lúc ${task.at}` : ""}`
      : task.status === "LATE"
        ? task.note ?? `Trễ hạn${task.at ? `: xong lúc ${task.at}` : ""}${task.deadline ? `, hạn ${task.deadline}` : ""}`
        : `Bỏ lỡ${task.deadline ? ` (hạn ${task.deadline})` : ""}`;
  return (
    <li className={`${styles.taskRow} ${task.status === "MISSED" ? styles.taskMissed : ""}`}>
      <Icon name={TASK_ICON[task.status]} size={20} />
      <span className={task.main ? styles.taskMain : undefined}>{task.text}</span>
      <span className={styles.caption}>{status}</span>
      <strong className={task.points < 0 ? styles.minus : undefined}>{formatPoints(task.points)}</strong>
    </li>
  );
}

/** Điểm xếp hạng và hạng: một dòng ngắn dưới lời nhận xét. */
function Standing({ report }: { report: Report }) {
  const standing = report.standing;
  const grade = report.grade;
  return (
    <p className={styles.standing} role="status">
      <strong>{grade.rankingScore.toLocaleString("vi-VN")} điểm xếp hạng</strong>
      {grade.difficulty !== 1 && (
        <span className={styles.muted}> (= {grade.score} × độ khó {grade.difficulty.toLocaleString("vi-VN")})</span>
      )}
      {standing ? (
        <>
          {" · "}Hạng {standing.rankToday}/{standing.playersToday} hôm nay
          {standing.beatPercent === null && " · Bạn là người đầu tiên chơi ngày này"}
          {standing.beatPercent !== null && standing.rankAll === 1 && " · Bạn đang dẫn đầu"}
          {standing.beatPercent !== null && standing.rankAll > 1 && standing.beatPercent > 0 &&
            ` · Bạn xếp trên ${standing.beatPercent}% người chơi`}
          <span className={styles.muted}>
            {" · "}hạng {standing.rankAll}/{standing.playersAll} mọi thời điểm
          </span>
        </>
      ) : (
        <span className={styles.muted}> · Chưa ghi được kết quả lên bảng xếp hạng.</span>
      )}
    </p>
  );
}

function ConversationItem({
  conversation,
  onReview,
}: {
  conversation: ConversationReport;
  onReview: (focus?: ReviewFocus) => void;
}) {
  const replay = conversation.replay ?? [];
  const caught = conversation.signs.filter((sign) => sign.shown && sign.caughtBy);
  const missed = conversation.signs.filter((sign) => sign.shown && !sign.caughtBy);
  const planned = conversation.signs.filter((sign) => !sign.shown);
  const score = conversation.score;
  const grade = conversation.grade;
  const optimal = conversation.optimalPath;
  const focus = (sign: SignReport) =>
    onReview({ conversation: conversation.code, message: sign.messageIndex, label: sign.name });
  // Bấm vào mục: mở lại đoạn tin, tô sáng dấu hiệu bị bỏ lỡ đầu tiên (nếu có).
  const firstSign = [...missed, ...caught].find((sign) => sign.messageIndex !== null);
  const open = () =>
    firstSign ? focus(firstSign) : onReview({ conversation: conversation.code, message: null, label: null });
  const needsReview = flagged(conversation);
  return (
    <div className={`${styles.note} ${needsReview ? styles.noteFlagged : ""}`}>
      {needsReview && (
        <span className={styles.flag}>
          <Icon name="canh-bao" size={14} />
          Nên xem lại
        </span>
      )}
      <button type="button" className={styles.personButton} onClick={open} title="Mở lại đoạn tin nhắn">
        <Avatar name={conversation.sender} image={conversation.avatar} exposed={conversation.scam} />
        <div className={styles.personText}>
          <span className={styles.personName}>
            {conversation.sender}
            {conversation.scam ? (
              <span className={styles.tagDanger}>Lừa đảo</span>
            ) : (
              <span className={styles.tagSafe}>
                <Icon name="da-xac-minh" size={14} />
                Người thật
              </span>
            )}
          </span>
          <span className={styles.caption}>
            {conversation.time} · {conversation.identity}
          </span>
        </div>
        {grade && (
          <strong className={`${styles.itemPoints} ${grade.points < 0 ? styles.minus : ""}`}>
            {formatPoints(grade.points)}
            <span className={styles.gradeMax}>/{grade.max}</span>
          </strong>
        )}
      </button>

      {conversation.moneyLost > 0 && <p className={styles.minus}>Bạn mất {formatMoney(conversation.moneyLost)} ở đây.</p>}

      {grade && (
        <ul className={styles.events}>
          {grade.lines.map((line, index) => (
            <li key={index}>
              <span>{line.text}</span>
              <strong className={line.points < 0 ? styles.minus : undefined}>
                {line.points !== 0 ? formatPoints(line.points) : "0"}
              </strong>
            </li>
          ))}
        </ul>
      )}

      {score && (
        <div className={styles.compare}>
          <div className={styles.column}>
            <span className={styles.tag}>Bạn đã làm</span>
            <LedgerTable lines={score.lines ?? []} />
            <p className={styles.caption}>{score.spentMinutes} phút kiểm chứng</p>
          </div>
          {optimal && (
            <div className={styles.column}>
              <span className={styles.tag}>Cách tối ưu hôm nay</span>
              <ul className={styles.steps}>
                {optimal.verification && (
                  <li>
                    <time />
                    <span>{optimal.verification}</span>
                    <em>{optimal.minutes > 0 ? `${optimal.minutes} phút` : "1 tin nhắn"}</em>
                  </li>
                )}
                {optimal.decision && (
                  <li>
                    <time />
                    <span>Rồi chọn: {optimal.decision}</span>
                  </li>
                )}
              </ul>
              <p className={styles.caption}>{gap(score)}</p>
            </div>
          )}
        </div>
      )}

      {conversation.explanation && (
        <div className={styles.explain}>
          <span className={styles.tag}>Vì sao</span>
          <p>{conversation.explanation}</p>
        </div>
      )}

      <SignGroup title="Dấu hiệu bạn đã bắt được" signs={caught} safe onFocus={focus} />
      <SignGroup title="Đã xuất hiện mà bạn bỏ lỡ" signs={missed} onFocus={focus} />
      <SignGroup title="Kẻ lừa còn định dùng" signs={planned} />

      {conversation.verificationTips.length > 0 && <span className={styles.tag}>Cách kiểm chứng</span>}
      {conversation.verificationTips.map((tip) => (
        <p key={tip}>{tip}</p>
      ))}

      {replay.length > 0 && <Replay lines={replay} sender={conversation.sender} />}
    </div>
  );
}

/** Cuộc chưa được trọn điểm (sai, bỏ lửng, chốt thiếu bằng chứng, mất tiền): đánh dấu "Nên xem lại". */
function flagged(conversation: ConversationReport): boolean {
  return (
    conversation.moneyLost > 0 || (conversation.grade !== null && conversation.grade.points < conversation.grade.max)
  );
}

/** Chênh lệch giữa số phút đã tốn và cách nhanh nhất. */
function gap(score: SituationScore): string {
  if (score.optimalMinutes === null) {
    return "";
  }
  const diff = score.spentMinutes - score.optimalMinutes;
  if (diff > 0) {
    return `Chênh lệch: bạn tốn hơn ${diff} phút.`;
  }
  return diff === 0 ? "Chênh lệch: đúng bằng cách nhanh nhất." : `Chênh lệch: bạn nhanh hơn ${-diff} phút.`;
}

/** Những việc đã làm theo giờ (không kèm điểm: điểm nằm ở các dòng phía trên). Dòng tốc độ bỏ qua. */
function LedgerTable({ lines }: { lines: LedgerLine[] }) {
  const shown = lines.filter((line) => line.mark !== "SPEED");
  if (shown.length === 0) {
    return <p className={styles.muted}>Không có việc nào được ghi.</p>;
  }
  return (
    <ul className={styles.ledger}>
      {shown.map((line, index) => (
        <li key={index} className={line.mark === "SHOULD" ? styles.should : undefined}>
          <time>{line.time ?? ""}</time>
          <span>{line.mark === "SHOULD" ? `Lẽ ra nên: ${line.text}` : line.text}</span>
        </li>
      ))}
    </ul>
  );
}

function SignGroup({
  title,
  signs,
  safe,
  onFocus,
}: {
  title: string;
  signs: SignReport[];
  safe?: boolean;
  onFocus?: (sign: SignReport) => void;
}) {
  if (signs.length === 0) {
    return null;
  }
  return (
    <>
      {safe ? (
        <span className={styles.tagSafe}>
          <span className={styles.dotOn} />
          {title}
        </span>
      ) : (
        <span className={styles.tag}>{title}</span>
      )}
      {signs.map((sign) => (
        <div key={sign.code}>
          <p className={styles.signName}>
            {sign.name}
            {sign.caughtBy === "SPOTTED" && <span className={styles.muted}> · bạn tự nêu ra</span>}
            {sign.caughtBy === "VERIFIED" && <span className={styles.muted}> · bằng chứng của bạn vạch ra</span>}
          </p>
          <p>{sign.portrayal}</p>
          {onFocus && sign.messageIndex !== null && (
            <button type="button" className={styles.signLink} onClick={() => onFocus(sign)}>
              Xem tin có dấu hiệu này
            </button>
          )}
        </div>
      ))}
    </>
  );
}

/** Phát lại cuộc trò chuyện từ phía kẻ lừa: mỗi lượt trả lời kèm ý đồ ẩn bên cạnh. */
function Replay({ lines, sender }: { lines: ReplayLine[]; sender: string }) {
  return (
    <details className={styles.replay}>
      <summary>Xem lại từ phía kẻ lừa</summary>
      <ol className={styles.replayList}>
        {lines.map((line, index) => (
          <li key={index} className={line.author === "PLAYER" ? styles.replayMine : styles.replayTheirs}>
            <div className={styles.replayBubble}>
              <span className={styles.caption}>
                {line.author === "PLAYER" ? "Bạn" : line.author === "SYSTEM" ? "Hệ thống" : sender} · {line.time}
              </span>
              <p>{line.text}</p>
            </div>
            {line.intent && (
              <p className={styles.intent}>
                <strong>Ý đồ:</strong> {line.intent}
              </p>
            )}
          </li>
        ))}
      </ol>
    </details>
  );
}
