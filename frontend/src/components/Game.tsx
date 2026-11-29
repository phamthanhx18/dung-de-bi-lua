"use client";

import dynamic from "next/dynamic";
import { useEffect, useRef, useState, type ReactNode } from "react";

import { api, ApiError } from "@/lib/api";
import { loadNickname, saveNickname } from "@/lib/nickname";
import { loadUnlockedDay, unlockDay } from "@/lib/progress";
import { formatClock, formatMoney, playerPortraitUrl, toMinutes } from "@/lib/format";
import { DEFAULT_PLAYER, PlayerProvider, lower } from "@/lib/character";
import { useReducedMotion } from "@/lib/typing";
import {
  doneHints,
  HINT_TEXT,
  type HintCode,
  hintsOff,
  markHintDone,
  markRulesSeen,
  rulesSeen,
  turnHintsOff,
} from "@/lib/onboarding";
import { clearSavedSession, loadSavedSession, saveSession } from "@/lib/savedSession";
import { nightWeight, sound } from "@/lib/sound/sound";
import { useLiveClock } from "@/lib/useLiveClock";
import {
  type ActionView,
  type ConversationView,
  type DecisionCode,
  type Expression,
  type GameView,
  type LapseScene,
  type ModeView,
  type PersonView,
  type Report,
  type RequestType,
  TOOL_BLOCK,
  TOOL_CALL,
  TOOL_LOOKUP,
  TOOL_ROOMMATE,
  type TurnResult,
} from "@/lib/types";

import { AlertMeter } from "./AlertMeter";
import { Avatar } from "./Avatar";
import { BalanceBar } from "./BalanceBar";
import { Button } from "./Button";
import { ChatScreen, type Confirmation, type NextStep } from "./ChatScreen";
import { ConversationRow } from "./ConversationRow";
import { DayClock } from "./DayClock";
import styles from "./Game.module.css";
import { Icon } from "./Icon";
import { ActionScreen, CallScreen, IncomingCallScreen } from "./PhoneApps";
import { PhoneFrame } from "./PhoneFrame";
import {
  BankApp,
  BrowserApp,
  ContactsApp,
  HomeScreen as PhoneHomeScreen,
  LockScreen,
  NotesApp,
  type PendingAction,
  type PhoneScreen,
} from "./PhoneHome";
import { LeaderboardScreen } from "./LeaderboardScreen";
import { ReportCard } from "./ReportCard";
import { travelRoute } from "./scene/route";
import type { SceneCaption, ScenePick, Speech, Stick } from "./scene/WorldScene";
import { ScoreToast, type Toast } from "./ScoreToast";
import { Stamp } from "./Stamp";
import { CharacterSelect, DayIntro, HomeScreen, RulesCard } from "./Screens";
import { AboutModal, GuideModal } from "./HomeModals";
import { TaskNote } from "./TaskNote";
import { Hint } from "./Hint";
import { SoundControls } from "./SoundControls";
import { ContestScreen } from "./ContestScreen";
import { ToolButton } from "./ToolButton";
import { WaitCard } from "./WaitCard";
import {
  CounterPanel,
  LaptopScreen,
  ObjectCard,
  QuickTravelMap,
  RoommateBubble,
  roommateAnswer,
  TalkPanel,
  VirtualJoystick,
} from "./WorldPanels";

// Cảnh 3D chỉ chạy ở trình duyệt và được tải riêng, để các màn 2D hiện ra trước.
const WorldScene = dynamic(() => import("./scene/WorldScene"), { ssr: false });

const TOAST_MILLISECONDS = 3500;
const CHEER_MILLISECONDS = 5000;
const VERIFIED_STAMP = "con-dau/con-dau-da-xac-minh.svg";

/**
 * Lời khen trong ván. Chỉ khen việc trung tính (đã kiểm chứng), không bao giờ khen điều phụ thuộc người gửi thật
 * hay lừa: những khoản đó máy chủ chỉ trả ở biên bản.
 */
const CHEERS: { type: string; title: string; text: string }[] = [
  { type: "VERIFIED", title: "Kiểm chứng xong!", text: "Bạn đã hỏi qua một kênh khác thay vì tin ngay tin nhắn. Giờ bạn có bằng chứng để tự quyết bước tiếp theo." },
];
/** Còn chừng này phút game tới hạn chờ của một cuộc chưa quyết định thì điện thoại rung nhắc. */
const DEADLINE_WARNING_MINUTES = 15;

interface Cheer {
  type: string;
  title: string;
  text: string;
  /** Số tình huống đã có bằng chứng kết luận: bộ đếm trung tính, không phải điểm. */
  count: number;
}
const RING_MILLISECONDS = 1600;
/** Chuyển cảnh thời gian trôi dài từ 1,5 tới 3 giây, tăng theo số phút trôi (đủ 3 giây khi trôi từ 4 giờ). */
const LAPSE_MIN_MILLISECONDS = 1500;
const LAPSE_MAX_MILLISECONDS = 3000;
const LAPSE_FULL_MINUTES = 240;
/** Chú thích "đang làm gì thì có tin" còn đứng trên đầu nhân vật chừng này sau chuyển cảnh. */
const INTERRUPT_NOTE_MILLISECONDS = 2500;
/** Cảnh gặp mặt khép lại: câu kết hiện và người kia đi khỏi cảnh trong chừng này, rồi thời gian trôi tới việc kế. */
const LEAVE_MILLISECONDS = 1500;
const REDUCED_LEAVE_MILLISECONDS = 700;

function lapseDuration(minutes: number, reduced: boolean): number {
  if (reduced) return LAPSE_MIN_MILLISECONDS;
  const span = LAPSE_MAX_MILLISECONDS - LAPSE_MIN_MILLISECONDS;
  return Math.round(LAPSE_MIN_MILLISECONDS + Math.min(1, minutes / LAPSE_FULL_MINUTES) * span);
}

/**
 * Một lần thời gian trôi (bấm Chờ hoặc đi lại), diễn trong cảnh 3D: nắng và trời đổi theo giờ, kim đồng hồ quay, giờ
 * trên HUD lăn số, nhân vật làm việc đang chờ hoặc đi qua các cảnh nằm giữa. Chỉ là hiển thị: giờ thật do máy chủ trả.
 */
/** Khóa localStorage nhớ khung "Hôm nay" được người chơi tự mở (theo ván). */
const TASK_NOTE_KEY = "ddbl.taskNote.";
/** Khung "Hôm nay" tự mở bao lâu rồi tự thu gọn. */
const TASK_NOTE_AUTO_MS = 4000;

interface Lapse {
  from: number;
  to: number;
  duration: number;
  /** Có tin nhắn hay cuộc gọi tới đúng lúc dừng: máy quay khẽ nhích về phía nhân vật. */
  interrupted: boolean;
  /** Icon việc đang chờ (com, ngu, …), nhân vật diễn việc đó ở phòng; null khi đi lại. */
  /** Hoạt động đang tua (cùng nguồn với chữ dẫn); null khi đi đường. */
  activity: LapseScene | null;
  caption: SceneCaption | null;
  /** Câu hiện thêm khi có tin cắt ngang (cat_ngang của kịch bản). */
  interrupt: string | null;
  /** Dừng để nhắc người đang đợi: xong chuyển cảnh thì đồng hồ vẫn đứng, chờ người chơi bấm. */
  hold?: boolean;
  /** Đi lại: các nơi lần lượt hiện trong cảnh, nơi cuối là nơi tới. */
  route: string[] | null;
}

/** "1 giờ 20 phút" từ số phút. */
function spanOf(minutes: number): string {
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (hours === 0) return `${rest} phút`;
  return rest === 0 ? `${hours} giờ` : `${hours} giờ ${rest} phút`;
}

/** Đồng bộ đồng hồ với máy chủ mỗi chừng này mili giây; tin mới và hết hạn chờ cũng tới qua đây. */
const SYNC_MILLISECONDS = 3000;
const DEFAULT_MODE = "full";

/** Các màn toàn trang theo thứ tự người chơi đi qua. */
type Stage = "home" | "leaderboard" | "contest" | "character" | "intro" | "play";
/** Lớp phủ đang mở ở cột giữa; mỗi lúc chỉ một cái. Điện thoại tách riêng để vừa cầm máy vừa làm việc khác. */
type Panel = "laptop" | "roommate" | "map" | "person" | "object" | "sleep" | "counter" | null;
/** Bề ngang dưới mức này thì điện thoại phủ kín màn, không đặt cạnh lớp phủ khác được. */
const NARROW_QUERY = "(max-width: 1099px)";

function useNarrow() {
  const [narrow, setNarrow] = useState(false);
  useEffect(() => {
    const query = window.matchMedia(NARROW_QUERY);
    const update = () => setNarrow(query.matches);
    update();
    query.addEventListener("change", update);
    return () => query.removeEventListener("change", update);
  }, []);
  return narrow;
}

/** Người chơi đang gõ trong một ô nhập: tạm tắt cần gạt để khỏi vừa gõ vừa đi. */
function useTyping() {
  const [typing, setTyping] = useState(false);
  useEffect(() => {
    const isField = (target: EventTarget | null) =>
      target instanceof HTMLElement && (target.tagName === "INPUT" || target.tagName === "TEXTAREA" || target.isContentEditable);
    const onIn = (event: FocusEvent) => setTyping(isField(event.target));
    const onOut = () => setTyping(false);
    window.addEventListener("focusin", onIn);
    window.addEventListener("focusout", onOut);
    return () => {
      window.removeEventListener("focusin", onIn);
      window.removeEventListener("focusout", onOut);
    };
  }, []);
  return typing;
}
/** Ứng dụng đang che khung chat trong điện thoại. */
type PhoneApp = { kind: "call"; lines: string[] | null } | { kind: "action"; action: ActionView } | null;

/** Tiếng đóng dấu: lúc con dấu ấn xuống (hiệu ứng press 0,45 giây của Stamp). */
const STAMP_SOUND_DELAY = 250;
/** Đoạn vui/buồn ở biên bản phát sau tiếng đóng dấu chừng này. */
const ENDING_SOUND_DELAY = 600;
/** Đồng bộ hỏng liên tiếp chừng này lần thì coi là mất kết nối. */
const SYNC_FAILURE_LIMIT = 3;
const wait = (milliseconds: number) => new Promise((resolve) => setTimeout(resolve, milliseconds));

/**
 * Toàn bộ ván chơi phía trình duyệt. Chỉ giữ sessionId và những gì máy chủ cho phép thấy;
 * mọi luật chơi và tính điểm nằm ở backend.
 *
 * Cảnh xóm trọ 3D phủ kín trang. Mọi màn 2D là HTML đè lên: chỉ số bên trái, lớp phủ đang mở ở giữa,
 * cột phải là nút thay thế cho vật thể, hoặc là điện thoại khi đang mở máy. Lúc không mở gì, phần giữa
 * chỉ có thông báo tin mới và thẻ "việc tiếp theo" để người chơi luôn biết bước kế.
 */
/** Câu hỏi xác nhận trước khi chốt: nói rõ nút này làm gì với đúng yêu cầu của cuộc đó. */
function decisionQuestion(
  decision: DecisionCode,
  label: string,
  conversation: ConversationView,
  playerName: string,
): string {
  const request = conversation.request?.description.toLowerCase();
  if (decision === "LAM_THEO") {
    const hint = conversation.request ? COMPLY_HINTS[conversation.request.type] : "";
    return `Làm theo: ${request ?? "nhận lời"}? ${playerName} sẽ nhắn đồng ý với ${conversation.sender}.${hint ? " " + hint : ""}`;
  }
  if (decision === "HEN_LAI") {
    return `Hẹn lại với ${conversation.sender}? Bạn vẫn đổi ý được sau đó: làm theo, từ chối hoặc chặn.`;
  }
  return `Chốt "${label}" với ${conversation.sender}? Từ chối rồi thì không đổi được nữa.`;
}


/** Nhắn đồng ý chưa phải là làm: nói rõ việc còn lại tùy loại yêu cầu. */
const COMPLY_HINTS: Partial<Record<RequestType, string>> = {
  XAC_NHAN_DON: "Muốn cầm được gói hàng thì vẫn phải ra cổng gặp shipper.",
  DUA_MA: "Nhắn đồng ý chưa phải là gửi mã: mã chỉ đi khi bạn gõ nó ra, bấm nút gửi mã, hoặc đọc khi gặp tận nơi.",
  CHUYEN_TIEN: "Nhắn đồng ý chưa chuyển tiền: tiền chỉ đi khi bạn bấm lệnh chuyển trong máy.",
  CHO_MUON: "Nhắn đồng ý chưa chuyển tiền: tiền chỉ đi khi bạn bấm lệnh chuyển trong máy.",
  NHAN_TIEN: "Đồng ý thì người gửi sẽ tự chuyển tiền cho bạn.",
  BAM_LINK: "Nhắn đồng ý chưa mở link: link chỉ mở khi bạn bấm vào nó.",
};

