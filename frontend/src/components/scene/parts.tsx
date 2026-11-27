"use client";

import { Edges } from "@react-three/drei";
import type { ThreeElements } from "@react-three/fiber";
import { useMemo } from "react";
import * as THREE from "three";

import { palette } from "@/styles/palette.generated";

/** Các khối dựng cảnh dùng chung: tô phẳng kiểu giấy cắt dán, viền đen chì, màu chỉ từ palette. */

export const INK = palette.denChiDam;

export type Vec3 = [number, number, number];

export const mix = (from: string, to: string, amount: number) => new THREE.Color(from).lerp(new THREE.Color(to), amount);

/** Bảng bậc sáng 3 nấc cho meshToonMaterial. */
export function useToonSteps() {
  return useMemo(() => {
    const texture = new THREE.DataTexture(new Uint8Array([110, 190, 255]), 3, 1, THREE.RedFormat);
    texture.minFilter = THREE.NearestFilter;
    texture.magFilter = THREE.NearestFilter;
    texture.needsUpdate = true;
    return texture;
  }, []);
}

/** Vân gạch lát nền: ô màu `tile`, ron màu `grout`, lặp `repeat` lần trên mặt khối. */
export function useTileTexture(tile: string, grout: string, repeatX: number, repeatY: number) {
  return useMemo(() => {
    const size = 64;
    const canvas = document.createElement("canvas");
    canvas.width = size;
    canvas.height = size;
    const context = canvas.getContext("2d");
    if (context) {
      context.fillStyle = tile;
      context.fillRect(0, 0, size, size);
      context.strokeStyle = grout;
      context.lineWidth = 4;
      context.strokeRect(0, 0, size, size);
    }
    const texture = new THREE.CanvasTexture(canvas);
    texture.wrapS = THREE.RepeatWrapping;
    texture.wrapT = THREE.RepeatWrapping;
    texture.repeat.set(repeatX, repeatY);
    texture.colorSpace = THREE.SRGBColorSpace;
    texture.anisotropy = 4;
    return texture;
  }, [tile, grout, repeatX, repeatY]);
}

type Material = {
  color?: THREE.ColorRepresentation;
  /** Mảng màu tự sáng, không chịu ánh đèn (màn hình, ô cửa sổ, bóng đèn). */
  glow?: boolean;
  steps: THREE.Texture;
  map?: THREE.Texture;
};

function Surface({ color, glow, steps, map }: Material) {
  if (glow) {
    return <meshBasicMaterial color={color} toneMapped={false} />;
  }
  return map ? <meshToonMaterial map={map} gradientMap={steps} /> : <meshToonMaterial color={color} gradientMap={steps} />;
}

type BlockProps = ThreeElements["mesh"] & Material & { size: Vec3; edges?: boolean };

/** Khối hộp. */
export function Block({ size, color, glow, steps, map, edges = true, ...mesh }: BlockProps) {
  return (
    <mesh castShadow={!glow} receiveShadow {...mesh}>
      <boxGeometry args={size} />
      <Surface color={color} glow={glow} steps={steps} map={map} />
      {edges && <Edges color={INK} lineWidth={2} />}
    </mesh>
  );
}

type CylProps = ThreeElements["mesh"] &
  Material & { radius: number; radiusBottom?: number; height: number; segments?: number; edges?: boolean };

/** Khối trụ (chân quạt, lu nước, bồn nước, cột điện). */
export function Cyl({ radius, radiusBottom, height, segments = 16, color, glow, steps, edges = true, ...mesh }: CylProps) {
  return (
    <mesh castShadow={!glow} receiveShadow {...mesh}>
      <cylinderGeometry args={[radius, radiusBottom ?? radius, height, segments]} />
      <Surface color={color} glow={glow} steps={steps} />
      {edges && <Edges color={INK} lineWidth={2} threshold={30} />}
    </mesh>
  );
}

type BallProps = ThreeElements["mesh"] & Material & { radius: number };

/** Khối cầu nhiều mặt kiểu low-poly (bụi cây, tán lá). */
export function Ball({ radius, color, steps, ...mesh }: BallProps) {
  return (
    <mesh castShadow receiveShadow {...mesh}>
      <icosahedronGeometry args={[radius, 0]} />
      <meshToonMaterial color={color} gradientMap={steps} />
      <Edges color={INK} lineWidth={2} />
    </mesh>
  );
}

type BulbProps = ThreeElements["mesh"] & { radius: number; color: THREE.ColorRepresentation };

/** Bóng đèn tự sáng, không viền. */
export function Bulb({ radius, color, ...mesh }: BulbProps) {
  return (
    <mesh {...mesh}>
      <sphereGeometry args={[radius, 12, 8]} />
      <meshBasicMaterial color={color} toneMapped={false} />
    </mesh>
  );
}

type PoolProps = ThreeElements["mesh"] & { radius: number; color: THREE.ColorRepresentation; opacity: number };

/** Mảng tròn mờ nằm trên sàn: bóng dưới chân nhân vật, vũng sáng dưới đèn. */
export function Pool({ radius, color, opacity, ...mesh }: PoolProps) {
  return (
    <mesh rotation={[-Math.PI / 2, 0, 0]} renderOrder={1} {...mesh}>
      <circleGeometry args={[radius, 28]} />
      <meshBasicMaterial color={color} transparent opacity={opacity} depthWrite={false} toneMapped={false} />
    </mesh>
  );
}

/** Các điểm trên một sợi dây võng xuống giữa hai đầu (dây phơi, dây đèn, dây điện). */
export function sag(from: Vec3, to: Vec3, depth: number, count = 14): Vec3[] {
  return Array.from({ length: count + 1 }, (_, index) => sagPoint(from, to, depth, index / count));
}

export function sagPoint(from: Vec3, to: Vec3, depth: number, t: number): Vec3 {
  return [
    THREE.MathUtils.lerp(from[0], to[0], t),
    THREE.MathUtils.lerp(from[1], to[1], t) - Math.sin(t * Math.PI) * depth,
    THREE.MathUtils.lerp(from[2], to[2], t),
  ];
}

/** Xe máy dựng bên đường, đầu xe hướng về +x. */
export function Motorbike({ steps, color, ...group }: ThreeElements["group"] & { steps: THREE.Texture; color: string }) {
  return (
    <group {...group}>
      {[-0.45, 0.45].map((x) => (
        <Cyl
          key={x}
          steps={steps}
          radius={0.2}
          height={0.12}
          segments={18}
          position={[x, 0.2, 0]}
          rotation={[Math.PI / 2, 0, 0]}
          color={INK}
        />
      ))}
      <Block steps={steps} size={[0.62, 0.08, 0.3]} position={[0.05, 0.3, 0]} color={palette.denChiChuan} />
      <Block steps={steps} size={[0.55, 0.3, 0.32]} position={[-0.25, 0.48, 0]} color={color} />
      <Block steps={steps} size={[0.5, 0.08, 0.28]} position={[-0.25, 0.67, 0]} color={INK} />
      <Block steps={steps} size={[0.12, 0.55, 0.26]} position={[0.38, 0.55, 0]} rotation={[0, 0, -0.35]} color={color} />
      <Block steps={steps} size={[0.06, 0.06, 0.6]} position={[0.48, 0.86, 0]} color={INK} />
      <Block steps={steps} glow size={[0.04, 0.1, 0.12]} position={[0.53, 0.75, 0]} color={palette.vangDenSang} />
    </group>
  );
}
