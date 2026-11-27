"use client";

import { Line, Sparkles } from "@react-three/drei";

import { SceneHtml } from "./SceneHtml";
import { useFrame } from "@react-three/fiber";
import { useRef } from "react";
import * as THREE from "three";

import { palette } from "@/styles/palette.generated";

import { Ball, Block, Bulb, Cyl, INK, mix, Motorbike, Pool, sag, sagPoint, type Vec3 } from "./parts";
import styles from "./WorldScene.module.css";

/**
 * Đồ trang trí của từng nơi: không bấm được, chỉ để cảnh có không khí. Vật thể bấm được vẫn nằm trong
 * WorldScene.tsx; những thứ ở đây tránh chỗ đứng và tầm nhìn tới chúng.
 */
export interface DecorProps {
  steps: THREE.Texture;
  /** 1 là ban ngày, 0 là tối hẳn. */
  daylight: number;
}

/** Màu ô cửa sổ nhìn từ ngoài: ban ngày phản trời, tối thì sáng đèn trong nhà. */
const windowGlass = (daylight: number) => (daylight > 0.5 ? palette.xanhMucSang : palette.vangDenSang);

/* ------------------------------------------------------------------ Phòng trọ */

const SHELF_BOOKS: [number, number, string][] = [
  [0.08, 0.3, palette.xanhMucChuan],
  [0.1, 0.26, palette.laCayChuan],
  [0.07, 0.32, palette.vangDenChuan],
  [0.09, 0.24, palette.ngaSang],
  [0.08, 0.28, palette.goToi],
  [0.1, 0.22, palette.xanhMucSang],
];

/** Mái nhà phía xa nhìn qua cửa sổ: [x, rộng, cao]. */
const ROOFTOPS: Vec3[] = [
  [1.15, 0.34, 0.3],
  [1.47, 0.3, 0.46],
  [1.83, 0.38, 0.26],
  [2.2, 0.34, 0.4],
];

