"use client";

/**
 * Dựng cảnh cho hoạt động khi tua giờ (nút Chờ): chỗ đứng theo tư thế và đồ vật theo mã. Dữ liệu ở kịch bản
 * (canh_chuyen, cho_doi, dao_cu_canh); test ActivityCatalogTest ở backend kiểm mọi mã ở đây đều có.
 */
import type { JSX } from "react";
import * as THREE from "three";

import { palette } from "@/styles/palette.generated";

import { Ball, Block, Cyl } from "./parts";

type Spot = [number, number];

/** Chỗ nhân vật đứng theo tư thế (x, z) trong phòng; null là đứng yên chỗ cũ (hoặc nằm, ra ngoài: xử lý riêng). */
export const POSE_SPOTS: Record<string, Spot | null> = {
  BAN: [1.05, -1.3],
  GIUA_PHONG: [-0.15, 0.95],
  GIUONG: [-1.6, 1.5],
  RA_NGOAI: [-1.5, -1.2],
  DUNG_CHO: null,
};

/** Bạn cùng phòng làm cùng: đứng ở phía bên kia bàn xếp. */
export const ROOMMATE_JOIN: Spot = [1.45, 0.95];

/** Chỗ treo chữ dẫn khi nhân vật đã ra khỏi phòng (giữa phòng, dễ thấy). */
export const AWAY_CAPTION: [number, number, number] = [0.6, 1.9, 0.4];

/** Mặt bàn học và mặt bàn xếp (độ cao đặt đồ). */
const DESK = 1.0;
const LOW = 0.32;
const LOW_TABLE: Spot = [0.65, 0.95];

