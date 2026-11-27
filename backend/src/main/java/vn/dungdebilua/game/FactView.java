package vn.dungdebilua.game;

import java.util.Map;
import java.util.Set;

/**
 * Những dữ kiện mà một bên được nhìn thấy khi điền chỗ trống.
 * values: dữ kiện nhìn thấy được. absent: dữ kiện biết chắc là không tồn tại trong ván này
 * (ví dụ mã đơn khi mẹ không gửi đồ). Dữ kiện nằm ngoài cả hai là dữ kiện bị giấu.
 */
public record FactView(Map<String, FactValue> values, Set<String> absent) {
}