export function RoomDecor({ steps, daylight, minutes }: DecorProps & { minutes: number }) {
  const blades = useRef<THREE.Group>(null);
  const fanHead = useRef<THREE.Group>(null);
  const night = 1 - daylight;

  useFrame((state, delta) => {
    if (blades.current) {
      blades.current.rotation.z -= Math.min(delta, 0.1) * 14;
    }
    if (fanHead.current) {
      fanHead.current.rotation.y = 0.45 + Math.sin(state.clock.elapsedTime * 0.5) * 0.55;
    }
  });

  // Mặt trời đi ngang khung cửa sổ từ 07:00 tới 18:00; tối thì thay bằng trăng.
  const sunT = THREE.MathUtils.clamp((minutes - 7 * 60) / (11 * 60), 0, 1);
  const showSun = daylight > 0.4;
  const rooftop = mix(palette.xanhMucChuan, palette.denChiDam, night);

  let bookX = -0.46;
  const books = SHELF_BOOKS.map(([width, height, color], index) => {
    const x = bookX + width / 2;
    bookX += width + 0.008;
    return (
      <Block
        key={index}
        steps={steps}
        size={[width, height, 0.18]}
        position={[x, 0.025 + height / 2, 0]}
        rotation={[0, 0, index === SHELF_BOOKS.length - 1 ? -0.18 : 0]}
        color={color}
      />
    );
  });

  return (
    <>
      {/* Chân tường */}
      <Block steps={steps} size={[6.2, 0.12, 0.04]} position={[0, 0.06, -2.58]} color={palette.goToi} />
      <Block steps={steps} size={[0.04, 0.12, 5.2]} position={[-3.08, 0.06, 0]} color={palette.goToi} />

      {/* Khung cảnh ngoài cửa sổ: mặt trời hoặc trăng, mái nhà xa, song cửa ngang, rèm */}
      <mesh position={[showSun ? 1.2 + sunT : 2.15, showSun ? 1.85 + Math.sin(sunT * Math.PI) * 0.55 : 2.45, -2.517]}>
        <circleGeometry args={[0.11, 20]} />
        <meshBasicMaterial color={showSun ? palette.vangDenSang : palette.ngaSang} toneMapped={false} />
      </mesh>
      {ROOFTOPS.map(([x, width, height], index) => (
        <Block
          key={x}
          steps={steps}
          glow
          edges={false}
          size={[width, height, 0.006]}
          position={[x, 1.625 + height / 2, -2.513]}
          color={rooftop}
        />
      ))}
      {night > 0.5 &&
        ROOFTOPS.filter((_, index) => index % 2 === 1).map(([x, , height]) => (
          <Block
            key={x}
            steps={steps}
            glow
            edges={false}
            size={[0.06, 0.06, 0.004]}
            position={[x, 1.625 + height * 0.6, -2.508]}
            color={palette.vangDenSang}
          />
        ))}
      <Block steps={steps} size={[1.45, 0.05, 0.12]} position={[1.7, 2.15, -2.56]} color={palette.goToi} />
      <Cyl
        steps={steps}
        radius={0.02}
        height={2.3}
        segments={8}
        position={[1.7, 2.88, -2.47]}
        rotation={[0, 0, Math.PI / 2]}
        color={palette.goToi}
      />
      {[0.82, 2.58].map((x) => (
        <group key={x} position={[x, 2.05, -2.47]}>
          {[-0.08, 0, 0.08].map((dx, index) => (
            <Block
              key={dx}
              steps={steps}
              size={[0.1, 1.6, 0.04]}
              position={[dx, 0, index === 1 ? 0.03 : 0]}
              color={index === 1 ? palette.vangDenChuan : palette.vangDenSang}
            />
          ))}
        </group>
      ))}

      {/* Nắng xiên qua cửa sổ xuống sàn, có bụi lấp lánh */}
      {daylight > 0.05 && (
        <Pool
          radius={0.8}
          scale={[1.1, 0.7, 1]}
          position={[1.65, 0.012, -0.95]}
          color={palette.vangDenSang}
          opacity={0.32 * daylight}
        />
      )}
      {daylight > 0.3 && (
        <Sparkles
          count={22}
          scale={[1.4, 1.2, 1.4]}
          position={[1.65, 1.3, -1.4]}
          size={2.5}
          speed={0.25}
          color={palette.vangDenSang}
          opacity={0.8 * daylight}
        />
      )}

      {/* Kệ sách trên tường */}
      <group position={[-1.0, 1.55, -2.47]}>
        <Block steps={steps} size={[1.05, 0.05, 0.24]} color={palette.goChuan} />
        {[-0.4, 0.4].map((x) => (
          <Block key={x} steps={steps} size={[0.04, 0.14, 0.18]} position={[x, -0.09, 0]} color={palette.goToi} />
        ))}
        {books}
        <Cyl steps={steps} radius={0.07} radiusBottom={0.055} height={0.12} position={[0.36, 0.085, 0]} color={palette.goToi} />
        <Ball steps={steps} radius={0.11} position={[0.36, 0.22, 0]} color={palette.laCayChuan} />
      </group>

      {/* Đàn guitar dựng ở chân giường tầng */}
      <group position={[-1.35, -1.13, 2.5]} rotation={[0, -0.88, 0.1]}>
        <Cyl steps={steps} radius={0.24} height={0.08} position={[0, 1.42, 0]} rotation={[0, 0, Math.PI / 2]} color={palette.goChuan} />
        <Cyl steps={steps} radius={0.18} height={0.08} position={[0, 1.72, 0]} rotation={[0, 0, Math.PI / 2]} color={palette.goChuan} />
        <mesh position={[0.045, 1.6, 0]} rotation={[0, Math.PI / 2, 0]}>
          <circleGeometry args={[0.07, 16]} />
          <meshBasicMaterial color={INK} />
        </mesh>
        <Block steps={steps} size={[0.06, 0.62, 0.08]} position={[0.01, 2.1, 0]} color={palette.goToi} />
        <Block steps={steps} size={[0.06, 0.16, 0.12]} position={[0.01, 2.48, 0]} color={palette.goToi} />
      </group>

      {/* Tủ vải ở góc tường trái */}
      <group position={[-2.83, 0, -1.25]}>
        <Block steps={steps} size={[0.5, 1.75, 0.88]} position={[0, 0.98, 0]} color={palette.xanhMucChuan} />
        <Block steps={steps} size={[0.54, 0.06, 0.92]} position={[0, 1.88, 0]} color={palette.goToi} />
        <Block steps={steps} edges={false} size={[0.02, 1.45, 0.025]} position={[0.255, 1.0, 0]} color={palette.ngaSang} />
        {[-0.38, 0.38].map((z) => (
          <Block key={z} steps={steps} size={[0.05, 0.1, 0.05]} position={[0.2, 0.05, z]} color={palette.goToi} />
        ))}
      </group>

      {/* Giày dép cạnh cửa */}
      {[-1.6, -1.47].map((x) => (
        <Block key={x} steps={steps} size={[0.11, 0.07, 0.25]} position={[x, 0.035, -2.32]} color={palette.denChiChuan} />
      ))}
      {[-1.2, -1.08].map((x) => (
        <Block key={x} steps={steps} size={[0.1, 0.03, 0.24]} position={[x, 0.015, -2.3]} rotation={[0, 0.2, 0]} color={palette.vangDenChuan} />
      ))}

      {/* Quạt đứng quay qua quay lại */}
      <group position={[-0.4, 0, -2.15]}>
        <Cyl steps={steps} radius={0.22} height={0.06} position={[0, 0.03, 0]} color={palette.denChiChuan} />
        <Cyl steps={steps} radius={0.03} height={1.05} segments={8} position={[0, 0.58, 0]} color={palette.ngaSang} />
        <group ref={fanHead} position={[0, 1.15, 0]}>
          <Block steps={steps} size={[0.16, 0.16, 0.22]} position={[0, 0, -0.08]} color={palette.ngaSang} />
          <group position={[0, 0, 0.1]}>
            <mesh castShadow>
              <torusGeometry args={[0.3, 0.025, 6, 24]} />
              <meshToonMaterial color={palette.xanhMucSang} gradientMap={steps} />
            </mesh>
            <Cyl steps={steps} radius={0.05} height={0.05} rotation={[Math.PI / 2, 0, 0]} color={palette.xanhMucChuan} />
            <group ref={blades}>
              {[0, 1, 2].map((index) => (
                <group key={index} rotation={[0, 0, (index * Math.PI * 2) / 3]}>
                  <Block steps={steps} size={[0.1, 0.22, 0.015]} position={[0, 0.15, 0]} color={palette.xanhMucSang} />
                </group>
              ))}
            </group>
          </group>
        </group>
      </group>

      {/* Đồ trên bàn: chồng sách, cốc */}
      <Block steps={steps} size={[0.3, 0.05, 0.22]} position={[0.5, 1.025, -2.2]} color={palette.laCayChuan} />
      <Block steps={steps} size={[0.28, 0.05, 0.2]} position={[0.5, 1.075, -2.2]} rotation={[0, 0.12, 0]} color={palette.xanhMucSang} />
      <Block steps={steps} size={[0.26, 0.04, 0.2]} position={[0.5, 1.12, -2.2]} rotation={[0, -0.08, 0]} color={palette.vangDenChuan} />
      <Cyl steps={steps} radius={0.055} height={0.12} position={[2.2, 1.06, -1.68]} color={palette.ngaSang} />

      {/* Ba lô dựa cạnh ghế */}
      <group position={[2.95, 0, -0.3]} rotation={[0, -0.5, 0]}>
        <Block steps={steps} size={[0.38, 0.48, 0.22]} position={[0, 0.24, 0]} color={palette.xanhMucChuan} />
        <Block steps={steps} size={[0.28, 0.18, 0.06]} position={[0, 0.16, 0.13]} color={palette.xanhMucSang} />
        <Block steps={steps} size={[0.16, 0.05, 0.05]} position={[0, 0.5, 0]} color={INK} />
      </group>

      {/* Đèn tuýp trên tường, bật khi trời tối */}
      <group position={[-1.0, 2.95, -2.55]}>
        <Block steps={steps} size={[1.0, 0.07, 0.07]} color={palette.ngaSang} />
        <Block
          steps={steps}
          glow
          edges={false}
          size={[0.9, 0.05, 0.03]}
          position={[0, -0.04, 0.04]}
          color={mix(palette.ngaChuan, palette.vangDenSang, night)}
        />
        {night > 0.05 && (
          <pointLight position={[1.0, -0.6, 1.8]} color={palette.ngaSang} intensity={night * 6} distance={8} decay={1.5} />
        )}
      </group>
    </>
  );
}