export function Game() {
  const [stage, setStage] = useState<Stage>("home");
  const [guideOpen, setGuideOpen] = useState(false);
  const [aboutOpen, setAboutOpen] = useState(false);
  /** Thẻ luật chơi tự hiện trước khi vào phòng ở ván đầu (nhớ ở trình duyệt). */
  const [rulesFirst, setRulesFirst] = useState(false);
  /** Gợi ý ván đầu: đã tắt hẳn chưa, gợi ý nào đã xong. Đọc localStorage sau khi gắn vào trang. */
  const [hintState, setHintState] = useState<{ off: boolean; done: HintCode[] }>({ off: true, done: [] });
  useEffect(() => {
    setHintState({ off: hintsOff(), done: doneHints() });
  }, []);
  const phoneWasOpen = useRef(false);
  const hintOn = (code: HintCode) => !hintState.off && !hintState.done.includes(code);
  const finishHint = (code: HintCode) => setHintState((state) => ({ ...state, done: markHintDone(code) }));
  const skipHints = () => {
    turnHintsOff();
    setHintState((state) => ({ ...state, off: true }));
  };
  /** Lần đầu cất máy: hiện gợi ý cạnh đồng hồ. */
  const [clockHint, setClockHint] = useState(false);
  const [modes, setModes] = useState<ModeView[] | null>(null);
  const [mode, setMode] = useState(DEFAULT_MODE);
  const [nickname, setNickname] = useState("");
  /** Ngày định chơi ở Ngày đầy đủ, và ngày lớn nhất đã mở trên máy này. */
  const [startDayNumber, setStartDayNumber] = useState(1);
  const [unlockedDay, setUnlockedDay] = useState(1);
  /** Máy chủ từ chối biệt danh ở lần bắt đầu vừa rồi. */
  const [nicknameError, setNicknameError] = useState<string | null>(null);
  const [game, setGameState] = useState<GameView | null>(null);
  /** performance.now() lúc nhận `game`: gốc để chạy đồng hồ giữa hai lần đồng bộ. */
  const [syncedAt, setSyncedAt] = useState(0);
  /** Menu tạm dừng đang mở (đồng hồ ở máy chủ cũng đứng). */
  const [pauseOpen, setPauseOpen] = useState(false);
  /** Tăng mỗi khi một lượt bắt đầu: kết quả đồng bộ gửi đi trước đó thì bỏ, vì có thể cũ hơn kết quả lượt. */
  const turnSeq = useRef(0);
  const [report, setReport] = useState<Report | null>(null);
  /** Đang hỏi xác nhận hủy ván dở: chơi lại từ đầu hoặc về trang chủ. */
  const [leaveAsk, setLeaveAsk] = useState<"restart" | "home" | null>(null);
  /** Lỗi làm ván không chạy tiếp được (mất kết nối, máy chủ lỗi, phiên hết hạn): hiện màn báo lỗi. */
  const [fatal, setFatal] = useState<{ message: string; expired: boolean; retry: (() => void) | null } | null>(null);
  /** Trang thi đua mở từ đâu (trang chủ hay bảng xếp hạng), để nút quay lại đưa về đúng chỗ. */
  const [contestFrom, setContestFrom] = useState<"home" | "leaderboard">("home");
  /** Người đang giữ danh hiệu Mắt thần của tuần (dòng nhỏ ở trang chủ). */
  const [weekHolder, setWeekHolder] = useState<string | null>(null);
  /** Ván đang dở còn sống ở máy chủ sau khi tải lại trang. */
  const [resumable, setResumable] = useState<GameView | null>(null);
  /** Tăng mỗi khi bỏ ván cũ: kết quả của lượt gửi trước đó bị bỏ, không lọt sang ván mới. */
  const generation = useRef(0);
  /** Máy đang cầm và cuộc đang mở, để chọn âm báo tin mới (rung khi cất máy, "tinh" khi đang cầm). */
  const phoneView = useRef<{ open: boolean; code: string | null }>({ open: false, code: null });
  /** Cuộc đã phát nhắc hạn (còn 15 phút), mỗi cuộc một lần. */
  const remindedDue = useRef(new Set<string>());
  /** Số lần đồng bộ hỏng liên tiếp; quá ngưỡng thì coi là mất kết nối. */
  const syncFailures = useRef(0);
  const player = game?.player ?? report?.player ?? DEFAULT_PLAYER;
  const ROOMMATE_NAME = player.roommate;
  const obligation = player.obligationName;
  const wrap = (node: ReactNode) => <PlayerProvider value={player}>{node}</PlayerProvider>;
  /** Đang xem lại hội thoại sau khi đã có biên bản. */
  const [reviewing, setReviewing] = useState(false);
  // Xem lại từ biên bản: tin được đánh dấu (dấu hiệu kẻ lừa đã dùng) trong cuộc đang mở.
  const [highlight, setHighlight] = useState<{ conversation: string; message: number; label: string | null } | null>(
    null,
  );
  const [panel, setPanel] = useState<Panel>(null);
  /** Điện thoại đang cầm trên tay (cột phải). Cất máy vẫn nhớ cuộc đang mở. */
  const [phoneOpen, setPhoneOpen] = useState(false);
  // Màn hẹp: thẻ "Việc tiếp theo" thu thành một nút có số đếm, bấm mới mở.
  /** Khung "Hôm nay của …" ở giữa-dưới đang mở (không thì co thành một dòng sát đáy). */
  const [taskOpen, setTaskOpen] = useState(false);
  /** Người chơi tự mở khung: giữ mở tới khi họ tự đóng (nhớ theo ván). */
  const taskPinned = useRef(false);
  /** Ngày đã bắt đầu chạy (bấm Vào phòng): mốc để khung tự mở lần đầu. */
  const [dayStarted, setDayStarted] = useState<string | null>(null);
  const taskTimer = useRef<number | null>(null);
  // Gợi ý ván đầu: rút máy là xong gợi ý "bấm để mở máy"; lần đầu cất máy thì nhắc đồng hồ vẫn chạy.
  useEffect(() => {
    if (phoneOpen) {
      phoneWasOpen.current = true;
      if (hintOn("buzz")) {
        finishHint("buzz");
      }
    } else if (phoneWasOpen.current && stage === "play") {
      setClockHint(true);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [phoneOpen]);
  const narrow = useNarrow();
  const typing = useTyping();
  const [openCode, setOpenCode] = useState<string | null>(null);
  /** Cuộc vừa tới trong lúc đang cầm máy: diễn lần lượt tin mở đầu thay vì hiện sẵn. */
  const [replayCode, setReplayCode] = useState<string | null>(null);
  const [phoneApp, setPhoneApp] = useState<PhoneApp>(null);
  /** Màn trong máy khi chưa mở cuộc nào: màn hình khóa, màn hình chính, danh sách tin hay một ứng dụng. */
  const [phoneScreen, setPhoneScreen] = useState<PhoneScreen>("messages");
  /** Người đã tắt tiếng: thẻ thông báo không bật lên nữa (tin vẫn tới, hạn chờ vẫn chạy). */
  const [muted, setMuted] = useState<ReadonlySet<string>>(new Set());
  /** Cuộc vừa hỏi Phúc; câu trả lời hiện thành bong bóng thoại trên đầu Phúc. */
  const [roommateAsked, setRoommateAsked] = useState<string | null>(null);
  /** Người hoặc vật ngoài đời đang mở ở lớp phủ. */
  const [focusCode, setFocusCode] = useState<string | null>(null);
  /** Lời nhắn của lượt vừa rồi (ví dụ chưa có gì để tra). */
  const [notice, setNotice] = useState<string | null>(null);
  /** Đang đi lại: các nơi hiện lần lượt trong cảnh 3D và chặng đang hiện. */
  const [sceneRoute, setSceneRoute] = useState<{ route: string[]; leg: number } | null>(null);
  /** Giờ (phút, có phần lẻ) đang tua; cảnh 3D đọc mỗi khung hình để nắng đổi mượt. */
  const lapseClock = useRef<number | null>(null);
  /** Tăng lên khi có tin hay cuộc gọi cắt ngang lúc thời gian trôi: máy quay nhích về phía nhân vật. */
  const [focusPulse, setFocusPulse] = useState(0);
  const [sceneNote, setSceneNote] = useState<SceneCaption | null>(null);
  /** Người ngoài đời đang rời cảnh sau hành động chốt: bản sao lúc còn đứng đó, và câu kết. */
  const [leaving, setLeaving] = useState<{ person: PersonView; line: string } | null>(null);
  const leavingTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const sceneNoteTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  /** Đang chạy chuyển cảnh thời gian trôi; lapseMinute là giờ đang hiện trong cảnh. */
  const [lapse, setLapse] = useState<Lapse | null>(null);
  /** Mốc tua tới hiện tại và giờ trong ván lúc mốc đó xuất hiện (vòng tiến độ của thẻ chờ). */
  const [waitFrom, setWaitFrom] = useState<{ target: string; from: number } | null>(null);
  const [waitPulse, setWaitPulse] = useState(0);
  /** Việc thẻ chờ làm khi bấm Space; null khi không bấm được. */
  const waitAction = useRef<(() => void) | null>(null);
  const [lapseMinute, setLapseMinute] = useState<number | null>(null);
  const lapseFrame = useRef<number | null>(null);
  const lapseDone = useRef<(() => void) | null>(null);
  const reducedMotion = useReducedMotion();
  const [busy, setBusy] = useState(false);
  const [pendingText, setPendingText] = useState<string | null>(null);
  /** Lời đáp người kia đang viết (stream), chỉ để hiện chữ dần; kết quả lượt thay hẳn nó. */
  const [streamPreview, setStreamPreview] = useState<{ code: string; bubbles: string[] } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [expression, setExpression] = useState<Expression>("NEUTRAL");
  const [comment, setComment] = useState<string | null>(null);
  const [toasts, setToasts] = useState<Toast[]>([]);
  /** Số tin đã đọc của từng cuộc trò chuyện, để đánh dấu tin mới. */
  const [readCounts, setReadCounts] = useState<Record<string, number>>({});
  /**
   * Bấm Chờ mà còn người đang đợi: máy chủ dừng trước hạn của họ, đồng hồ đứng, mỗi lần một thẻ nhắc (hạn sớm nhất
   * trước). Mã các cuộc còn phải nhắc ở mốc này.
   */
  const [reminders, setReminders] = useState<string[]>([]);
  /** Đồng hồ máy chủ đang đứng vì thẻ nhắc; hết thẻ (mở tin, làm việc khác) thì cho chạy lại. */
  const reminderHold = useRef(false);
  /** Khoản vừa bị lừa mất ở lượt gần nhất; số dư và ánh đèn giữ màu đỏ tới lượt sau. */
  const [justLost, setJustLost] = useState(0);
  const [confirmation, setConfirmation] = useState<Confirmation | null>(null);
  /** Thông báo chúc mừng lớn giữa màn hình, tự tắt sau vài giây. */
  const [cheer, setCheer] = useState<Cheer | null>(null);
  const cheerTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const nextToastId = useRef(0);
  const stick = useRef<Stick>({ x: 0, y: 0 });
  const liveMinute = useLiveClock(game, syncedAt, busy);
  const liveTime =
    lapseMinute !== null ? formatClock(Math.round(lapseMinute)) : liveMinute === null ? null : formatClock(liveMinute);
  const gameRef = useRef(game);
  gameRef.current = game;
  const reportRef = useRef(report);
  reportRef.current = report;

  function setGame(next: GameView | null) {
    setGameState(next);
    setSyncedAt(performance.now());
  }

  // Các chế độ chơi do máy chủ khai báo; lỗi thì vẫn chơi được Ngày đầy đủ.
  useEffect(() => {
    api.modes().then(setModes).catch(() => setModes(null));
    api
      .holders()
      .then((holders) => setWeekHolder(holders.week?.nickname ?? null))
      .catch(() => setWeekHolder(null));
    setUnlockedDay(loadUnlockedDay());
    setNickname(loadNickname());
    const saved = loadSavedSession();
    if (saved) {
      api
        .currentState(saved)
        .then((result) => {
          if (result.game.dayOver) {
            clearSavedSession();
          } else {
            setResumable(result.game);
          }
        })
        .catch((cause: unknown) => {
          // Phiên hết hạn hoặc không còn: quên đi. Lỗi mạng thì giữ lại cho lần mở sau.
          if (cause instanceof ApiError && cause.status === 404) {
            clearSavedSession();
          }
        });
    }
  }, []);

  const sessionOf = game?.sessionId ?? null;
  const syncing = stage === "play" && sessionOf !== null && !report && !pauseOpen && !game?.dayOver;
  // Đồng bộ định kỳ với máy chủ. Kết quả cũ hơn một lượt vừa gửi thì bỏ qua.
  useEffect(() => {
    if (!syncing || !sessionOf) {
      return;
    }
    const timer = setInterval(async () => {
      if (document.hidden) {
        return;
      }
      const seq = turnSeq.current;
      const gen = generation.current;
      try {
        const result = await api.state(sessionOf);
        syncFailures.current = 0;
        if (seq === turnSeq.current && gen === generation.current) {
          applyResult(result, null, false, false);
        }
      } catch (cause) {
        if (gen !== generation.current) {
          return;
        }
        // Lỗi mạng tạm thời thì lần sau thử lại; hỏng liên tiếp, hoặc phiên không còn, thì báo lỗi thay vì đứng im.
        syncFailures.current++;
        if (
          (cause instanceof ApiError && cause.code === "SESSION_NOT_FOUND") ||
          syncFailures.current >= SYNC_FAILURE_LIMIT
        ) {
          failHard(cause, () => void run(() => api.state(sessionOf)));
        }
      }
    }, SYNC_MILLISECONDS);
    return () => clearInterval(timer);
    // applyResult đọc state mới nhất qua setter; chỉ cần chạy lại khi bật tắt đồng bộ.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [syncing, sessionOf]);

  // Chuyển sang tab khác hoặc thu nhỏ trình duyệt: tạm dừng, quay lại thì bấm Tiếp tục.
  useEffect(() => {
    if (!syncing || !sessionOf) {
      return;
    }
    const onHidden = () => {
      if (document.hidden) {
        void pauseGame();
      }
    };
    // Đóng tab hoặc tải lại trang: báo máy chủ dừng đồng hồ ngay.
    const onLeave = () => {
      api.pauseBeacon(sessionOf);
    };
    document.addEventListener("visibilitychange", onHidden);
    window.addEventListener("pagehide", onLeave);
    return () => {
      document.removeEventListener("visibilitychange", onHidden);
      window.removeEventListener("pagehide", onLeave);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [syncing, sessionOf]);

  // Esc: đóng lớp phủ ở giữa trước, không còn gì thì cất máy.
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== "Escape") {
        return;
      }
      if (leaveAsk) {
        setLeaveAsk(null);
        return;
      }
      if (pauseOpen) {
        void resumeGame();
        return;
      }
      setGuideOpen(false);
      if (panel !== null) {
        setPanel(null);
      } else {
        setPhoneOpen(false);
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [panel, pauseOpen, leaveAsk]);

  function reset() {
    setStage("home");
    setGame(null);
    clearDay();
  }

  /** Lỗi làm ván không chạy tiếp: hiện màn báo lỗi (Thử lại, Về trang chủ) thay vì để game đứng im. */
  function failHard(cause: unknown, retry: (() => void) | null) {
    const expired = cause instanceof ApiError && cause.code === "SESSION_NOT_FOUND";
    if (expired) {
      clearSavedSession();
    }
    setFatal({
      message: expired
        ? "Ván này không còn trên máy chủ (đã hết hạn hoặc máy chủ vừa khởi động lại)."
        : cause instanceof ApiError && cause.status >= 500
          ? "Máy chủ đang gặp lỗi."
          : "Mất kết nối với máy chủ.",
      expired,
      retry: expired ? null : retry,
    });
  }

  /** Lỗi chỉ báo trong ván (409 vì luật chơi) khác lỗi làm hỏng ván (mạng, 5xx, phiên mất). */
  function isFatal(cause: unknown): boolean {
    return cause instanceof ApiError && (cause.status === 0 || cause.status >= 500 || cause.code === "SESSION_NOT_FOUND");
  }

  /** Hủy ván đang dở ở máy chủ (nếu có), bỏ qua lỗi: ván không còn thì cũng coi như đã hủy. */
  async function abandonCurrent() {
    const current = gameRef.current;
    clearSavedSession();
    if (current && !reportRef.current) {
      await api.abandon(current.sessionId).catch(() => undefined);
    }
  }

  /** Về trang chủ: hủy ván dở, giữ biệt danh và chế độ đã chọn. */
  async function goHome() {
    setLeaveAsk(null);
    setFatal(null);
    await abandonCurrent();
    reset();
  }

  /** Chơi lại từ đầu (hoặc chơi lại ngày này sau biên bản): cùng nhân vật, ngày, chế độ; ván rút ngẫu nhiên mới. */
  async function restartDay() {
    const current = gameRef.current;
    const finished = reportRef.current;
    const character = current?.player.code ?? finished?.player?.code ?? "khang";
    const day = current?.day.number ?? finished?.day ?? 1;
    const playMode = current?.mode ?? finished?.mode ?? mode;
    setLeaveAsk(null);
    setFatal(null);
    await abandonCurrent();
    clearDay();
    setGame(null);
    await startSession(playMode, character, day);
  }

  /** Tiếp tục ván dở sau khi tải lại trang: dựng lại màn chơi, đồng hồ đứng cho tới khi bấm Tiếp tục. */
  async function resumeSaved() {
    const saved = resumable;
    if (!saved) {
      return;
    }
    sound.unlock();
    void sound.preload();
    setResumable(null);
    clearDay();
    setGame(saved);
    setMode(saved.mode);
    setStage("play");
    setPauseOpen(true);
    const result = await run(() => api.pause(saved.sessionId));
    if (result) {
      // Tin đã có từ trước coi như đã đọc, để không bật lại thông báo cũ.
      setReadCounts(Object.fromEntries(result.game.conversations.map((c) => [c.code, c.messages.length])));
    }
  }

  /** Bỏ mọi trạng thái giao diện của ngày vừa chơi (dùng khi về trang chủ hoặc sang ngày mới). */
  function clearDay() {
    sound.stopAll();
    remindedDue.current = new Set();
    generation.current++;
    turnSeq.current++;
    syncFailures.current = 0;
    if (lapseFrame.current !== null) {
      cancelAnimationFrame(lapseFrame.current);
      lapseFrame.current = null;
    }
    lapseDone.current = null;
    lapseClock.current = null;
    setLapse(null);
    setLapseMinute(null);
    setSceneRoute(null);
    setSceneNote(null);
    setLeaving(null);
    if (leavingTimer.current) {
      clearTimeout(leavingTimer.current);
      leavingTimer.current = null;
    }
    if (sceneNoteTimer.current) {
      clearTimeout(sceneNoteTimer.current);
      sceneNoteTimer.current = null;
    }
    if (cheerTimer.current) {
      clearTimeout(cheerTimer.current);
      cheerTimer.current = null;
    }
    setPhoneScreen("messages");
    setMuted(new Set());
    setReplayCode(null);
    setPendingText(null);
    setBusy(false);
    setError(null);
    setGuideOpen(false);
    setRulesFirst(false);
    setClockHint(false);
    phoneWasOpen.current = false;
    setLeaveAsk(null);
    setFatal(null);
    setPauseOpen(false);
    setReport(null);
    setReviewing(false);
    setPanel(null);
    setPhoneOpen(false);
    setOpenCode(null);
    setPhoneApp(null);
    setFocusCode(null);
    setRoommateAsked(null);
    setNotice(null);
    setReadCounts({});
    setReminders([]);
    setJustLost(0);
    setExpression("NEUTRAL");
    setComment(null);
    setToasts([]);
    setCheer(null);
    setConfirmation(null);
  }

  function showToasts(result: TurnResult) {
    const fresh = result.scoreEvents.map((event) => ({
      id: nextToastId.current++,
      label: event.type === "ABANDONED" ? `Bạn đã bỏ lửng cuộc trò chuyện với ${event.conversation}` : event.label,
      points: event.points,
    }));
    if (fresh.length === 0) {
      return;
    }
    const praise = CHEERS.find((item) => result.scoreEvents.some((event) => event.type === item.type && event.points > 0));
    if (praise) {
      const count = result.game.conversations.filter((c) => c.evidence.some((e) => e.conclusive)).length;
      setCheer({ ...praise, count });
      if (cheerTimer.current) {
        clearTimeout(cheerTimer.current);
      }
      cheerTimer.current = setTimeout(() => setCheer(null), CHEER_MILLISECONDS);
    }
    setToasts((current) => [...current, ...fresh]);
    const ids = new Set(fresh.map((toast) => toast.id));
    setTimeout(() => setToasts((current) => current.filter((toast) => !ids.has(toast.id))), TOAST_MILLISECONDS);
  }

  /**
   * Gọi backend rồi cập nhật màn hình theo kết quả; lỗi thì hiện thông báo và trả về null.
   * `conversation` là cuộc trò chuyện mà lượt này tác động tới; `reading` cho biết người chơi đang nhìn nó.
   */
  /**
   * Cập nhật màn hình theo một kết quả từ máy chủ (một lượt, hoặc một lần đồng bộ đồng hồ).
   * Đọc state qua ref vì lần đồng bộ chạy trong setInterval, nơi state của lần vẽ trước đã cũ.
   */
  function applyResult(
    result: TurnResult,
    conversation: string | null,
    reading: boolean,
    fromTurn: boolean,
    spending = false,
  ) {
    const before = gameRef.current;
    setGame(result.game);
    showToasts(result);
    const types = result.scoreEvents.map((event) => event.type);
    // Tiền tụt mà người chơi không tự bấm chuyển (ví dụ đọc mã OTP cho người khác): số dư và ánh đèn đỏ tới lượt
    // sau. Lệnh chuyển người chơi tự xác nhận thì không đỏ, dù người nhận thật hay lừa, để không lộ đáp án.
    const drop = before ? before.balance - result.game.balance : 0;
    if (drop > 0 && !spending) {
      setJustLost(drop);
      // Ngoại lệ duy nhất được báo ngay: mất tiền là hậu quả người chơi thấy liền.
      sound.play("mat-tien");
    } else if (fromTurn) {
      setJustLost(0);
    }
    if (drop > 0 && spending) {
      // Chuyển khoản thành công: cùng một âm dù người nhận thật hay lừa.
      sound.play("chuyen-khoan");
    }
    if (before && before.sessionId === result.game.sessionId) {
      announceMessages(before, result.game);
    }
    if (result.expression) {
      setExpression(result.expression);
      setComment(result.comment);
    }
    if (conversation) {
      const after = result.game.conversations.find((c) => c.code === conversation);
      if (reading && after) {
        setReadCounts((counts) => ({ ...counts, [conversation]: after.messages.length }));
      }
    }
    // Thua, hết giờ: tự mở biên bản.
    if (result.game.dayOver && !reportRef.current) {
      void showReport(result.game.sessionId);
    }
  }

  /**
   * Âm báo tin mới của người gửi (giống nhau cho người thật và kẻ lừa). Khung chat của người đó đang mở thì
   * ChatScreen tự phát "tinh" theo từng bong bóng; máy đang cất thì rung; đang cầm máy ở chỗ khác thì "tinh" một lần.
   */
  function announceMessages(before: GameView, after: GameView) {
    const { open, code } = phoneView.current;
    let fresh = false;
    for (const conversation of after.conversations) {
      const old = before.conversations.find((c) => c.code === conversation.code);
      const added = conversation.messages.slice(old?.messages.length ?? 0);
      if (!added.some((message) => message.author === "SENDER")) {
        continue;
      }
      if (open && code === conversation.code) {
        continue;
      }
      fresh = true;
    }
    if (fresh) {
      sound.play(open ? "tin-den" : "rung");
    }
  }

  async function run(
    request: () => Promise<TurnResult>,
    conversation: string | null = null,
    reading = false,
    spending = false,
  ): Promise<TurnResult | null> {
    turnSeq.current++;
    const gen = generation.current;
    setBusy(true);
    setError(null);
    setNotice(null);
    setConfirmation(null);
    try {
      const result = await request();
      if (gen !== generation.current) {
        return null;
      }
      turnSeq.current++;
      applyResult(result, conversation, reading, true, spending);
      setNotice(result.notice);
      return result;
    } catch (cause) {
      if (gen !== generation.current) {
        return null;
      }
      if (isFatal(cause) && gameRef.current) {
        failHard(cause, () => {
          setFatal(null);
          void run(request, conversation, reading, spending);
        });
      } else {
        setError(cause instanceof Error ? cause.message : "Có lỗi xảy ra.");
      }
      return null;
    } finally {
      if (gen === generation.current) {
        setBusy(false);
        setPendingText(null);
        setStreamPreview(null);
      }
    }
  }

  async function startDay(character: string) {
    const day = mode === "full" ? Math.min(startDayNumber, unlockedDay) : 1;
    // Bắt đầu ván mới khi còn ván dở đã lưu (sau khi tải lại trang): ván dở đó coi như bỏ.
    if (resumable) {
      await api.abandon(resumable.sessionId).catch(() => undefined);
      setResumable(null);
    }
    await abandonCurrent();
    clearDay();
    setGame(null);
    await startSession(mode, character, day);
  }

  /** Tạo phiên mới ở máy chủ rồi vào màn mở đầu ngày. */
  async function startSession(playMode: string, character: string, day: number) {
    const player = nickname.trim().replace(/\s+/g, " ");
    const started = await run(() =>
      api.start(playMode, player, day, character).catch((cause: unknown) => {
        if (cause instanceof ApiError && cause.code === "BAD_NICKNAME") {
          setNicknameError(cause.message);
          setStage("home");
        }
        throw cause;
      }),
    );
    if (started !== null) {
      saveNickname(player);
      saveSession(started.game.sessionId);
      setStage("intro");
    } else {
      setStage((current) => (current === "play" ? "home" : current));
    }
  }

  /** "Sang ngày mới": máy chủ mở ván ngày kế tiếp (cùng biệt danh), rồi hiện màn mở đầu của ngày đó. */
  async function goNextDay() {
    const previous = report?.sessionId;
    if (!previous || busy) {
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const result = await api.next(previous);
      clearDay();
      gameRef.current = null;
      setGame(result.game);
      saveSession(result.game.sessionId);
      setStage("intro");
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Không mở được ngày mới.");
    } finally {
      setBusy(false);
    }
  }

  /** Vào phòng: đồng hồ ở máy chủ bắt đầu chạy (tin đầu tiên tới đúng lúc bắt đầu ngày). */
  function enterRoom(current: GameView) {
    setStage("play");
    void run(() => api.resume(current.sessionId));
  }

  /** Tạm dừng: đồng hồ ở máy chủ đứng yên cho tới khi bấm Tiếp tục. */
  async function pauseGame() {
    if (clockHint) {
      finishHint("clock");
    }
    const current = gameRef.current;
    if (!current || current.dayOver || reportRef.current) {
      return;
    }
    setPauseOpen(true);
    sound.stopAll();
    await run(() => api.pause(current.sessionId));
  }

  async function resumeGame() {
    const current = gameRef.current;
    setPauseOpen(false);
    setGuideOpen(false);
    if (current) {
      await run(() => api.resume(current.sessionId));
    }
  }

  async function showReport(sessionId: string) {
    sound.stopLoops();
    setPanel(null);
    setPhoneOpen(false);
    setPauseOpen(false);
    if (reportRef.current) {
      setReviewing(false);
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const finished = await api.end(sessionId);
      // Chơi xong một ngày là mở ngày kế ở màn chọn nhân vật (lần sau vào thẳng được).
      if (finished.nextDay) {
        setUnlockedDay(unlockDay(finished.nextDay.number));
      }
      setReport(finished);
      clearSavedSession();
      setOpenCode(null);
      setPhoneApp(null);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Có lỗi xảy ra.");
    } finally {
      setBusy(false);
    }
  }

  /** Mở một lớp phủ ở giữa. Điện thoại vẫn cầm trên tay, trừ màn hẹp thì thu máy lại cho đủ chỗ. */
  function openPanel(next: Panel, focus: string | null = null) {
    setReminders([]);
    setError(null);
    setNotice(null);
    setFocusCode(focus);
    setPanel((current) => (current === next && focus === focusCode ? null : next));
    if (next === "roommate") {
      setRoommateAsked(null);
    }
    if (narrow) {
      setPhoneOpen(false);
    }
  }

  function showPhone() {
    setError(null);
    // Rút máy ra khi đang có tin chưa đọc: thấy màn hình khóa trước, đọc lướt được mà chưa "đã xem".
    if (!phoneOpen && !openCode && !readOnly && unread.length > 0) {
      setPhoneScreen("lock");
    }
    setPhoneOpen(true);
    if (narrow) {
      setPanel(null);
    }
  }

  function openConversation(code: string, source: GameView | null = game, replay = false) {
    setReminders([]);
    setReplayCode(replay ? code : null);
    setPhoneScreen("messages");
    const conversation = source?.conversations.find((c) => c.code === code);
    if (conversation) {
      setReadCounts((counts) => ({ ...counts, [code]: conversation.messages.length }));
    }
    setError(null);
    setConfirmation(null);
    setPhoneApp(null);
    setOpenCode(code);
    showPhone();
  }

  const isUnread = (conversation: ConversationView) => conversation.messages.length > (readCounts[conversation.code] ?? 0);
  const unread = game ? game.conversations.filter(isUnread) : [];
  /** Cuộc gọi đang đổ chuông: phải nghe hoặc từ chối trước khi làm gì với cuộc đó. */
  const incoming = game && !game.dayOver && !report ? (game.conversations.find((c) => c.call === "RINGING") ?? null) : null;
  const errorBanner = error && (
    <p className={styles.error} role="alert">
      {error}
    </p>
  );
  const dueSoonCount =
    game && !game.dayOver && !report && liveMinute !== null
      ? game.conversations.filter(
          (c) =>
            c.status === "OPEN" &&
            !c.decided &&
            c.deadline !== null &&
            toMinutes(c.deadline) > liveMinute &&
            toMinutes(c.deadline) - liveMinute <= DEADLINE_WARNING_MINUTES,
        ).length
      : 0;
  /** Đang đi ngang một cảnh nằm giữa (chưa tới nơi): cảnh đó không có người và vật của nơi tới. */
  const transiting = sceneRoute !== null && sceneRoute.leg < sceneRoute.route.length - 1;
  const scene = (interactive: boolean, onPick: (pick: ScenePick) => void = () => {}, speech: Speech | null = null) => (
    <WorldScene
      key={game?.sessionId ?? "home"}
      character={{ code: player.code, roommate: player.roommate }}
      place={stage === "play" ? (sceneRoute ? sceneRoute.route[sceneRoute.leg] : (game?.place ?? null)) : null}
      time={stage === "play" ? liveTime : null}
      expression={expression}
      unread={stage === "play" && (incoming !== null || (!phoneOpen && (unread.length > 0 || dueSoonCount > 0)))}
      lostMoney={justLost > 0}
      rentNote={game ? `${obligation}\n${formatMoney(game.rent)}\n${game.rentPaid ? "đã đóng" : `hạn ${game.rentDeadline}`}` : null}
      people={
        stage === "play" && !transiting
          ? (game?.people ?? []).map((p) => (leaving && p.code === leaving.person.code ? leaving.person : p))
          : []
      }
      objects={stage === "play" && !transiting ? (game?.objects ?? []) : []}
      interactive={interactive}
      speech={speech}
      stick={stick}
      onPick={onPick}
      clock={lapseClock}
      activity={lapse?.activity ?? null}
      transit={transiting && sceneRoute ? sceneRoute.route[sceneRoute.leg + 1] : null}
      caption={lapse?.caption ?? sceneNote}
      focus={focusPulse}
      reducedMotion={reducedMotion}
      leaving={leaving && !reducedMotion ? leaving.person.code : null}
    />
  );

  // ---------------------------------------------------------------- các màn toàn trang trước khi chơi
  // ------------------------------------------------------------------ âm thanh

  useEffect(() => {
    phoneView.current = { open: phoneOpen, code: openCode };
  }, [phoneOpen, openCode]);

  // Vào màn chơi thì nạp trước các file âm thanh (thiếu file nào bỏ qua file đó). Đang ở giữa ván mà chưa mở khóa
  // âm thanh (tải lại trang khi đang dev, hoặc vào ván không qua nút Bắt đầu / Tiếp tục) thì lần bấm đầu tiên trong
  // màn chơi sẽ mở khóa, vì trình duyệt chỉ cho phát tiếng sau một thao tác của người chơi.
  useEffect(() => {
    if (stage !== "intro" && stage !== "play") {
      return;
    }
    void sound.preload();
    const onGesture = () => {
      sound.unlock();
      void sound.preload();
    };
    window.addEventListener("pointerdown", onGesture, { once: true });
    window.addEventListener("keydown", onGesture, { once: true });
    return () => {
      window.removeEventListener("pointerdown", onGesture);
      window.removeEventListener("keydown", onGesture);
    };
  }, [stage]);

  // Tiếng nền: ngày chuyển dần sang đêm 17:30–19:00, theo cả giờ đang tua trong đoạn thời gian trôi; giảm một nửa
  // khi có cuộc gọi hoặc đang mở biên bản; tắt khi tạm dừng, đang hỏi hủy ván, đang báo lỗi.
  const soundMinute = lapseMinute ?? liveMinute ?? (game ? toMinutes(game.time) : 0);
  const ambienceOn = stage === "play" && game !== null && !pauseOpen && leaveAsk === null && fatal === null;
  const ducked = incoming !== null || phoneApp?.kind === "call" || report !== null;
  const night = nightWeight(soundMinute);
  useEffect(() => {
    sound.ambience({ active: ambienceOn, night, ducked });
  }, [ambienceOn, night, ducked]);

  // Chuông cuộc gọi đến: lặp tới khi nghe, từ chối hoặc thành cuộc gọi nhỡ.
  const callRinging = incoming !== null && stage === "play" && !pauseOpen && fatal === null;
  useEffect(() => {
    sound.loop("chuong-goi", callRinging);
    return () => sound.loop("chuong-goi", false);
  }, [callRinging]);

  // Còn 15 phút trong game tới hạn chờ của một cuộc chưa chốt: hai tiếng bíp, mỗi cuộc một lần.
  useEffect(() => {
    if (!game || game.dayOver || report || pauseOpen || liveMinute === null) {
      return;
    }
    for (const c of game.conversations) {
      if (
        c.status === "OPEN" &&
        !c.decided &&
        c.deadline !== null &&
        toMinutes(c.deadline) > liveMinute &&
        toMinutes(c.deadline) - liveMinute <= DEADLINE_WARNING_MINUTES &&
        !remindedDue.current.has(c.code)
      ) {
        remindedDue.current.add(c.code);
        sound.play("nhac-han");
      }
    }
  }, [game, report, pauseOpen, liveMinute]);

  // Biên bản: tiếng đóng dấu đúng lúc con dấu hiện ra, rồi đoạn vui hoặc buồn tùy danh hiệu (các danh hiệu khác im).
  useEffect(() => {
    if (!report) {
      return;
    }
    const ending =
      report.title === "DETECTIVE" || report.title === "CLEAR_HEADED"
        ? "ket-vui"
        : report.title === "SCAMMED" || report.title === "HERMIT" || report.title === "EASY_PREY"
          ? "ket-buon"
          : null;
    const stamp = setTimeout(() => sound.play("dong-dau"), STAMP_SOUND_DELAY);
    const after = ending ? setTimeout(() => sound.play(ending), STAMP_SOUND_DELAY + ENDING_SOUND_DELAY) : null;
    return () => {
      clearTimeout(stamp);
      if (after) {
        clearTimeout(after);
      }
    };
  }, [report]);

  // Thẻ chờ: vòng tiến độ tính từ lúc mốc tua tới hiện tại xuất hiện; nhấp nhẹ một lần khi hết việc đang mở.
  const nextTarget = game && !game.dayOver ? game.nextEventTime : null;
  useEffect(() => {
    if (!nextTarget || !game) {
      setWaitFrom(null);
      return;
    }
    const at = toMinutes(game.time);
    setWaitFrom((prev) => (prev?.target === nextTarget ? prev : { target: nextTarget, from: at }));
  }, [nextTarget, game]);
  const openCount = game
    ? game.conversations.filter(
        (c) => (c.status === "OPEN" && !c.settled && (!c.decided || c.changeable)) || !!c.pendingTask,
      ).length
    : 0;
  const lastOpenCount = useRef(openCount);
  useEffect(() => {
    if (lastOpenCount.current > 0 && openCount === 0) {
      setWaitPulse((n) => n + 1);
    }
    lastOpenCount.current = openCount;
  }, [openCount]);
  // Phím Space bấm thẻ chờ, trừ khi đang gõ hoặc đang đứng trên một nút, liên kết, hộp thoại.
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== " " || event.repeat || event.ctrlKey || event.metaKey || event.altKey) {
        return;
      }
      // Đang tua giờ: Space bỏ qua chuyển cảnh.
      if (lapseDone.current) {
        event.preventDefault();
        lapseDone.current();
        return;
      }
      const target = event.target as HTMLElement | null;
      if (target?.closest("input, textarea, select, button, a, [contenteditable='true'], [role='dialog']")) {
        return;
      }
      const action = waitAction.current;
      if (!action) {
        return;
      }
      event.preventDefault();
      action();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  useEffect(() => {
    if (reminders.length === 0 && reminderHold.current) {
      reminderHold.current = false;
      if (game) void api.resume(game.sessionId).catch(() => undefined);
    }
  }, [reminders, game]);

  // Nhớ người chơi đã tự mở khung "Hôm nay" trong ván này.
  const taskSession = game?.sessionId ?? null;
  useEffect(() => {
    if (!taskSession) return;
    let pinned = false;
    try {
      pinned = window.localStorage.getItem(TASK_NOTE_KEY + taskSession) === "open";
    } catch {
      pinned = false;
    }
    taskPinned.current = pinned;
    if (pinned) setTaskOpen(true);
  }, [taskSession]);
  // Tự mở 4 giây khi bắt đầu ngày, khi có việc mới hoặc việc vừa xong, rồi tự thu gọn (trừ khi người chơi đã tự mở).
  const runningSession = stage === "play" && game?.clockRunning ? game.sessionId : null;
  useEffect(() => {
    if (runningSession) setDayStarted(runningSession);
  }, [runningSession]);
  const taskSignature =
    stage === "play" && game && dayStarted === game.sessionId
      ? `${game.sessionId}|${game.tasks.map((task) => `${task.conversation}:${task.status}`).join(",")}`
      : "";
  useEffect(() => {
    if (!taskSignature) return;
    if (taskTimer.current !== null) window.clearTimeout(taskTimer.current);
    setTaskOpen(true);
    if (taskPinned.current) return;
    taskTimer.current = window.setTimeout(() => {
      taskTimer.current = null;
      setTaskOpen(false);
    }, TASK_NOTE_AUTO_MS);
  }, [taskSignature]);
  useEffect(
    () => () => {
      if (taskTimer.current !== null) window.clearTimeout(taskTimer.current);
    },
    [],
  );
  const toggleTaskNote = useRef<() => void>(() => undefined);
  toggleTaskNote.current = () => {
    if (!taskSession) return;
    const open = !taskOpen;
    if (taskTimer.current !== null) {
      window.clearTimeout(taskTimer.current);
      taskTimer.current = null;
    }
    setTaskOpen(open);
    taskPinned.current = open;
    try {
      if (open) window.localStorage.setItem(TASK_NOTE_KEY + taskSession, "open");
      else window.localStorage.removeItem(TASK_NOTE_KEY + taskSession);
    } catch {
      // Không lưu được thì chỉ nhớ tới khi tải lại trang.
    }
  };
  // Phím L: thu gọn / mở khung "Hôm nay", trừ khi đang gõ.
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key.toLowerCase() !== "l" || event.repeat || event.ctrlKey || event.metaKey || event.altKey) return;
      const target = event.target as HTMLElement | null;
      if (target?.closest("input, textarea, select, [contenteditable='true']")) return;
      event.preventDefault();
      toggleTaskNote.current();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  if (stage !== "play" || !game) {
    return wrap(
      <>
        {scene(false)}
        <main className={styles.cover}>
          {guideOpen ? (
            <GuideModal onClose={() => setGuideOpen(false)} />
          ) : aboutOpen ? (
            <AboutModal onClose={() => setAboutOpen(false)} />
          ) : stage === "intro" && game && rulesFirst ? (
            <RulesCard
              closeLabel="Đã hiểu, bắt đầu"
              onClose={() => {
                markRulesSeen();
                setRulesFirst(false);
                enterRoom(game);
              }}
            />
          ) : stage === "intro" && game ? (
            <DayIntro game={game} onEnter={() => (rulesSeen() ? enterRoom(game) : setRulesFirst(true))} />
          ) : stage === "leaderboard" ? (
            <LeaderboardScreen
              modes={modes}
              mode={mode}
              onBack={() => setStage("home")}
              onStart={() => {
                sound.unlock();
                setStage("character");
              }}
              onContest={() => {
                setContestFrom("leaderboard");
                setStage("contest");
              }}
            />
          ) : stage === "contest" ? (
            <ContestScreen from={contestFrom} onBack={() => setStage(contestFrom)} />
          ) : stage === "character" ? (
            <CharacterSelect
              busy={busy}
              error={error}
              days={mode === "full" ? (modes?.find((item) => item.code === "full")?.days ?? []) : []}
              unlockedDay={unlockedDay}
              selectedDay={Math.min(startDayNumber, unlockedDay)}
              onSelectDay={setStartDayNumber}
              onChoose={startDay}
              onBack={() => setStage("home")}
            />
          ) : (
            <HomeScreen
              modes={modes}
              mode={mode}
              onMode={setMode}
              nickname={nickname}
              nicknameError={nicknameError}
              onNickname={(value) => {
                setNickname(value);
                setNicknameError(null);
              }}
              onStart={() => {
                sound.unlock();
                setStage("character");
              }}
              onGuide={() => setGuideOpen(true)}
              onAbout={() => setAboutOpen(true)}
              onLeaderboard={() => setStage("leaderboard")}
              onContest={() => {
                setContestFrom("home");
                setStage("contest");
              }}
              weekHolder={weekHolder}
              resume={
                resumable
                  ? { character: resumable.player.name, day: resumable.day.name, time: resumable.time }
                  : null
              }
              onResume={() => void resumeSaved()}
            />
          )}
        </main>
      </>
    );
  }

  // ---------------------------------------------------------------- màn chơi chính
  const sessionId = game.sessionId;
  const readOnly = game.dayOver || report !== null;
  const showingReport = report !== null && !reviewing;
  const open = game.conversations.find((c) => c.code === openCode) ?? null;
  const reportOf = (code: string) => report?.conversations.find((c) => c.code === code);
  // Chỉ lộ sau biên bản: trong ván, chặn người thật hay kẻ lừa trông như nhau.
  const isExposed = (code: string) => reportOf(code)?.scam === true;
  const scamAvatar = (code: string) => (reportOf(code)?.scam ? reportOf(code)?.avatar : null);
  const minutesOf = (tool: string) => game.tools.find((t) => t.code === tool)?.minutes ?? 0;
  const askable = game.conversations.filter((c) => c.status === "OPEN");
  const here = game.places.find((place) => place.current) ?? null;
  const atHome = game.places.length === 0 || game.places[0]?.current === true;
  /** Nơi gần nhất có thể ra kiểm chứng tận nơi (số phút đi). */
  const elsewhere = game.places.filter((place) => !place.current).map((place) => place.minutes);
  const nearest = elsewhere.length > 0 ? Math.min(...elsewhere) : null;
  /** Phòng trọ là địa điểm đầu tiên của danh sách. */
  const home = game.places[0] ?? null;
  const waitUntil = game.nextEventTime ?? game.endTime;
  const waitLabel = game.nextEventTime && game.nextEventTime !== game.endTime
    ? `Chờ tới ${waitUntil}`
    : `Nghỉ tới hết ngày (${waitUntil})`;
  const clockTime = liveTime ?? game.time;
  const now = liveMinute ?? toMinutes(game.time);
  /** Cuộc còn mở, chưa quyết định, hạn chờ còn ở phía trước. */
  const waiting = readOnly
    ? []
    : game.conversations.filter(
        (c) => c.status === "OPEN" && !c.decided && c.deadline !== null && toMinutes(c.deadline) > now,
      );
  const deadlineOf = (c: ConversationView) => toMinutes(c.deadline ?? game.endTime);
  /** Những cuộc sẽ quá hạn nếu cho thời gian trôi tới mốc này. */
  const crossedBy = (until: string) => waiting.filter((c) => deadlineOf(c) <= toMinutes(until));
  /** Sắp quá hạn: rung máy, hiện thẻ nhắc. */
  const dueSoon = waiting
    .filter((c) => deadlineOf(c) - now <= DEADLINE_WARNING_MINUTES)
    .sort((a, b) => deadlineOf(a) - deadlineOf(b));
  /** Phần thời gian chờ còn lại của một cuộc (1 là vừa nhắn tới, 0 là hết hạn); null khi không đếm. */
  const countdownOf = (c: ConversationView) => {
    if (!waiting.includes(c) || c.messages.length === 0) return null;
    const start = toMinutes(c.messages[0].time);
    const end = deadlineOf(c);
    return end > start ? Math.max(0, Math.min(1, (end - now) / (end - start))) : null;
  };
  /** Còn bao nhiêu phút tới hạn tiền trọ; chỉ tính khi chưa đóng và đã tới mốc cảnh báo. */
  const rentMinutesLeft =
    !game.rentPaid && !readOnly && liveMinute !== null && liveMinute >= toMinutes(game.rentWarningTime)
      ? Math.max(0, toMinutes(game.rentDeadline) - liveMinute)
      : null;
  const person = panel === "person" ? (game.people.find((p) => p.code === focusCode) ?? null) : null;
  const object = panel === "object" ? (game.objects.find((o) => o.code === focusCode) ?? null) : null;

  /**
   * Cho thời gian trôi tới tin kế tiếp, kèm chuyển cảnh: cất máy, kim đồng hồ quay, trời đổi theo giờ, chú thích bao
   * lâu đã trôi và chuyện gì đã xảy ra. Xong thì máy rung và hiện thông báo, không tự mở khung chat.
   */
  async function rest() {
    if (readOnly) {
      void showReport(sessionId);
      return;
    }
    // Còn người khác được nhắc ở cùng mốc: hiện thẻ của họ, chưa cho thời gian trôi.
    if (reminders.length > 1) {
      setReminders((codes) => codes.slice(1));
      return;
    }
    reminderHold.current = false;
    setReminders([]);
    setPanel(null);
    setPhoneOpen(false);
    setOpenCode(null);
    const before = game;
    const from = liveMinute ?? toMinutes(before?.time ?? "00:00");
    const result = await run(() => api.waitForNext(sessionId));
    if (!result || !before || result.game.dayOver) {
      return;
    }
    const to = toMinutes(result.game.time);
    if (to <= from) {
      return;
    }
    // Đồng hồ máy chủ đứng trong lúc diễn chuyển cảnh, để giờ không trôi thêm.
    void api.pause(sessionId).catch(() => undefined);
    const events: string[] = [];
    for (const conversation of result.game.conversations) {
      const old = before.conversations.find((c) => c.code === conversation.code);
      if (!old) {
        events.push(`${conversation.sender} nhắn tin cho bạn.`);
      } else if (conversation.messages.length > old.messages.length) {
        events.push(`${conversation.sender} nhắn thêm.`);
      }
    }
    for (const event of result.scoreEvents) {
      if (event.type === "ABANDONED") {
        events.push(`Bạn đã bỏ lửng cuộc trò chuyện với ${event.conversation}.`);
      }
    }
    const scene = before.lapseScene;
    const ringing = result.game.conversations.some((c) => c.call === "RINGING");
    // Dừng đúng mốc nhắc: những người còn đợi mà hạn của họ cách đúng reminderMinutes (như nhau cho thật và lừa).
    const due = result.game.conversations
      .filter(
        (c) =>
          c.status === "OPEN" &&
          !c.decided &&
          c.deadline !== null &&
          toMinutes(c.deadline) - result.game.reminderMinutes === to,
      )
      .map((c) => c.code);
    setReminders(due);
    playLapse({
      hold: due.length > 0,
      from,
      to,
      duration: lapseDuration(to - from, reducedMotion),
      interrupted: events.length > 0 || ringing || due.length > 0,
      activity: scene ?? null,
      // Chữ dẫn chỉ lấy từ hoạt động (cảnh dựng cùng khung hình); không có hoạt động thì chỉ ghi giờ.
      caption: { icon: scene?.icon ?? "dong-ho", text: scene?.narration ?? `Chờ tới ${result.game.time}`, art: scene?.art ?? null },
      interrupt: scene && (events.length > 0 || ringing) ? scene.interrupt : null,
      route: null,
    });
  }

  function playLapse(next: Lapse) {
    sound.loop("dong-ho", true);
    setLapse(next);
    setLapseMinute(next.from);
    lapseClock.current = next.from;
    const legs = next.route?.length ?? 0;
    const startedAt = performance.now();
    const finish = () => {
      if (lapseFrame.current !== null) {
        cancelAnimationFrame(lapseFrame.current);
        lapseFrame.current = null;
      }
      lapseDone.current = null;
      lapseClock.current = null;
      sound.loop("dong-ho", false);
      setLapse(null);
      setLapseMinute(null);
      setSceneRoute(null);
      // Tin hay cuộc gọi tới đúng lúc dừng: máy rung (cảnh tự làm theo tin chưa đọc), máy quay nhích về phía nhân vật.
      if (next.interrupted) {
        setFocusPulse((value) => value + 1);
        if (next.interrupt) {
          setSceneNote({ icon: next.activity?.icon ?? "dong-ho", text: next.interrupt, art: next.activity?.art ?? null });
          if (sceneNoteTimer.current) clearTimeout(sceneNoteTimer.current);
          sceneNoteTimer.current = setTimeout(() => setSceneNote(null), INTERRUPT_NOTE_MILLISECONDS);
        }
      }
      if (next.hold) {
        reminderHold.current = true;
        sound.play("rung");
        return;
      }
      void run(() => api.resume(sessionId));
    };
    lapseDone.current = finish;
    const step = (now: number) => {
      const t = Math.min(1, (now - startedAt) / next.duration);
      // Chậm ở hai đầu, nhanh ở giữa. Giảm chuyển động vẫn tua giờ: chỉ còn nắng đổi dần và số lăn.
      const eased = t < 0.5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2;
      const minute = next.from + (next.to - next.from) * eased;
      lapseClock.current = minute;
      setLapseMinute(Math.round(minute));
      if (legs > 1) {
        const leg = Math.min(legs - 1, Math.floor(t * legs));
        setSceneRoute((current) => (current && current.leg !== leg ? { ...current, leg } : current));
      }
      if (t < 1) {
        lapseFrame.current = requestAnimationFrame(step);
      } else {
        finish();
      }
    };
    lapseFrame.current = requestAnimationFrame(step);
  }

  /** Bấm bất kỳ đâu để bỏ qua chuyển cảnh. */
  function skipLapse() {
    lapseDone.current?.();
  }

  async function moveTo(code: string) {
    const target = game?.places.find((place) => place.code === code);
    if (!target || target.current) {
      setPanel(null);
      return;
    }
    setPanel(null);
    const before = game;
    if (!before) return;
    const from = liveMinute ?? toMinutes(before.time);
    // Đi qua các cảnh nằm giữa (sân, cổng và con hẻm) thay cho màn hình đen; giảm chuyển động thì tới thẳng nơi mới.
    const route = reducedMotion ? [code] : travelRoute(before.place ?? code, code);
    setSceneRoute({ route, leg: 0 });
    sound.play("buoc-chan");
    const result = await run(() => api.move(sessionId, code));
    const to = result ? toMinutes(result.game.time) : from;
    if (!result || result.game.dayOver || to <= from) {
      setSceneRoute(null);
      return;
    }
    // Đồng hồ máy chủ đứng trong lúc diễn đường đi, để giờ không trôi thêm.
    void api.pause(sessionId).catch(() => undefined);
    const arrived = result.game.conversations.some((conversation) => {
      const old = before.conversations.find((c) => c.code === conversation.code);
      return !old || conversation.messages.length > old.messages.length || conversation.call === "RINGING";
    });
    playLapse({
      from,
      to,
      duration: lapseDuration(to - from, reducedMotion),
      interrupted: arrived,
      activity: null,
      caption: { icon: null, text: `${target.name} · ${target.minutes} phút` },
      interrupt: null,
      route,
    });
  }

  /**
   * Hành động chốt của cảnh gặp mặt (nhận hàng, từ chối nhận, rời đi, xong giao dịch ở quầy): bảng nói chuyện đóng
   * ngay, người kia nói câu kết rồi đi khỏi cảnh, xong thì thời gian trôi tới việc kế tiếp như bấm Chờ.
   */
  async function endMeeting(code: string, request: () => Promise<TurnResult | null>) {
    const before = game?.people.find((p) => p.code === code && p.present);
    const result = await request();
    const after = result?.game.people.find((p) => p.code === code);
    if (!result || !before || !after || after.present) {
      return;
    }
    setPanel(null);
    const line = after.messages.filter((m) => m.author !== "PLAYER").pop()?.text ?? "";
    setLeaving({ person: { ...after, present: true, image: before.image }, line });
    if (leavingTimer.current) clearTimeout(leavingTimer.current);
    leavingTimer.current = setTimeout(
      () => {
        leavingTimer.current = null;
        setLeaving(null);
        // Hết việc trong ngày thì không tự mở bảng Đi ngủ; người chơi tự bấm.
        if (!gameRef.current?.canSleep) waitAction.current?.();
      },
      reducedMotion ? REDUCED_LEAVE_MILLISECONDS : LEAVE_MILLISECONDS,
    );
  }

  /** Gặp người ngoài đời: mở bảng nói chuyện; máy chủ ghi lại việc đã ra tận nơi tìm (không tốn thời gian). */
  function meet(code: string) {
    sound.play("go-cua");
    openPanel("person", code);
    void run(() => api.inspect(sessionId, code));
  }

  async function inspect(code: string) {
    openPanel("object", code);
    setPanel("object");
    await run(() => api.inspect(sessionId, code));
  }

  function pick(target: ScenePick) {
    const [kind, code] = target.split(":");
    if (kind === "bed") {
      if (game?.canSleep) {
        openPanel("sleep");
      } else {
        void rest();
      }
    } else if (kind === "go") {
      void moveTo(code);
    } else if (kind === "person") {
      meet(code);
    } else if (kind === "object") {
      void inspect(code);
    } else if (kind === "phone") {
      showPhone();
    } else {
      openPanel(kind as Panel);
    }
  }

  /** Nghe máy thì mở luôn khung chat để lời người gọi hiện lần lượt; từ chối thì tin nhắn lại tới như thường. */
  async function answerCall(code: string, accept: boolean) {
    const result = await run(() => api.answer(sessionId, code, accept), code, accept);
    if (result && accept) {
      setPhoneOpen(true);
      openConversation(code, result.game, true);
    }
  }

  async function call(code: string) {
    setPhoneApp({ kind: "call", lines: null });
    sound.loop("tut-cho", true);
    const [result] = await Promise.all([run(() => api.useTool(sessionId, code, TOOL_CALL), code, true), wait(RING_MILLISECONDS)]);
    sound.loop("tut-cho", false);
    const answer = result?.game.conversations.find((c) => c.code === code)?.evidence.find((item) => item.kind === "CALL");
    setPhoneApp(result ? { kind: "call", lines: answer ? [answer.text] : [] } : null);
  }

  /** Việc nên làm tiếp khi cuộc đang mở đã xong: xem tin khác đang chờ, hoặc cho thời gian trôi. */
  function nextStepOf(conversation: ConversationView): NextStep | null {
    if (readOnly || !conversation.settled) {
      return null;
    }
    const other = unread.find((c) => c.code !== conversation.code);
    if (other) {
      return { text: `${other.sender} đang chờ bạn trả lời.`, label: "Xem tin", run: () => openConversation(other.code) };
    }
    const done =
      game?.rentPaid && conversation.code === player.obligationConversation
        ? `${obligation} đã trả xong.`
        : `Xong việc với ${conversation.sender}.`;
    return { text: done, label: waitLabel, run: () => void rest() };
  }

  /** Các lệnh chuyển khoản hay đường link còn mở trong tin nhắn, cho ứng dụng Ngân hàng và Trình duyệt. */
  const actionsOfType = (type: ActionView["type"]): PendingAction[] =>
    game.conversations
      .filter((conversation) => conversation.status === "OPEN")
      .flatMap((conversation) =>
        conversation.actions.filter((action) => action.type === type).map((action) => ({ conversation, action })),
      );
  const openAction = (item: PendingAction) => {
    openConversation(item.conversation.code);
    setPhoneApp({ kind: "action", action: item.action });
  };
  const toHome = () => setPhoneScreen("home");

  const phone = (
    <PhoneFrame time={clockTime} onClose={() => setPhoneOpen(false)}>
      {errorBanner}
      {incoming && !readOnly ? (
        <IncomingCallScreen
          conversation={incoming}
          answerMinutes={game.answerMinutes}
          busy={busy}
          onAnswer={(accept) => void answerCall(incoming.code, accept)}
        />
      ) : open && phoneApp?.kind === "call" ? (
        <CallScreen
          conversation={open}
          lines={phoneApp.lines}
          onClose={() => {
            sound.loop("tut-cho", false);
            sound.play("cup-may");
            setPhoneApp(null);
          }}
        />
      ) : open && phoneApp?.kind === "action" ? (
        <ActionScreen
          conversation={open}
          action={phoneApp.action}
          balance={game.balance}
          busy={busy}
          onCancel={() => setPhoneApp(null)}
          onConfirm={async () => {
            if (phoneApp.action.type !== "TRANSFER") {
              sound.play("chot");
            }
            await run(
              () => api.performAction(sessionId, open.code, phoneApp.action.code),
              open.code,
              true,
              phoneApp.action.type === "TRANSFER",
            );
            setPhoneApp(null);
          }}
        />
      ) : open ? (
        <ChatScreen
          key={open.code}
          conversation={open}
          typing={game.typing}
          replayAfter={replayCode === open.code ? -1 : undefined}
          highlight={readOnly && highlight?.conversation === open.code ? highlight : null}
          waitingUntil={countdownOf(open) !== null ? open.deadline : null}
          now={clockTime}
          hints={{ input: hintOn("input"), actions: hintOn("actions") }}
          onHintDone={finishHint}
          onHintsOff={skipHints}
          busy={busy}
          readOnly={readOnly}
          exposed={isExposed(open.code)}
          avatar={scamAvatar(open.code)}
          pendingText={pendingText}
          preview={streamPreview?.code === open.code ? streamPreview.bubbles : null}
          confirmation={confirmation}
          callMinutes={minutesOf(TOOL_CALL)}
          nextStep={nextStepOf(open)}
          onBack={() => {
            setConfirmation(null);
            setOpenCode(null);
          }}
          onSend={(text) => {
            sound.play("gui-tin");
            setPendingText(text);
            const code = open.code;
            void run(
              () =>
                api.sendMessageStreaming(sessionId, code, text, (bubbles) =>
                  setStreamPreview(bubbles && bubbles.length ? { code, bubbles } : null),
                ),
              code,
              true,
            );
          }}
          onCall={() => void call(open.code)}
          onBlock={() =>
            setConfirmation({
              question: `Chặn và báo cáo ${open.sender}? Việc này không hoàn tác được.`,
              confirmLabel: "Chặn và báo cáo",
              run: () => void run(() => api.useTool(sessionId, open.code, TOOL_BLOCK), open.code, true),
            })
          }
          onAction={(action) => setPhoneApp({ kind: "action", action })}
          onDecide={(decision, label) =>
            setConfirmation({
              question: decisionQuestion(decision, label, open, player.shortName),
              confirmLabel: label,
              run: () => void run(() => api.decide(sessionId, open.code, decision), open.code, true),
            })
          }
          onOpenMap={
            nearest === null || open.status !== "OPEN" ? null : { minutes: nearest, run: () => openPanel("map") }
          }
          onLookup={atHome && open.lookups.length > 0 ? () => openPanel("laptop", open.code) : null}
          lookupMinutes={minutesOf(TOOL_LOOKUP)}
          onAskRoommate={atHome && open.status === "OPEN" ? () => openPanel("roommate", open.code) : null}
          roommateMinutes={minutesOf(TOOL_ROOMMATE)}
          goHome={atHome || !home ? null : { minutes: home.minutes, run: () => void moveTo(home.code) }}
          onAnswerConfirmation={(confirmed) => {
            const pending = confirmation;
            setConfirmation(null);
            if (confirmed) {
              sound.play("chot");
              pending?.run();
            }
          }}
        />
      ) : phoneScreen === "lock" ? (
        <LockScreen
          time={clockTime}
          notifications={unread}
          muted={muted}
          onOpen={(code) => openConversation(code)}
          onToggleMute={(code) => {
            const next = new Set(muted);
            if (!next.delete(code)) {
              next.add(code);
            }
            setMuted(next);
          }}
          onUnlock={() => setPhoneScreen("messages")}
        />
      ) : phoneScreen === "home" ? (
        <PhoneHomeScreen
          unreadCount={unread.length}
          balance={game.balance}
          links={actionsOfType("OPEN_LINK").length}
          onOpen={setPhoneScreen}
        />
      ) : phoneScreen === "contacts" ? (
        <ContactsApp
          contacts={game.conversations.filter((conversation) => conversation.contact)}
          roommate={ROOMMATE_NAME}
          callMinutes={minutesOf(TOOL_CALL)}
          readOnly={readOnly}
          busy={busy}
          onMessage={(code) => openConversation(code)}
          onCall={(code) => {
            openConversation(code);
            void call(code);
          }}
          onBack={toHome}
        />
      ) : phoneScreen === "notes" ? (
        <NotesApp storageKey={`ddbl.notes.${sessionId}`} onBack={toHome} />
      ) : phoneScreen === "bank" ? (
        <BankApp
          balance={game.balance}
          rent={game.rent}
          rentDeadline={game.rentDeadline}
          rentPaid={game.rentPaid}
          transfers={actionsOfType("TRANSFER")}
          onOpen={openAction}
          onBack={toHome}
        />
      ) : phoneScreen === "browser" ? (
        <BrowserApp links={actionsOfType("OPEN_LINK")} onOpen={openAction} onBack={toHome} />
      ) : (
        <>
          <header className={styles.listHeader}>
            <button type="button" className={styles.appsButton} onClick={toHome} aria-label="Màn hình chính">
              <Icon name="ung-dung" size={20} />
            </button>
            <h1>Tin nhắn</h1>
            {unread.length > 0 && <span className={styles.newBadge}>{unread.length} tin mới</span>}
          </header>
          <div className={styles.list}>
            {[...game.conversations].reverse().map((conversation) => (
              <ConversationRow
                key={conversation.code}
                conversation={conversation}
                unread={isUnread(conversation)}
                exposed={isExposed(conversation.code)}
                avatar={scamAvatar(conversation.code)}
                countdown={countdownOf(conversation)}
                dueSoon={dueSoon.includes(conversation)}
                onOpen={() => openConversation(conversation.code)}
              />
            ))}
          </div>
          <div className={styles.listFooter}>
            <Button variant={readOnly ? "primary" : "secondary"} disabled={busy} onClick={() => void rest()}>
              {readOnly ? (report ? "Xem biên bản" : "Hết ngày rồi. Xem biên bản") : waitLabel}
            </Button>
          </div>
        </>
      )}
    </PhoneFrame>
  );

  // Tờ "Hôm nay của …" thay cho nhãn "Việc tiếp theo": việc bắt buộc và dấu đã xử lý, dưới là bước kế tiếp.
  const taskNote = (
    <div className={styles.taskHead}>
      {game.tasks.length > 0 ? (
        <TaskNote owner={game.player.shortName} tasks={game.tasks} plans={game.plans} compact />
      ) : (
        <span className={styles.guideCaption}>Việc tiếp theo</span>
      )}
      {!readOnly && (
        <button
          type="button"
          className={styles.taskToggle}
          aria-expanded
          aria-label="Thu gọn (phím L)"
          title="Thu gọn (phím L)"
          onClick={() => toggleTaskNote.current()}
        >
          <Icon name="quay-lai" size={20} />
        </button>
      )}
    </div>
  );
  // Dòng thu gọn: số việc bắt buộc chưa xong và hạn gần nhất.
  const tasksLeft = game.tasks.filter((task) => task.status !== "HANDLED");
  const nearestDeadline = tasksLeft
    .map((task) => task.deadline)
    .filter((deadline): deadline is string => deadline !== null)
    .sort((a, b) => toMinutes(a) - toMinutes(b))[0];
  const taskBarText =
    tasksLeft.length === 0
      ? "Hôm nay · xong hết việc"
      : `Hôm nay · ${tasksLeft.length} việc${nearestDeadline ? ` · gần nhất ${nearestDeadline}` : ""}`;
  // Thẻ "việc tiếp theo": luôn nói cho người chơi biết bước kế là gì.
  const newest = unread[unread.length - 1] ?? null;
  // Còn bỏ ngỏ: cuộc chưa chốt, mới hẹn lại (hẹn lại chưa phải lời cuối), hoặc đã nhận lời mà chưa làm xong.
  const pending = game.conversations.filter(
    (c) => (c.status === "OPEN" && !c.settled && (!c.decided || c.changeable)) || !!c.pendingTask,
  );
  const guide = readOnly ? (
    <section className={styles.guide}>
      {taskNote}
      <p>Hết ngày rồi. Xem thử hôm nay bạn đã tỉnh táo tới đâu.</p>
      <div className={styles.guideButtons}>
        <Button disabled={busy} onClick={() => void showReport(sessionId)}>
          Xem biên bản
        </Button>
      </div>
    </section>
  ) : newest ? (
    <section className={styles.guide}>
      {taskNote}
      <p>Điện thoại đang rung. {newest.sender} vừa nhắn cho bạn.</p>
      <div className={styles.guideButtons}>
        <Button disabled={busy} onClick={() => openConversation(newest.code)}>
          Mở tin nhắn
        </Button>
      </div>
    </section>
  ) : busy ? null : game.canSleep && pending.length === 0 ? (
    <section className={styles.guide}>
      {taskNote}
      <p>{obligation} đã trả, mọi tin hôm nay đã tới và bạn đã chốt hết. Đi ngủ để kết thúc ngày, hoặc thức tới hết giờ.</p>
      <div className={styles.guideButtons}>
        <Button onClick={() => openPanel("sleep")}>Đi ngủ</Button>
        <Button variant="secondary" onClick={() => void rest()}>
          {waitLabel}
        </Button>
      </div>
    </section>
  ) : pending.length > 0 ? (
    <section className={styles.guide}>
      {taskNote}
      <p>
        Còn bỏ ngỏ:{" "}
        {pending
          .map((c) =>
            c.pendingTask
              ? `${c.sender} (còn phải ${c.pendingTask})`
              : c.decision === "HEN_LAI"
                ? `${c.sender} (đã hẹn lại, chưa trả lời dứt khoát)`
                : c.changeable
                  ? `${c.sender} (mới nhận lời, chưa làm)`
                : c.sender,
          )
          .join(", ")}
        .
        <span className={styles.guideMore}>
          {" "}
          Trả lời tiếp, kiểm chứng (gọi lại số đã lưu, tra cứu trên laptop, hỏi {ROOMMATE_NAME}, ra tận nơi xem), chặn
          nếu thấy lừa, hoặc để đó.
        </span>
      </p>
      <div className={styles.guideButtons}>
        <Button onClick={() => openConversation(pending[pending.length - 1].code)}>Mở điện thoại</Button>
        <Button variant="secondary" onClick={() => void rest()}>
          {waitLabel}
        </Button>
      </div>
    </section>
  ) : (
    <section className={styles.guide}>
      {taskNote}
      <p>Tạm thời không còn việc gì đang chờ.</p>
      <div className={styles.guideButtons}>
        <Button onClick={() => void rest()}>{waitLabel}</Button>
      </div>
    </section>
  );


  const ringing = unread.filter((c) => !muted.has(c.code)).pop() ?? null;
  const lastSender = ringing?.messages.filter((message) => message.author === "SENDER").pop();
  const lastLine = lastSender?.card ? "Đã gửi thông tin chuyển khoản" : lastSender?.text;
  const urgent = dueSoon.find((c) => !(phoneOpen && openCode === c.code)) ?? null;
  /** Thẻ nhắc của lần bấm Chờ vừa dừng (chỉ người còn đang đợi). */
  const reminded = lapse ? null : (reminders.map((code) => waiting.find((c) => c.code === code)).find(Boolean) ?? null);
  /** Mở tin của người được nhắc: cho đồng hồ chạy lại rồi vào khung chat. */
  const openReminded = (code: string) => openConversation(code);
  /** Thẻ thông báo trên cùng đang hiện (cuộc gọi đến, nhắc, sắp quá hạn, tin mới). */
  const topAlert = !readOnly && (!!incoming || !!reminded || !!urgent || !!ringing);
  const idle = (
    <div className={styles.idle}>
      {/* Cuộc gọi đến gấp nhất; rồi tới sắp hết hạn chờ; rồi tới tin chưa đọc. */}
      {incoming && !readOnly ? (
        <div className={styles.alert} role="alertdialog" aria-label={`${incoming.sender} đang gọi`}>
          <Avatar name={incoming.sender} image={incoming.avatar} size={48} />
          <span className={styles.alertText}>
            <strong>{incoming.sender}</strong>
            <span>Đang gọi đến…</span>
          </span>
          <button type="button" className={styles.alertOpen} disabled={busy} onClick={() => void answerCall(incoming.code, false)}>
            Từ chối
          </button>
          <button type="button" className={styles.alertOpen} disabled={busy} onClick={() => void answerCall(incoming.code, true)}>
            Nghe
          </button>
        </div>
      ) : reminded && !readOnly ? (
        <div className={styles.alert} role="alert">
          <Avatar name={reminded.sender} image={reminded.avatar} size={48} />
          <span className={styles.alertText}>
            <strong>{reminded.sender}</strong>
            <span>
              Vẫn đang chờ bạn trả lời (tới {reminded.deadline})
            </span>
          </span>
          <button type="button" className={styles.alertOpen} disabled={busy} onClick={() => openReminded(reminded.code)}>
            Mở tin nhắn
          </button>
        </div>
      ) : urgent ? (
        <button type="button" className={styles.alert} onClick={() => openConversation(urgent.code)}>
          <Avatar name={urgent.sender} image={urgent.avatar} size={48} />
          <span className={styles.alertText}>
            <strong>{urgent.sender}</strong>
            <span>
              {urgent.sender} chờ bạn tới {urgent.deadline}
            </span>
          </span>
          <span className={styles.alertOpen}>Mở</span>
        </button>
      ) : ringing && !readOnly ? (
        <>
          <button type="button" className={styles.alert} onClick={() => openConversation(ringing.code)}>
            <Avatar name={ringing.sender} image={ringing.avatar} size={48} />
            <span className={styles.alertText}>
              <strong>{ringing.sender}</strong>
              <span>{lastLine ?? "Tin nhắn mới"}</span>
            </span>
            <span className={styles.alertOpen}>Mở</span>
          </button>
          {hintOn("buzz") && ringing.request === null && (
            <Hint text={HINT_TEXT.buzz} onDone={() => finishHint("buzz")} onSkipAll={skipHints} />
          )}
        </>
      ) : (
        <span />
      )}
      {errorBanner}
      {guide &&
        (taskOpen || readOnly ? (
          // Đang có thẻ thông báo ở trên cùng thì bỏ câu dẫn và nút, tránh báo trùng.
          (!topAlert || game.tasks.length > 0) && (
            <div className={`${styles.guideWrap} ${topAlert ? styles.guideQuiet : ""}`}>{guide}</div>
          )
        ) : (
          <button
            type="button"
            className={styles.taskBar}
            aria-expanded={false}
            title="Mở lịch hôm nay (phím L)"
            onClick={() => toggleTaskNote.current()}
          >
            <span>{taskBarText}</span>
            <Icon name="quay-lai" size={16} />
          </button>
        ))}
    </div>
  );

  // Lời Phúc hoặc người ngoài đời hiện thành bong bóng thoại trên đầu họ, không nằm trong bảng ở giữa.
  const lastReply = person?.messages.filter((message) => message.author !== "PLAYER").pop()?.text;
  const speech: Speech | null =
    panel === "roommate"
      ? {
          speaker: "roommate",
          name: ROOMMATE_NAME,
          text:
            roommateAnswer(game.conversations.find((c) => c.code === roommateAsked))?.text ??
            (busy && roommateAsked ? null : "Sao đấy? Đưa tao coi tin của ai?"),
        }
      : leaving
        ? { speaker: leaving.person.code, name: leaving.person.name, text: leaving.line }
        : person?.present && (pendingText || lastReply)
        ? { speaker: person.code, name: person.name, text: pendingText ? null : (lastReply ?? null) }
        : null;

  /** Đang cầm máy trên tay (cột phải). */
  const holding = phoneOpen && !showingReport;
  /** Màn hẹp: máy đã thu lại để nhường chỗ cho lớp phủ; nút nổi đưa về đúng cuộc đang chat. */
  const minimized = narrow && !holding && panel !== null && open !== null && !showingReport;

  // Nút thay cho từng vật thể quanh đây. Cầm máy thì vẫn còn, xếp thành hàng ngang dưới cột giữa.
  // Thẻ chờ: cụm riêng, tách khỏi các nút vật thể.
  const sleeping = game.canSleep && !readOnly;
  const crossing = sleeping || readOnly ? [] : crossedBy(waitUntil);
  const lapseScene = game.lapseScene;
  const reachesEnd = !game.nextEventTime || game.nextEventTime === game.endTime;
  const waitLabel2 = readOnly
    ? "Xem biên bản"
    : sleeping
      ? "Đi ngủ"
      : (lapseScene?.label ?? (reachesEnd ? "Nghỉ tới hết ngày" : `Chờ tới ${waitUntil}`));
  const waitCaption = readOnly
    ? "Ngày đã kết thúc"
    : sleeping
      ? "Kết thúc ngày sớm"
      : crossing.length > 0
        ? `${crossing.map((c) => c.sender).join(", ")} đang chờ bạn tới ${crossing[0].deadline}`
        : `tới ${waitUntil}`;
  const waitProgress =
    !sleeping && !readOnly && waitFrom && waitFrom.target === game.nextEventTime
      ? (now - waitFrom.from) / Math.max(1, toMinutes(waitFrom.target) - waitFrom.from)
      : null;
  const waitDisabled = busy || showingReport;
  const onWait = () => (sleeping ? openPanel("sleep") : void rest());
  waitAction.current =
    waitDisabled || pauseOpen || lapse || sceneRoute || leaveAsk !== null || fatal !== null || panel === "sleep" ? null : onWait;
  const waitCard = (
    <WaitCard
      label={waitLabel2}
      caption={waitCaption}
      icon={readOnly ? "ghi-chu" : sleeping ? "trang" : (lapseScene?.icon ?? null)}
      kind={sleeping ? "sleep" : "wait"}
      urgent={crossing.length > 0}
      progress={waitProgress}
      pulse={waitPulse}
      disabled={waitDisabled}
      onClick={onWait}
    />
  );

  const dockButtons = (
    <>
      {!holding && (
        <ToolButton
          icon="thong-bao"
          label={unread.length > 0 ? `Điện thoại (${unread.length})` : "Điện thoại"}
          disabled={showingReport}
          onClick={showPhone}
        />
      )}
      {atHome && (
        <>
          <ToolButton
            icon="laptop"
            label="Tra cứu"
            minutes={minutesOf(TOOL_LOOKUP)}
            active={panel === "laptop"}
            disabled={readOnly}
            onClick={() => openPanel("laptop", holding ? openCode : null)}
          />
          <ToolButton
            icon="chia-se"
            label={`Hỏi ${ROOMMATE_NAME}`}
            minutes={minutesOf(TOOL_ROOMMATE)}
            active={panel === "roommate"}
            disabled={readOnly}
            onClick={() => openPanel("roommate", holding ? openCode : null)}
          />
        </>
      )}
      {game.people.map((p) => (
        <ToolButton
          key={p.code}
          icon="chia-se"
          label={`Gặp ${p.name}`}
          active={panel === "person" && focusCode === p.code}
          disabled={readOnly}
          onClick={() => meet(p.code)}
        />
      ))}
      {game.places.some((place) => place.current && place.counter) && (
        <ToolButton
          icon="tien"
          label="Quầy giao dịch"
          minutes={game.counterMinutes}
          active={panel === "counter"}
          disabled={readOnly}
          onClick={() => openPanel("counter")}
        />
      )}
      {game.objects.map((o) => (
        <ToolButton
          key={o.code}
          icon="da-xem"
          label={o.name}
          minutes={o.text === null ? o.minutes : 0}
          active={panel === "object" && focusCode === o.code}
          disabled={readOnly || busy}
          onClick={() => void inspect(o.code)}
        />
      ))}
      <ToolButton
        icon="ban-do"
        label="Bản đồ"
        active={panel === "map"}
        disabled={showingReport}
        onClick={() => openPanel("map")}
      />
    </>
  );

  return wrap(
    <>
      {scene(panel === null && !showingReport && !busy && !sceneRoute && !lapse, pick, speech)}
      <main className={`${styles.stage} ${holding ? styles.phoneOpen : ""}`} inert={pauseOpen || leaveAsk !== null || fatal !== null}>
        <aside className={styles.hud} aria-label="Chỉ số">
          <div className={styles.clockRow}>
            <div className={styles.clock}>
              <DayClock time={clockTime} weekday={game.day.weekday} paused={(game.paused && !lapse) || readOnly} rolling={lapse !== null} />
            </div>
            {!readOnly && (
              <button type="button" className={styles.pauseButton} onClick={() => void pauseGame()}>
                Tạm dừng
              </button>
            )}
            <SoundControls compact />
          </div>
          {clockHint && hintOn("clock") && !readOnly && (
            <Hint text={HINT_TEXT.clock} onDone={() => finishHint("clock")} onSkipAll={skipHints} />
          )}
          <BalanceBar balance={game.balance} rent={game.rent} rentDeadline={game.rentDeadline} rentPaid={game.rentPaid} justLost={justLost} />
          {rentMinutesLeft !== null && (
            <p className={styles.rentWarning} role="alert">
              Còn {rentMinutesLeft} phút tới hạn {lower(obligation)} ({game.rentDeadline}) mà bạn chưa trả.
            </p>
          )}
          <AlertMeter score={game.score} basis={game.scoreBasis} />
          <div className={styles.mood}>
            <img className={styles.face} src={playerPortraitUrl(expression, player.code)} alt="" />
            {/* Nơi đang đứng luôn hiện; nhận xét của trọng tài (nếu có) nằm bên dưới, không thay thế. */}
            <div className={styles.moodText}>
              <span className={styles.here}>Đang ở: {here ? here.name : "Phòng trọ"}</span>
              {comment && <p>{comment}</p>}
            </div>
          </div>
          <ScoreToast toasts={toasts} />
        </aside>

        <div className={styles.center}>
          {/* Hỏi Phúc, nói chuyện với người ngoài đời: bảng dồn xuống dưới, chừa chỗ cho bong bóng thoại trên đầu họ. */}
          <div className={`${styles.centerMain} ${!showingReport && (panel === "roommate" || person !== null) ? styles.centerLow : ""}`}>
            {showingReport ? (
              <div className={styles.scroll}>
                <ReportCard
                  report={report}
                  onRestart={() => void goHome()}
                  onReplay={() => void restartDay()}
                  onNextDay={report.nextDay ? () => void goNextDay() : undefined}
                  busy={busy}
                  onReview={(focus) => {
                    setReviewing(true);
                    setPhoneOpen(true);
                    if (focus) {
                      setOpenCode(focus.conversation);
                      setHighlight(
                        focus.message === null
                          ? null
                          : { conversation: focus.conversation, message: focus.message, label: focus.label },
                      );
                    } else {
                      setHighlight(null);
                    }
                  }}
                />
              </div>
            ) : panel === "laptop" ? (
              <LaptopScreen
                conversations={readOnly ? [] : game.conversations}
                minutes={minutesOf(TOOL_LOOKUP)}
                busy={busy}
                notice={notice}
                focus={focusCode}
                onLookup={(code, lookup) => void run(() => api.useTool(sessionId, code, TOOL_LOOKUP, lookup), code)}
                onClose={() => setPanel(null)}
              />
            ) : panel === "roommate" ? (
              <RoommateBubble
                name={ROOMMATE_NAME}
                conversations={readOnly ? [] : askable}
                minutes={minutesOf(TOOL_ROOMMATE)}
                busy={busy}
                focus={focusCode}
                asked={roommateAsked}
                onAsk={(code) => {
                  setRoommateAsked(code);
                  const known = roommateAnswer(game.conversations.find((c) => c.code === code));
                  if (!known) {
                    void run(() => api.useTool(sessionId, code, TOOL_ROOMMATE), code);
                  }
                }}
                onClose={() => setPanel(null)}
              />
            ) : panel === "map" ? (
              <QuickTravelMap places={game.places} busy={busy || readOnly} onGo={(code) => void moveTo(code)} onClose={() => setPanel(null)} />
            ) : person ? (
              <TalkPanel
                person={person}
                busy={busy}
                pendingText={pendingText}
                onSay={(text) => {
                  sound.play("gui-tin");
                  setPendingText(text);
                  void run(() => api.talk(sessionId, person.code, text));
                }}
                onReceive={() => {
                  sound.play("chot");
                  void endMeeting(person.code, () => run(() => api.receive(sessionId, person.code)));
                }}
                onRefuse={() => void endMeeting(person.code, () => run(() => api.leave(sessionId, person.code, true)))}
                onLeave={() => void endMeeting(person.code, () => run(() => api.leave(sessionId, person.code, false)))}
                onClose={() => setPanel(null)}
              />
            ) : object ? (
              <ObjectCard object={object} onClose={() => setPanel(null)} />
            ) : panel === "counter" ? (
              <CounterPanel
                place={game.places.find((place) => place.current)?.name ?? ""}
                transfers={actionsOfType("TRANSFER")}
                minutes={game.counterMinutes}
                busy={busy || readOnly}
                onTransfer={(item) => {
                  // Hoàn tất giao dịch: nhân viên ở quầy chào rồi rời cảnh, như mọi cảnh gặp mặt.
                  const teller = game.people.find((p) => p.present);
                  const request = () =>
                    run(
                      () => api.performAction(sessionId, item.conversation.code, item.action.code, "QUAY"),
                      item.conversation.code,
                      false,
                      true,
                    );
                  void (teller ? endMeeting(teller.code, request) : request());
                }}
                onClose={() => setPanel(null)}
              />
            ) : panel === "sleep" && game.canSleep ? (
              <section className={styles.guide} role="dialog" aria-label="Đi ngủ sớm">
                <span className={styles.guideCaption}>Đi ngủ sớm</span>
                <p>
                  Ngày kết thúc ngay lúc {clockTime}. Ai nhắn tới sau giờ này bạn sẽ không gặp; ai đang chờ bạn trả lời
                  thì coi như bị bỏ lỡ.
                </p>
                <div className={styles.guideButtons}>
                  <Button disabled={busy} onClick={() => void showReport(sessionId)}>
                    Đi ngủ
                  </Button>
                  <Button variant="secondary" disabled={busy} onClick={() => setPanel(null)}>
                    Thức tiếp
                  </Button>
                </div>
              </section>
            ) : holding || lapse ? null : (
              idle
            )}
            {panel !== null && !showingReport && errorBanner}
          </div>
          {holding && (
            <nav className={styles.dockRow} aria-label="Vật thể quanh đây">
              {dockButtons}
            </nav>
          )}
          {holding && <div className={styles.waitRow}>{waitCard}</div>}
        </div>

        {holding ? (
          <aside className={styles.side} aria-label="Điện thoại">
            {phone}
          </aside>
        ) : (
          <aside className={styles.dock} aria-label="Vật thể quanh đây">
            {dockButtons}
            <div className={styles.waitSlot}>{waitCard}</div>
          </aside>
        )}
      </main>
      {minimized && open && (
        <button type="button" className={styles.phoneBubble} onClick={showPhone}>
          <Avatar name={open.sender} image={scamAvatar(open.code) ?? open.avatar} size={40} />
          <span>
            Quay lại chat
            <small>{open.sender}</small>
          </span>
        </button>
      )}
      {panel === null && !showingReport && !typing && !(narrow && holding) && <VirtualJoystick stick={stick} />}
      {cheer && (
        <button type="button" className={styles.cheer} onClick={() => setCheer(null)} aria-live="polite">
          {cheer.type === "VERIFIED" ? (
            <Stamp image={VERIFIED_STAMP} label="Đã xác minh" ink="primary" size={96} />
          ) : (
            <span className={styles.cheerBadge}>
              <Icon name="khien" size={48} />
            </span>
          )}
          <span className={styles.cheerText}>
            <strong>{cheer.title}</strong>
            <span>{cheer.text}</span>
          </span>
          <span className={styles.cheerCount}>
            <strong>{cheer.count}</strong>
            <small>việc đã kiểm chứng</small>
          </span>
        </button>
      )}
      {pauseOpen && (
        <div className={`${styles.pauseLayer} ${styles.pausedLayer}`}>
          {guideOpen ? (
            <GuideModal closeLabel="Quay lại" onClose={() => setGuideOpen(false)} />
          ) : (
            <section className={styles.pauseCard} role="dialog" aria-label="Tạm dừng">
              <h1>Đang tạm dừng</h1>
              <p>Đồng hồ trong ngày đứng yên ở {clockTime}.</p>
              <SoundControls />
              <Button disabled={busy} onClick={() => void resumeGame()}>
                Tiếp tục
              </Button>
              <Button variant="secondary" disabled={busy} onClick={() => setLeaveAsk("restart")}>
                Chơi lại từ đầu
              </Button>
              <Button variant="secondary" disabled={busy} onClick={() => setLeaveAsk("home")}>
                Về trang chủ
              </Button>
              <Button variant="secondary" onClick={() => setGuideOpen(true)}>
                Hướng dẫn
              </Button>
            </section>
          )}
        </div>
      )}
      {leaveAsk && (
        <div className={styles.pauseLayer}>
          <section className={styles.pauseCard} role="alertdialog" aria-label="Hủy ván này?">
            <h1>{leaveAsk === "restart" ? "Chơi lại từ đầu?" : "Về trang chủ?"}</h1>
            <p>Ván này sẽ bị hủy và không được tính điểm.</p>
            <Button onClick={() => void (leaveAsk === "restart" ? restartDay() : goHome())}>
              {leaveAsk === "restart" ? "Hủy ván và chơi lại" : "Hủy ván và về trang chủ"}
            </Button>
            <Button variant="secondary" onClick={() => setLeaveAsk(null)}>
              Ở lại ván này
            </Button>
          </section>
        </div>
      )}
      {fatal && (
        <div className={styles.pauseLayer}>
          <section className={styles.pauseCard} role="alertdialog" aria-label="Có lỗi">
            <h1>Ván đang bị gián đoạn</h1>
            <p>{fatal.message}</p>
            {fatal.retry && (
              <Button
                onClick={() => {
                  syncFailures.current = 0;
                  fatal.retry?.();
                  setFatal(null);
                }}
              >
                Thử lại
              </Button>
            )}
            <Button variant={fatal.retry ? "secondary" : undefined} onClick={() => void goHome()}>
              Về trang chủ
            </Button>
          </section>
        </div>
      )}
      {/* Thời gian trôi diễn trong cảnh 3D; lớp trong suốt này chỉ để bấm bỏ qua (hoặc Space) */}
      {lapse && (
        <button type="button" className={styles.lapseSkip} onClick={skipLapse}>
          <span className={styles.lapseSpoken} role="status">
            Đã trôi qua {spanOf(lapse.to - lapse.from)}, bây giờ là {formatClock(lapse.to)}. Bấm để bỏ qua.
          </span>
        </button>
      )}
    </>
  );
}
