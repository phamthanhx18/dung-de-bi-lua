"use client";

import { useMemo } from "react";
import * as THREE from "three";

import { palette } from "@/styles/palette.generated";

import { Block, mix, Motorbike } from "./parts";

/**
 * Phông nền quanh cảnh: vòm trời đổi màu theo giờ, mặt đất, một vòng nhà ống và cây ở xa.
 * Sương mờ cùng màu chân trời làm phần xa tan dần, nên không cần vẽ chi tiết.
 */

/** Màu chân trời: trưa màu ngà, chiều ngả vàng, tối xanh mực. */
/** Màu trời theo giờ: [phút trong ngày, màu đỉnh, màu chân trời]. Giữa hai mốc thì pha dần. */
const SKY_KEYS: [number, () => THREE.Color, () => THREE.Color][] = [
  [5 * 60, () => mix(palette.xanhMucToi, palette.xanhMucChuan, 0.4), () => mix(palette.xanhMucChuan, palette.vangDenSang, 0.3)],
  [7 * 60, () => mix(palette.xanhMucSang, palette.ngaSang, 0.45), () => mix(palette.vangDenSang, palette.ngaSang, 0.4)],
  [10 * 60, () => mix(palette.xanhMucSang, palette.ngaSang, 0.15), () => mix(palette.ngaSang, palette.xanhMucSang, 0.2)],
  [14 * 60, () => mix(palette.xanhMucSang, palette.ngaSang, 0.1), () => mix(palette.ngaSang, palette.xanhMucSang, 0.15)],
  [16 * 60 + 30, () => mix(palette.xanhMucSang, palette.vangDenSang, 0.25), () => mix(palette.ngaSang, palette.vangDenSang, 0.6)],
  [18 * 60, () => mix(palette.xanhMucChuan, palette.doSang, 0.3), () => mix(palette.vangDenSang, palette.doSang, 0.45)],
  [19 * 60 + 15, () => mix(palette.xanhMucToi, palette.xanhMucChuan, 0.5), () => mix(palette.xanhMucChuan, palette.doSang, 0.2)],
  [20 * 60 + 30, () => new THREE.Color(palette.xanhMucToi), () => mix(palette.xanhMucToi, palette.xanhMucChuan, 0.5)],
];

/** Màu đỉnh trời và chân trời lúc này, theo giờ trong ván (sáng sớm, trưa, chiều, hoàng hôn, đêm). */
export function skyAt(minutes: number): { top: THREE.Color; horizon: THREE.Color } {
  const keys = SKY_KEYS;
  if (minutes <= keys[0][0]) return { top: keys[0][1](), horizon: keys[0][2]() };
  for (let index = 1; index < keys.length; index++) {
    const [at, top, horizon] = keys[index];
    if (minutes <= at) {
      const [before, topBefore, horizonBefore] = keys[index - 1];
      const t = (minutes - before) / (at - before);
      return { top: topBefore().lerp(top(), t), horizon: horizonBefore().lerp(horizon(), t) };
    }
  }
  const last = keys[keys.length - 1];
  return { top: last[1](), horizon: last[2]() };
}

const random = (seed: number) => {
  const value = Math.sin(seed * 12.9898) * 43758.5453;
  return value - Math.floor(value);
};

/** Hướng máy quay nhìn từ tâm cảnh ra; chừa trống khoảng này để nhà xa không che cảnh. */
const CAMERA_ANGLE = Math.atan2(9.5, 11.5);

interface House {
  x: number;
  z: number;
  width: number;
  depth: number;
  height: number;
  angle: number;
  color: string;
  roof: string;
  lit: boolean;
}

const HOUSE_COLORS = [palette.ngaSang, palette.vangDenSang, palette.ngaChuan, palette.xanhMucSang, palette.daSang, palette.ngaToi];
const ROOF_COLORS = [palette.goToi, palette.denChiChuan, palette.goChuan];

