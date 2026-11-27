import { lower } from "@/lib/character";
import { artUrl, formatMoney } from "@/lib/format";
import { NICKNAME_MAX, nicknameProblem } from "@/lib/nickname";
import type { DayView, GameView, ModeView } from "@/lib/types";

import { Button } from "./Button";
import { Icon } from "./Icon";
import styles from "./Screens.module.css";

/** "khoảng 10 phút" từ số giây thật của cả ngày. */
function lengthOf(mode: ModeView): string {
  return `khoảng ${Math.max(1, Math.round(mode.realSeconds / 60))} phút`;
}

/** Trang chủ: logo, biệt danh, chọn chế độ chơi, Bắt đầu, Hướng dẫn, Bảng xếp hạng. */
export function HomeScreen({
  modes,
  mode,
  onMode,
  nickname,
  nicknameError,
  onNickname,
  onStart,
  onGuide,
  onLeaderboard,
  onContest = () => {},
  resume = null,
  onResume = () => {},
  weekHolder = null,
}: {
  /** Biệt danh người đang giữ danh hiệu Mắt thần của tuần. */
  weekHolder?: string | null;
  /** Ván đang dở còn sống ở máy chủ (sau khi tải lại trang): nhân vật, ngày, giờ trong game. */
  resume?: { character: string; day: string; time: string } | null;
  onResume?: () => void;
  modes: ModeView[] | null;
  mode: string;
  onMode: (code: string) => void;
  nickname: string;
  /** Lỗi máy chủ trả về lần bắt đầu trước (ví dụ từ không phù hợp). */
  nicknameError: string | null;
  onNickname: (value: string) => void;
  onStart: () => void;
  onGuide: () => void;
  onLeaderboard: () => void;
  /** Mở trang minh họa Chương trình thi đua. */
  onContest?: () => void;
}) {
  const problem = nicknameProblem(nickname);
  const shown = nicknameError ?? (nickname.trim() === "" ? null : problem);
  return (
    <section className={`${styles.card} ${styles.home}`}>
      <img className={styles.logo} src={artUrl("nhan-dien/logo-2-dong-nen-sang.svg")} alt="Đừng Để Bị Lừa" />
      <p>Một ngày trong xóm trọ. Điện thoại có vài người nhắn tới: có người thật, có kẻ lừa, và mỗi lượt mỗi khác.</p>
      {modes && modes.length > 1 && (
        <div className={styles.modes} role="radiogroup" aria-label="Chế độ chơi">
          {modes.map((item) => (
            <button
              key={item.code}
              type="button"
              role="radio"
              aria-checked={item.code === mode}
              className={`${styles.mode} ${item.code === mode ? styles.modeActive : ""}`}
              onClick={() => onMode(item.code)}
            >
              <strong>{item.name}</strong>
              <span>{item.description}</span>
              <span className={styles.caption}>
                {item.startTime}–{item.endTime} · {lengthOf(item)}
              </span>
            </button>
          ))}
        </div>
      )}
      <label className={styles.nickname}>
        <span className={styles.nicknameLabel}>Biệt danh của bạn</span>
        <input
          className={styles.nicknameInput}
          value={nickname}
          maxLength={NICKNAME_MAX + 8}
          autoComplete="off"
          spellCheck={false}
          placeholder="Ví dụ: Cú Đêm 7"
          aria-invalid={shown !== null}
          aria-describedby="nickname-hint"
          onChange={(event) => onNickname(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === "Enter" && problem === null) {
              onStart();
            }
          }}
        />
        <span id="nickname-hint" className={shown ? styles.nicknameError : styles.caption}>
          {shown ?? "Đừng dùng họ tên thật. Giữ thông tin cá nhân là bài học đầu tiên."}
        </span>
      </label>
      {resume && (
        <div className={styles.resume}>
          <Button onClick={onResume}>Tiếp tục ván đang dở</Button>
          <span className={styles.caption}>
            {resume.character} · {resume.day} · {resume.time}
          </span>
        </div>
      )}
      <Button variant={resume ? "secondary" : undefined} onClick={onStart} disabled={problem !== null}>
        Bắt đầu
      </Button>
      <div className={styles.homeLinks}>
        <Button variant="secondary" onClick={onGuide}>
          Hướng dẫn
        </Button>
        <Button variant="secondary" onClick={onLeaderboard}>
          Bảng xếp hạng
        </Button>
        <Button variant="secondary" onClick={onContest}>
          Chương trình thi đua
        </Button>
      </div>
      {weekHolder && <span className={styles.caption}>Mắt thần của tuần: {weekHolder}</span>}
    </section>
  );
}

