import { artUrl } from "@/lib/format";

import styles from "./Icon.module.css";

interface IconProps {
  /** Tên file trong art/export/icon/, bỏ tiền tố "icon-" và đuôi ".svg". */
  name: string;
  size?: number;
}

/** Icon vẽ bằng mask nên luôn theo màu chữ của phần tử cha. */
export function Icon({ name, size = 20 }: IconProps) {
  const image = `url(${artUrl(`icon/icon-${name}.svg`)})`;
  return (
    <span
      aria-hidden
      className={styles.icon}
      style={{ width: size, height: size, maskImage: image, WebkitMaskImage: image }}
    />
  );
}