const HOUSES: House[] = Array.from({ length: 54 }, (_, index) => {
  const angle = (index / 54) * Math.PI * 2 + random(index) * 0.08;
  const gap = Math.abs(Math.atan2(Math.sin(angle - CAMERA_ANGLE), Math.cos(angle - CAMERA_ANGLE)));
  const radius = 19 + random(index + 100) * 9;
  return {
    x: Math.sin(angle) * radius,
    z: Math.cos(angle) * radius,
    width: 2.2 + random(index + 200) * 1.6,
    depth: 2.5 + random(index + 300) * 1.5,
    height: 2.4 + random(index + 400) * 4.2,
    angle,
    color: HOUSE_COLORS[index % HOUSE_COLORS.length],
    roof: ROOF_COLORS[index % ROOF_COLORS.length],
    lit: random(index + 500) > 0.35,
    gap,
  };
}).filter((house) => (house as House & { gap: number }).gap > 1.15);

const TREES = Array.from({ length: 22 }, (_, index) => {
  const angle = (index / 22) * Math.PI * 2 + 0.2;
  const radius = 13 + random(index + 600) * 4;
  return { x: Math.sin(angle) * radius, z: Math.cos(angle) * radius, size: 0.7 + random(index + 700) * 0.5, angle };
}).filter(({ angle }) => Math.abs(Math.atan2(Math.sin(angle - CAMERA_ANGLE), Math.cos(angle - CAMERA_ANGLE))) > 1.2);

/* ------------------------------------------------ Khung cảnh sát bên từng nơi */
/*
 * Máy quay nhìn từ phía +x, +z vào, nên nhà cao chỉ đặt ở bên trái (−x) và phía sau (−z),
 * hoặc ở xa hẳn bên phải (x ≥ 8). Đặt gần hơn sẽ che mất cảnh chính.
 */

interface Facade {
  x: number;
  z: number;
  width: number;
  height: number;
  depth: number;
  color: string;
  /** Góc xoay quanh trục đứng; 0 là mặt tiền quay về +z. */
  turn?: number;
  /** Màu mái hiên trước cửa (hàng quán). */
  awning?: string;
}

interface SurroundingProps {
  steps: THREE.Texture;
  windowColor: THREE.ColorRepresentation;
}

/** Một căn nhà: thân, mái bằng, cửa, cửa sổ mỗi tầng, có thể có mái hiên. */
function FacadeBlock({ facade, steps, windowColor }: SurroundingProps & { facade: Facade }) {
  const { width, height, depth } = facade;
  const front = depth / 2 + 0.02;
  const upperFloors = Math.max(0, Math.floor((height - 2.4) / 1.5));
  return (
    <group position={[facade.x, -0.2, facade.z]} rotation={[0, facade.turn ?? 0, 0]}>
      <Block steps={steps} size={[width, height, depth]} position={[0, height / 2, 0]} color={facade.color} />
      <Block steps={steps} size={[width + 0.16, 0.16, depth + 0.16]} position={[0, height + 0.08, 0]} color={palette.goToi} />
      <Block steps={steps} size={[0.8, 1.7, 0.04]} position={[-width * 0.22, 0.85, front]} color={palette.goToi} />
      <Block steps={steps} glow edges={false} size={[0.6, 0.6, 0.02]} position={[width * 0.24, 1.3, front]} color={windowColor} />
      {Array.from({ length: upperFloors }, (_, floor) =>
        [-0.24, 0.24].map((dx) => (
          <Block
            key={`${floor}${dx}`}
            steps={steps}
            glow
            edges={false}
            size={[Math.min(0.7, width * 0.3), 0.6, 0.02]}
            position={[width * dx, 2.9 + floor * 1.5, front]}
            color={windowColor}
          />
        )),
      )}
      {facade.awning && (
        <Block
          steps={steps}
          size={[width - 0.1, 0.06, 0.8]}
          position={[0, 2.05, depth / 2 + 0.35]}
          rotation={[0.28, 0, 0]}
          color={facade.awning}
        />
      )}
    </group>
  );
}

/** Mái tôn dốc trên một dãy phòng. */
function TinRoof({ steps, x, z, width, depth, y }: { steps: THREE.Texture; x: number; z: number; width: number; depth: number; y: number }) {
  return (
    <group position={[x, y, z]}>
      <Block steps={steps} size={[width, 0.08, depth]} rotation={[0.18, 0, 0]} color={palette.xanhMucChuan} />
      {Array.from({ length: Math.floor(width / 0.5) }, (_, index) => (
        <Block
          key={index}
          steps={steps}
          edges={false}
          size={[0.05, 0.03, depth]}
          position={[-width / 2 + 0.25 + index * 0.5, 0.06, 0]}
          rotation={[0.18, 0, 0]}
          color={palette.xanhMucSang}
        />
      ))}
    </group>
  );
}

