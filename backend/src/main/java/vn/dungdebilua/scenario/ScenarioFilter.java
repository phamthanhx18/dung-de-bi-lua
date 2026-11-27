package vn.dungdebilua.scenario;

import java.io.IOException;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Luồng xử lý được dùng lại giữa các yêu cầu: mỗi yêu cầu bắt đầu với nhân vật trong tham số ?character= (nếu có),
 * hoặc nhân vật mặc định, và xóa khi xong. GameService đổi sang nhân vật của ván ngay khi tìm thấy ván.
 */
@Component
public class ScenarioFilter extends OncePerRequestFilter {

	private final Scenarios scenarios;

	public ScenarioFilter(Scenarios scenarios) {
		this.scenarios = scenarios;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String character = request.getParameter("character");
		scenarios.use(character != null && scenarios.has(character) ? character : null);
		try {
			chain.doFilter(request, response);
		}
		finally {
			scenarios.use(null);
		}
	}
}
