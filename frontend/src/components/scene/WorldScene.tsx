"use client";

import { Edges, useTexture } from "@react-three/drei";

import { SceneHtml } from "./SceneHtml";
import { Canvas, useFrame, type ThreeElements } from "@react-three/fiber";
import {
  Component,
  createContext,
  type ReactNode,
  type RefObject,
  Suspense,
  useContext,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import * as THREE from "three";

import { Icon } from "@/components/Icon";
import { artUrl, hasArt } from "@/lib/format";
import type { Expression, LapseScene, ObjectView, PersonView } from "@/lib/types";
import { palette } from "@/styles/palette.generated";

import { ActivityProps, AWAY_CAPTION, POSE_SPOTS, ROOMMATE_JOIN } from "./ActivityProps";
import { Backdrop, skyAt } from "./Backdrop";
import { GateDecor, RoomDecor, YardDecor } from "./Decor";
import { Block, Bulb, Cyl, INK, mix, Motorbike, Pool, useTileTexture, useToonSteps } from "./parts";
import styles from "./WorldScene.module.css";

/**
 * Mã của thứ người chơi vừa chọn trong cảnh: "phone", "laptop", "roommate", "bed",
 * "go:<địa điểm>", "person:<người>", "object:<vật thể>". Mỗi thứ luôn có nút HTML thay thế.
 */
export type ScenePick = string;

/** Lời một nhân vật đang nói, hiện thành bong bóng thoại trên đầu người đó. */
export interface Speech {
  /** "roommate" cho Phúc, hoặc mã người ngoài đời (CO_SAU, SHIPPER). */
  speaker: string;
  name: string;
  /** null là đang nghĩ: bong bóng hiện dấu ba chấm. */
  text: string | null;
}

/** Hướng cần gạt ảo: x sang phải, y lên trên, mỗi chiều từ −1 tới 1. */
export interface Stick {
  x: number;
  y: number;
}

/** Nhân vật đang chơi trong cảnh: mã (khang, vy, han) và tên bạn cùng phòng. */
export interface SceneCharacter {
  code: string;
  roommate: string;
}

const DEFAULT_CHARACTER: SceneCharacter = { code: "khang", roommate: "Phúc" };
/** Canvas của react-three-fiber là cây React riêng, nên nhân vật đi qua context đặt bên trong Canvas. */
const CharacterContext = createContext<SceneCharacter>(DEFAULT_CHARACTER);
/** Mã người ngoài đời đang rời cảnh sau một hành động chốt. */
const LeavingContext = createContext<string | null>(null);
/** Người rời cảnh đi bộ ra khỏi chỗ đứng trong chừng này giây rồi biến mất. */
const LEAVE_SECONDS = 1.2;

/** Hình bìa của bạn cùng phòng theo nhân vật. */
const ROOMMATE_CUTOUT: Record<string, string> = { khang: "bia-dung/phuc.png", vy: "bia-dung/linh.png", han: "bia-dung/chi_my.png" };
/** Bìa toàn thân của bạn cùng phòng (512×896). Có thì đứng cạnh giường tầng; chưa có thì dùng bìa bán thân nằm trên giường. */
const ROOMMATE_FULL: Record<string, string> = {
  khang: "bia-dung/phuc_dung.png",
  vy: "bia-dung/linh_dung.png",
  han: "bia-dung/chi_my_dung.png",
};
/** Chỗ bạn cùng phòng đứng (x, z) khi có bìa toàn thân. */
const ROOMMATE_SPOT: [number, number] = [-1.5, 0.2];

function roommateStanding(code: string): boolean {
  return hasArt(ROOMMATE_FULL[code] ?? "");
}

/** Bìa đứng toàn thân của nhân vật; chưa có hình thì cảnh không vẽ người chơi. */
function playerCutout(code: string, expression: string): string {
  return `bia-dung/${code}_dung_${expression}.png`;
}

export interface WorldSceneProps {
  /** Nhân vật đang chơi; mặc định Khang. */
  character?: SceneCharacter;
  /** Mã địa điểm đang đứng; null khi chưa vào ngày (hiện phòng trọ). */
  place: string | null;
  /** Giờ trong ván "HH:mm"; null khi chưa vào ngày. */
  time: string | null;
  expression: Expression;
  /** Có tin chưa đọc: điện thoại trên bàn sáng và rung. */
  unread: boolean;
  /** Vừa mất tiền: đèn ngả đỏ, đèn bàn chập chờn. */
  lostMoney: boolean;
  /** Dòng chữ trên tờ giấy dán tường (hạn tiền trọ). */
  rentNote: string | null;
  /** Người và vật ở địa điểm đang đứng. */
  people: PersonView[];
  objects: ObjectView[];
  /** Tắt bấm và đi lại khi đang mở một lớp phủ hoặc chưa vào ván. */
  interactive: boolean;
  /** Bong bóng thoại đang hiện, nếu có. */
  speech: Speech | null;
  stick: RefObject<Stick>;
  onPick: (pick: ScenePick) => void;
  /** Giờ trong ván có phần lẻ (phút), đang tua trong lúc thời gian trôi; null thì theo time. Đọc mỗi khung hình. */
  clock?: RefObject<number | null>;
  /** Hoạt động trong lúc chờ (cùng nguồn với chữ dẫn): tư thế, đồ vật, bạn cùng phòng, tranh minh họa. */
  activity?: LapseScene | null;
  /** Đang đi ngang cảnh này để sang nơi kế: nhân vật tự đi tới lối ra đó. */
  transit?: string | null;
  /** Dòng chú thích nhỏ trên đầu nhân vật (đang làm gì, đang đi đâu). */
  caption?: SceneCaption | null;
  /** Đổi số này thì máy quay khẽ nhích về phía nhân vật (tin nhắn hay cuộc gọi cắt ngang). */
  focus?: number;
  reducedMotion?: boolean;
  /** Người ngoài đời đang rời cảnh (vừa nhận hàng, từ chối, xong giao dịch, hoặc người chơi rời đi). */
  leaving?: string | null;
}

export interface SceneCaption {
  icon: string | null;
  text: string;
  /** Tranh minh họa (art/export/) hiện kèm chữ, cho hoạt động diễn ra ngoài phòng. */
  art?: string | null;
}

const EXPRESSION_FILES: Record<Expression, string> = {
  NEUTRAL: "binhthuong",
  SUSPICIOUS: "nghingo",
  PANICKED: "hoanghot",
  RELIEVED: "nhenhom",
};

const HOME = "PHONG";
const YARD = "SAN";
const GATE = "CONG";
const BOOKSTORE = "HIEU_SACH";
const BANK = "NGAN_HANG";
const CAMPUS = "TRUONG";

interface PlaceLayout {
  /** Vùng Khang đi được: [x nhỏ nhất, x lớn nhất, z nhỏ nhất, z lớn nhất]. */
  bounds: [number, number, number, number];
  /** Chỗ Khang xuất hiện, tùy theo vừa đi từ đâu tới. */
  spawn: Record<string, [number, number]>;
}

/** Chỗ treo bong bóng thoại (ngay trên đầu) của từng người, theo nơi họ đứng. */
const SPEECH_ANCHORS: Record<string, Record<string, [number, number, number]>> = {
  [HOME]: { roommate: [-2.45, 2.95, 0.3] },
  [YARD]: { CO_SAU: [-2.7, 1.85, -1.9] },
  [GATE]: { SHIPPER: [-1.9, 1.85, 0.7] },
  [BOOKSTORE]: { NGAN: [0.05, 1.85, -1.8] },
  [BANK]: { GIAO_DICH_VIEN: [-1.2, 1.85, -2.15] },
  [CAMPUS]: {},
};

/** Chỗ đứng theo thứ tự người có mặt, cho nơi mà mỗi nhân vật gặp những người khác nhau. */
const SLOT_ANCHORS: Record<string, [number, number, number][]> = {
  [YARD]: [[0.6, 1.85, 0.9]],
  [BOOKSTORE]: [[0.05, 1.85, -1.8]],
  [BANK]: [[-1.2, 1.85, -2.15]],
  [CAMPUS]: [[0.7, 1.85, -1.8], [-1.6, 1.85, 0.9], [1.9, 1.85, -0.9]],
};

function speechAnchor(
  place: string,
  speaker: string,
  people: PersonView[],
  character: string,
): [number, number, number] | undefined {
  if (place === HOME && speaker === "roommate" && roommateStanding(character)) {
    return [ROOMMATE_SPOT[0], 1.95, ROOMMATE_SPOT[1]];
  }
  const fixed = SPEECH_ANCHORS[place]?.[speaker];
  if (fixed) return fixed;
  const others = place === YARD ? people.filter((p) => p.code !== "CO_SAU") : people;
  const index = others.findIndex((p) => p.code === speaker);
  return index >= 0 ? SLOT_ANCHORS[place]?.[index] : undefined;
}

const LAYOUTS: Record<string, PlaceLayout> = {
  [HOME]: { bounds: [-1.6, 2.7, -1.3, 2.3], spawn: { default: [0.9, -0.3], [YARD]: [-1.5, -1.2] } },
  [YARD]: { bounds: [-3.3, 3.3, -1.7, 2.2], spawn: { default: [1.7, -1.5], [GATE]: [2.9, 0.9] } },
  [GATE]: {
    bounds: [-3.3, 3.3, -1.5, 2.2],
    spawn: { default: [0, -1.3], [YARD]: [0, -1.3], [HOME]: [0, -1.3], [BOOKSTORE]: [3.0, 1.6], [BANK]: [3.0, 1.6], [CAMPUS]: [3.0, 1.6] },
  },
  [BOOKSTORE]: { bounds: [-3.3, 3.2, -0.5, 2.2], spawn: { default: [2.7, 0.6] } },
  [BANK]: { bounds: [-3.3, 3.2, -0.9, 2.2], spawn: { default: [2.7, 0.6] } },
  [CAMPUS]: { bounds: [-3.3, 3.2, -1.6, 2.2], spawn: { default: [2.7, 0.6] } },
};

const CAMERA_POSITION = new THREE.Vector3(9.5, 7.6, 11.5);
const CAMERA_TARGET = new THREE.Vector3(0.5, 0.9, 0);
/** Bìa đứng xoay mặt về phía máy quay. */
const FACING = Math.atan2(CAMERA_POSITION.x, CAMERA_POSITION.z);
/** Hướng "lên" và "sang phải" của màn hình tính trên mặt sàn, để cần gạt đi đúng chiều nhìn. */
const FORWARD = new THREE.Vector2(-CAMERA_POSITION.x, -CAMERA_POSITION.z).normalize();
const RIGHT = new THREE.Vector2(-FORWARD.y, FORWARD.x);
const WALK_SPEED = 3.4;
/** Lúc thời gian trôi nhân vật đi nhanh hơn, để kịp qua cảnh trong vài giây. */
const HURRY = 2.2;

/** Lối ra của mỗi nơi theo nơi kế tiếp, để nhân vật đi tới đó khi chỉ đi ngang cảnh. */
const EXITS: Record<string, Record<string, [number, number]>> = {
  [HOME]: { default: [-1.6, -1.3] },
  [YARD]: { [HOME]: [1.9, -1.6], default: [3.1, 1.2] },
  [GATE]: { [YARD]: [0, -1.4], [HOME]: [0, -1.4], default: [3.0, 1.6] },
  default: { default: [3.0, 1.6] },
};

function exitOf(place: string, next: string): [number, number] {
  const table = EXITS[place] ?? EXITS.default;
  return table[next] ?? table.default;
}


/** Màu nắng theo giờ: sáng sớm vàng, trưa trắng, chiều cam, tối xanh mực. */
const SUN_KEYS: [number, THREE.Color][] = [
  [6 * 60, mix(palette.xanhMucChuan, palette.vangDenSang, 0.4)],
  [7 * 60 + 30, mix(palette.vangDenSang, palette.ngaSang, 0.25)],
  [12 * 60, new THREE.Color(palette.ngaSang)],
  [16 * 60, mix(palette.vangDenChuan, palette.doSang, 0.4)],
  [19 * 60, new THREE.Color(palette.xanhMucChuan)],
  [21 * 60, mix(palette.xanhMucToi, palette.xanhMucChuan, 0.5)],
];

/** Đặt nắng theo giờ (phút, có phần lẻ): màu, độ sáng, và hướng đi từ đông sang tây nên bóng đổ xoay theo. */
function applySun(light: THREE.DirectionalLight, minutes: number) {
  const keys = SUN_KEYS;
  if (minutes <= keys[0][0]) {
    light.color.copy(keys[0][1]);
  } else if (minutes >= keys[keys.length - 1][0]) {
    light.color.copy(keys[keys.length - 1][1]);
  } else {
    const index = keys.findIndex(([at]) => at >= minutes);
    const [before, from] = keys[index - 1];
    const [at, to] = keys[index];
    light.color.lerpColors(from, to, (minutes - before) / (at - before));
  }
  light.intensity = 0.5 + daylightOf(minutes) * 1.3;
  // 06:00 nắng rọi từ phía đông (+x), 19:00 đã sang tây; sau đó giữ nguyên, chỉ còn ánh trăng nhạt.
  const t = THREE.MathUtils.clamp((minutes - 6 * 60) / (13 * 60), 0, 1);
  const angle = Math.PI * (0.12 + 0.76 * t);
  light.position.set(Math.cos(angle) * 8, 2.5 + Math.sin(angle) * 6, 5);
}

function minutesOf(time: string | null): number {
  if (!time) {
    return 7 * 60 + 30;
  }
  const [hours, minutes] = time.split(":").map(Number);
  return hours * 60 + minutes;
}

/** 1 là ban ngày, 0 là tối hẳn; chuyển dần từ 17:00 tới 19:30. */
function daylightOf(minutes: number): number {
  return 1 - THREE.MathUtils.clamp((minutes - 17 * 60) / 150, 0, 1);
}

type CutoutProps = ThreeElements["mesh"] & { image: string; size?: [number, number] };

/** Nhân vật là tấm bìa 2D đứng trong cảnh 3D. Mặc định là bìa bán thân; bìa toàn thân truyền size. */
function Cutout(props: CutoutProps) {
  // Hình chưa vẽ thì bỏ qua thay vì làm sập cảnh (useTexture ném lỗi khi thiếu file).
  return hasArt(props.image) ? <CutoutImage {...props} /> : null;
}

function CutoutImage({ image, size = [1.5, 1.5], ...mesh }: CutoutProps) {
  const texture = useTexture(artUrl(image));
  texture.colorSpace = THREE.SRGBColorSpace;
  return (
    <mesh rotation={[0, FACING, 0]} castShadow {...mesh}>
      <planeGeometry args={size} />
      <meshBasicMaterial map={texture} transparent alphaTest={0.5} side={THREE.DoubleSide} toneMapped={false} />
    </mesh>
  );
}

/** Bìa toàn thân 512×896. */
const STANDING: [number, number] = [1.0, 1.75];

/** Bìa toàn thân của người ngoài đời tại (x, z); đang rời cảnh thì đi bộ ra xa, thu nhỏ dần rồi biến mất. */
function PersonCutout({ code, image, at }: { code: string; image: string; at: [number, number] }) {
  const leaving = useContext(LeavingContext) === code;
  const group = useRef<THREE.Group>(null);
  const started = useRef<number | null>(null);
  useFrame((state) => {
    const body = group.current;
    if (!body) return;
    if (!leaving) {
      started.current = null;
      body.position.set(at[0], 0, at[1]);
      body.scale.setScalar(1);
      return;
    }
    started.current ??= state.clock.elapsedTime;
    const t = Math.min(1, (state.clock.elapsedTime - started.current) / LEAVE_SECONDS);
    body.position.set(at[0] + t * 2.4, Math.abs(Math.sin(t * 22)) * 0.06, at[1] + t * 0.8);
    body.scale.setScalar(t < 0.65 ? 1 : Math.max(0, 1 - (t - 0.65) / 0.35));
  });
  return (
    <group ref={group} position={[at[0], 0, at[1]]}>
      <Cutout image={image} size={STANDING} position={[0, 0.875, 0]} />
      {!leaving && <Pool radius={0.32} position={[0, 0.04, 0.05]} color={INK} opacity={0.22} />}
    </group>
  );
}

interface PickableProps {
  pick: ScenePick;
  label: string;
  labelAt: [number, number, number];
  /** Chỗ Khang đi tới và đứng trước khi dùng vật thể này. */
  stand: [number, number];
  enabled: boolean;
  onGo: (pick: ScenePick, stand: [number, number]) => void;
  children: ReactNode;
}

/** Bọc một vật thể bấm được: rê chuột thì nhô lên, có nhãn nổi phía trên. Bấm thì Khang đi tới rồi mới dùng. */
function Pickable({ pick, label, labelAt, stand, enabled, onGo, children }: PickableProps) {
  const [hovered, setHovered] = useState(false);
  const lifted = enabled && hovered;
  return (
    <group
      position={[0, lifted ? 0.06 : 0, 0]}
      onPointerOver={(event) => {
        event.stopPropagation();
        setHovered(true);
        document.body.style.cursor = enabled ? "pointer" : "";
      }}
      onPointerOut={() => {
        setHovered(false);
        document.body.style.cursor = "";
      }}
      onClick={(event) => {
        event.stopPropagation();
        if (enabled) {
          onGo(pick, stand);
        }
      }}
    >
      {children}
      {enabled && (
        <SceneHtml position={labelAt} center zIndexRange={[5, 0]}>
          <span className={`${styles.tag} ${lifted ? styles.tagActive : ""}`}>{label}</span>
        </SceneHtml>
      )}
    </group>
  );
}

/** Máy quay nhích về phía nhân vật bao lâu (giây) và tối đa bao nhiêu phần quãng đường. */
const NUDGE_SECONDS = 1.8;
const NUDGE_AMOUNT = 0.1;

interface CameraRigProps {
  focus: number;
  body: RefObject<THREE.Group | null>;
  still: boolean;
}

/**
 * Máy quay đứng yên, chỉ lắc rất nhẹ theo chuột để cảnh có chiều sâu. Khi focus đổi (tin nhắn, cuộc gọi cắt ngang
 * lúc thời gian trôi) thì khẽ nhích về phía nhân vật rồi lùi về.
 */
function CameraRig({ focus, body, still }: CameraRigProps) {
  const nudge = useRef({ key: focus, at: -1 });
  const look = useRef(new THREE.Vector3());
  const toward = useRef(new THREE.Vector3());
  useFrame((state) => {
    if (nudge.current.key !== focus) {
      nudge.current = { key: focus, at: state.clock.elapsedTime };
    }
    // Màn hình dọc thì mở góc nhìn rộng hơn để vẫn thấy cả cảnh.
    const camera = state.camera as THREE.PerspectiveCamera;
    const fov = state.size.width < state.size.height ? 46 : 30;
    if (camera.fov !== fov) {
      camera.fov = fov;
      camera.updateProjectionMatrix();
    }
    const since = state.clock.elapsedTime - nudge.current.at;
    const amount =
      !still && nudge.current.at >= 0 && since < NUDGE_SECONDS ? Math.sin((since / NUDGE_SECONDS) * Math.PI) * NUDGE_AMOUNT : 0;
    const player = body.current?.position;
    toward.current.set(player?.x ?? CAMERA_TARGET.x, 1.1, player?.z ?? CAMERA_TARGET.z);
    state.camera.position.set(
      CAMERA_POSITION.x + state.pointer.x * 0.35,
      CAMERA_POSITION.y + state.pointer.y * 0.2,
      CAMERA_POSITION.z,
    );
    state.camera.position.lerp(toward.current, amount);
    look.current.copy(CAMERA_TARGET).lerp(toward.current, amount * 3);
    state.camera.lookAt(look.current);
  });
  return null;
}

/** Những thứ mọi cảnh con đều cần. */
interface PlaceProps {
  steps: THREE.Texture;
  /** 1 là ban ngày, 0 là tối hẳn. */
  daylight: number;
  enabled: boolean;
  onGo: (pick: ScenePick, stand: [number, number]) => void;
}

function Door({ steps, x, color }: { steps: THREE.Texture; x: number; color: string }) {
  return (
    <>
      <Block steps={steps} size={[0.95, 2.0, 0.08]} position={[x, 1.0, -2.58]} color={color} />
      <Block steps={steps} size={[0.08, 0.08, 0.08]} position={[x + 0.32, 1.0, -2.5]} color={palette.vangDenChuan} />
    </>
  );
}

/** Khung giường tầng phủ lên giường của Khang: bốn cột, sàn tầng trên, nệm, lan can và thang. */
function BunkFrame({ steps }: { steps: THREE.Texture }) {
  return (
    <>
      {[-3.0, -1.8].map((x) =>
        [-0.42, 2.22].map((z) => (
          <Block key={`${x}${z}`} steps={steps} size={[0.1, 2.35, 0.1]} position={[x, 1.175, z]} color={palette.goToi} />
        )),
      )}
      <Block steps={steps} size={[1.3, 0.12, 2.7]} position={[-2.4, 1.75, 0.9]} color={palette.goToi} />
      <Block steps={steps} size={[1.2, 0.16, 2.6]} position={[-2.4, 1.89, 0.9]} color={palette.ngaSang} />
      <Block steps={steps} size={[0.06, 0.2, 1.0]} position={[-1.8, 2.22, 1.6]} color={palette.goToi} />
      {/* Thang ở chân giường */}
      {[1.8, 2.15].map((z) => (
        <Block key={z} steps={steps} size={[0.06, 1.8, 0.06]} position={[-1.72, 0.9, z]} color={palette.goChuan} />
      ))}
      {[0.45, 0.9, 1.35].map((y) => (
        <Block key={y} steps={steps} size={[0.05, 0.05, 0.35]} position={[-1.72, y, 1.975]} color={palette.goChuan} />
      ))}
    </>
  );
}

interface RoomProps extends PlaceProps {
  /** Bạn cùng phòng: ở chỗ quen, đứng làm cùng giữa phòng, hay cùng ra ngoài. */
  roommate: "home" | "join" | "away";
  unread: boolean;
  lostMoney: boolean;
  rentNote: string | null;
  sky: THREE.Color;
  minutes: number;
  lampPower: number;
}

/** Phòng trọ của Khang: bàn học, laptop, điện thoại, giường, Phúc, cửa ra sân. */
function Room({ steps, daylight, enabled, onGo, unread, lostMoney, rentNote, sky, minutes, lampPower, roommate: mate }: RoomProps) {
  const roommate = useContext(CharacterContext);
  const standing = roommateStanding(roommate.code) && mate !== "away";
  const spot: [number, number] = mate === "join" ? ROOMMATE_JOIN : ROOMMATE_SPOT;
  const tiles = useTileTexture(palette.goSang, palette.goChuan, 12, 10);
  const phone = useRef<THREE.Group>(null);
  const lamp = useRef<THREE.PointLight>(null);

  useFrame((state) => {
    const seconds = state.clock.elapsedTime;
    if (phone.current) {
      phone.current.rotation.y = unread ? Math.sin(seconds * 38) * 0.08 * (Math.sin(seconds * 2.2) > 0 ? 1 : 0) : 0;
    }
    if (lamp.current) {
      lamp.current.intensity = lostMoney ? lampPower * (Math.sin(seconds * 23) > 0.2 ? 1 : 0.15) : lampPower;
    }
  });

  const hourAngle = -(((minutes / 60) % 12) / 12) * Math.PI * 2;
  const minuteAngle = -((minutes % 60) / 60) * Math.PI * 2;

  return (
    <>
      <pointLight
        ref={lamp}
        position={[2.2, 1.7, -1.8]}
        color={lostMoney ? palette.doChuan : palette.vangDenSang}
        distance={6}
        decay={1.6}
      />
      {unread && <pointLight position={[1.9, 1.3, -1.6]} color={palette.xanhMucSang} intensity={2} distance={2} />}

      {/* Sàn và hai bức tường */}
      <Block steps={steps} size={[6.2, 0.2, 5.2]} position={[0, -0.1, 0]} map={tiles} />
      <Block steps={steps} size={[6.2, 3.4, 0.2]} position={[0, 1.6, -2.7]} color={palette.ngaChuan} />
      <Block steps={steps} size={[0.2, 3.4, 5.2]} position={[-3.2, 1.6, 0]} color={palette.ngaToi} />

      {/* Cửa sổ: màu trời đổi theo giờ */}
      <Block steps={steps} size={[1.7, 1.3, 0.08]} position={[1.7, 2.15, -2.58]} color={palette.goToi} />
      <Block steps={steps} glow size={[1.45, 1.05, 0.1]} position={[1.7, 2.15, -2.57]} color={sky} />
      <Block steps={steps} size={[0.06, 1.05, 0.12]} position={[1.7, 2.15, -2.56]} color={palette.goToi} />

      {/* Đồng hồ treo tường chỉ đúng giờ trong ván */}
      <group position={[-0.7, 2.45, -2.56]}>
        <mesh rotation={[Math.PI / 2, 0, 0]}>
          <cylinderGeometry args={[0.36, 0.36, 0.08, 32]} />
          <meshToonMaterial color={palette.ngaSang} gradientMap={steps} />
          <Edges color={INK} lineWidth={2} threshold={30} />
        </mesh>
        <group rotation={[0, 0, hourAngle]}>
          <mesh position={[0, 0.09, 0.06]}>
            <boxGeometry args={[0.05, 0.2, 0.02]} />
            <meshBasicMaterial color={INK} />
          </mesh>
        </group>
        <group rotation={[0, 0, minuteAngle]}>
          <mesh position={[0, 0.14, 0.07]}>
            <boxGeometry args={[0.03, 0.3, 0.02]} />
            <meshBasicMaterial color={INK} />
          </mesh>
        </group>
      </group>

      {/* Tờ giấy nhắc tiền trọ dán tường */}
      <Block steps={steps} size={[0.8, 0.55, 0.03]} position={[0.3, 1.95, -2.58]} color={palette.vangDenSang} />
      {rentNote && (
        <SceneHtml position={[0.3, 1.95, -2.5]} center zIndexRange={[4, 0]}>
          <span className={styles.note}>{rentNote}</span>
        </SceneHtml>
      )}

      {/* Cửa ra sân */}
      <Pickable pick={`go:${YARD}`} label="Ra sân" labelAt={[-2.2, 2.3, -2.5]} stand={[-1.6, -1.3]} enabled={enabled} onGo={onGo}>
        <Door steps={steps} x={-2.2} color={palette.goToi} />
      </Pickable>

      {/* Bàn học, đèn bàn, ghế đẩu */}
      <Block steps={steps} size={[2.4, 0.1, 0.95]} position={[1.5, 0.95, -2.05]} color={palette.goChuan} />
      {[0.4, 2.6].map((x) =>
        [-2.42, -1.68].map((z) => (
          <Block key={`${x}${z}`} steps={steps} size={[0.1, 0.9, 0.1]} position={[x, 0.45, z]} color={palette.goToi} />
        )),
      )}
      <Block steps={steps} size={[0.3, 0.05, 0.3]} position={[2.45, 1.03, -2.25]} color={INK} />
      <Block steps={steps} size={[0.05, 0.55, 0.05]} position={[2.45, 1.3, -2.25]} color={INK} />
      <mesh position={[2.38, 1.62, -2.18]} rotation={[0.3, 0, 0.3]}>
        <coneGeometry args={[0.24, 0.3, 4]} />
        <meshBasicMaterial color={lostMoney ? palette.doSang : palette.vangDenChuan} />
        <Edges color={INK} lineWidth={2} />
      </mesh>
      <Block steps={steps} size={[0.5, 0.45, 0.5]} position={[2.75, 0.225, -0.9]} color={palette.xanhMucChuan} />

      {/* Laptop: Tra cứu */}
      <Pickable pick="laptop" label="Laptop" labelAt={[1.05, 1.75, -2.1]} stand={[1.05, -1.3]} enabled={enabled} onGo={onGo}>
        <Block steps={steps} size={[0.7, 0.04, 0.45]} position={[1.05, 1.02, -1.95]} color={palette.denChiChuan} />
        <Block
          steps={steps}
          size={[0.7, 0.46, 0.04]}
          position={[1.05, 1.26, -2.2]}
          rotation={[-0.15, 0, 0]}
          color={palette.denChiChuan}
        />
        <Block
          steps={steps}
          glow
          size={[0.6, 0.36, 0.02]}
          position={[1.05, 1.26, -2.17]}
          rotation={[-0.15, 0, 0]}
          color={palette.xanhMucSang}
        />
      </Pickable>

      {/* Điện thoại trên bàn */}
      <Pickable pick="phone" label="Điện thoại" labelAt={[1.95, 1.45, -1.8]} stand={[1.95, -1.3]} enabled={enabled} onGo={onGo}>
        <group ref={phone} position={[1.95, 1.02, -1.8]}>
          <Block steps={steps} size={[0.2, 0.04, 0.36]} color={INK} />
          <Block
            steps={steps}
            glow
            size={[0.16, 0.02, 0.3]}
            position={[0, 0.02, 0]}
            color={unread ? palette.vangDenChuan : palette.xanhMucToi}
          />
        </group>
      </Pickable>

      {/* Giường tầng: Khang ngủ tầng dưới, Phúc nằm đọc sách ở tầng trên */}
      <Pickable pick="bed" label="Giường" labelAt={[-2.4, 1.0, 1.7]} stand={[-1.6, 1.5]} enabled={enabled} onGo={onGo}>
        <Block steps={steps} size={[1.3, 0.4, 2.7]} position={[-2.4, 0.2, 0.9]} color={palette.goToi} />
        <Block steps={steps} size={[1.2, 0.2, 2.6]} position={[-2.4, 0.5, 0.9]} color={palette.ngaSang} />
        <Block steps={steps} size={[1.3, 0.28, 1.3]} position={[-2.4, 0.53, 1.6]} color={palette.xanhMucSang} />
        <Block steps={steps} size={[0.9, 0.14, 0.45]} position={[-2.4, 0.67, -0.1]} color={palette.ngaChuan} />
      </Pickable>
      <BunkFrame steps={steps} />
      {/* Có bìa toàn thân: bạn cùng phòng đứng cạnh giường tầng, bấm vào để hỏi. */}
      {standing && (
        <Pickable
          pick="roommate"
          label={roommate.roommate}
          labelAt={[spot[0], 2.0, spot[1]]}
          stand={[spot[0] + 0.8, spot[1] + 0.3]}
          enabled={enabled}
          onGo={onGo}
        >
          <Pool radius={0.32} position={[spot[0], 0.04, spot[1]]} color={INK} opacity={0.22} />
          <group position={[spot[0], 0, spot[1]]} rotation={[0, 0.35, 0]}>
            <Suspense fallback={null}>
              <Cutout image={ROOMMATE_FULL[roommate.code]} size={STANDING} position={[0, 0.875, 0]} />
            </Suspense>
          </group>
        </Pickable>
      )}
      <Pickable
        pick="roommate"
        label={roommate.roommate}
        labelAt={[-2.4, 2.95, 0.4]}
        stand={[-1.5, 0.5]}
        enabled={enabled && !standing}
        onGo={onGo}
      >
        <Block steps={steps} size={[0.9, 0.14, 0.45]} position={[-2.4, 2.04, -0.1]} color={palette.ngaChuan} />
        {/* Chưa có bìa toàn thân: bạn cùng phòng nằm ngả lưng trên gối, ngoảnh nhẹ về phía máy quay */}
        {!standing && mate !== "away" && !roommateStanding(roommate.code) && (
          <group position={[-2.4, 2.4, 0.5]} rotation={[0, 0.3, 0]}>
            <Suspense fallback={null}>
              <Cutout image={ROOMMATE_CUTOUT[roommate.code] ?? "bia-dung/phuc.png"} size={[1.25, 1.25]} rotation={[-0.97, 0, 0]} />
            </Suspense>
          </group>
        )}
        <Block steps={steps} size={[1.2, 0.2, 1.2]} position={[-2.4, 2.05, 1.6]} color={palette.vangDenChuan} />
        {/* Quyển sách mở đặt trên chăn */}
        <group position={[-2.3, 2.17, 1.35]} rotation={[0, 0.3, 0]}>
          {[-1, 1].map((side) => (
            <Block
              key={side}
              steps={steps}
              size={[0.2, 0.02, 0.28]}
              position={[side * 0.095, 0.03, 0]}
              rotation={[0, 0, -side * 0.3]}
              color={palette.xanhMucSang}
            />
          ))}
        </group>
      </Pickable>

      {/* Thảm */}
      <Block steps={steps} size={[2.2, 0.03, 1.5]} position={[0.4, 0.015, 0.9]} color={palette.laCayChuan} />
      <Block steps={steps} size={[1.8, 0.004, 1.1]} position={[0.4, 0.032, 0.9]} color={palette.laCayChuan} />

      <RoomDecor steps={steps} daylight={daylight} minutes={minutes} />
    </>
  );
}

interface OutdoorProps extends PlaceProps {
  people: PersonView[];
  objects: ObjectView[];
}

function PlantPot({ steps, position }: { steps: THREE.Texture; position: [number, number, number] }) {
  return (
    <group position={position}>
      <Block steps={steps} size={[0.4, 0.35, 0.4]} position={[0, 0.175, 0]} color={palette.goToi} />
      <mesh position={[0, 0.7, 0]}>
        <coneGeometry args={[0.32, 0.75, 6]} />
        <meshToonMaterial color={palette.laCayChuan} gradientMap={steps} />
        <Edges color={INK} lineWidth={2} />
      </mesh>
    </group>
  );
}

/** Sân và dãy trọ: phòng cô Sáu, bảng thông báo, cửa về phòng, lối ra cổng. */
function Courtyard({ steps, daylight, enabled, onGo, people, objects }: OutdoorProps) {
  const tiles = useTileTexture(palette.ngaToi, palette.ngaChuan, 9, 6);
  const landlady = people.find((person) => person.code === "CO_SAU");
  const neighbour = people.find((person) => person.code !== "CO_SAU");
  const board = objects.find((object) => object.code === "BANG_THONG_BAO");
  return (
    <>
      <Block steps={steps} size={[7.4, 0.2, 5.2]} position={[0, -0.1, 0]} map={tiles} />
      <Block steps={steps} size={[7.4, 3.2, 0.2]} position={[0, 1.5, -2.7]} color={palette.ngaChuan} />
      <Block steps={steps} size={[7.6, 0.2, 1.1]} position={[0, 3.15, -2.3]} color={palette.goToi} />

      {/* Phòng cô Sáu ở đầu dãy */}
      {landlady && (
        <Pickable
          pick={`person:${landlady.code}`}
          label={landlady.present ? landlady.name : "Gõ cửa cô Sáu"}
          labelAt={[-2.7, 2.45, -2.5]}
          stand={[-1.9, -1.5]}
          enabled={enabled}
          onGo={onGo}
        >
          <Door steps={steps} x={-2.7} color={palette.xanhMucChuan} />
          <Block steps={steps} size={[0.7, 0.04, 0.45]} position={[-2.7, 0.1, -2.25]} color={palette.goSang} />
          {landlady.present && landlady.image && (
            <Suspense fallback={null}>
              <PersonCutout code={landlady.code} image={landlady.image} at={[-2.7, -1.9]} />
            </Suspense>
          )}
        </Pickable>
      )}
      <Door steps={steps} x={-0.9} color={palette.goToi} />

      {/* Hàng xóm có thể đang ra sân (ví dụ Khang trong ngày của Vy) */}
      <PersonSpot steps={steps} person={neighbour} at={[0.6, 0.9]} stand={[1.5, 0.9]} lookFor={`Tìm ${neighbour?.name ?? ""}`} enabled={enabled} onGo={onGo} />

      {/* Bảng thông báo khu trọ */}
      {board && (
        <Pickable
          pick={`object:${board.code}`}
          label={board.name}
          labelAt={[0.45, 2.55, -2.5]}
          stand={[0.45, -1.6]}
          enabled={enabled}
          onGo={onGo}
        >
          <Block steps={steps} size={[1.2, 0.9, 0.06]} position={[0.45, 1.75, -2.57]} color={palette.goChuan} />
          <Block steps={steps} size={[0.42, 0.52, 0.02]} position={[0.2, 1.78, -2.53]} color={palette.ngaSang} />
          <Block steps={steps} size={[0.36, 0.3, 0.02]} position={[0.72, 1.88, -2.53]} color={palette.vangDenSang} />
        </Pickable>
      )}

      {/* Cửa về phòng Khang */}
      <Pickable pick={`go:${HOME}`} label="Về phòng" labelAt={[1.9, 2.3, -2.5]} stand={[1.9, -1.6]} enabled={enabled} onGo={onGo}>
        <Door steps={steps} x={1.9} color={palette.goToi} />
      </Pickable>

      {/* Lối ra cổng */}
      <Pickable pick={`go:${GATE}`} label="Ra cổng" labelAt={[3.2, 1.7, 1.2]} stand={[3.1, 1.2]} enabled={enabled} onGo={onGo}>
        <Block steps={steps} size={[0.1, 1.2, 0.1]} position={[3.3, 0.6, 1.2]} color={palette.goToi} />
        <Block steps={steps} size={[0.12, 0.3, 0.8]} position={[3.3, 1.2, 1.2]} color={palette.vangDenChuan} />
      </Pickable>
      <Block steps={steps} size={[1.6, 0.02, 1.4]} position={[2.9, 0.01, 1.2]} color={palette.goSang} />

      <PlantPot steps={steps} position={[-3.3, 0, 1.6]} />
      <PlantPot steps={steps} position={[-0.9, 0, 2.2]} />
      {/* Ghế đá giữa sân */}
      <Block steps={steps} size={[1.4, 0.12, 0.45]} position={[-1.4, 0.45, 0.9]} color={palette.ngaSang} />
      <Block steps={steps} size={[0.15, 0.4, 0.4]} position={[-1.95, 0.2, 0.9]} color={palette.ngaChuan} />
      <Block steps={steps} size={[0.15, 0.4, 0.4]} position={[-0.85, 0.2, 0.9]} color={palette.ngaChuan} />

      <YardDecor steps={steps} daylight={daylight} />
    </>
  );
}

/** Cổng trọ và con hẻm: trụ cổng, áp phích cảnh báo, chỗ shipper đứng giao hàng. */
function Gate({ steps, daylight, enabled, onGo, people, objects }: OutdoorProps) {
  const shipper = people.find((person) => person.code === "SHIPPER" && person.present);
  const poster = objects.find((object) => object.code === "AP_PHICH");
  return (
    <>
      <Block steps={steps} size={[7.4, 0.2, 5.2]} position={[0, -0.1, 0]} color={palette.ngaToi} />
      <Block steps={steps} size={[7.4, 0.02, 2.2]} position={[0, 0.01, 1.3]} color={palette.denChiSang} />

      {/* Tường rào và trụ cổng */}
      <Block steps={steps} size={[2.4, 2.0, 0.25]} position={[-2.5, 1.0, -2.6]} color={palette.ngaChuan} />
      <Block steps={steps} size={[2.4, 2.0, 0.25]} position={[2.5, 1.0, -2.6]} color={palette.ngaChuan} />
      <Block steps={steps} size={[0.5, 2.8, 0.5]} position={[-1.15, 1.4, -2.6]} color={palette.goSang} />
      <Block steps={steps} size={[0.5, 2.8, 0.5]} position={[1.15, 1.4, -2.6]} color={palette.goSang} />
      <Block steps={steps} size={[2.8, 0.3, 0.3]} position={[0, 2.95, -2.6]} color={palette.goToi} />

      {/* Cổng mở, đi qua là vào sân */}
      <Pickable pick={`go:${YARD}`} label="Vào sân" labelAt={[0, 2.3, -2.5]} stand={[0, -1.4]} enabled={enabled} onGo={onGo}>
        <Block steps={steps} size={[0.06, 2.0, 0.85]} position={[-0.86, 1.0, -2.15]} color={palette.denChiChuan} />
        <Block steps={steps} size={[0.06, 2.0, 0.85]} position={[0.86, 1.0, -2.15]} color={palette.denChiChuan} />
        <Block steps={steps} size={[1.6, 0.03, 1.0]} position={[0, 0.015, -2.2]} color={palette.goSang} />
      </Pickable>

      {/* Áp phích của phường trên trụ cổng */}
      {poster && (
        <Pickable
          pick={`object:${poster.code}`}
          label={poster.name}
          labelAt={[1.15, 2.2, -2.2]}
          stand={[1.3, -1.4]}
          enabled={enabled}
          onGo={onGo}
        >
          <Block steps={steps} size={[0.42, 0.6, 0.03]} position={[1.15, 1.6, -2.33]} color={palette.vangDenSang} />
          <Block steps={steps} size={[0.3, 0.06, 0.02]} position={[1.15, 1.75, -2.31]} color={INK} />
        </Pickable>
      )}

      {/* Shipper và xe máy, chỉ có khi có người giao hàng thật */}
      {shipper && (
        <Pickable
          pick={`person:${shipper.code}`}
          label={shipper.name}
          labelAt={[-1.9, 2.1, 0.7]}
          stand={[-0.9, 0.5]}
          enabled={enabled}
          onGo={onGo}
        >
          {shipper.image && (
            <Suspense fallback={null}>
              <PersonCutout code={shipper.code} image={shipper.image} at={[-1.9, 0.7]} />
            </Suspense>
          )}
          <Motorbike steps={steps} color={palette.xanhMucSang} position={[-2.7, 0, 1.5]} />
          {/* Thùng hàng sau yên xe */}
          <Block steps={steps} size={[0.45, 0.42, 0.42]} position={[-3.05, 0.93, 1.5]} color={palette.goChuan} />
        </Pickable>
      )}

      <Pickable pick="map" label="Ra đầu ngõ" labelAt={[3.2, 1.7, 1.6]} stand={[3.0, 1.6]} enabled={enabled} onGo={onGo}>
        <Block steps={steps} size={[0.1, 1.2, 0.1]} position={[3.3, 0.6, 1.6]} color={palette.goToi} />
        <Block steps={steps} size={[0.12, 0.3, 0.8]} position={[3.3, 1.2, 1.6]} color={palette.xanhMucSang} />
      </Pickable>

      <PlantPot steps={steps} position={[3.2, 0, -1.9]} />
      {/* Kệ để hàng cạnh cổng */}
      <Block steps={steps} size={[1.0, 0.08, 0.4]} position={[2.6, 0.9, -2.2]} color={palette.goChuan} />
      <Block steps={steps} size={[1.0, 0.08, 0.4]} position={[2.6, 0.45, -2.2]} color={palette.goChuan} />
      <Block steps={steps} size={[0.08, 0.95, 0.4]} position={[2.1, 0.475, -2.2]} color={palette.goToi} />
      <Block steps={steps} size={[0.08, 0.95, 0.4]} position={[3.1, 0.475, -2.2]} color={palette.goToi} />
      <Block steps={steps} size={[0.3, 0.25, 0.3]} position={[2.35, 1.065, -2.2]} color={palette.goSang} />
      <Block steps={steps} size={[0.4, 0.3, 0.3]} position={[2.8, 0.64, -2.2]} color={palette.goSang} />

      <GateDecor steps={steps} daylight={daylight} />
    </>
  );
}

/** Một người ngoài đời đứng ở chỗ cố định. Vắng mặt thì vẫn bấm được để tìm (biết là vắng). */
function PersonSpot({
  steps,
  person,
  at,
  stand,
  lookFor,
  enabled,
  onGo,
}: {
  steps: THREE.Texture;
  person: PersonView | undefined;
  at: [number, number];
  stand: [number, number];
  lookFor: string;
  enabled: boolean;
  onGo: (pick: ScenePick, stand: [number, number]) => void;
}) {
  if (!person) {
    return null;
  }
  return (
    <Pickable
      pick={`person:${person.code}`}
      label={person.present ? person.name : lookFor}
      labelAt={[at[0], 2.15, at[1]]}
      stand={stand}
      enabled={enabled}
      onGo={onGo}
    >
      {person.present && person.image ? (
        <Suspense fallback={null}>
          <PersonCutout code={person.code} image={person.image} at={at} />
        </Suspense>
      ) : (
        // Chỗ người đó hay đứng: một tấm thảm nhỏ để biết bấm vào đâu.
        <Block steps={steps} size={[0.8, 0.02, 0.6]} position={[at[0], 0.01, at[1]]} color={palette.ngaToi} />
      )}
    </Pickable>
  );
}

/** Lối ra đường: về xóm trọ, hoặc mở bản đồ để đi nơi khác. */
function StreetExits({ steps, enabled, onGo }: Pick<PlaceProps, "steps" | "enabled" | "onGo">) {
  return (
    <>
      <Pickable pick={`go:${GATE}`} label="Về xóm trọ" labelAt={[3.2, 1.7, 1.6]} stand={[3.0, 1.6]} enabled={enabled} onGo={onGo}>
        <Block steps={steps} size={[0.1, 1.2, 0.1]} position={[3.3, 0.6, 1.6]} color={palette.goToi} />
        <Block steps={steps} size={[0.12, 0.3, 0.8]} position={[3.3, 1.2, 1.6]} color={palette.vangDenChuan} />
      </Pickable>
      <Pickable pick="map" label="Đi nơi khác" labelAt={[3.2, 1.7, -0.4]} stand={[3.0, -0.4]} enabled={enabled} onGo={onGo}>
        <Block steps={steps} size={[0.1, 1.2, 0.1]} position={[3.3, 0.6, -0.4]} color={palette.goToi} />
        <Block steps={steps} size={[0.12, 0.3, 0.8]} position={[3.3, 1.2, -0.4]} color={palette.xanhMucSang} />
      </Pickable>
      <Block steps={steps} size={[1.0, 0.02, 3.0]} position={[3.0, 0.012, 0.6]} color={palette.denChiSang} />
    </>
  );
}

/** Kệ sách gỗ áp tường, mỗi tầng một hàng gáy sách nhiều màu. */
function Bookshelf({ steps, x, width }: { steps: THREE.Texture; x: number; width: number }) {
  const colors = [palette.xanhMucChuan, palette.vangDenChuan, palette.laCayChuan, palette.goSang, palette.xanhMucSang, palette.daToi];
  const count = Math.floor(width / 0.16);
  return (
    <group position={[x, 0, -2.35]}>
      <Block steps={steps} size={[width + 0.1, 2.4, 0.5]} position={[0, 1.2, -0.05]} color={palette.goToi} />
      {[0.35, 0.95, 1.55, 2.1].map((y, row) => (
        <group key={y}>
          <Block steps={steps} size={[width, 0.05, 0.45]} position={[0, y - 0.03, 0.02]} color={palette.goChuan} />
          {Array.from({ length: count }, (_, i) => (
            <Block
              key={i}
              steps={steps}
              edges={false}
              size={[0.12, 0.34 + ((i + row) % 3) * 0.05, 0.3]}
              position={[-width / 2 + 0.1 + i * 0.16, y + 0.17, 0.05]}
              color={colors[(i * 7 + row * 3) % colors.length]}
            />
          ))}
        </group>
      ))}
    </group>
  );
}

/** Bàn tròn quán cà phê với hai ghế đẩu và một ly. */
function CafeTable({ steps, x, z }: { steps: THREE.Texture; x: number; z: number }) {
  return (
    <group position={[x, 0, z]}>
      <Cyl steps={steps} radius={0.42} height={0.06} position={[0, 0.75, 0]} color={palette.goSang} />
      <Cyl steps={steps} radius={0.05} height={0.72} position={[0, 0.36, 0]} color={palette.denChiChuan} />
      <Cyl steps={steps} radius={0.07} height={0.14} position={[0.12, 0.85, 0.05]} color={palette.ngaSang} />
      {[-0.62, 0.62].map((dx) => (
        <group key={dx}>
          <Cyl steps={steps} radius={0.2} height={0.05} position={[dx, 0.48, 0]} color={palette.xanhMucChuan} />
          <Cyl steps={steps} radius={0.04} height={0.46} position={[dx, 0.23, 0]} color={palette.denChiChuan} />
        </group>
      ))}
    </group>
  );
}

/** Hiệu sách Mái Hiên: kệ sách, quầy thu ngân có chị Ngân, góc cà phê, tờ tuyển người. */
function Bookstore({ steps, daylight, enabled, onGo, people, objects }: OutdoorProps) {
  const tiles = useTileTexture(palette.goSang, palette.goChuan, 10, 7);
  const manager = people[0];
  const notice = objects.find((object) => object.code === "TO_TUYEN_NGUOI");
  return (
    <>
      <Block steps={steps} size={[7.4, 0.2, 5.2]} position={[0, -0.1, 0]} map={tiles} />
      <Block steps={steps} size={[7.4, 3.2, 0.2]} position={[0, 1.5, -2.7]} color={palette.ngaChuan} />
      <Block steps={steps} size={[0.2, 3.2, 5.2]} position={[-3.8, 1.5, 0]} color={palette.ngaSang} />
      {/* Mái hiên sọc trên tường sau */}
      {Array.from({ length: 10 }, (_, i) => (
        <Block
          key={i}
          steps={steps}
          size={[0.74, 0.12, 0.7]}
          position={[-3.33 + i * 0.74, 2.95, -2.3]}
          rotation={[0.35, 0, 0]}
          color={i % 2 === 0 ? palette.xanhMucChuan : palette.ngaSang}
        />
      ))}

      <Bookshelf steps={steps} x={-2.45} width={2.2} />
      <Bookshelf steps={steps} x={2.0} width={1.6} />

      {/* Quầy thu ngân, chị Ngân đứng sau quầy */}
      <Block steps={steps} size={[1.9, 0.8, 0.7]} position={[-0.2, 0.4, -1.2]} color={palette.goChuan} />
      <Block steps={steps} size={[2.0, 0.08, 0.8]} position={[-0.2, 0.84, -1.2]} color={palette.goToi} />
      <Block steps={steps} size={[0.36, 0.26, 0.3]} position={[-0.75, 1.01, -1.25]} color={palette.denChiChuan} />
      <Cyl steps={steps} radius={0.07} height={0.14} position={[0.4, 0.95, -1.1]} color={palette.ngaSang} />
      <PersonSpot steps={steps} person={manager} at={[0.05, -1.8]} stand={[0.05, -0.4]} lookFor="Tìm chị Ngân" enabled={enabled} onGo={onGo} />

      {/* Tờ tuyển người dán ở mặt trước quầy */}
      {notice && (
        <Pickable
          pick={`object:${notice.code}`}
          label={notice.name}
          labelAt={[-1.0, 1.4, -0.75]}
          stand={[-1.0, -0.2]}
          enabled={enabled}
          onGo={onGo}
        >
          <Block steps={steps} size={[0.42, 0.55, 0.02]} position={[-1.0, 0.55, -0.84]} color={palette.ngaSang} />
          <Block steps={steps} edges={false} size={[0.3, 0.06, 0.01]} position={[-1.0, 0.7, -0.83]} color={palette.xanhMucChuan} />
        </Pickable>
      )}

      <CafeTable steps={steps} x={-2.3} z={0.6} />
      <CafeTable steps={steps} x={0.9} z={1.5} />
      {/* Thảm và chậu cây góc đọc sách */}
      <Block steps={steps} size={[1.8, 0.004, 1.2]} position={[-2.3, 0.012, 0.6]} color={palette.vangDenSang} />
      <PlantPot steps={steps} position={[-3.3, 0, 2.1]} />
      <Bulb radius={0.12} color={palette.vangDenSang} position={[-0.2, 2.6, -1.2]} />
      <pointLight position={[-0.2, 2.4, -1.0]} color={palette.vangDenSang} intensity={2 + (1 - daylight) * 6} distance={6} />

      <StreetExits steps={steps} enabled={enabled} onGo={onGo} />
    </>
  );
}

/** Điểm giao dịch Ngân hàng Bến Sông: quầy kính, giao dịch viên, ghế chờ, cây ATM. */
function BankBranch({ steps, daylight, enabled, onGo, people, objects }: OutdoorProps) {
  const tiles = useTileTexture(palette.ngaSang, palette.ngaToi, 8, 6);
  const teller = people[0];
  const atm = objects.find((object) => object.code === "CAY_ATM");
  return (
    <>
      <Block steps={steps} size={[7.4, 0.2, 5.2]} position={[0, -0.1, 0]} map={tiles} />
      <Block steps={steps} size={[7.4, 3.2, 0.2]} position={[0, 1.5, -2.7]} color={palette.ngaChuan} />
      <Block steps={steps} size={[7.4, 0.5, 0.06]} position={[0, 2.7, -2.57]} color={palette.xanhMucChuan} />
      <Block steps={steps} size={[1.2, 0.3, 0.04]} position={[-1.2, 2.7, -2.53]} color={palette.vangDenChuan} />
      <Block steps={steps} size={[0.2, 3.2, 5.2]} position={[-3.8, 1.5, 0]} color={palette.ngaSang} />

      {/* Dãy quầy giao dịch, vách kính thấp, số quầy trên tường */}
      <Block steps={steps} size={[4.4, 1.05, 0.7]} position={[-1.2, 0.525, -1.45]} color={palette.xanhMucSang} />
      <Block steps={steps} size={[4.5, 0.08, 0.8]} position={[-1.2, 1.09, -1.45]} color={palette.ngaSang} />
      {[-2.6, -1.2, 0.2].map((x, i) => (
        <group key={x}>
          <Block steps={steps} size={[0.04, 0.5, 0.6]} position={[x + 0.7, 1.38, -1.45]} color={palette.ngaSang} />
          <Block steps={steps} size={[0.36, 0.36, 0.04]} position={[x, 2.15, -2.55]} color={i === 1 ? palette.vangDenSang : palette.ngaSang} />
          <Block steps={steps} size={[0.42, 0.3, 0.06]} position={[x - 0.2, 1.3, -1.6]} color={palette.denChiChuan} />
        </group>
      ))}
      <PersonSpot steps={steps} person={teller} at={[-1.2, -2.15]} stand={[-1.2, -0.6]} lookFor="Quầy số 2" enabled={enabled} onGo={onGo} />

      {/* Cây ATM ở góc phải */}
      {atm && (
        <Pickable pick={`object:${atm.code}`} label={atm.name} labelAt={[1.9, 2.3, -2.1]} stand={[1.9, -1.1]} enabled={enabled} onGo={onGo}>
          <Block steps={steps} size={[0.8, 1.8, 0.6]} position={[1.9, 0.9, -2.2]} color={palette.denChiChuan} />
          <Block steps={steps} glow size={[0.5, 0.36, 0.03]} position={[1.9, 1.35, -1.89]} color={palette.xanhMucSang} />
          <Block steps={steps} size={[0.4, 0.06, 0.12]} position={[1.9, 1.0, -1.85]} color={palette.ngaToi} />
          <Block steps={steps} size={[0.8, 0.2, 0.62]} position={[1.9, 1.9, -2.2]} color={palette.xanhMucChuan} />
        </Pickable>
      )}

      {/* Hàng ghế chờ và máy lấy số */}
      {[-2.4, -1.6, -0.8].map((x) => (
        <group key={x}>
          <Block steps={steps} size={[0.6, 0.08, 0.5]} position={[x, 0.45, 1.3]} color={palette.xanhMucChuan} />
          <Block steps={steps} size={[0.6, 0.5, 0.08]} position={[x, 0.7, 1.55]} color={palette.xanhMucChuan} />
          <Block steps={steps} size={[0.06, 0.42, 0.06]} position={[x, 0.2, 1.3]} color={palette.denChiChuan} />
        </group>
      ))}
      <Block steps={steps} size={[0.4, 1.1, 0.35]} position={[0.6, 0.55, 0.4]} color={palette.ngaSang} />
      <Block steps={steps} glow size={[0.26, 0.18, 0.02]} position={[0.6, 0.85, 0.585]} color={palette.vangDenSang} />
      <PlantPot steps={steps} position={[-3.3, 0, -2.0]} />
      <PlantPot steps={steps} position={[-3.3, 0, 2.1]} />
      <Bulb radius={0.1} color={palette.ngaSang} position={[-1.2, 3.0, 0]} />
      <pointLight position={[-1.2, 2.8, 0]} color={palette.ngaSang} intensity={1.5 + (1 - daylight) * 5} distance={7} />

      <StreetExits steps={steps} enabled={enabled} onGo={onGo} />
    </>
  );
}

/** Hành lang Đại học Nam Sông: cửa lớp, bảng tin khoa, ghế đá; Thảo và Tuấn có thể đang ở đây. */
function Campus({ steps, daylight, enabled, onGo, people, objects }: OutdoorProps) {
  const tiles = useTileTexture(palette.ngaToi, palette.ngaChuan, 9, 6);
  // Người ngoài đời ở trường khác nhau tùy nhân vật: xếp theo thứ tự vào các chỗ đứng.
  const [monitor, friend, third] = people;
  const board = objects.find((object) => object.code === "BANG_TIN_KHOA");
  return (
    <>
      <Block steps={steps} size={[7.4, 0.2, 5.2]} position={[0, -0.1, 0]} map={tiles} />
      {/* Dãy phòng học: tường vàng, cửa lớp xanh, ô cửa sổ */}
      <Block steps={steps} size={[7.4, 3.2, 0.2]} position={[0, 1.5, -2.7]} color={palette.vangDenSang} />
      <Block steps={steps} size={[7.6, 0.2, 1.1]} position={[0, 3.15, -2.3]} color={palette.ngaChuan} />
      {[-0.2, 3.0].map((x) => (
        <Door key={x} steps={steps} x={x} color={palette.xanhMucChuan} />
      ))}
      {[-3.0, -2.1, 1.0, 1.9].map((x) => (
        <Block key={x} steps={steps} size={[0.7, 0.8, 0.06]} position={[x, 1.7, -2.58]} color={mix(palette.xanhMucSang, palette.ngaSang, 0.5 * daylight)} />
      ))}
      <Block steps={steps} size={[0.8, 0.22, 0.04]} position={[-0.2, 2.25, -2.55]} color={palette.ngaSang} />

      {/* Bảng tin khoa giữa hai cửa sổ */}
      {board && (
        <Pickable pick={`object:${board.code}`} label={board.name} labelAt={[-2.55, 2.75, -2.4]} stand={[-2.55, -1.5]} enabled={enabled} onGo={onGo}>
          <Block steps={steps} size={[1.6, 1.0, 0.06]} position={[-2.55, 1.6, -2.5]} color={palette.laCayChuan} />
          <Block steps={steps} size={[0.4, 0.5, 0.02]} position={[-3.0, 1.62, -2.46]} color={palette.ngaSang} />
          <Block steps={steps} size={[0.36, 0.36, 0.02]} position={[-2.5, 1.7, -2.46]} color={palette.vangDenSang} />
          <Block steps={steps} size={[0.4, 0.44, 0.02]} position={[-2.05, 1.58, -2.46]} color={palette.ngaSang} />
        </Pickable>
      )}

      <PersonSpot steps={steps} person={monitor} at={[0.7, -1.8]} stand={[0.7, -0.6]} lookFor={`Tìm ${monitor?.name ?? ""}`} enabled={enabled} onGo={onGo} />
      <PersonSpot steps={steps} person={friend} at={[-1.6, 0.9]} stand={[-0.6, 0.9]} lookFor={`Tìm ${friend?.name ?? ""}`} enabled={enabled} onGo={onGo} />
      <PersonSpot steps={steps} person={third} at={[1.9, -0.9]} stand={[1.9, 0.2]} lookFor={`Tìm ${third?.name ?? ""}`} enabled={enabled} onGo={onGo} />

      {/* Ghế đá và bồn cây giữa sân trường */}
      <Block steps={steps} size={[1.4, 0.12, 0.45]} position={[-1.6, 0.45, 1.7]} color={palette.ngaSang} />
      <Block steps={steps} size={[0.15, 0.4, 0.4]} position={[-2.15, 0.2, 1.7]} color={palette.ngaChuan} />
      <Block steps={steps} size={[0.15, 0.4, 0.4]} position={[-1.05, 0.2, 1.7]} color={palette.ngaChuan} />
      <Block steps={steps} size={[1.2, 0.45, 1.2]} position={[0.9, 0.225, 1.4]} color={palette.ngaChuan} />
      <group position={[0.9, 0.45, 1.4]}>
        <Block steps={steps} size={[0.22, 1.1, 0.22]} position={[0, 0.55, 0]} color={palette.goToi} />
        <mesh position={[0, 1.55, 0]} castShadow>
          <icosahedronGeometry args={[0.7, 0]} />
          <meshToonMaterial color={palette.laCayChuan} gradientMap={steps} />
          <Edges color={INK} lineWidth={2} />
        </mesh>
      </group>
      {/* Bãi xe máy của sinh viên */}
      <Motorbike steps={steps} color={palette.xanhMucChuan} position={[-3.1, 0, -0.6]} />
      <Motorbike steps={steps} color={palette.goSang} position={[-3.1, 0, 0.3]} />

      <StreetExits steps={steps} enabled={enabled} onGo={onGo} />
    </>
  );
}

function World(props: WorldSceneProps & { body: RefObject<THREE.Group | null> }) {
  const { time, expression, unread, lostMoney, rentNote, people, objects, interactive, speech, stick, onPick } = props;
  const { clock, transit = null, caption = null, reducedMotion = false } = props;
  const character = useContext(CharacterContext);
  const place = props.place && LAYOUTS[props.place] ? props.place : HOME;
  const layout = LAYOUTS[place];
  const steps = useToonSteps();
  const minutes = minutesOf(time);
  const daylight = daylightOf(minutes);
  const khang = props.body;
  const sun = useRef<THREE.DirectionalLight>(null);
  const label = useRef<THREE.Group>(null);
  // Hoạt động chỉ dựng khi đứng đúng nơi của nó (máy chủ đã chọn việc đứng chờ khi ở nơi khác).
  const doing = props.activity && props.activity.place === place ? props.activity : null;
  const pose = doing?.pose ?? null;
  const asleep = pose === "GIUONG" && place === HOME;
  const away = pose === "RA_NGOAI";
  const khangShadow = useRef<THREE.Mesh>(null);
  /** Chỗ Khang đang đi tới, và thứ sẽ dùng khi tới nơi. */
  const walk = useRef<{ target: [number, number] | null; pick: ScenePick | null }>({ target: null, pick: null });
  const previousPlace = useRef(place);
  const pickRef = useRef(onPick);
  pickRef.current = onPick;

  const clamp = (x: number, z: number): [number, number] => [
    THREE.MathUtils.clamp(x, layout.bounds[0], layout.bounds[1]),
    THREE.MathUtils.clamp(z, layout.bounds[2], layout.bounds[3]),
  ];

  // Đổi địa điểm: Khang xuất hiện ở lối vừa đi vào.
  useLayoutEffect(() => {
    const [x, z] = layout.spawn[previousPlace.current] ?? layout.spawn.default;
    khang.current?.position.set(x, 0, z);
    walk.current = { target: null, pick: null };
    previousPlace.current = place;
  }, [place, layout]);

  // Đi ngang một cảnh trong lúc di chuyển: vừa hiện ra ở lối vào là đi thẳng tới lối ra sang nơi kế.
  useEffect(() => {
    if (transit) {
      const [x, z] = exitOf(place, transit);
      walk.current = { target: [x, z], pick: null };
    }
  }, [place, transit]);

  // Thời gian trôi: đổi tư thế ngay trong khung hình đầu (cùng lúc chữ dẫn hiện), không đi bộ tới. Xong việc thì
  // đứng lại ở chỗ vừa làm (ra ngoài thì vừa vào tới cửa, ngủ thì đứng dậy cạnh giường).
  useLayoutEffect(() => {
    if (!pose) {
      return;
    }
    const spot = POSE_SPOTS[pose];
    walk.current = { target: null, pick: null };
    if (spot) {
      khang.current?.position.set(spot[0], 0, spot[1]);
    }
  }, [pose, khang]);

  useFrame((state, delta) => {
    const body = khang.current;
    if (!body) {
      return;
    }
    if (sun.current) {
      applySun(sun.current, clock?.current ?? minutes);
    }
    const step = WALK_SPEED * (transit ? HURRY : 1) * Math.min(delta, 0.1);
    const push = stick.current;
    let moving = false;
    if (interactive && push && (push.x !== 0 || push.y !== 0)) {
      walk.current = { target: null, pick: null };
      const [x, z] = clamp(
        body.position.x + (RIGHT.x * push.x + FORWARD.x * push.y) * step,
        body.position.z + (RIGHT.y * push.x + FORWARD.y * push.y) * step,
      );
      body.position.set(x, 0, z);
      moving = true;
    } else if (walk.current.target) {
      const [targetX, targetZ] = walk.current.target;
      const distance = Math.hypot(targetX - body.position.x, targetZ - body.position.z);
      if (distance <= step) {
        body.position.set(targetX, 0, targetZ);
        const arrived = walk.current.pick;
        walk.current = { target: null, pick: null };
        if (arrived) {
          pickRef.current(arrived);
        }
      } else {
        body.position.x += ((targetX - body.position.x) / distance) * step;
        body.position.z += ((targetZ - body.position.z) / distance) * step;
        moving = true;
      }
    }
    body.position.y = moving ? Math.abs(Math.sin(state.clock.elapsedTime * 12)) * 0.07 : 0;
    khangShadow.current?.position.set(body.position.x, 0.04, body.position.z + 0.05);
    if (asleep) {
      label.current?.position.set(-2.4, 1.3, 0.9);
    } else if (away) {
      label.current?.position.set(...AWAY_CAPTION);
    } else {
      label.current?.position.set(body.position.x, 1.95, body.position.z);
    }
  });

  const goTo = (pick: ScenePick, stand: [number, number]) => {
    walk.current = { target: clamp(stand[0], stand[1]), pick };
  };

  // Trời theo giờ trong ván; làm tròn 5 phút để khỏi dựng lại vòm trời mỗi khung hình.
  const skyMinute = Math.round(minutes / 5) * 5;
  const skyNow = skyAt(skyMinute);
  const sky = skyNow.top.clone().lerp(skyNow.horizon, 0.45);
  const ambient = lostMoney ? new THREE.Color(palette.doSang) : mix(palette.xanhMucSang, palette.ngaSang, daylight);
  const shared = { steps, daylight, enabled: interactive, onGo: goTo };

  return (
    <>
      <color attach="background" args={[skyNow.horizon]} />
      <fog attach="fog" args={[skyNow.horizon, 26, 62]} />
      <Backdrop steps={steps} daylight={daylight} minutes={skyMinute} place={place} />
      <ambientLight color={ambient} intensity={0.65 + daylight * 0.7} />
      <hemisphereLight args={[palette.ngaSang, palette.goChuan, 0.35 + daylight * 0.3]} />
      {/* Nắng: hướng, màu, độ sáng đặt mỗi khung hình theo giờ (applySun) */}
      <directionalLight
        ref={sun}
        castShadow
        shadow-mapSize={[1024, 1024]}
        shadow-bias={-0.0005}
        shadow-normalBias={0.03}
        shadow-camera-left={-7}
        shadow-camera-right={7}
        shadow-camera-top={7}
        shadow-camera-bottom={-7}
        shadow-camera-near={1}
        shadow-camera-far={25}
      />

      {place === YARD ? (
        <Courtyard {...shared} people={people} objects={objects} />
      ) : place === GATE ? (
        <Gate {...shared} people={people} objects={objects} />
      ) : place === BOOKSTORE ? (
        <Bookstore {...shared} people={people} objects={objects} />
      ) : place === BANK ? (
        <BankBranch {...shared} people={people} objects={objects} />
      ) : place === CAMPUS ? (
        <Campus {...shared} people={people} objects={objects} />
      ) : (
        <Room
          {...shared}
          roommate={doing?.withRoommate ? (away ? "away" : "join") : "home"}
          unread={unread}
          lostMoney={lostMoney}
          rentNote={rentNote}
          sky={sky}
          minutes={minutes}
          lampPower={3 + (1 - daylight) * 9}
        />
      )}

      {/* Mặt sàn bấm được: bấm đâu Khang đi tới đó */}
      <mesh
        rotation={[-Math.PI / 2, 0, 0]}
        position={[0, 0.02, 0]}
        onClick={(event) => {
          if (interactive) {
            walk.current = { target: clamp(event.point.x, event.point.z), pick: null };
          }
        }}
      >
        <planeGeometry args={[7.4, 5.2]} />
        <meshBasicMaterial transparent opacity={0} depthWrite={false} />
      </mesh>

      {speech && speechAnchor(place, speech.speaker, people, character.code) && (
        <SceneHtml position={speechAnchor(place, speech.speaker, people, character.code)!} zIndexRange={[6, 0]}>
          <div className={styles.speech} role="status" aria-live="polite">
            <strong>{speech.name}</strong>
            {speech.text ?? <span className={styles.thinking}>…</span>}
          </div>
        </SceneHtml>
      )}

      {doing && place === HOME && <ActivityProps pose={doing.pose} props={doing.props} steps={steps} />}
      <Pool ref={khangShadow} radius={0.32} position={[0, 0.04, 0]} color={INK} opacity={asleep || away ? 0 : 0.22} />
      <group ref={khang} visible={!asleep && !away}>
        <Suspense fallback={null}>
          <Cutout image={playerCutout(character.code, EXPRESSION_FILES[expression])} size={STANDING} position={[0, 0.875, 0]} />
        </Suspense>
      </group>
      {/* Ngủ: nằm ngả trên giường tầng dưới, đầu ở phía gối */}
      {asleep && place === HOME && (
        <group position={[-2.4, 0.9, 0.9]} rotation={[0, 0.3, 0]}>
          <Suspense fallback={null}>
            <Cutout image={playerCutout(character.code, EXPRESSION_FILES.NEUTRAL)} size={STANDING} rotation={[-1.25, 0, 0]} />
          </Suspense>
        </group>
      )}
      <group ref={label}>
        {caption && (
          <SceneHtml position={[0, 0, 0]} zIndexRange={[5, 0]}>
            <div className={`${styles.speech} ${styles.caption} ${caption.art ? styles.withArt : ""}`}>
              {caption.art && hasArt(caption.art) && <img className={styles.vignette} src={artUrl(caption.art)} alt="" />}
              <span className={styles.captionLine}>
                {caption.icon && <Icon name={caption.icon} size={20} />}
                <span>{caption.text}</span>
              </span>
            </div>
          </SceneHtml>
        )}
      </group>
    </>
  );
}

/** Máy không có WebGL thì bỏ cảnh 3D; mọi thao tác vẫn làm được bằng nút HTML. */
class SceneBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  render() {
    return this.state.failed ? null : this.props.children;
  }
}

/** Xóm trọ của Khang (phòng, sân, cổng) và các nơi quanh đó (tiệm sách, ngân hàng, trường). Canvas phủ kín trang, các màn 2D là HTML đè lên trên. */
export default function WorldScene(props: WorldSceneProps) {
  const body = useRef<THREE.Group>(null);
  return (
    <div className={styles.canvas} aria-hidden>
      <SceneBoundary>
        <Canvas flat shadows="percentage" dpr={[1, 1.5]} camera={{ position: CAMERA_POSITION.toArray(), fov: 30 }}>
          <CameraRig focus={props.focus ?? 0} body={body} still={props.reducedMotion ?? false} />
          <CharacterContext.Provider value={props.character ?? DEFAULT_CHARACTER}>
            <LeavingContext.Provider value={props.leaving ?? null}>
              <World {...props} body={body} />
            </LeavingContext.Provider>
          </CharacterContext.Provider>
        </Canvas>
      </SceneBoundary>
    </div>
  );
}
