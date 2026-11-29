package vn.dungdebilua.llm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Một HttpClient dùng chung cho mọi lời gọi LLM: giữ kết nối (keep-alive, HTTP/2 khi máy chủ hỗ trợ) nên các lượt
 * sau không phải bắt tay TLS lại. Lời gọi thường có hạn trọn gói; lời gọi stream có hạn chờ giữa hai đoạn dữ liệu.
 * Không bao giờ ghi header (có khóa API) ra log.
 */
final class LlmHttp {

	private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_2)
			.connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
	private static final ScheduledExecutorService WATCHDOG = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread thread = new Thread(r, "llm-watchdog");
		thread.setDaemon(true);
		return thread;
	});

	private LlmHttp() {
	}

	/** Lỗi HTTP có mã trạng thái (4xx, 5xx) và thân phản hồi rút gọn. */
	static final class StatusException extends IOException {

		final int status;
		final String body;

		StatusException(int status, String body) {
			super("HTTP " + status);
			this.status = status;
			this.body = body;
		}
	}

	static String post(String url, Map<String, String> headers, String json, int timeoutSeconds)
			throws IOException, InterruptedException {
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(timeoutSeconds))
				.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json));
		headers.forEach(builder::header);
		HttpResponse<String> response = CLIENT.send(builder.build(),
				HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		if (response.statusCode() >= 400) {
			throw new StatusException(response.statusCode(), response.body());
		}
		return response.body();
	}

	/**
	 * Gửi yêu cầu stream (Server-Sent Events) và đưa từng dòng "data:" cho onData. Không có byte nào mới trong
	 * idleSeconds giây (kể cả lúc chờ đoạn đầu tiên) thì cắt kết nối và ném lỗi, để kịp chuyển nhà cung cấp khác.
	 */
	static void stream(String url, Map<String, String> headers, String json, int idleSeconds, Consumer<String> onData)
			throws IOException, InterruptedException {
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(idleSeconds))
				.header("Content-Type", "application/json").header("Accept", "text/event-stream")
				.POST(HttpRequest.BodyPublishers.ofString(json));
		headers.forEach(builder::header);
		HttpResponse<InputStream> response = CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
		InputStream body = response.body();
		if (response.statusCode() >= 400) {
			try (body) {
				throw new StatusException(response.statusCode(),
						new String(body.readNBytes(4000), StandardCharsets.UTF_8));
			}
		}
		AtomicLong lastData = new AtomicLong(System.nanoTime());
		AtomicBoolean timedOut = new AtomicBoolean();
		long idleNanos = TimeUnit.SECONDS.toNanos(idleSeconds);
		ScheduledFuture<?> watch = WATCHDOG.scheduleAtFixedRate(() -> {
			if (System.nanoTime() - lastData.get() > idleNanos && timedOut.compareAndSet(false, true)) {
				try {
					body.close();
				}
				catch (IOException ignored) {
					// Đang đóng vì quá hạn; lỗi đóng không quan trọng.
				}
			}
		}, 250, 250, TimeUnit.MILLISECONDS);
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8))) {
			String line;
			while ((line = reader.readLine()) != null) {
				lastData.set(System.nanoTime());
				if (line.startsWith("data:")) {
					String data = line.substring(5).strip();
					if (!data.isEmpty() && !"[DONE]".equals(data)) {
						onData.accept(data);
					}
				}
			}
		}
		catch (IOException e) {
			if (timedOut.get()) {
				throw new java.net.http.HttpTimeoutException("Quá " + idleSeconds + " giây không có dữ liệu mới");
			}
			throw e;
		}
		finally {
			watch.cancel(false);
		}
		if (timedOut.get()) {
			throw new java.net.http.HttpTimeoutException("Quá " + idleSeconds + " giây không có dữ liệu mới");
		}
	}
}