type Steps = THREE.Texture;
const PROPS: Record<string, (steps: Steps) => JSX.Element | null> = {
  // Laptop vốn có sẵn trên bàn học.
  LAPTOP: () => null,
  TO_MI: (steps) => (
    <group position={[1.6, DESK, -1.8]}>
      <Cyl steps={steps} radius={0.14} radiusBottom={0.09} height={0.12} position={[0, 0.06, 0]} color={palette.ngaSang} />
      <Cyl steps={steps} edges={false} radius={0.12} height={0.02} position={[0, 0.11, 0]} color={palette.vangDenSang} />
      <Block steps={steps} size={[0.02, 0.02, 0.32]} position={[0.05, 0.16, 0.02]} rotation={[0.5, 0.3, 0]} color={palette.goToi} />
    </group>
  ),
  VO: (steps) => (
    <group position={[0.65, DESK + 0.01, -1.75]} rotation={[0, 0.25, 0]}>
      <Block steps={steps} size={[0.22, 0.02, 0.3]} position={[-0.11, 0, 0]} rotation={[0, 0, 0.08]} color={palette.ngaSang} />
      <Block steps={steps} size={[0.22, 0.02, 0.3]} position={[0.11, 0, 0]} rotation={[0, 0, -0.08]} color={palette.ngaSang} />
    </group>
  ),
  SACH_DAY: (steps) => (
    <group position={[0.65, DESK, -1.75]} rotation={[0, 0.2, 0]}>
      <Block steps={steps} size={[0.36, 0.12, 0.46]} position={[0, 0.06, 0]} color={palette.xanhMucChuan} />
      <Block steps={steps} edges={false} size={[0.34, 0.1, 0.02]} position={[0, 0.06, 0.23]} color={palette.ngaSang} />
    </group>
  ),
  COC_CA_PHE: (steps) => (
    <group position={[1.6, DESK, -1.75]}>
      <Cyl steps={steps} radius={0.06} height={0.14} position={[0, 0.07, 0]} color={palette.ngaSang} />
      <Cyl steps={steps} edges={false} radius={0.05} height={0.01} position={[0, 0.14, 0]} color={palette.goToi} />
    </group>
  ),
  HOP_HANG: (steps) => (
    <group position={[0.55, DESK, -1.8]} rotation={[0, -0.2, 0]}>
      <Block steps={steps} size={[0.36, 0.22, 0.28]} position={[0, 0.11, 0]} color={palette.goSang} />
      <Block steps={steps} edges={false} size={[0.16, 0.1, 0.01]} position={[0.04, 0.12, 0.145]} color={palette.ngaSang} />
    </group>
  ),
  LOA: (steps) => (
    <group position={[1.7, DESK, -2.25]}>
      <Block steps={steps} size={[0.18, 0.26, 0.14]} position={[0, 0.13, 0]} color={palette.denChiChuan} />
      <Cyl steps={steps} edges={false} radius={0.05} height={0.02} position={[0, 0.15, 0.075]} rotation={[Math.PI / 2, 0, 0]} color={palette.xanhMucSang} />
    </group>
  ),
  CHOI: (steps) => (
    <group position={[-0.5, 0, 1.15]} rotation={[0, 0, 0.35]}>
      <Cyl steps={steps} radius={0.025} height={1.15} segments={8} position={[0, 0.62, 0]} color={palette.goChuan} />
      <Block steps={steps} size={[0.3, 0.12, 0.08]} position={[0, 0.06, 0]} color={palette.vangDenChuan} />
    </group>
  ),
  NOI_COM: (steps) => (
    <group position={[LOW_TABLE[0] - 0.2, LOW, LOW_TABLE[1]]}>
      <Cyl steps={steps} radius={0.16} height={0.2} position={[0, 0.1, 0]} color={palette.ngaSang} />
      <Cyl steps={steps} radius={0.15} radiusBottom={0.16} height={0.06} position={[0, 0.23, 0]} color={palette.xanhMucSang} />
      <Block steps={steps} size={[0.08, 0.03, 0.03]} position={[0, 0.28, 0]} color={INK_DARK} />
    </group>
  ),
  RO_RAU: (steps) => (
    <group position={[LOW_TABLE[0] + 0.22, LOW, LOW_TABLE[1] + 0.05]}>
      <Cyl steps={steps} radius={0.16} radiusBottom={0.12} height={0.1} position={[0, 0.05, 0]} color={palette.vangDenChuan} />
      {[-0.06, 0.04, 0.1].map((x) => (
        <Ball key={x} steps={steps} radius={0.07} position={[x, 0.12, x / 2]} color={palette.laCayChuan} />
      ))}
    </group>
  ),
  NOI_CANH: (steps) => (
    <group position={[LOW_TABLE[0], LOW, LOW_TABLE[1]]}>
      <Block steps={steps} size={[0.36, 0.08, 0.3]} position={[0, 0.04, 0]} color={palette.denChiChuan} />
      <Cyl steps={steps} radius={0.15} height={0.16} position={[0, 0.16, 0]} color={palette.ngaToi} />
      <Cyl steps={steps} edges={false} radius={0.13} height={0.01} position={[0, 0.245, 0]} color={palette.vangDenChuan} />
    </group>
  ),
  DEN_BAN: (steps) => (
    <group position={[LOW_TABLE[0] + 0.28, LOW, LOW_TABLE[1] - 0.05]}>
      <Cyl steps={steps} radius={0.08} height={0.03} position={[0, 0.015, 0]} color={INK_DARK} />
      <Cyl steps={steps} radius={0.015} height={0.3} segments={6} position={[0, 0.17, 0]} color={INK_DARK} />
      <Cyl steps={steps} radius={0.05} radiusBottom={0.1} height={0.1} position={[-0.05, 0.34, 0]} rotation={[0, 0, 0.6]} color={palette.vangDenChuan} />
    </group>
  ),
  MOC_KHOA: (steps) => (
    <group position={[LOW_TABLE[0] - 0.12, LOW, LOW_TABLE[1] + 0.05]}>
      {[palette.xanhMucSang, palette.vangDenChuan, palette.laCayChuan].map((color, index) => (
        <Ball key={color} steps={steps} radius={0.045} position={[index * 0.1 - 0.1, 0.04, (index % 2) * 0.06]} color={color} />
      ))}
    </group>
  ),
  HOP_COM: (steps) => (
    <group position={[LOW_TABLE[0], LOW, LOW_TABLE[1]]}>
      {[-0.2, 0.2].map((x) => (
        <group key={x} position={[x, 0, 0]}>
          <Block steps={steps} size={[0.26, 0.07, 0.2]} position={[0, 0.035, 0]} color={palette.ngaSang} />
          <Block steps={steps} edges={false} size={[0.12, 0.02, 0.1]} position={[0.04, 0.08, 0]} color={palette.vangDenChuan} />
        </group>
      ))}
    </group>
  ),
  GOI_XOI: (steps) => (
    <group position={[1.6, DESK, -1.8]}>
      <Block steps={steps} size={[0.24, 0.08, 0.18]} position={[0, 0.04, 0]} color={palette.laCayChuan} />
      <Block steps={steps} edges={false} size={[0.16, 0.02, 0.1]} position={[0, 0.09, 0]} color={palette.ngaSang} />
    </group>
  ),
};

const INK_DARK = palette.denChiDam;

/** Chiếu và bàn xếp giữa phòng: chỗ ăn, nấu, dọn, chụp ảnh. */
function LowTable({ steps }: { steps: Steps }) {
  return (
    <group>
      <Block steps={steps} edges={false} size={[2.2, 0.015, 1.3]} position={[0.65, 0.01, 0.95]} color={palette.vangDenSang} />
      <Block steps={steps} size={[1.0, 0.05, 0.6]} position={[LOW_TABLE[0], LOW - 0.025, LOW_TABLE[1]]} color={palette.goChuan} />
      {[-0.42, 0.42].map((x) => (
        <Block key={x} steps={steps} size={[0.05, LOW - 0.05, 0.5]} position={[LOW_TABLE[0] + x, (LOW - 0.05) / 2, LOW_TABLE[1]]} color={palette.goToi} />
      ))}
    </group>
  );
}

/** Đồ vật của hoạt động đang diễn ra; tư thế giữa phòng thì có thêm chiếu và bàn xếp. */
export function ActivityProps({ pose, props, steps }: { pose: string; props: string[]; steps: Steps }) {
  return (
    <>
      {pose === "GIUA_PHONG" && <LowTable steps={steps} />}
      {props.map((code) => {
        const render = PROPS[code];
        if (!render) {
          console.warn(`[ActivityProps] Chưa vẽ đồ vật ${code}`);
          return null;
        }
        return <group key={code}>{render(steps)}</group>;
      })}
    </>
  );
}
