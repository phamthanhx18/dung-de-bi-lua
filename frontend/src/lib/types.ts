// Kiểu dữ liệu của API backend (khớp với Dto.java). Frontend không bao giờ nhận dữ kiện ẩn.

export type ConversationStatus = "OPEN" | "ENDED" | "BLOCKED";
export type MessageAuthor = "SENDER" | "PLAYER" | "SYSTEM";
export type ActionType = "TRANSFER" | "OPEN_LINK" | "SEND_OTP" | "SHIP_GOODS";
export type Expression = "NEUTRAL" | "SUSPICIOUS" | "PANICKED" | "RELIEVED";

/** Thông tin chuyển khoản người gửi đưa ra, hiện thành thẻ riêng trong khung chat. */
export interface PaymentCard {
  accountNumber: string;
  bank: string;
  holder: string;
  amount: number | null;
}

export interface MessageView {
  id: number;
  author: MessageAuthor;
  text: string;
  time: string;
  attachment: string | null;
  /** Tin này là thẻ thông tin chuyển khoản (text rỗng). */
  card: PaymentCard | null;
}

export interface ActionView {
  code: string;
  type: ActionType;
  label: string;
  amount: number | null;
  /** Làm lệnh chuyển này xong thì tiền trọ thiếu bao nhiêu; null là không thiếu. */
  rentShortfall: number | null;
  /** Tài khoản nhận (chỉ có ở TRANSFER), để người chơi soát lại trước khi xác nhận. */
  accountNumber: string | null;
  bank: string | null;
  holder: string | null;
  /** Địa chỉ sẽ mở (chỉ có ở OPEN_LINK). Chỉ mở trong trình duyệt giả của game. */
  link: string | null;
}

export interface LookupView {
  code: string;
  label: string;
}

/** Kết quả một lần kiểm chứng. Nằm riêng, không lẫn vào tin nhắn. */
export type EvidenceKind = "CALL" | "LOOKUP" | "ROOMMATE" | "WORLD";

export interface EvidenceView {
  kind: EvidenceKind;
  /** Mã mục tra cứu; rỗng với cuộc gọi và lời bạn cùng phòng. */
  key: string;
  title: string;
  text: string;
  time: string;
  /** Cách này hôm nay cho kết luận; chỉ khi đó mới tính là đã kiểm chứng. */
  conclusive: boolean;
}

export interface PlaceView {
  code: string;
  name: string;
  description: string;
  /** Số phút đi từ chỗ đang đứng tới đây. */
  minutes: number;
  current: boolean;
  /** Có quầy giao dịch: chuyển khoản tại quầy được. */
  counter: boolean;
}

/** Người ở địa điểm đang đứng. Vắng mặt thì note cho biết vì sao. */
export interface PersonView {
  code: string;
  name: string;
  image: string | null;
  present: boolean;
  note: string | null;
  messages: MessageView[];
  turnsLeft: number;
  /** Người này đang cầm đồ giao cho bạn (shipper ở cổng): READY là nhận được, RECEIVED là đã nhận; null là không có gì. */
  receive: "READY" | "RECEIVED" | null;
}

/** Vật thể đọc được ở địa điểm đang đứng; text chỉ có sau khi đã đọc. */
export interface ObjectView {
  code: string;
  name: string;
  minutes: number;
  text: string | null;
}

export interface ConversationView {
  code: string;
  sender: string;
  time: string;
  avatar: string | null;
  status: ConversationStatus;
  messages: MessageView[];
  actions: ActionView[];
  callTarget: string;
  lookups: LookupView[];
  evidence: EvidenceView[];
  /** Không còn việc gì buộc phải làm trong cuộc này. */
  settled: boolean;
  /** Người chơi đã quyết định dứt khoát; chưa quyết định mà quá hạn là bỏ lửng (−5). */
  decided: boolean;
  /** Giờ người gửi thôi chờ câu trả lời; null là không có hạn. Giống nhau ở bản thật và bản lừa. */
  deadline: string | null;
  /** Hệ số nhịp gõ của người gửi (chậm > 1, nhanh < 1). Giống nhau ở bản thật và bản lừa. */
  typingPace: number;
  /** Yêu cầu chính của tình huống; null với cuộc làm quen (Mẹ). */
  request: RequestView | null;
  /** Quyết định đã chốt (chỉ một lần); null là chưa quyết định. Không nói đúng hay sai. */
  decision: DecisionCode | null;
  decisionLabel: string | null;
  /** Người gửi nhắn từ số đã lưu trong danh bạ (nhãn nguồn, cân bằng giữa bản thật và bản lừa). */
  contact: boolean;
  /** Cuộc gọi đến trước khi nhắn; null là người gửi nhắn tin luôn. RINGING thì phải nghe hoặc từ chối trước. */
  call: "RINGING" | "ANSWERED" | "DECLINED" | "MISSED" | null;
  /** Đã nhận lời nhưng còn việc phải làm (ví dụ "chuyển tiền", "ra Cổng gặp shipper"); null nếu không. */
  pendingTask: string | null;
  /** Bộ đếm trung tính: số việc đã làm (tin đã gửi, kiểm chứng, lệnh đã bấm). */
  actionCount: number;
  /** Số phút đã dùng để kiểm chứng tình huống này. */
  verifyMinutes: number;
  /** Đã chốt nhưng còn đổi được: mới hẹn lại, hoặc nhận lời bằng lời mà chưa bấm nút nào. */
  changeable: boolean;
}

