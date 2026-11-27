package vn.dungdebilua.ratelimit;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import vn.dungdebilua.api.ApiException;

/**
 * Giới hạn tần suất theo IP cho mọi endpoint /api/game/**, và giới hạn riêng số ván mới mỗi giờ.
 * Giới hạn theo session (số tin nhắn mỗi phút) nằm trong GameService vì cần sessionId trong thân yêu cầu.
 */
@Configuration
public class RateLimitInterceptor implements HandlerInterceptor, WebMvcConfigurer {

	private final RateLimiter rateLimiter;
	private final int requestsPerMinute;
	private final int startsPerHour;

	public RateLimitInterceptor(RateLimiter rateLimiter, @Value("${ratelimit.ip.per-minute}") int requestsPerMinute,
			@Value("${ratelimit.ip.starts-per-hour}") int startsPerHour) {
		this.rateLimiter = rateLimiter;
		this.requestsPerMinute = requestsPerMinute;
		this.startsPerHour = startsPerHour;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/game/**", "/api/leaderboard", "/api/stats/**");
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		// Sau nginx, getRemoteAddr() là IP thật nhờ server.forward-headers-strategy=native.
		String ip = request.getRemoteAddr();
		boolean allowed = rateLimiter.tryAcquire("ip:" + ip, requestsPerMinute, Duration.ofMinutes(1));
		if (allowed && request.getRequestURI().endsWith("/start")) {
			allowed = rateLimiter.tryAcquire("start:" + ip, startsPerHour, Duration.ofHours(1));
		}
		if (!allowed) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
					"Bạn thao tác nhanh quá, chờ một chút rồi thử lại nhé.");
		}
		return true;
	}
}