/* ------------------------------------------------------------- Sân và dãy trọ */

const STRING_FROM: Vec3 = [-3.55, 2.95, -1.82];
const STRING_TO: Vec3 = [3.55, 2.95, -1.82];
const STRING_WIRE = sag(STRING_FROM, STRING_TO, 0.18, 20);
const STRING_COLORS = [palette.vangDenSang, palette.ngaSang, palette.xanhMucSang, palette.vangDenChuan];
const STRING_BULBS = Array.from({ length: 12 }, (_, index) => sagPoint(STRING_FROM, STRING_TO, 0.18, (index + 0.5) / 12));

const LINE_FROM: Vec3 = [-3.4, 2.05, -0.9];
const LINE_TO: Vec3 = [-3.4, 2.05, 2.1];
const CLOTHES_LINE = sag(LINE_FROM, LINE_TO, 0.12);

type Garment = "shirt" | "towel" | "pants";
const LAUNDRY: { t: number; kind: Garment; color: string }[] = [
  { t: 0.15, kind: "shirt", color: palette.xanhMucSang },
  { t: 0.35, kind: "towel", color: palette.vangDenSang },
  { t: 0.57, kind: "pants", color: palette.xanhMucChuan },
  { t: 0.8, kind: "shirt", color: palette.laCayChuan },
];