/**
 * Luật chơi trong 5 dòng. Số tiền, tên khoản bắt buộc và hạn lấy theo nhân vật và ngày đang chơi; chưa có ván (mở từ
 * trang chủ) thì nói chung. Ngày rút gọn chỉ có dòng 1, 3, 4. Không ghi con số điểm nào.
 */
export function RulesCard({
  game = null,
  short = false,
  onClose,
  closeLabel = "Đã hiểu",
}: {
  game?: GameView | null;
  short?: boolean;
  onClose: () => void;
  closeLabel?: string;
}) {
  const goal = game
    ? `Mục tiêu: giữ đủ ${formatMoney(game.rent)} ${lower(game.player.obligationName)} trước ${game.rentDeadline}, và đừng để ai lừa.`
    : "Mục tiêu: giữ đủ tiền cho khoản phải trả trong ngày trước hạn, và đừng để ai lừa.";
  const lines: [string, string, boolean][] = [
    ["tien", goal, true],
    [
      "giuong",
      "Đồng hồ chạy thật: mỗi giây là hơn một phút trong game. Ai nhắn cũng có hạn chờ, bỏ lửng là mất điểm.",
      false,
    ],
    [
      "da-xac-minh",
      "Không ai đoán được qua tin nhắn: muốn biết thật hay giả thì phải kiểm chứng, bằng cách gọi lại số đã lưu, tra cứu, hỏi bạn cùng phòng, hoặc đi tới tận nơi.",
      true,
    ],
    [
      "thong-bao",
      "Việc nào cũng phải chốt: Làm theo, Hẹn lại, Từ chối, hoặc Chặn và báo cáo. Mỗi việc chỉ chốt một lần.",
      true,
    ],
    [
      "canh-bao",
      "Điểm cao khi làm đúng, đủ và kịp: thiếu bước bị trừ, thừa bước cũng bị trừ, làm vội mà sai bị trừ nặng nhất.",
      false,
    ],
  ];
  const shown = lines.filter(([, , inShort]) => !short || inShort);
  return (
    <section className={styles.card} role="dialog" aria-label="Luật chơi">
      <h1>{short ? "Luật chơi" : "Luật chơi trong 5 dòng"}</h1>
      <ol className={styles.guide}>
        {shown.map(([icon, text]) => (
          <li key={text}>
            <Icon name={icon} size={24} />
            <span>{text}</span>
          </li>
        ))}
      </ol>
      <Button onClick={onClose}>{closeLabel}</Button>
    </section>
  );
}

export const CHARACTERS = [
  { code: "khang", name: "Minh Khang", note: "Sinh viên năm nhất, lo tiền trọ", open: true },
  { code: "vy", name: "Thảo Vy", note: "Sinh viên năm hai, bán hàng online, lo tiền nhập hàng", open: true },
  { code: "han", name: "Ngọc Hân", note: "Tân sinh viên, vừa lên thành phố, lo các khoản đầu năm", open: true },
];

