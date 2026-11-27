"use client";

import { useFrame, useThree } from "@react-three/fiber";
import { type ReactNode, useLayoutEffect, useRef } from "react";
import { createRoot, type Root } from "react-dom/client";
import { type Group, Vector3 } from "three";

interface SceneHtmlProps {
  position: [number, number, number];
  /** Căn giữa phần tử vào điểm neo (mặc định góc trên trái nằm ở điểm neo). */
  center?: boolean;
  /** Khoảng z-index: gần máy quay lấy số lớn, xa lấy số nhỏ. */
  zIndexRange?: [number, number];
  children: ReactNode;
}

/**
 * Chữ HTML gắn vào một điểm trong cảnh 3D, thay cho Html của drei. Html của drei gỡ root React con ngay trong lúc
 * React đang commit (khi đổi địa điểm, tắt nhãn, dựng lại cảnh), làm React báo lỗi "synchronously unmount a root
 * while React was already rendering". Ở đây việc gỡ được dời sang sau lượt render.
 */
export function SceneHtml({ position, center = false, zIndexRange = [16777271, 0], children }: SceneHtmlProps) {
  const gl = useThree((state) => state.gl);
  const camera = useThree((state) => state.camera);
  const size = useThree((state) => state.size);
  const group = useRef<Group>(null);
  const root = useRef<Root | null>(null);
  /** Thẻ chứa hiện tại. Mỗi lần gắn tạo thẻ mới, vì root cũ được gỡ trễ (StrictMode gắn hai lần liền). */
  const element = useRef<HTMLDivElement | null>(null);
  const point = useRef(new Vector3());
  const last = useRef("");

  useLayoutEffect(() => {
    const target = gl.domElement.parentNode as HTMLElement | null;
    const container = document.createElement("div");
    const current = createRoot(container);
    root.current = current;
    element.current = container;
    last.current = "";
    container.style.cssText = "position:absolute;top:0;left:0;visibility:hidden;";
    target?.appendChild(container);
    return () => {
      root.current = null;
      element.current = null;
      container.remove();
      // Dời sang sau lượt render đang chạy.
      setTimeout(() => current.unmount(), 0);
    };
  }, [gl]);

  useLayoutEffect(() => {
    root.current?.render(
      <div style={center ? { transform: "translate3d(-50%, -50%, 0)" } : undefined}>{children}</div>,
    );
  });

  useFrame(() => {
    const container = element.current;
    if (!group.current || !container) {
      return;
    }
    group.current.updateWorldMatrix(true, false);
    const world = point.current.setFromMatrixPosition(group.current.matrixWorld);
    const distance = world.distanceTo(camera.position);
    const projected = world.project(camera);
    const behind = projected.z > 1 || projected.z < -1;
    const x = (projected.x * 0.5 + 0.5) * size.width;
    const y = (-projected.y * 0.5 + 0.5) * size.height;
    const far = "far" in camera ? (camera.far as number) : 1000;
    const [front, back] = zIndexRange;
    const z = Math.round(back + (front - back) * (1 - Math.min(1, distance / far)));
    const style = `${x.toFixed(1)}|${y.toFixed(1)}|${z}|${behind}`;
    if (style === last.current) {
      return;
    }
    last.current = style;
    container.style.transform = `translate3d(${x.toFixed(1)}px, ${y.toFixed(1)}px, 0)`;
    container.style.zIndex = String(z);
    container.style.visibility = behind ? "hidden" : "visible";
  });

  return <group ref={group} position={position} />;
}