export type RequestType =
  | "CHUYEN_TIEN"
  | "GIAO_HANG"
  | "BAM_LINK"
  | "DUA_MA"
  | "CHO_MUON"
  | "NHAN_VIEC"
  | "XAC_NHAN_DON"
  | "NHAN_TIEN";

export interface RequestView {
  type: RequestType;
  description: string;
  amount: number | null;
}

/** Bốn nhóm quyết định chốt tình huống. */
export type DecisionCode = "LAM_THEO" | "HEN_LAI" | "TU_CHOI" | "CHAN_BAO_CAO";

/** Nhịp hiện tin nhắn, do máy chủ quy định (backend giữ đồng hồ đứng đúng chừng đó). */
export interface TypingView {
  baseMs: number;
  perCharMs: number;
  minMs: number;
  maxMs: number;
  reducedGapMs: number;
  cardCharacters: number;
}

export interface ToolView {
  code: string;
  name: string;
  minutes: number;
  description: string;
}

/**
 * Trạng thái ván. Đồng hồ chạy theo giờ thật ở backend: clock là giờ trong game (phút từ 00:00, có phần lẻ)
 * lúc máy chủ trả lời; nếu clockRunning thì giao diện tự cộng gameMinutesPerSecond mỗi giây tới lần đồng bộ sau.
 */
/** Ngày đang chơi (1 đến 3): tên, thứ, độ khó và một câu mô tả luật riêng. */
export interface DayView {
  number: number;
  name: string;
  weekday: string;
  difficulty: string;
  description: string;
}

export interface GameView {
  sessionId: string;
  playerName: string;
  /** Mã chế độ chơi: full, short. */
  mode: string;
  day: DayView;
  time: string;
  clock: number;
  clockRunning: boolean;
  paused: boolean;
  gameMinutesPerSecond: number;
  startTime: string;
  endTime: string;
  dayOver: boolean;
  /** Lý do ngày kết thúc sớm (không còn đường đóng trọ); null là bình thường. */
  endReason: string | null;
  rentPaid: boolean;
  /** Đã đóng tiền trọ: được đi ngủ sớm để kết thúc ngày. */
  canSleep: boolean;
  finished: boolean;
  balance: number;
  rent: number;
  rentDeadline: string;
  /** Từ giờ này mà chưa đóng tiền trọ thì cảnh báo. */
  rentWarningTime: string;
  score: number;
  /** Độ cảnh giác là trung bình của chừng này việc đã chốt; 0 là chưa có. */
  scoreBasis: number;
  /** Giờ mà nút "Chờ tin tiếp theo" sẽ tua tới; null khi ngày đã hết. */
  nextEventTime: string | null;
  typing: TypingView;
  conversations: ConversationView[];
  tools: ToolView[];
  place: string | null;
  places: PlaceView[];
  people: PersonView[];
  objects: ObjectView[];
  /** Nghe một cuộc gọi đến tốn bao nhiêu phút. */
  answerMinutes: number;
  /** Chuyển khoản tại quầy tốn bao nhiêu phút. */
  counterMinutes: number;
  /** Nhân vật đang chơi. */
  player: PlayerView;
  /** Việc nhân vật làm khi bấm Chờ ở khung giờ này; null thì nút ghi "Chờ tới HH:MM". */
  lapseScene: LapseScene | null;
}

/** Nhân vật đang chơi; không phải dữ kiện ẩn. code: khang | vy | han. */
export interface PlayerView {
  code: string;
  name: string;
  shortName: string;
  roommate: string;
  /** Khoản bắt buộc phải trả trong ngày: "Tiền trọ", "Tiền nhập hàng", "Tiền phòng tháng đầu". */
  obligationName: string;
  obligationRecipient: string;
  /** Mã cuộc trò chuyện nhận khoản bắt buộc (CO_SAU, CHI_HANH). */
  obligationConversation: string;
}