function GarmentShape({ steps, kind, color }: { steps: THREE.Texture; kind: Garment; color: string }) {
  if (kind === "towel") {
    return <Block steps={steps} size={[0.03, 0.5, 0.3]} position={[0, -0.25, 0]} color={color} />;
  }
  if (kind === "pants") {
    return (
      <>
        <Block steps={steps} size={[0.03, 0.08, 0.32]} position={[0, -0.04, 0]} color={color} />
        {[-0.085, 0.085].map((z) => (
          <Block key={z} steps={steps} size={[0.03, 0.5, 0.14]} position={[0, -0.33, z]} color={color} />
        ))}
      </>
    );
  }
  return (
    <>
      <Block steps={steps} size={[0.03, 0.42, 0.34]} position={[0, -0.24, 0]} color={color} />
      {[-1, 1].map((side) => (
        <Block
          key={side}
          steps={steps}
          size={[0.03, 0.16, 0.14]}
          position={[0, -0.1, side * 0.22]}
          rotation={[side * 0.5, 0, 0]}
          color={color}
        />
      ))}
    </>
  );
}

export function YardDecor({ steps, daylight }: DecorProps) {
  const laundry = useRef<(THREE.Group | null)[]>([]);
  const night = 1 - daylight;

  useFrame((state) => {
    const seconds = state.clock.elapsedTime;
    laundry.current.forEach((piece, index) => {
      if (piece) {
        piece.rotation.z = Math.sin(seconds * 1.4 + index * 1.7) * 0.12;
      }
    });
  });

  return (
    <>
      {/* Tường nhà bên cạnh và hành lang lát trước dãy phòng */}
      <Block steps={steps} size={[0.2, 2.4, 5.4]} position={[-3.85, 1.2, 0]} color={palette.ngaChuan} />
      <Block steps={steps} size={[0.22, 0.12, 5.4]} position={[-3.85, 2.46, 0]} color={palette.goToi} />
      <Block steps={steps} size={[7.4, 0.08, 0.7]} position={[0, 0.04, -2.25]} color={palette.ngaChuan} />

      {/* Cột đỡ mái hiên */}
      {[-3.55, 1.2, 3.55].map((x) => (
        <Block key={x} steps={steps} size={[0.12, 3.07, 0.12]} position={[x, 1.615, -1.96]} color={palette.goToi} />
      ))}

      {/* Cửa sổ có song sắt cạnh cửa phòng, tối thì sáng đèn */}
      {[-1.8, 2.9].map((x) => (
        <group key={x} position={[x, 1.65, -2.57]}>
          <Block steps={steps} size={[0.62, 0.62, 0.06]} color={palette.goToi} />
          <Block steps={steps} glow edges={false} size={[0.5, 0.5, 0.02]} position={[0, 0, 0.035]} color={windowGlass(daylight)} />
          {[-0.13, 0, 0.13].map((dx) => (
            <Block key={dx} steps={steps} edges={false} size={[0.025, 0.5, 0.03]} position={[dx, 0, 0.05]} color={INK} />
          ))}
        </group>
      ))}

      {/* Biển số phòng trên mỗi cửa */}
      {[-2.7, -0.9, 1.9].map((x) => (
        <Block key={x} steps={steps} size={[0.32, 0.14, 0.03]} position={[x, 2.2, -2.57]} color={palette.ngaSang} />
      ))}

      {/* Công tơ điện */}
      {[3.25, 3.48].map((x) => (
        <Block key={x} steps={steps} size={[0.18, 0.26, 0.1]} position={[x, 2.15, -2.55]} color={palette.ngaSang} />
      ))}

      {/* Bồn nước inox trên mái */}
      <group position={[-2.0, 3.25, -2.45]}>
        {[-0.35, 0.35].map((x) => (
          <Block key={x} steps={steps} size={[0.06, 0.22, 0.5]} position={[x, 0.11, 0]} color={palette.denChiChuan} />
        ))}
        <Cyl steps={steps} radius={0.32} height={1.0} segments={20} position={[0, 0.52, 0]} rotation={[0, 0, Math.PI / 2]} color={palette.ngaSang} />
      </group>

      {/* Dây đèn trang trí dọc mái hiên */}
      <Line points={STRING_WIRE} color={INK} lineWidth={1.5} />
      {STRING_BULBS.map((point, index) => (
        <Bulb
          key={index}
          radius={0.05}
          position={[point[0], point[1] - 0.06, point[2]]}
          color={mix(palette.ngaToi, STRING_COLORS[index % STRING_COLORS.length], 0.3 + 0.7 * night)}
        />
      ))}
      {night > 0.05 && (
        <pointLight position={[0, 2.5, -1.3]} color={palette.vangDenSang} intensity={night * 4} distance={7} decay={1.6} />
      )}

      {/* Dây phơi đồ, áo quần đung đưa */}
      {[LINE_FROM, LINE_TO].map(([x, , z]) => (
        <Cyl key={z} steps={steps} radius={0.04} height={2.1} segments={8} position={[x, 1.05, z]} color={palette.goToi} />
      ))}
      <Line points={CLOTHES_LINE} color={INK} lineWidth={1.5} />
      {LAUNDRY.map(({ t, kind, color }, index) => (
        <group
          key={t}
          ref={(node) => {
            laundry.current[index] = node;
          }}
          position={sagPoint(LINE_FROM, LINE_TO, 0.12, t)}
        >
          <GarmentShape steps={steps} kind={kind} color={color} />
        </group>
      ))}

      {/* Lu nước cạnh phòng cô Sáu */}
      <Cyl steps={steps} radius={0.24} radiusBottom={0.18} height={0.55} position={[-3.35, 0.275, -1.45]} color={palette.goChuan} />
      <Cyl steps={steps} radius={0.25} height={0.04} position={[-3.35, 0.57, -1.45]} color={palette.goToi} />

      {/* Xe máy của ai đó dựng giữa sân, thùng rác */}
      <Motorbike steps={steps} color={palette.vangDenChuan} position={[0.9, 0, 1.75]} rotation={[0, 0.35, 0]} />
      <Cyl steps={steps} radius={0.17} height={0.5} position={[3.45, 0.25, -1.4]} color={palette.laCayChuan} />
      <Cyl steps={steps} radius={0.18} height={0.05} position={[3.45, 0.52, -1.4]} color={palette.denChiChuan} />
    </>
  );
}