/** Phòng trọ: các phòng khác cùng dãy nối dài sang trái, dãy nhà phía sau, hành lang lát gạch phía trước. */
function RoomSurroundings({ steps, windowColor }: SurroundingProps) {
  return (
    <>
      {[-6.35, -12.55].map((x) => (
        <group key={x}>
          <FacadeBlock steps={steps} windowColor={windowColor} facade={{ x, z: 0, width: 6.2, height: 3.6, depth: 5.4, color: palette.ngaChuan }} />
          <TinRoof steps={steps} x={x} z={0} width={6.4} depth={5.8} y={3.65} />
        </group>
      ))}
      <FacadeBlock
        steps={steps}
        windowColor={windowColor}
        facade={{ x: -4, z: -7.2, width: 12, height: 4.4, depth: 5.6, color: palette.ngaSang }}
      />
      {/* Hành lang trước dãy phòng */}
      <Block steps={steps} size={[24, 0.06, 2.2]} position={[-4, -0.17, 3.8]} color={palette.ngaChuan} />
      <Block steps={steps} size={[24, 0.06, 0.12]} position={[-4, -0.14, 4.9]} color={palette.goToi} />
    </>
  );
}

/** Sân: nhà hàng xóm 2–3 tầng vây quanh bên trái và phía sau. */
function YardSurroundings({ steps, windowColor }: SurroundingProps) {
  const houses: Facade[] = [
    { x: -6.4, z: -0.6, width: 4.4, height: 4.2, depth: 4.2, color: palette.vangDenSang, turn: Math.PI / 2 },
    { x: -6.4, z: 4.0, width: 3.6, height: 3.2, depth: 4.2, color: palette.daSang, turn: Math.PI / 2 },
    { x: -2.2, z: -6.4, width: 5.6, height: 5.0, depth: 4.4, color: palette.ngaSang },
    { x: 3.6, z: -6.6, width: 4.8, height: 4.2, depth: 4.0, color: palette.ngaChuan },
    { x: 9.6, z: -2.2, width: 3.6, height: 3.6, depth: 4.0, color: palette.daSang, turn: -Math.PI / 2 },
  ];
  return (
    <>
      {houses.map((facade) => (
        <FacadeBlock key={`${facade.x}${facade.z}`} steps={steps} windowColor={windowColor} facade={facade} />
      ))}
    </>
  );
}

/** Cổng: con hẻm chạy dài hai đầu, dãy nhà mặt tiền có mái hiên, bên kia hẻm là tường thấp và xe dựng. */
function AlleySurroundings({ steps, windowColor }: SurroundingProps) {
  const shops: Facade[] = [
    { x: -5.8, z: -3.7, width: 3.8, height: 4.2, depth: 3.0, color: palette.ngaSang, awning: palette.xanhMucSang },
    { x: -9.8, z: -3.7, width: 4.0, height: 5.6, depth: 3.0, color: palette.daSang, awning: palette.vangDenChuan },
    { x: -13.9, z: -3.7, width: 4.0, height: 3.6, depth: 3.0, color: palette.ngaChuan, awning: palette.laCayChuan },
    { x: 9.6, z: -3.7, width: 3.8, height: 4.8, depth: 3.0, color: palette.vangDenSang, awning: palette.xanhMucChuan },
    { x: 13.6, z: -3.7, width: 4.0, height: 3.8, depth: 3.0, color: palette.ngaSang, awning: palette.vangDenChuan },
  ];
  return (
    <>
      {/* Mặt hẻm và lề hai bên */}
      <Block steps={steps} size={[60, 0.04, 2.3]} position={[0, -0.18, 1.3]} color={palette.denChiSang} />
      <Block steps={steps} size={[60, 0.1, 0.14]} position={[0, -0.15, 0.1]} color={palette.denChiChuan} />
      <Block steps={steps} size={[60, 0.1, 0.14]} position={[0, -0.15, 2.5]} color={palette.denChiChuan} />
      {shops.map((facade) => (
        <FacadeBlock key={facade.x} steps={steps} windowColor={windowColor} facade={facade} />
      ))}
      {/* Bên kia hẻm: tường thấp, chậu cây, xe dựng */}
      <Block steps={steps} size={[40, 0.8, 0.25]} position={[0, 0.2, 4.6]} color={palette.ngaChuan} />
      {[-9, -6.5].map((x) => (
        <mesh key={x} position={[x, 0.95, 4.6]} castShadow>
          <icosahedronGeometry args={[0.45, 0]} />
          <meshToonMaterial color={palette.laCayChuan} gradientMap={steps} />
        </mesh>
      ))}
      <Motorbike steps={steps} color={palette.daToi} position={[-5.5, -0.2, 3.6]} rotation={[0, Math.PI, 0]} />
      <Motorbike steps={steps} color={palette.xanhMucChuan} position={[6.2, -0.2, 3.6]} />
    </>
  );
}