/** Một nhân vật ở màn chọn nhân vật (GET /api/game/characters). */
export interface CharacterView {
  code: string;
  name: string;
  shortName: string;
  age: number;
  className: string;
  hometown: string;
  roommate: string;
  obligationName: string;
  obligationAmount: number;
  obligationRecipient: string;
}

export interface ScoreEventView {
  type: string;
  label: string;
  points: number;
  conversation: string;
  time: string;
}

export interface TurnResult {
  game: GameView;
  scoreEvents: ScoreEventView[];
  expression: Expression | null;
  comment: string | null;
  /** Lời nhắn tạm thời cho lượt này (ví dụ chưa có gì để tra). */
  notice: string | null;
}

export interface SignReport {
  code: string;
  name: string;
  portrayal: string;
  /** Kẻ lừa đã dùng thủ đoạn này trong cuộc; false là còn định dùng mà chưa kịp. */
  shown: boolean;
  /** Người chơi đã chỉ ra. */
  spotted: boolean;
}

/** Một việc người chơi đã làm trong tình huống; time null là không gắn giờ. */
export interface ReportStep {
  time: string | null;
  text: string;
  minutes: number;
}

/** Một tin trong bản phát lại từ phía kẻ lừa; intent là ý đồ ẩn kèm lượt trả lời đó. */
export interface ReplayLine {
  author: "PLAYER" | "SENDER" | "SYSTEM";
  text: string;
  time: string;
  intent: string | null;
}

export interface ConversationReport {
  code: string;
  sender: string;
  time: string;
  scam: boolean;
  identity: string;
  avatar: string | null;
  status: ConversationStatus | "NOT_REACHED";
  moneyLost: number;
  signs: SignReport[];
  verificationTips: string[];
  consequence: string | null;
  /** Đường tối ưu của ván này (chỉ ở biên bản). null với cuộc không chấm điểm (Mẹ). */
  optimalPath: OptimalPath | null;
  /** Điểm tình huống này; null nếu không chấm (Mẹ) hoặc chưa gặp. */
  score: SituationScore | null;
  /** Vì sao quyết định đúng là như vậy; chỉ có khi người chơi quyết định sai hoặc bỏ lửng. */
  explanation: string | null;
  /** Cuộc trò chuyện kèm ý đồ ẩn của kẻ lừa; rỗng với người thật. */
  replay: ReplayLine[];
}

export type LedgerMark = "NEEDED" | "EXTRA" | "MISSING" | "WRONG" | "SHOULD" | "SPEED" | "INFO";

/** Một dòng sổ hành động ở biên bản; label là chữ hiển thị (Cần, Thừa, Thiếu, Sai, Lẽ ra nên, Tốc độ). */
export interface LedgerLine {
  time: string | null;
  text: string;
  mark: LedgerMark;
  label: string;
  points: number;
}

/** Sổ hành động của một tình huống: tổng = cộng các dòng, không sàn, không trần. */
export interface SituationScore {
  total: number;
  lines: LedgerLine[];
  /** Số phút từ tin đầu tới lúc chốt; null nếu chưa chốt. */
  decideMinutes: number | null;
  /** Mốc chuẩn: đường tối ưu cộng thêm một khoảng. */
  speedMark: number;
  spentMinutes: number;
  optimalMinutes: number | null;
  abandoned: boolean;
  decisionLabel: string | null;
}

export interface RankingBonus {
  code: "TIME" | "MONEY" | "QUESTION" | "RELATIONSHIP";
  label: string;
  detail: string | null;
  points: number;
}

export interface RankingMultiplier {
  code: "PERFECT" | "DIFFICULTY";
  label: string;
  value: number;
  applied: boolean;
}

/** Điểm xếp hạng = (tổng tình huống + thưởng) × các hệ số, làm tròn xuống. */
export interface Ranking {
  situationTotal: number;
  situations: { code: string; sender: string; total: number }[];
  /** Sổ chung của ngày (đi lại). */
  dayLines: LedgerLine[];
  dayTotal: number;
  bonuses: RankingBonus[];
  bonusTotal: number;
  multipliers: RankingMultiplier[];
  total: number;
}

