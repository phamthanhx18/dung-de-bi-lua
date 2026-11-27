import { formatMoney, formatPoints, artUrl } from "@/lib/format";
import type {
  ConversationReport,
  LedgerLine,
  Ranking,
  ReplayLine,
  Report,
  SignReport,
  SituationScore,
  Standing,
} from "@/lib/types";

import { Avatar } from "./Avatar";
import { Icon } from "./Icon";
import styles from "./ReportCard.module.css";
import { ShareCard } from "./ShareCard";
import { Stamp } from "./Stamp";

interface ReportCardProps {
  report: Report;
  onRestart: () => void;
  /** Chơi lại đúng ngày này (cùng nhân vật, cùng chế độ), ván rút ngẫu nhiên mới. */
  onReplay?: () => void;
  /** Có ngày kế tiếp thì nút chính là "Sang ngày mới"; không thì chỉ còn về trang chủ. */
  onNextDay?: () => void;
  busy?: boolean;
  onReview: () => void;
}

/** Biên bản cuối ngày: lúc này mới cho biết ai thật, ai lừa. */
export function ReportCard({ report, onRestart, onReplay, onNextDay, busy, onReview }: ReportCardProps) {
  const signs = report.conversations.flatMap((conversation) => conversation.signs);
  const spotted = signs.filter((sign) => sign.spotted).length;
  const lostMoney = report.moneyLost > 0;

  return (
    <article className={styles.card}>
      <header className={styles.header}>
        <h1>Biên bản cuối ngày</h1>
        <span className={styles.caption}>
          {report.nickname}
          {report.dayInfo ? ` · ${report.dayInfo.name} · ${report.dayInfo.weekday}` : ""}
        </span>
      </header>

      <ResultBanner report={report} />

      {report.endReason && (
        <p className={styles.ending} role="alert">
          <strong>Ngày kết thúc sớm.</strong> {report.endReason}
        </p>
      )}

      <div className={styles.title}>
        <span className={styles.caption}>Danh hiệu hôm nay</span>
        <Stamp image={report.stamp} label={report.titleLabel} ink={report.title === "VICTIM" ? "danger" : "primary"} />
        {report.tease && <p className={styles.tease}>{report.tease}</p>}
        {report.seriousLine && <p className={styles.serious}>{report.seriousLine}</p>}
      </div>

      <div className={styles.stats}>
        <div className={styles.stat}>
          <span>Độ cảnh giác</span>
          <span className={styles.number}>{report.score}/100</span>
        </div>
        {signs.length > 0 && (
          <div className={styles.stat}>
            <div className={styles.statLabel}>
              <span>Dấu hiệu phát hiện</span>
              <div className={styles.dots} role="img" aria-label={`${spotted} trên ${signs.length} dấu hiệu`}>
                {signs.map((sign, index) => (
                  <span key={index} className={index < spotted ? styles.dotOn : styles.dotOff} />
                ))}
              </div>
            </div>
            <span className={styles.number}>
              {spotted}/{signs.length}
            </span>
          </div>
        )}
        <div className={`${styles.stat} ${lostMoney ? styles.statDanger : ""}`}>
          <span>{lostMoney ? "Số tiền đã mất" : "Số tiền giữ được"}</span>
          <span className={styles.number}>{formatMoney(lostMoney ? report.moneyLost : report.balance)}</span>
        </div>
      </div>

      <div className={styles.note}>
        <span className={styles.tag}>{report.player?.obligationName ?? "Tiền trọ"}</span>
        <p>{report.rentSummary}</p>
      </div>

      <RankingBlock ranking={report.ranking} standing={report.standing} />

      <section className={styles.section}>
        <h2>Ai là ai hôm nay</h2>
        {report.conversations.map((conversation) => (
          <ConversationItem key={conversation.code} conversation={conversation} />
        ))}
      </section>

      <ShareCard
        content={{
          stamp: report.stamp,
          titleLabel: report.titleLabel,
          victim: report.title === "VICTIM",
          nickname: report.nickname,
          points: report.ranking.total,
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
        <button type="button" className={styles.secondary} onClick={onReview}>
          Xem lại hội thoại
        </button>
      </div>
    </article>
  );
}

function ConversationItem({ conversation }: { conversation: ConversationReport }) {
  // Backend cũ (trước Phần F) không gửi các trường này: coi như rỗng, không làm sập biên bản.
  const replay = conversation.replay ?? [];
  const reached = conversation.status !== "NOT_REACHED";
  const spotted = conversation.signs.filter((sign) => sign.spotted);
  const missed = conversation.signs.filter((sign) => sign.shown !== false && !sign.spotted);
  const planned = conversation.signs.filter((sign) => sign.shown === false);
  const score = conversation.score;
  const optimal = conversation.optimalPath;
  return (
    <div className={styles.note}>
      <div className={styles.person}>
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
      </div>

      {!reached && <p className={styles.muted}>Bạn chưa gặp cuộc trò chuyện này.</p>}
      {conversation.moneyLost > 0 && <p className={styles.minus}>Bạn mất {formatMoney(conversation.moneyLost)} ở đây.</p>}
      {conversation.consequence && <p className={styles.minus}>{conversation.consequence}</p>}

      {reached && score && (
        <div className={styles.compare}>
          <div className={styles.column}>
            <span className={styles.tag}>Sổ hành động</span>
            <LedgerTable lines={score.lines ?? []} />
            <p className={styles.caption}>
              Tổng tình huống: <strong className={score.total < 0 ? styles.minus : undefined}>{formatPoints(score.total)} điểm</strong>
              {" · "}
              {score.spentMinutes} phút kiểm chứng
            </p>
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

      <SignGroup title="Đã xuất hiện mà bạn bỏ lỡ" signs={missed} />
      <SignGroup title="Kẻ lừa còn định dùng" signs={planned} />
      <SignGroup title="Dấu hiệu bạn đã chỉ ra" signs={spotted} safe />

      {conversation.verificationTips.length > 0 && <span className={styles.tag}>Cách kiểm chứng</span>}
      {conversation.verificationTips.map((tip) => (
        <p key={tip}>{tip}</p>
      ))}

      {replay.length > 0 && <Replay lines={replay} sender={conversation.sender} />}
    </div>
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

/** Sổ hành động theo giờ: giờ, việc, nhãn (Cần, Thừa, Thiếu, Sai, Lẽ ra nên, Tốc độ), điểm. */
function LedgerTable({ lines }: { lines: LedgerLine[] }) {
  if (lines.length === 0) {
    return <p className={styles.muted}>Không có việc nào được ghi.</p>;
  }
  return (
    <ul className={styles.ledger}>
      {lines.map((line, index) => (
        <li key={index} className={line.mark === "SHOULD" ? styles.should : undefined}>
          <time>{line.time ?? ""}</time>
          <span>
            {line.mark === "SHOULD" ? `Lẽ ra nên: ${line.text}` : line.text}
          </span>
          {line.label && line.mark !== "SHOULD" && <b className={styles.ledgerMark}>{line.label}</b>}
          <em className={line.points < 0 ? styles.minus : undefined}>{line.points !== 0 ? formatPoints(line.points) : ""}</em>
        </li>
      ))}
    </ul>
  );
}

function SignGroup({ title, signs, safe }: { title: string; signs: SignReport[]; safe?: boolean }) {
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
          <p className={styles.signName}>{sign.name}</p>
          <p>{sign.portrayal}</p>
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

/** Thông báo kết quả ngay đầu biên bản: điểm xếp hạng, hạng hôm nay, hơn bao nhiêu phần trăm người chơi. */
function ResultBanner({ report }: { report: Report }) {
  const standing = report.standing;
  return (
    <section className={styles.result} aria-label="Kết quả của bạn" role="status">
      <span className={styles.caption}>Bạn hoàn thành ngày với</span>
      <span className={styles.resultPoints}>{report.ranking.total.toLocaleString("vi-VN")} điểm</span>
      {standing ? (
        <>
          <span className={styles.resultRank}>
            Hạng {standing.rankToday}/{standing.playersToday} hôm nay
          </span>
          <span>
            {standing.beatPercent === null && "Bạn là người đầu tiên chơi ngày này. "}
            {standing.beatPercent !== null && standing.rankAll === 1 && "Bạn đang dẫn đầu · "}
            {standing.beatPercent !== null && standing.rankAll > 1 && standing.beatPercent > 0 &&
              `Bạn xếp trên ${standing.beatPercent}% người chơi · `}
            <span className={styles.muted}>
              hạng {standing.rankAll}/{standing.playersAll} mọi thời điểm
            </span>
          </span>
        </>
      ) : (
        <span className={styles.muted}>Chưa ghi được kết quả lên bảng xếp hạng.</span>
      )}
    </section>
  );
}

/** Điểm xếp hạng: tổng tình huống, từng khoản thưởng, từng hệ số; rồi hạng và một dòng về cộng đồng. */
function RankingBlock({ ranking, standing }: { ranking: Ranking; standing: Standing | null }) {
  const bonuses = ranking.bonuses.filter((bonus) => bonus.points !== 0);
  return (
    <section className={styles.section}>
      <h2>Điểm xếp hạng</h2>
      <div className={styles.stat}>
        <span>Tổng điểm xếp hạng</span>
        <span className={styles.number}>{ranking.total.toLocaleString("vi-VN")}</span>
      </div>
      <ul className={styles.events}>
        {(ranking.situations ?? []).map((situation) => (
          <li key={situation.code}>
            <span>{situation.sender}</span>
            <strong className={situation.total < 0 ? styles.minus : undefined}>{formatPoints(situation.total)}</strong>
          </li>
        ))}
        {(ranking.dayLines ?? [])
          .filter((line) => line.points !== 0)
          .map((line, index) => (
            <li key={`day-${index}`}>
              <span>
                {line.time ? `${line.time} ` : ""}
                {line.text}
              </span>
              <strong className={line.points < 0 ? styles.minus : undefined}>{formatPoints(line.points)}</strong>
            </li>
          ))}
        {bonuses.map((bonus) => (
          <li key={bonus.code}>
            <span>
              {bonus.label}
              {bonus.detail && <span className={styles.muted}> ({bonus.detail})</span>}
            </span>
            <strong>{formatPoints(bonus.points)}</strong>
          </li>
        ))}
        {ranking.multipliers
          .filter((multiplier) => multiplier.applied)
          .map((multiplier) => (
            <li key={multiplier.code}>
              <span>{multiplier.label}</span>
              <strong>×{multiplier.value.toLocaleString("vi-VN")}</strong>
            </li>
          ))}
        <li className={styles.totalRow}>
          <span>Tổng</span>
          <strong>{ranking.total.toLocaleString("vi-VN")}</strong>
        </li>
      </ul>
      {standing ? (
        <div className={styles.note}>
          <span className={styles.tag}>Bảng xếp hạng</span>
          <p>
            Hạng {standing.rankToday}/{standing.playersToday} hôm nay · hạng {standing.rankAll}/{standing.playersAll}{" "}
            mọi thời điểm.
          </p>
          <p>{standing.communityLine}</p>
        </div>
      ) : (
        <p className={styles.muted}>Chưa ghi được kết quả lên bảng xếp hạng.</p>
      )}
    </section>
  );
}