export function Backdrop({
  steps,
  daylight,
  minutes,
  place,
}: {
  steps: THREE.Texture;
  daylight: number;
  minutes: number;
  place: string;
}) {
  const night = 1 - daylight;

  // Vòm trời: màu đỉnh ở trên, màu chân trời ở dưới.
  const sky = useMemo(() => {
    const geometry = new THREE.SphereGeometry(80, 24, 16);
    const { top, horizon } = skyAt(minutes);
    const colors: number[] = [];
    const position = geometry.attributes.position;
    const color = new THREE.Color();
    for (let index = 0; index < position.count; index++) {
      const height = THREE.MathUtils.clamp(position.getY(index) / 80, 0, 1);
      color.copy(horizon).lerp(top, Math.pow(height, 0.6));
      colors.push(color.r, color.g, color.b);
    }
    geometry.setAttribute("color", new THREE.Float32BufferAttribute(colors, 3));
    return geometry;
  }, [minutes]);

  const windowColor = night > 0.5 ? palette.vangDenSang : mix(palette.xanhMucSang, palette.ngaSang, 0.3);

  return (
    <>
      <mesh geometry={sky}>
        <meshBasicMaterial vertexColors side={THREE.BackSide} fog={false} toneMapped={false} depthWrite={false} />
      </mesh>

      {/* Mặt đất */}
      <mesh rotation={[-Math.PI / 2, 0, 0]} position={[0, -0.21, 0]} receiveShadow>
        <circleGeometry args={[70, 48]} />
        <meshToonMaterial color={mix(palette.ngaToi, palette.denChiSang, 0.3)} gradientMap={steps} />
      </mesh>

      {place === "SAN" ? (
        <YardSurroundings steps={steps} windowColor={windowColor} />
      ) : place === "TRUONG" ? (
        <YardSurroundings steps={steps} windowColor={windowColor} />
      ) : place === "CONG" || place === "HIEU_SACH" || place === "NGAN_HANG" ? (
        <AlleySurroundings steps={steps} windowColor={windowColor} />
      ) : (
        <RoomSurroundings steps={steps} windowColor={windowColor} />
      )}

      {TREES.map(({ x, z, size }) => (
        <group key={`${x}${z}`} position={[x, -0.2, z]}>
          <Block steps={steps} size={[0.22, 1.0, 0.22]} position={[0, 0.5, 0]} color={palette.goToi} />
          <mesh position={[0, 1.3 + size * 0.5, 0]} castShadow>
            <icosahedronGeometry args={[size, 0]} />
            <meshToonMaterial color={palette.laCayChuan} gradientMap={steps} />
          </mesh>
        </group>
      ))}

      {HOUSES.map((house, index) => (
        <group key={index} position={[house.x, -0.2, house.z]} rotation={[0, house.angle + Math.PI, 0]}>
          <Block steps={steps} size={[house.width, house.height, house.depth]} position={[0, house.height / 2, 0]} color={house.color} />
          <Block
            steps={steps}
            size={[house.width + 0.2, 0.18, house.depth + 0.2]}
            position={[0, house.height + 0.09, 0]}
            color={house.roof}
          />
          {/* Ô cửa sổ quay về phía cảnh; tối thì nhà nào có người mới sáng đèn */}
          {Array.from({ length: Math.floor((house.height - 1) / 1.1) }, (_, floor) => (
            <Block
              key={floor}
              steps={steps}
              glow
              edges={false}
              size={[house.width * 0.55, 0.45, 0.02]}
              position={[0, 1.3 + floor * 1.1, house.depth / 2 + 0.011]}
              color={night > 0.5 && !house.lit ? palette.xanhMucToi : windowColor}
            />
          ))}
        </group>
      ))}
    </>
  );
}