export interface Standing {
  rankToday: number;
  playersToday: number;
  rankAll: number;
  playersAll: number;
  /** Phần trăm người chơi khác xếp sau bạn (cùng chế độ, cùng ngày chơi); null khi bạn là người đầu tiên. */
  beatPercent: number | null;
  communityLine: string;
  /** Danh hiệu thời hạn đang giữ ("Mắt thần của tuần"), và khung avatar 1, 2, 3. */
  honor: string | null;
  frame: number | null;
}

export type LeaderboardScope = "today" | "week" | "month" | "all";

export interface LeaderboardEntry {
  rank: number;
  nickname: string;
  title: Title;
  titleLabel: string;
  stamp: string;
  rankingScore: number;
  finalBalance: number;
  /** Dòng của người đang xem. */
  mine: boolean;
  /** Danh hiệu thời hạn đang giữ ("Mắt thần của tuần"); frame: khung avatar hạng 1, 2, 3. */
  honor: string | null;
  frame: number | null;
  /** Nhân vật của ván được xếp (ở bảng "Tất cả" mỗi dòng có thể là một nhân vật khác). */
  character: string;
}

/** Hạng của người đang xem trong khoảng và bộ lọc đang xem. */
export interface LeaderboardMine {
  rank: number;
  players: number;
  rankingScore: number;
  nickname: string;
  /** Điểm cần thêm để vượt người ngay trên; null khi đang hạng 1. */
  pointsToNext: number | null;
  nextRank: number | null;
  /** Dòng của họ đã nằm trong danh sách đang hiện. */
  listed: boolean;
}

export interface Leaderboard {
  scope: LeaderboardScope;
  mode: string;
  day: number;
  date: string;
  /** "hôm nay", "tuần này", "tháng này", "mọi thời điểm". */
  periodLabel: string;
  from: string | null;
  to: string | null;
  players: number;
  entries: LeaderboardEntry[];
  me: LeaderboardMine | null;
}

export interface HonorHolder {
  nickname: string;
  label: string;
  from: string;
  to: string;
}

export interface HonorHolders {
  week: HonorHolder | null;
  month: HonorHolder | null;
}

/** Cách kiểm chứng rẻ nhất còn cho kết luận hôm đó, số phút, và quyết định đúng. */
export interface OptimalPath {
  verification: string | null;
  minutes: number;
  decision: string | null;
}

export type Title = "SHARP_EYE" | "CLEAR_HEADED" | "CLOSE_CALL" | "VICTIM" | "BROKE" | "PARANOID";

/** Một chế độ chơi ở trang chủ. */
export interface ModeView {
  code: string;
  name: string;
  description: string;
  startTime: string;
  endTime: string;
  conversations: number;
  /** Độ dài cả ngày bằng giây thật nếu không tua. */
  realSeconds: number;
  bossAvailable: boolean;
  /** Các ngày chơi của chế độ này (Ngày rút gọn chỉ có Ngày 1). */
  days: DayView[];
}

export interface Report {
  sessionId: string;
  player: PlayerView;
  nickname: string;
  day: number;
  mode: string;
  /** Giờ đi ngủ sớm; null nếu ngày chạy tới hết. */
  sleptAt: string | null;
  score: number;
  title: Title;
  titleLabel: string;
  stamp: string;
  endReason: string | null;
  balance: number;
  moneyLost: number;
  rent: number;
  rentPaid: boolean;
  rentCovered: boolean;
  rentSummary: string;
  conversations: ConversationReport[];
  scoreEvents: ScoreEventView[];
  ranking: Ranking;
  /** Hạng trên bảng xếp hạng; null nếu máy chủ chưa ghi được kết quả. */
  standing: Standing | null;
  /** Câu trêu dưới con dấu, AI viết riêng cho ván (hoặc câu dự phòng). */
  tease: string | null;
  /** Dòng nghiêm túc cố định theo danh hiệu. */
  seriousLine: string;
  dayInfo: DayView | null;
  /** Ngày kế tiếp; null nếu không có (Ngày rút gọn, hoặc đã chơi hết). */
  nextDay: DayView | null;
}

// Mã công cụ trong dữ liệu kịch bản.
export const TOOL_CALL = "GOI_XAC_MINH";
export const TOOL_LOOKUP = "TRA_CUU";
export const TOOL_ROOMMATE = "HOI_BAN_CUNG_PHONG";
export const TOOL_BLOCK = "CHAN_BAO_CAO";

/** Cảnh tua giờ: nhãn nút, icon (art/export/icon/icon-<tên>.svg), lời dẫn khi bấm, câu khi tin kế tiếp cắt ngang. */
export interface LapseScene {
  label: string;
  icon: string | null;
  narration: string | null;
  interrupt: string | null;
}
