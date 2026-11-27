import type { ButtonHTMLAttributes } from "react";

import { sound } from "@/lib/sound/sound";

import styles from "./Button.module.css";

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: "primary" | "secondary";
}

/** Nút lớn cao 56px: bản chính nền nhấn, bản phụ nền sáng. Nhấn xuống thì lún 4px và mất bóng. */
export function Button({ variant = "primary", className = "", type = "button", onClick, ...rest }: ButtonProps) {
  return (
    <button
      type={type}
      className={`${styles.button} ${styles[variant]} ${className}`}
      onClick={(event) => {
        sound.play("bam-nut");
        onClick?.(event);
      }}
      {...rest}
    />
  );
}