/** Chọn nhân vật: ba nhân vật đều mở. Ngày đầy đủ có thêm hàng chọn ngày; chơi xong ngày trước mới mở ngày sau. */
export function CharacterSelect({
  busy,
  error,
  days,
  unlockedDay,
  selectedDay,
  onSelectDay,
  onChoose,
  onBack,
}: {
  busy: boolean;
  error: string | null;
  days: DayView[];
  unlockedDay: number;
  selectedDay: number;
  onSelectDay: (day: number) => void;
  onChoose: (character: string) => void;
  onBack: () => void;
}) {
  const chosen = days.find((day) => day.number === selectedDay);
  return (
    <section className={`${styles.card} ${styles.wide}`}>
      <h1>Hôm nay bạn là ai?</h1>
      {days.length > 1 && (
        <div className={styles.dayPicker}>
          <div className={styles.days} role="radiogroup" aria-label="Ngày chơi">
            {days.map((day) => {
              const locked = day.number > unlockedDay;
              return (
                <button
                  key={day.number}
                  type="button"
                  role="radio"
                  aria-checked={day.number === selectedDay}
                  className={`${styles.day} ${day.number === selectedDay ? styles.dayActive : ""}`}
                  disabled={locked || busy}
                  onClick={() => onSelectDay(day.number)}
                >
                  <strong>{day.name}</strong>
                  <span className={styles.caption}>
                    {locked && <Icon name="khoa" size={14} />}
                    {locked ? `Xong Ngày ${day.number - 1} để mở` : `${day.weekday} · ${day.difficulty}`}
                  </span>
                </button>
              );
            })}
          </div>
          {chosen && <p className={styles.caption}>{chosen.description}</p>}
        </div>
      )}
      <div className={styles.characters}>
        {CHARACTERS.map((character) => (
          <button
            key={character.code}
            type="button"
            className={styles.character}
            disabled={!character.open || busy}
            onClick={() => onChoose(character.code)}
          >
            <img src={artUrl(`nhan-vat/512/${character.code}_binhthuong.png`)} alt="" />
            <strong>{character.name}</strong>
            <span className={styles.caption}>
              {!character.open && <Icon name="khoa" size={14} />}
              {character.open && busy ? "Đang mở ngày mới…" : character.note}
            </span>
          </button>
        ))}
      </div>
      {error && (
        <p className={styles.error} role="alert">
          {error}
        </p>
      )}
      <Button variant="secondary" onClick={onBack} disabled={busy}>
        Quay lại
      </Button>
    </section>
  );
}

/** Mở đầu ngày: nói rõ động cơ của nhân vật trước khi vào phòng. */
export function DayIntro({ game, onEnter }: { game: GameView; onEnter: () => void }) {
  const spare = game.balance - game.rent;
  const day = game.day;
  const owed = lower(game.player.obligationName);
  return (
    <section className={styles.card}>
      <span className={styles.caption}>
        {day.name} · {day.weekday} · {game.time} · Độ khó: {day.difficulty}
      </span>
      <h1>{day.number === 1 ? `Một ngày của ${game.playerName}` : `${day.weekday} của ${game.playerName}`}</h1>
      {day.number > 1 && <p>{day.description}</p>}
      <div className={styles.figures}>
        <div className={styles.figure}>
          <span className={styles.caption}>Số dư</span>
          <span className={styles.amount}>{formatMoney(game.balance)}</span>
        </div>
        <div className={styles.figure}>
          <span className={styles.caption}>
            {game.player.obligationName}, hạn {game.rentDeadline}
          </span>
          <span className={styles.amount}>{formatMoney(game.rent)}</span>
        </div>
      </div>
      {spare >= 0 ? (
        <p>
          Trả {owed} cho {game.player.obligationRecipient} xong, {game.player.shortName} chỉ còn{" "}
          <strong>{formatMoney(spare)}</strong> để sống. Mất một khoản nhỏ là không đủ {owed}, mà từ chối mọi cơ hội
          kiếm tiền thì không có gì ăn.
        </p>
      ) : (
        <p>
          Còn thiếu <strong>{formatMoney(-spare)}</strong> {owed}. Hôm nay sẽ có người trả nợ, trả công hoặc hoàn
          tiền; nhận đủ từ những người <strong>thật</strong> mới trả được. Cộng cả các khoản còn chờ mà vẫn không
          đủ thì ngày dừng ngay.
        </p>
      )}
      <p className={styles.caption}>Vào phòng là đồng hồ bắt đầu chạy. Cần nghĩ lâu thì bấm Tạm dừng.</p>
      <Button onClick={onEnter}>Vào phòng</Button>
    </section>
  );
}
