package vn.dungdebilua.game;

/** Giá trị cụ thể của một dữ kiện trong một ván chơi. */
public sealed interface FactValue {

	/** Cách viết giá trị này khi điền vào chỗ trống {MA}. */
	String display();

	record Bool(boolean value) implements FactValue {

		@Override
		public String display() {
			return value ? "có" : "không";
		}
	}

	/** Dùng cho dữ kiện kiểu CHOICE và PATTERN. */
	record Text(String value) implements FactValue {

		@Override
		public String display() {
			return value;
		}
	}

	/** bank là tên đầy đủ đã tra từ danh sách tổ chức, không phải mã. */
	record Account(String number, String holder, String bank) implements FactValue {

		@Override
		public String display() {
			return number + ", " + bank + ", chủ tài khoản " + holder;
		}
	}
}