/* ------------------------------------------------------------ Cổng và con hẻm */

const POLE_X = -3.45;
const POLE_Z = 0.05;
const POWER_LINES = [
  sag([POLE_X, 4.3, -0.4], [3.9, 4.0, -0.7], 0.5),
  sag([POLE_X, 4.3, 0.5], [3.9, 4.0, 0.2], 0.55),
  sag([POLE_X, 3.9, POLE_Z], [-2.4, 3.2, -3.0], 0.15),
  sag([POLE_X, 4.3, 0.5], [-3.9, 3.6, 2.6], 0.2),
];

/** Nhà hàng xóm phía sau tường rào: [x, cao, màu]. */
const NEIGHBOURS: [number, number, string][] = [
  [-2.55, 3.8, palette.vangDenSang],
  [2.55, 4.6, palette.ngaSang],
];

export function GateDecor({ steps, daylight }: DecorProps) {
  const night = 1 - daylight;
  return (
    <>
      {/* Phía trong cổng: sân và dãy trọ thấp thoáng */}
      <Block steps={steps} size={[7.4, 0.2, 2.4]} position={[0, -0.1, -3.9]} color={palette.ngaToi} />
      <Block steps={steps} size={[3.0, 3.2, 0.2]} position={[0, 1.6, -4.9]} color={palette.ngaChuan} />
      <Block steps={steps} size={[3.2, 0.15, 0.6]} position={[0, 3.2, -4.7]} color={palette.goToi} />
      <Block steps={steps} size={[0.8, 1.9, 0.06]} position={[0.3, 0.95, -4.78]} color={palette.goToi} />

      {/* Nhà hàng xóm sau tường rào */}
      {NEIGHBOURS.map(([x, height, color]) => (
        <group key={x} position={[x, 0, -3.75]}>
          <Block steps={steps} size={[2.4, height, 1.4]} position={[0, height / 2, 0]} color={color} />
          <Block steps={steps} size={[2.6, 0.18, 1.6]} position={[0, height + 0.09, 0]} color={palette.goToi} />
          {[2.6, 3.6]
            .filter((y) => y < height - 0.4)
            .flatMap((y) => [-0.55, 0.55].map((dx) => [dx, y] as const))
            .map(([dx, y]) => (
              <group key={`${dx}${y}`} position={[dx, y, 0.71]}>
                <Block steps={steps} size={[0.55, 0.6, 0.04]} color={palette.goToi} />
                <Block steps={steps} glow edges={false} size={[0.45, 0.5, 0.02]} position={[0, 0, 0.025]} color={windowGlass(daylight)} />
              </group>
            ))}
        </group>
      ))}

      {/* Bụi cây trùm qua tường rào */}
      <Ball steps={steps} radius={0.36} position={[-3.3, 2.1, -2.75]} color={palette.laCayChuan} />
      <Ball steps={steps} radius={0.3} position={[-2.75, 2.05, -2.7]} rotation={[0.4, 0.3, 0]} color={palette.laCayChuan} />
      <Ball steps={steps} radius={0.28} position={[3.35, 2.05, -2.72]} rotation={[0.2, 0.8, 0]} color={palette.laCayChuan} />
      {[
        [-3.1, 2.38, -2.5],
        [-2.6, 2.25, -2.48],
        [3.25, 2.27, -2.5],
      ].map((position) => (
        <Bulb key={position[0]} radius={0.045} position={position as Vec3} color={palette.vangDenSang} />
      ))}

      {/* Biển tên nhà trọ trên xà cổng */}
      {[-0.6, 0.6].map((x) => (
        <Block key={x} steps={steps} size={[0.05, 0.1, 0.05]} position={[x, 3.13, -2.5]} color={INK} />
      ))}
      <Block steps={steps} size={[1.7, 0.4, 0.06]} position={[0, 3.36, -2.5]} color={palette.ngaSang} />
      <SceneHtml position={[0, 3.36, -2.44]} center zIndexRange={[4, 0]}>
        <span className={styles.sign}>Nhà trọ Cô Sáu</span>
      </SceneHtml>

      {/* Hộp thư trên tường rào */}
      <Block steps={steps} size={[0.3, 0.36, 0.14]} position={[-1.85, 1.3, -2.41]} color={palette.vangDenChuan} />
      <Block steps={steps} edges={false} size={[0.2, 0.03, 0.02]} position={[-1.85, 1.38, -2.335]} color={INK} />

      {/* Lề đường và nắp cống */}
      <Block steps={steps} size={[7.4, 0.08, 0.14]} position={[0, 0.04, 0.2]} color={palette.denChiChuan} />
      <Cyl steps={steps} radius={0.3} height={0.02} segments={20} position={[1.9, 0.03, 1.5]} color={palette.denChiChuan} />

      {/* Cột điện, dây điện chằng chịt và đèn đường */}
      <Cyl steps={steps} radius={0.1} radiusBottom={0.13} height={4.6} segments={10} position={[POLE_X, 2.3, POLE_Z]} color={palette.denChiSang} />
      <Block steps={steps} size={[0.08, 0.08, 1.1]} position={[POLE_X, 4.3, POLE_Z]} color={palette.denChiChuan} />
      <Block steps={steps} size={[0.3, 0.45, 0.3]} position={[POLE_X - 0.2, 3.5, POLE_Z - 0.05]} color={palette.denChiChuan} />
      <mesh position={[POLE_X, 2.9, POLE_Z]} rotation={[Math.PI / 2, 0, 0]}>
        <torusGeometry args={[0.2, 0.04, 6, 18]} />
        <meshBasicMaterial color={INK} />
      </mesh>
      {POWER_LINES.map((points, index) => (
        <Line key={index} points={points} color={INK} lineWidth={1.5} />
      ))}
      <Block steps={steps} size={[0.7, 0.05, 0.05]} position={[POLE_X + 0.4, 3.72, POLE_Z]} color={palette.denChiChuan} />
      <Block steps={steps} size={[0.3, 0.08, 0.18]} position={[POLE_X + 0.75, 3.68, POLE_Z]} color={INK} />
      <Block
        steps={steps}
        glow
        edges={false}
        size={[0.24, 0.03, 0.13]}
        position={[POLE_X + 0.75, 3.625, POLE_Z]}
        color={mix(palette.ngaToi, palette.vangDenSang, night)}
      />
      {night > 0.05 && (
        <>
          <pointLight position={[POLE_X + 0.75, 3.3, POLE_Z + 0.1]} color={palette.vangDenSang} intensity={night * 10} distance={8} decay={1.5} />
          <Pool radius={1.1} position={[POLE_X + 0.8, 0.035, POLE_Z + 0.35]} color={palette.vangDenSang} opacity={night * 0.3} />
        </>
      )}

      {/* Góc trà đá: bàn thấp, hai ghế nhựa, hai cốc */}
      <group position={[2.55, 0, -0.75]}>
        <Block steps={steps} size={[0.5, 0.04, 0.5]} position={[0, 0.38, 0]} color={palette.goSang} />
        <Block steps={steps} size={[0.06, 0.36, 0.06]} position={[0, 0.18, 0]} color={palette.goToi} />
        {[
          [-0.55, 0.05],
          [0.55, -0.1],
        ].map(([x, z]) => (
          <Cyl key={x} steps={steps} radius={0.14} radiusBottom={0.17} height={0.28} position={[x, 0.14, z]} color={palette.xanhMucSang} />
        ))}
        {[
          [-0.1, 0.05],
          [0.1, -0.08],
        ].map(([x, z]) => (
          <Cyl key={x} steps={steps} radius={0.04} height={0.09} segments={10} position={[x, 0.445, z]} color={palette.vangDenChuan} />
        ))}
      </group>
    </>
  );
}
